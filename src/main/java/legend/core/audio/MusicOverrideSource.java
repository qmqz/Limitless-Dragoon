package legend.core.audio;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.lwjgl.BufferUtils;
import org.lwjgl.stb.STBVorbis;
import org.lwjgl.stb.STBVorbisInfo;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.util.opus.OpusFile;

import javax.annotation.Nullable;
import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.IntBuffer;
import java.nio.ShortBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Stream;

import static legend.core.audio.Constants.ENGINE_SAMPLE_RATE;
import static org.lwjgl.openal.AL10.AL_FORMAT_MONO16;
import static org.lwjgl.openal.AL10.AL_FORMAT_STEREO16;
import static org.lwjgl.system.MemoryStack.stackPush;
import static org.lwjgl.system.MemoryUtil.NULL;

/**
 * Optional external BGM override source supporting {@code .opus}, {@code .ogg}, and {@code .flac}
 * tracks placed at {@code mods/<mod>/music/<songId>.<ext>} with VorbisComment
 * {@code LOOPSTART}/{@code LOOPEND} (or {@code LOOPLENGTH}) metadata tags.
 *
 * <p>Returns {@code null} from factory/lookup helpers when no override exists so callers
 * seamlessly fall back to the PSX {@code Sequencer}.</p>
 */
public final class MusicOverrideSource extends AudioSource {
  private static final Logger LOGGER = LogManager.getFormatterLogger(MusicOverrideSource.class);

  public static final Path DEFAULT_MODS_ROOT = Path.of("mods");
  public static final List<String> SUPPORTED_EXTENSIONS = List.of("opus", "ogg", "flac");

  /** The sequence volume every song is set to when it's loaded. Overrides play at their own volume at this level. */
  static final int DEFAULT_SEQUENCE_VOLUME = 40;
  private static final long NANOS_PER_VOLUME_TICK = 1_000_000_000L / 60;

  private static final int BUFFER_COUNT = 4;
  private static final int MAX_OGG_HEADER_PAGES = 64;
  private static final int MAX_COMMENT_ENTRIES = 4096;
  private static final int MAX_COMMENT_BLOCK_BYTES = 1024 * 1024;
  private static final byte[] FLAC_MAGIC = {'f', 'L', 'a', 'C'};
  private static final byte[] OGG_MAGIC = {'O', 'g', 'g', 'S'};
  private static final byte[] OPUS_TAGS_MAGIC = {'O', 'p', 'u', 's', 'T', 'a', 'g', 's'};
  private static final byte[] VORBIS_COMMENT_MAGIC = {0x03, 'v', 'o', 'r', 'b', 'i', 's'};

  private final Object playbackLock = this;

  private final int songId;
  private final Path sourcePath;
  private final LoopPoints loopPoints;

  @Nullable
  private OverrideDecoder decoder;
  private int channelCount;
  private int sampleRate;
  private int format;
  private long totalSamples;
  private long currentSample;
  private short[] pcm = new short[0];
  private ShortBuffer pcmBuffer;
  @Nullable
  private short[] loopPcm;
  private boolean loopCached;

  private float playerVolume = 1.0f;
  private float mainVolumeLeft = 1.0f;
  private float mainVolumeRight = 1.0f;
  private FadeState fadeState = FadeState.NONE;
  private float fadeTargetVolume;
  private float fadeStartVolumeLeft;
  private float fadeStartVolumeRight;
  private int fadeTimeTicks;
  private int fadeCounter;
  private boolean paused = true;

  private float sequenceVolume = DEFAULT_SEQUENCE_VOLUME;
  private boolean sequenceVolumeChanging;
  private float newSequenceVolume;
  private float oldSequenceVolume;
  private int sequenceVolumeTimeTotal;
  private int sequenceVolumeTimeRemaining;
  /** Nothing is buffered while paused, so ticks aren't paced by playback and volume changes have to be timed */
  private long lastPausedVolumeTick;

  public MusicOverrideSource(final int songId, final Path sourcePath, final LoopPoints loopPoints) {
    super(BUFFER_COUNT);
    this.songId = songId;
    this.sourcePath = sourcePath;
    this.loopPoints = loopPoints != null ? loopPoints : LoopPoints.NONE;
  }

  /**
   * Resolves an external music override for {@code songId} under {@code mods/<mod>/music/<songId>.*}.
   * Returns {@code null} when no matching file exists so playback falls back to the PSX sequencer.
   */
  @Nullable
  public static MusicOverrideSource createForSong(final int songId) {
    return createForSong(DEFAULT_MODS_ROOT, songId);
  }

  /**
   * Resolves an external music override for {@code songId} under the specified {@code modsRoot}.
   * Returns {@code null} when no matching file exists so playback falls back to the PSX sequencer.
   */
  @Nullable
  public static MusicOverrideSource createForSong(final Path modsRoot, final int songId) {
    final Path path = findOverride(modsRoot, songId);
    if(path == null) {
      return null;
    }

    return new MusicOverrideSource(songId, path, readLoopPoints(path));
  }

  /**
   * Finds the highest-precedence override file under {@code mods/<mod>/music/<songId>.{opus,ogg,flac}}.
   * Mod directories are checked in ascending lexicographical order; extensions follow {@link #SUPPORTED_EXTENSIONS}.
   */
  @Nullable
  public static Path findOverride(final int songId) {
    return findOverride(DEFAULT_MODS_ROOT, songId);
  }

  /**
   * Finds an override file under {@code modsRoot/<mod>/music/<songId>.{opus,ogg,flac}}.
   * Returns {@code null} if {@code modsRoot} is missing, {@code songId < 0}, or no override exists.
   */
  @Nullable
  public static Path findOverride(@Nullable final Path modsRoot, final int songId) {
    if(modsRoot == null || songId < 0 || !Files.isDirectory(modsRoot)) {
      return null;
    }

    final List<Path> modDirs;
    try(final Stream<Path> stream = Files.list(modsRoot)) {
      modDirs = stream
        .filter(Files::isDirectory)
        .sorted(Comparator.comparing(path -> path.getFileName().toString()))
        .toList();
    } catch(final IOException e) {
      LOGGER.warn("Failed to scan mods directory %s for music overrides: %s", modsRoot, e.getMessage());
      return null;
    }

    for(final Path modDir : modDirs) {
      final Path match = findOverrideInMod(modDir, songId);
      if(match != null) {
        return match;
      }
    }

    return null;
  }

  /**
   * Finds an override file inside a single mod directory ({@code <modDirectory>/music/<songId>.{opus,ogg,flac}}).
   */
  @Nullable
  public static Path findOverrideInMod(@Nullable final Path modDirectory, final int songId) {
    if(modDirectory == null || songId < 0) {
      return null;
    }

    final Path musicDir = modDirectory.resolve("music");
    if(!Files.isDirectory(musicDir)) {
      return null;
    }

    final String baseName = Integer.toString(songId);
    for(final String extension : SUPPORTED_EXTENSIONS) {
      final Path candidate = musicDir.resolve(baseName + "." + extension);
      if(Files.isRegularFile(candidate)) {
        return candidate;
      }
    }

    return null;
  }

  /**
   * Parses {@code LOOPSTART}/{@code LOOPEND} (and {@code LOOPLENGTH}) tags from a map of metadata tags.
   * Key matching is case-insensitive and also accepts {@code LOOP_START}, {@code LOOP_END}, and {@code LOOP_LENGTH}.
   */
  public static LoopPoints parseLoopTags(@Nullable final Map<String, String> tags) {
    if(tags == null || tags.isEmpty()) {
      return LoopPoints.NONE;
    }

    final Map<String, String> normalized = new HashMap<>(tags.size());
    for(final Map.Entry<String, String> entry : tags.entrySet()) {
      if(entry.getKey() != null && entry.getValue() != null) {
        normalized.put(entry.getKey().trim().toUpperCase(Locale.ROOT), entry.getValue().trim());
      }
    }

    long loopStart = parseNonNegativeLong(firstPresent(normalized, "LOOPSTART", "LOOP_START"));
    long loopEnd = parseNonNegativeLong(firstPresent(normalized, "LOOPEND", "LOOP_END"));
    final long loopLength = parseNonNegativeLong(firstPresent(normalized, "LOOPLENGTH", "LOOP_LENGTH"));

    if(loopEnd < 0L && loopStart >= 0L && loopLength > 0L && loopLength <= Long.MAX_VALUE - loopStart) {
      loopEnd = loopStart + loopLength;
    }

    if(loopStart >= 0L && loopEnd >= 0L) {
      return loopEnd > loopStart ? new LoopPoints(loopStart, loopEnd) : LoopPoints.NONE;
    }

    if(loopStart >= 0L) {
      return new LoopPoints(loopStart, -1L);
    }

    if(loopEnd > 0L) {
      return new LoopPoints(0L, loopEnd);
    }

    return LoopPoints.NONE;
  }

  /**
   * Parses {@code KEY=VALUE} VorbisComment strings into {@link LoopPoints}.
   */
  public static LoopPoints parseLoopTags(@Nullable final Collection<String> comments) {
    if(comments == null || comments.isEmpty()) {
      return LoopPoints.NONE;
    }

    final Map<String, String> tags = new HashMap<>();
    for(final String comment : comments) {
      if(comment == null) {
        continue;
      }

      final int eq = comment.indexOf('=');
      if(eq <= 0) {
        continue;
      }

      final String key = comment.substring(0, eq).trim().toUpperCase(Locale.ROOT);
      final String value = comment.substring(eq + 1).trim();
      tags.putIfAbsent(key, value);
    }

    return parseLoopTags(tags);
  }

  /**
   * Convenience overload for parsing VorbisComment strings directly.
   */
  public static LoopPoints parseLoopTags(final String... comments) {
    return comments == null || comments.length == 0 ? LoopPoints.NONE : parseLoopTags(List.of(comments));
  }

  /**
   * Reads embedded VorbisComment loop tags directly from an {@code .opus}, {@code .ogg}, or {@code .flac} file.
   * Returns {@link LoopPoints#NONE} when tags are absent, unreadable, or malformed.
   */
  public static LoopPoints readLoopPoints(@Nullable final Path file) {
    if(file == null || !Files.isRegularFile(file)) {
      return LoopPoints.NONE;
    }

    try(final InputStream in = new BufferedInputStream(Files.newInputStream(file))) {
      final byte[] magic = readExactOrNull(in, 4);
      if(magic == null) {
        return LoopPoints.NONE;
      }

      if(matches(magic, 0, FLAC_MAGIC)) {
        return parseFlacComments(in);
      }

      if(matches(magic, 0, OGG_MAGIC)) {
        return parseOggComments(in);
      }
    } catch(final IOException e) {
      LOGGER.warn("Failed to read loop metadata from %s: %s", file, e.getMessage());
    }

    return LoopPoints.NONE;
  }

  /**
   * Applies independent stereo gain to an interleaved signed 16-bit PCM buffer with clamping.
   */
  public static void applyGain(final short[] samples, final int frames, final int channels, final float gainLeft, final float gainRight) {
    final int clampedFrames = Math.max(0, frames);
    final int totalShorts = Math.min(samples.length, clampedFrames * channels);
    for(int i = 0; i < totalShorts; i += channels) {
      samples[i] = AdpcmHelper.clampSample(Math.round(samples[i] * gainLeft));
      if(channels > 1 && i + 1 < totalShorts) {
        samples[i + 1] = AdpcmHelper.clampSample(Math.round(samples[i + 1] * gainRight));
      }
    }
  }

  /**
   * Opens the backing audio decoder for this override file.
   *
   * @return {@code true} if the decoder opened successfully; {@code false} if unsupported or failed
   *         (callers should fall back to the PSX sequencer when {@code false})
   */
  public boolean open() {
    synchronized(this.playbackLock) {
      this.closeDecoder();

      final String ext = getExtension(this.sourcePath);
      final OverrideDecoder opened = switch(ext) {
        case "opus" -> OpusOverrideDecoder.open(this.sourcePath);
        case "ogg" -> VorbisOverrideDecoder.open(this.sourcePath);
        case "flac" -> {
          LOGGER.warn("FLAC decoding is not wired in MusicOverrideSource yet for %s; falling back to PSX sequencer", this.sourcePath);
          yield null;
        }
        default -> {
          LOGGER.warn("Unsupported music override extension '%s' for %s; falling back to PSX sequencer", ext, this.sourcePath);
          yield null;
        }
      };

      if(opened == null) {
        return false;
      }

      this.decoder = opened;
      this.channelCount = opened.channels();
      this.sampleRate = opened.sampleRate();
      this.totalSamples = opened.totalSamples();
      this.currentSample = 0L;

      if(this.channelCount != 1 && this.channelCount != 2) {
        LOGGER.warn("Unsupported channel count %d in %s; falling back to PSX sequencer", this.channelCount, this.sourcePath);
        this.closeDecoder();
        return false;
      }

      if(this.sampleRate <= 0) {
        LOGGER.warn("Invalid sample rate %d in %s; falling back to PSX sequencer", this.sampleRate, this.sourcePath);
        this.closeDecoder();
        return false;
      }

      this.format = this.channelCount == 2 ? AL_FORMAT_STEREO16 : AL_FORMAT_MONO16;
      final int chunkFrames = Math.max(1, Math.round(this.sampleRate / 60.0f));
      this.pcm = new short[chunkFrames * this.channelCount];
      this.pcmBuffer = BufferUtils.createShortBuffer(this.pcm.length);
      return true;
    }
  }

  public void start() {
    synchronized(this.playbackLock) {
      this.paused = false;
      if(this.decoder != null) {
        this.setActive(true);
      }
    }
  }

  public void pause() {
    synchronized(this.playbackLock) {
      if(!this.paused) {
        this.lastPausedVolumeTick = System.nanoTime();
      }

      this.paused = true;
    }
  }

  @Override
  public void stop() {
    synchronized(this.playbackLock) {
      this.paused = true;
      super.stop();
      this.closeDecoder();
    }
  }

  public void close() {
    synchronized(this.playbackLock) {
      this.paused = true;
      this.setActive(false);
      this.closeDecoder();
    }
  }

  @Override
  protected void destroy() {
    synchronized(this.playbackLock) {
      this.closeDecoder();
      super.destroy();
    }
  }

  @Override
  public void tick() {
    synchronized(this.playbackLock) {
      if(this.decoder == null) {
        this.finishSequenceVolumeChange();
        return;
      }

      if(this.paused) {
        this.updateSequenceVolumeWhilePaused(System.nanoTime());
        return;
      }

      this.updateFade();
      this.updateSequenceVolume();

      final int framesToFill = this.pcm.length / this.channelCount;
      final int framesRead = this.readFramesWithLoop(framesToFill);
      if(framesRead <= 0) {
        this.finishSequenceVolumeChange();
        this.setActive(false);
        this.closeDecoder();
        return;
      }

      if(framesRead < framesToFill) {
        for(int i = framesRead * this.channelCount; i < this.pcm.length; i++) {
          this.pcm[i] = 0;
        }
      }

      applyGain(this.pcm, framesRead, this.channelCount, this.getEffectiveVolumeLeft(), this.getEffectiveVolumeRight());
      this.bufferOutput(this.format, this.pcm, this.sampleRate);
      super.tick();
    }
  }

  public void setPlayerVolume(final float volume) {
    this.playerVolume = Float.isFinite(volume) ? Math.max(0.0f, volume) : 0.0f;
  }

  /**
   * Matches {@code Sequencer#setMainVolume(int, int)} scaling and cancels any active fade.
   */
  public void setMainVolume(final int left, final int right) {
    this.fadeState = FadeState.NONE;
    this.fadeCounter = 0;
    this.fadeTimeTicks = 0;
    this.mainVolumeLeft = left >= 0x80 ? 1.0f : Math.max(0.0f, left / 256.0f);
    this.mainVolumeRight = right >= 0x80 ? 1.0f : Math.max(0.0f, right / 256.0f);
  }

  /**
   * Matches {@code Sequencer#fadeIn(int, int)} timing (60 Hz ticks) and volume scaling ({@code volume / 256.0f}).
   */
  public void fadeIn(final int timeTicks, final int targetVolume) {
    this.fadeTargetVolume = Math.max(0.0f, targetVolume / 256.0f);
    this.fadeCounter = 0;

    if(timeTicks <= 0) {
      this.fadeTimeTicks = 0;
      this.fadeState = FadeState.NONE;
      this.mainVolumeLeft = this.fadeTargetVolume;
      this.mainVolumeRight = this.fadeTargetVolume;
      return;
    }

    this.fadeTimeTicks = timeTicks;
    this.fadeState = FadeState.FADE_IN;
  }

  /**
   * Matches {@code Sequencer#fadeOut(int)} timing (60 Hz ticks).
   */
  public void fadeOut(final int timeTicks) {
    this.fadeCounter = 0;

    if(timeTicks <= 0) {
      this.fadeTimeTicks = 0;
      this.fadeState = FadeState.NONE;
      this.mainVolumeLeft = 0.0f;
      this.mainVolumeRight = 0.0f;
      return;
    }

    this.fadeTimeTicks = timeTicks;
    this.fadeStartVolumeLeft = this.mainVolumeLeft;
    this.fadeStartVolumeRight = this.mainVolumeRight;
    this.fadeState = FadeState.FADE_OUT;
  }

  /**
   * Advances any active fade by one 60 Hz tick. Safe to call directly in headless tests.
   */
  public void updateFade() {
    if(this.fadeState == FadeState.NONE) {
      return;
    }

    if(this.fadeCounter >= this.fadeTimeTicks) {
      if(this.fadeState == FadeState.FADE_IN) {
        this.mainVolumeLeft = this.fadeTargetVolume;
        this.mainVolumeRight = this.fadeTargetVolume;
      } else {
        this.mainVolumeLeft = 0.0f;
        this.mainVolumeRight = 0.0f;
      }

      this.fadeState = FadeState.NONE;
      this.fadeCounter = 0;
      return;
    }

    if(this.fadeState == FadeState.FADE_IN) {
      final float volume = (this.fadeTargetVolume * this.fadeCounter) / this.fadeTimeTicks;
      this.mainVolumeLeft = volume;
      this.mainVolumeRight = volume;
    } else {
      final float remaining = this.fadeTimeTicks - this.fadeCounter;
      this.mainVolumeLeft = (this.fadeStartVolumeLeft * remaining) / this.fadeTimeTicks;
      this.mainVolumeRight = (this.fadeStartVolumeRight * remaining) / this.fadeTimeTicks;
    }

    this.fadeCounter++;
  }

  public int getSequenceVolume() {
    synchronized(this.playbackLock) {
      return Math.round(this.sequenceVolume);
    }
  }

  /**
   * Matches {@code Sequencer#setSequenceVolume(int)}, including cancelling any change over time. The exception is a change
   * that was requested while paused: starting a song that way sets its volume to 0 first, and has to fade in from there.
   *
   * @return the previous volume
   */
  public int setSequenceVolume(final int volume) {
    synchronized(this.playbackLock) {
      final int previous = Math.round(this.sequenceVolume);
      this.sequenceVolume = Math.max(0, volume);

      if(this.paused && this.sequenceVolumeChanging) {
        this.oldSequenceVolume = this.sequenceVolume;
        this.sequenceVolumeTimeRemaining = this.sequenceVolumeTimeTotal;
      } else {
        this.sequenceVolumeChanging = false;
      }

      return previous;
    }
  }

  /**
   * Matches {@code Sequencer#changeSequenceVolumeOverTime(int, int)} timing (60 Hz ticks).
   *
   * @return the volume at the start of the change
   */
  public int changeSequenceVolumeOverTime(final int volume, final int timeTicks) {
    synchronized(this.playbackLock) {
      final int previous = Math.round(this.sequenceVolume);

      this.newSequenceVolume = Math.max(0, volume);
      this.oldSequenceVolume = this.sequenceVolume;
      this.sequenceVolumeTimeTotal = Math.max(0, timeTicks);
      this.sequenceVolumeTimeRemaining = this.sequenceVolumeTimeTotal;
      this.sequenceVolumeChanging = true;
      this.lastPausedVolumeTick = System.nanoTime();

      if(timeTicks <= 0) {
        this.finishSequenceVolumeChange();
      }

      return previous;
    }
  }

  /** Matches {@code Sequencer#getVolumeOverTimeFlags()} */
  public int getSequenceVolumeOverTimeFlags() {
    synchronized(this.playbackLock) {
      if(!this.sequenceVolumeChanging) {
        return 0;
      }

      return this.newSequenceVolume < this.oldSequenceVolume ? 0x4 : 0x8;
    }
  }

  /** Jumps to the end of any sequence volume change, for when nothing is going to tick it anymore */
  void finishSequenceVolumeChange() {
    synchronized(this.playbackLock) {
      if(this.sequenceVolumeChanging) {
        this.sequenceVolume = this.newSequenceVolume;
        this.sequenceVolumeTimeRemaining = 0;
        this.sequenceVolumeChanging = false;
      }
    }
  }

  /** Advances any active sequence volume change by one 60 Hz tick */
  void updateSequenceVolume() {
    synchronized(this.playbackLock) {
      if(!this.sequenceVolumeChanging) {
        return;
      }

      if(this.sequenceVolumeTimeRemaining <= 0) {
        this.finishSequenceVolumeChange();
        return;
      }

      this.sequenceVolume = this.newSequenceVolume + (this.oldSequenceVolume - this.newSequenceVolume) * this.sequenceVolumeTimeRemaining / this.sequenceVolumeTimeTotal;
      this.sequenceVolumeTimeRemaining--;
    }
  }

  void updateSequenceVolumeWhilePaused(final long time) {
    synchronized(this.playbackLock) {
      while(this.sequenceVolumeChanging && time - this.lastPausedVolumeTick >= NANOS_PER_VOLUME_TICK) {
        this.lastPausedVolumeTick += NANOS_PER_VOLUME_TICK;
        this.updateSequenceVolume();
      }
    }
  }

  /** Never above 1, tracks are usually mastered close to full volume and would clip */
  private float getSequenceGain() {
    return Math.min(1.0f, this.sequenceVolume / DEFAULT_SEQUENCE_VOLUME);
  }

  public float getEffectiveVolumeLeft() {
    return this.mainVolumeLeft * this.playerVolume * this.getSequenceGain();
  }

  public float getEffectiveVolumeRight() {
    return this.mainVolumeRight * this.playerVolume * this.getSequenceGain();
  }

  public int getSongId() {
    return this.songId;
  }

  public Path getSourcePath() {
    return this.sourcePath;
  }

  public LoopPoints getLoopPoints() {
    return this.loopPoints;
  }

  public boolean isFading() {
    return this.fadeState != FadeState.NONE;
  }

  public boolean isPlaying() {
    return !this.paused && this.decoder != null;
  }

  private int readFramesWithLoop(final int targetFrames) {
    int totalRead = 0;
    final long effectiveLoopEnd = this.resolveLoopEnd();
    final long effectiveLoopStart = this.resolveLoopStart();
    final long cacheEnd = effectiveLoopEnd > 0L ? effectiveLoopEnd : this.totalSamples;
    final long loopFrames = cacheEnd - effectiveLoopStart;

    // Every seek moves back to loop start, where the next read must advance or break.
    while(totalRead < targetFrames) {
      if(this.loopCached) {
        this.repeatCachedLoop(totalRead, targetFrames, effectiveLoopStart);
        return targetFrames;
      }

      int allowedFrames = targetFrames - totalRead;
      if(effectiveLoopEnd > 0L) {
        final long remainingToLoop = effectiveLoopEnd - this.currentSample;
        if(remainingToLoop <= 0L) {
          if(!this.decoder.seek(effectiveLoopStart)) {
            break;
          }
          this.currentSample = effectiveLoopStart;
          continue;
        }
        allowedFrames = (int)Math.min(allowedFrames, remainingToLoop);
      }

      this.pcmBuffer.clear();
      this.pcmBuffer.limit(allowedFrames * this.channelCount);
      final int read = this.decoder.read(this.pcmBuffer);
      if(read <= 0) {
        if(this.loopPoints.hasLoop() && effectiveLoopStart >= 0L && effectiveLoopStart < this.currentSample && this.decoder.seek(effectiveLoopStart)) {
          this.currentSample = effectiveLoopStart;
          continue;
        }
        break;
      }

      final int clampedRead = Math.min(read, allowedFrames);
      this.pcmBuffer.position(0).limit(clampedRead * this.channelCount);
      this.pcmBuffer.get(this.pcm, totalRead * this.channelCount, clampedRead * this.channelCount);
      totalRead += clampedRead;
      this.currentSample += clampedRead;

      // Keep at most one tick of pre-gain PCM, even when the first loop spans two ticks.
      if(effectiveLoopStart >= 0L && loopFrames > 0L && loopFrames <= targetFrames && this.currentSample > effectiveLoopStart && this.currentSample <= cacheEnd) {
        if(this.loopPcm == null) {
          this.loopPcm = new short[(int)loopFrames * this.channelCount];
        }
        final int end = (int)(this.currentSample - effectiveLoopStart);
        final int count = Math.min(end, clampedRead);
        System.arraycopy(this.pcm, (totalRead - count) * this.channelCount, this.loopPcm, (end - count) * this.channelCount, count * this.channelCount);
        this.loopCached = this.currentSample == cacheEnd;
      }
    }

    return totalRead;
  }

  private void repeatCachedLoop(final int offset, final int targetFrames, final long start) {
    final int length = this.loopPcm.length / this.channelCount;
    final int phase = (int)(this.currentSample - start) % length;
    final int frames = targetFrames - offset;
    final int first = Math.min(length - phase, frames);
    System.arraycopy(this.loopPcm, phase * this.channelCount, this.pcm, offset * this.channelCount, first * this.channelCount);
    final int second = Math.min(phase, frames - first);
    System.arraycopy(this.loopPcm, 0, this.pcm, (offset + first) * this.channelCount, second * this.channelCount);
    // Double the filled region so a one-frame loop takes logarithmically many copies.
    for(int filled = first + second; filled < frames; filled *= 2) {
      System.arraycopy(this.pcm, offset * this.channelCount, this.pcm, (offset + filled) * this.channelCount, Math.min(filled, frames - filled) * this.channelCount);
    }
    this.currentSample = start + (phase + frames) % length;
  }

  private long resolveLoopStart() {
    if(!this.loopPoints.hasLoop()) {
      return -1L;
    }

    final long start = Math.max(0L, this.loopPoints.loopStartSample());
    return this.totalSamples > 0L ? Math.min(start, this.totalSamples - 1L) : start;
  }

  private long resolveLoopEnd() {
    if(!this.loopPoints.hasExplicitEnd()) {
      return -1L;
    }

    final long end = this.totalSamples > 0L
      ? Math.min(this.loopPoints.loopEndSample(), this.totalSamples)
      : this.loopPoints.loopEndSample();
    return end > this.resolveLoopStart() ? end : -1L;
  }

  private void closeDecoder() {
    if(this.decoder != null) {
      this.decoder.close();
      this.decoder = null;
    }
    this.channelCount = 0;
    this.sampleRate = 0;
    this.totalSamples = 0L;
    this.currentSample = 0L;
    this.loopPcm = null;
    this.loopCached = false;
  }

  private static String getExtension(final Path path) {
    final String name = path.getFileName().toString();
    final int dot = name.lastIndexOf('.');
    return dot < 0 || dot == name.length() - 1 ? "" : name.substring(dot + 1).toLowerCase(Locale.ROOT);
  }

  @Nullable
  private static String firstPresent(final Map<String, String> tags, final String primary, final String alternate) {
    final String value = tags.get(primary);
    return value != null ? value : tags.get(alternate);
  }

  private static long parseNonNegativeLong(@Nullable final String raw) {
    if(raw == null || raw.isEmpty()) {
      return -1L;
    }

    try {
      final long value = Long.parseLong(raw);
      return value >= 0L ? value : -1L;
    } catch(final NumberFormatException ignored) {
      return -1L;
    }
  }

  private static LoopPoints parseFlacComments(final InputStream in) throws IOException {
    while(true) {
      final int header = in.read();
      if(header < 0) {
        return LoopPoints.NONE;
      }

      final boolean isLast = (header & 0x80) != 0;
      final int blockType = header & 0x7f;
      final byte[] lenBytes = readExactOrNull(in, 3);
      if(lenBytes == null) {
        return LoopPoints.NONE;
      }

      final int blockLength = ((lenBytes[0] & 0xff) << 16) | ((lenBytes[1] & 0xff) << 8) | (lenBytes[2] & 0xff);
      if(blockType == 4) {
        if(blockLength < 8 || blockLength > MAX_COMMENT_BLOCK_BYTES) {
          return LoopPoints.NONE;
        }
        final byte[] payload = readExactOrNull(in, blockLength);
        return payload == null ? LoopPoints.NONE : parseVorbisCommentBlock(payload, 0, payload.length);
      }

      if(!skipFully(in, blockLength) || isLast) {
        return LoopPoints.NONE;
      }
    }
  }

  private static LoopPoints parseOggComments(final InputStream in) throws IOException {
    final ByteArrayOutputStream packetBuffer = new ByteArrayOutputStream();
    int packetIndex = 0;

    for(int page = 0; page < MAX_OGG_HEADER_PAGES; page++) {
      if(page > 0) {
        final byte[] magic = readExactOrNull(in, 4);
        if(magic == null || !matches(magic, 0, OGG_MAGIC)) {
          return LoopPoints.NONE;
        }
      }

      // Skip version(1), headerType(1), granulePos(8), serial(4), sequence(4), checksum(4)
      if(!skipFully(in, 22)) {
        return LoopPoints.NONE;
      }

      final int pageSegments = in.read();
      if(pageSegments < 0) {
        return LoopPoints.NONE;
      }

      final byte[] lacing = readExactOrNull(in, pageSegments);
      if(lacing == null) {
        return LoopPoints.NONE;
      }

      for(final byte segmentByte : lacing) {
        final int segmentLength = segmentByte & 0xff;
        if(packetIndex == 1) {
          if(packetBuffer.size() + segmentLength > MAX_COMMENT_BLOCK_BYTES) {
            return LoopPoints.NONE;
          }
          if(!copyExact(in, packetBuffer, segmentLength)) {
            return LoopPoints.NONE;
          }
        } else if(!skipFully(in, segmentLength)) {
          return LoopPoints.NONE;
        }

        if(segmentLength < 255) {
          if(packetIndex == 1) {
            final byte[] packet = packetBuffer.toByteArray();
            if(matches(packet, 0, OPUS_TAGS_MAGIC)) {
              return parseVorbisCommentBlock(packet, OPUS_TAGS_MAGIC.length, packet.length - OPUS_TAGS_MAGIC.length);
            }
            if(matches(packet, 0, VORBIS_COMMENT_MAGIC)) {
              return parseVorbisCommentBlock(packet, VORBIS_COMMENT_MAGIC.length, packet.length - VORBIS_COMMENT_MAGIC.length);
            }
            return LoopPoints.NONE;
          }
          packetIndex++;
        }
      }
    }

    return LoopPoints.NONE;
  }

  private static LoopPoints parseVorbisCommentBlock(final byte[] data, final int offset, final int length) {
    final int end = offset + length;
    int pos = offset;
    if(pos + 4 > end) {
      return LoopPoints.NONE;
    }

    final int vendorLength = readIntLe(data, pos);
    pos += 4;
    if(vendorLength < 0 || vendorLength > end - pos) {
      return LoopPoints.NONE;
    }
    pos += vendorLength;

    if(pos + 4 > end) {
      return LoopPoints.NONE;
    }
    final int commentCount = readIntLe(data, pos);
    pos += 4;
    if(commentCount < 0 || commentCount > MAX_COMMENT_ENTRIES || commentCount > (end - pos) / 4) {
      return LoopPoints.NONE;
    }

    final List<String> comments = new ArrayList<>(commentCount);
    for(int i = 0; i < commentCount; i++) {
      if(pos + 4 > end) {
        break;
      }
      final int entryLength = readIntLe(data, pos);
      pos += 4;
      if(entryLength < 0 || entryLength > end - pos) {
        break;
      }
      comments.add(new String(data, pos, entryLength, StandardCharsets.UTF_8));
      pos += entryLength;
    }

    return parseLoopTags(comments);
  }

  private static int readIntLe(final byte[] data, final int offset) {
    return (data[offset] & 0xff)
      | ((data[offset + 1] & 0xff) << 8)
      | ((data[offset + 2] & 0xff) << 16)
      | ((data[offset + 3] & 0xff) << 24);
  }

  private static boolean matches(final byte[] data, final int offset, final byte[] magic) {
    if(offset < 0 || offset + magic.length > data.length) {
      return false;
    }
    for(int i = 0; i < magic.length; i++) {
      if(data[offset + i] != magic[i]) {
        return false;
      }
    }
    return true;
  }

  @Nullable
  private static byte[] readExactOrNull(final InputStream in, final int length) throws IOException {
    final byte[] buffer = new byte[length];
    int read = 0;
    while(read < length) {
      final int n = in.read(buffer, read, length - read);
      if(n < 0) {
        return null;
      }
      read += n;
    }
    return buffer;
  }

  private static boolean copyExact(final InputStream in, final ByteArrayOutputStream out, final int length) throws IOException {
    final byte[] buffer = readExactOrNull(in, length);
    if(buffer == null) {
      return false;
    }
    out.write(buffer, 0, buffer.length);
    return true;
  }

  private static boolean skipFully(final InputStream in, final long count) throws IOException {
    try {
      in.skipNBytes(count);
      return true;
    } catch(final EOFException ignored) {
      return false;
    }
  }

  /**
   * Sample-accurate loop boundaries for an external BGM track.
   * A negative {@code loopStartSample} or non-positive {@code loopEndSample} indicates an unset bound.
   */
  public record LoopPoints(long loopStartSample, long loopEndSample) {
    public static final LoopPoints NONE = new LoopPoints(-1L, -1L);

    public boolean hasLoop() {
      return this.loopStartSample >= 0L || this.loopEndSample > 0L;
    }

    public boolean hasExplicitEnd() {
      return this.loopEndSample > 0L;
    }
  }

  private enum FadeState {
    NONE,
    FADE_IN,
    FADE_OUT
  }

  private interface OverrideDecoder {
    int channels();

    int sampleRate();

    long totalSamples();

    int read(ShortBuffer destination);

    boolean seek(long sampleOffset);

    void close();
  }

  private static final class OpusOverrideDecoder implements OverrideDecoder {
    private long handle;
    private final int channels;
    private final long totalSamples;

    private OpusOverrideDecoder(final long handle, final int channels, final long totalSamples) {
      this.handle = handle;
      this.channels = channels;
      this.totalSamples = totalSamples;
    }

    @Nullable
    static OpusOverrideDecoder open(final Path path) {
      final long handle;
      try(final MemoryStack stack = stackPush()) {
        final IntBuffer error = stack.mallocInt(1);
        final long opened = OpusFile.op_open_file(path.toString(), error);
        if(opened == NULL || error.get(0) != 0) {
          if(opened != NULL) {
            OpusFile.op_free(opened);
          }
          LOGGER.error("Error opening Opus BGM override %s: 0x%x", path, error.get(0));
          return null;
        }
        handle = opened;
      }

      final int channels = OpusFile.op_channel_count(handle, -1);
      final long totalSamples = OpusFile.op_pcm_total(handle, -1);
      return new OpusOverrideDecoder(handle, channels, Math.max(0L, totalSamples));
    }

    @Override
    public int channels() {
      return this.channels;
    }

    @Override
    public int sampleRate() {
      return ENGINE_SAMPLE_RATE;
    }

    @Override
    public long totalSamples() {
      return this.totalSamples;
    }

    @Override
    public int read(final ShortBuffer destination) {
      return OpusFile.op_read(this.handle, destination, null);
    }

    @Override
    public boolean seek(final long sampleOffset) {
      return OpusFile.op_pcm_seek(this.handle, sampleOffset) == 0;
    }

    @Override
    public void close() {
      if(this.handle != NULL) {
        OpusFile.op_free(this.handle);
        this.handle = NULL;
      }
    }
  }

  private static final class VorbisOverrideDecoder implements OverrideDecoder {
    private long handle;
    private final int channels;
    private final int sampleRate;
    private final long totalSamples;

    private VorbisOverrideDecoder(final long handle, final int channels, final int sampleRate, final long totalSamples) {
      this.handle = handle;
      this.channels = channels;
      this.sampleRate = sampleRate;
      this.totalSamples = totalSamples;
    }

    @Nullable
    static VorbisOverrideDecoder open(final Path path) {
      final long handle;
      final int channels;
      final int sampleRate;
      try(final MemoryStack stack = stackPush()) {
        final IntBuffer error = stack.mallocInt(1);
        final long opened = STBVorbis.stb_vorbis_open_filename(path.toString(), error, null);
        if(opened == NULL || error.get(0) != 0) {
          if(opened != NULL) {
            STBVorbis.stb_vorbis_close(opened);
          }
          LOGGER.error("Error opening Ogg Vorbis BGM override %s: %d", path, error.get(0));
          return null;
        }

        final STBVorbisInfo info = STBVorbisInfo.malloc(stack);
        STBVorbis.stb_vorbis_get_info(opened, info);
        handle = opened;
        channels = info.channels();
        sampleRate = info.sample_rate();
      }

      final long totalSamples = STBVorbis.stb_vorbis_stream_length_in_samples(handle);
      return new VorbisOverrideDecoder(handle, channels, sampleRate, Math.max(0L, totalSamples));
    }

    @Override
    public int channels() {
      return this.channels;
    }

    @Override
    public int sampleRate() {
      return this.sampleRate;
    }

    @Override
    public long totalSamples() {
      return this.totalSamples;
    }

    @Override
    public int read(final ShortBuffer destination) {
      return STBVorbis.stb_vorbis_get_samples_short_interleaved(this.handle, this.channels, destination);
    }

    @Override
    public boolean seek(final long sampleOffset) {
      if(sampleOffset <= 0L) {
        return STBVorbis.stb_vorbis_seek_start(this.handle);
      }
      if(sampleOffset > Integer.MAX_VALUE) {
        return false;
      }
      return STBVorbis.stb_vorbis_seek(this.handle, (int)sampleOffset);
    }

    @Override
    public void close() {
      if(this.handle != NULL) {
        STBVorbis.stb_vorbis_close(this.handle);
        this.handle = NULL;
      }
    }
  }
}
