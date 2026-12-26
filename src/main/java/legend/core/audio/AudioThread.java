package legend.core.audio;

import legend.core.DebugHelper;
import legend.core.audio.opus.XaPlayer;
import legend.core.audio.sequencer.Sequencer;
import legend.core.audio.sequencer.assets.BackgroundMusic;
import legend.game.modding.coremod.CoreMod;
import legend.game.unpacker.FileData;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.apache.logging.log4j.Marker;
import org.apache.logging.log4j.MarkerManager;
import org.lwjgl.openal.AL;
import org.lwjgl.openal.ALC;
import org.lwjgl.openal.ALCCapabilities;
import org.lwjgl.openal.ALCapabilities;
import org.lwjgl.openal.ALUtil;
import org.lwjgl.system.MemoryUtil;

import javax.annotation.Nullable;
import java.nio.IntBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

import static legend.core.GameEngine.CONFIG;
import static org.lwjgl.openal.ALC10.ALC_DEVICE_SPECIFIER;
import static org.lwjgl.openal.ALC10.alcCloseDevice;
import static org.lwjgl.openal.ALC10.alcCreateContext;
import static org.lwjgl.openal.ALC10.alcDestroyContext;
import static org.lwjgl.openal.ALC10.alcGetError;
import static org.lwjgl.openal.ALC10.alcGetIntegerv;
import static org.lwjgl.openal.ALC10.alcGetString;
import static org.lwjgl.openal.ALC10.alcMakeContextCurrent;
import static org.lwjgl.openal.ALC10.alcOpenDevice;
import static org.lwjgl.openal.ALC11.ALC_ALL_DEVICES_SPECIFIER;
import static org.lwjgl.openal.ALC11.ALC_DEFAULT_ALL_DEVICES_SPECIFIER;
import static org.lwjgl.openal.EXTDisconnect.ALC_CONNECTED;
import static org.lwjgl.system.MemoryUtil.memFree;

public final class AudioThread implements Runnable {
  private static final Logger LOGGER = LogManager.getFormatterLogger(AudioThread.class);
  private static final Marker AUDIO_THREAD_MARKER = MarkerManager.getMarker("AUDIO_THREAD");

  /** How long to rest when every source is full. Kept well below the length of a single buffer. */
  private static final int IDLE_SLEEP_MS = 2;

  private long audioContext;
  private volatile long audioDevice;
  private final boolean stereo;
  private final int voiceCount;
  private InterpolationPrecision interpolationPrecision;
  private PitchResolution pitchResolution;
  private EffectsOverTimeGranularity effectsGranularity;
  private Sequencer sequencer;
  @Nullable
  private MusicOverrideSource musicOverride;
  private float lastMusicPlayerVolume = 1.0f;
  private int lastMainVolumeLeft = 0x80;
  private int lastMainVolumeRight = 0x80;
  private XaPlayer xaPlayer;
  private FileData pendingXa;
  private final List<AudioSource> sources = new ArrayList<>();
  /**
   * Audio-thread-only snapshot of {@link #sources}, taken under the AudioThread monitor and then ticked outside it. Each
   * source is ticked under its own monitor; every main-thread access to {@link #sequencer}, {@link #xaPlayer} and
   * {@link #musicOverride} below takes that source's monitor too (lock order: AudioThread monitor, then source monitor).
   */
  private final List<AudioSource> tickSources = new ArrayList<>();

  /** How often to poll ALC_CONNECTED for device loss */
  private static final long CONNECTED_POLL_INTERVAL_NANOS = 200_000_000L;
  private long lastConnectedPoll;

  private volatile boolean running;
  private volatile boolean paused;
  private volatile boolean destroyed;
  private boolean runStarted;

  private ALCapabilities alCapabilities;
  private ALCCapabilities alcCapabilities;

  private IntBuffer tmp;

  private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor();
  private String defaultDevice;
  private volatile boolean deviceChanged;

  public static List<String> getDevices() {
    final ALCCapabilities caps = ALC.getCapabilities();
    final List<String> devices = caps != null && caps.ALC_ENUMERATE_ALL_EXT
      ? ALUtil.getStringList(0, ALC_ALL_DEVICES_SPECIFIER)
      : ALUtil.getStringList(0, ALC_DEVICE_SPECIFIER);

    return devices != null ? devices : List.of();
  }

  public AudioThread(final boolean stereo, final int voiceCount, final InterpolationPrecision bitDepth, final PitchResolution pitchResolution, final EffectsOverTimeGranularity granularity) {
    this.stereo = stereo;
    this.voiceCount = voiceCount;
    this.interpolationPrecision = bitDepth;
    this.pitchResolution = pitchResolution;
    this.effectsGranularity = granularity;
  }

  public void init() {
    this.initInternal();
    this.addDefaultSources();

    final ALCCapabilities caps = ALC.getCapabilities();
    final boolean hasEnumerateAll = caps != null && caps.ALC_ENUMERATE_ALL_EXT;
    this.defaultDevice = hasEnumerateAll ? alcGetString(0, ALC_DEFAULT_ALL_DEVICES_SPECIFIER) : null;

    // Poll for default device change
    this.scheduler.scheduleAtFixedRate(() -> {
      if(hasEnumerateAll) {
        alcGetString(0, ALC_ALL_DEVICES_SPECIFIER); // refresh the list
      }

      final String currentDefault = hasEnumerateAll ? alcGetString(0, ALC_DEFAULT_ALL_DEVICES_SPECIFIER) : null;
      final boolean defaultDeviceChanged = currentDefault != null && !currentDefault.equals(this.defaultDevice);

      synchronized(this) {
        if(defaultDeviceChanged) {
          LOGGER.info("Found new default device %s", currentDefault);
          this.defaultDevice = currentDefault;
        }

        if(defaultDeviceChanged || this.paused) {
          this.deviceChanged = true;
          this.notify();
        }
      }
    }, 2, 2, TimeUnit.SECONDS);
  }

  public void reinit() {
    LOGGER.info("Reinitializing audio");

    synchronized(this) {
      if(this.destroyed) {
        return;
      }

      final boolean overrideWasPlaying = this.musicOverride != null && this.musicOverride.isPlaying();
      final boolean[] active = new boolean[this.sources.size()];
      for(int i = 0; i < this.sources.size(); i++) {
        active[i] = this.sources.get(i).isActive();
      }

      this.destroyInternal();
      this.initInternal();

      for(int i = 0; i < this.sources.size(); i++) {
        final AudioSource source = this.sources.get(i);

        synchronized(source) {
          if(this.audioDevice != 0) {
            source.init();
          }

          if(active[i]) {
            source.setActive(true);
          }
        }
      }

      if(this.musicOverride != null && this.audioDevice == 0) {
        // Nothing ticks without a device, don't leave scripts waiting for the volume
        synchronized(this.musicOverride) {
          this.musicOverride.finishSequenceVolumeChange();
        }
      }

      if(this.musicOverride != null && this.audioDevice != 0) {
        final boolean opened;
        synchronized(this.musicOverride) {
          opened = this.musicOverride.open();
          if(opened) {
            this.musicOverride.setPlayerVolume(this.lastMusicPlayerVolume);
            this.musicOverride.setMainVolume(this.lastMainVolumeLeft, this.lastMainVolumeRight);
            if(overrideWasPlaying) {
              this.musicOverride.start();
            }
          }
        }

        if(!opened) {
          this.clearMusicOverride();
        }
      }

      synchronized(this.xaPlayer) {
        if(this.pendingXa != null && this.xaPlayer.isInitialized()) {
          this.xaPlayer.loadXa(this.pendingXa);
          this.pendingXa = null;
        }
      }
    }
  }

  private void initInternal() {
    this.openDevice();

    if(this.audioDevice != 0) {
      this.tmp = MemoryUtil.memAllocInt(1);

      final int[] attributes = {0};
      this.audioContext = alcCreateContext(this.audioDevice, attributes);

      if(this.audioContext == 0) {
        LOGGER.error("Failed to create audio context: %#x", alcGetError(this.audioDevice));
        this.destroyInternal();
        synchronized(this) {
          this.paused = true;
        }
        return;
      }

      if(!alcMakeContextCurrent(this.audioContext)) {
        LOGGER.error("Failed to activate audio context: %#x", alcGetError(this.audioDevice));
        this.destroyInternal();
        this.paused = true;
        return;
      }
      LOGGER.info(AUDIO_THREAD_MARKER, "Created audio context %#x", this.audioContext);

      this.alcCapabilities = ALC.createCapabilities(this.audioDevice);
      this.alCapabilities = AL.createCapabilities(this.alcCapabilities);

      if(this.alCapabilities.OpenAL10) {
        synchronized(this) {
          this.paused = false;
          this.notify();
        }

        return;
      }
    } else {
      this.audioContext = 0;
    }

    LOGGER.warn("Device does not support OpenAL10. Retrying audio initialization.");
    this.destroyInternal();
    synchronized(this) {
      this.paused = true;
    }
  }

  public void destroy() {
    this.scheduler.shutdown();

    // Signal exit before taking the monitor: if OPEN_AL is busy (e.g. a source
    // underrunning every tick on a slow CPU), it skips its idle sleep and
    // immediately re-enters synchronized(this) at MAX_PRIORITY, starving shutdown.
    this.destroyed = true;
    this.paused = false;
    this.running = false;

    synchronized(this) {
      this.pendingXa = null;
      // A decoder can be open even when there was no device to initialize its source.
      this.clearMusicOverride();

      if(!this.runStarted && this.audioDevice != 0) {
        this.destroyInternal();
        if(this.xaPlayer != null) {
          this.xaPlayer.unloadOpusFile();
        }
        return;
      }

      if(this.xaPlayer != null) {
        this.xaPlayer.unloadOpusFile();
      }
      this.notify();
    }

    while(this.audioDevice != 0) {
      DebugHelper.sleep(1);
    }
  }

  private void destroyInternal() {
    for(final AudioSource source : this.sources) {
      synchronized(source) {
        if(source.isInitialized()) {
          source.destroy();
        }
      }
    }

    if(this.audioContext != 0) {
      alcMakeContextCurrent(0);
      alcDestroyContext(this.audioContext);
      this.audioContext = 0;
    }

    if(this.audioDevice != 0) {
      alcCloseDevice(this.audioDevice);
      this.audioDevice = 0;
    }

    if(this.tmp != null) {
      memFree(this.tmp);
      this.tmp = null;
    }
  }

  private void openDevice() {
    final String currentDevice = CONFIG.getConfig(CoreMod.AUDIO_DEVICE_CONFIG.get());
    final List<String> devices = getDevices();

    if(currentDevice != null && devices.contains(currentDevice)) {
      LOGGER.info(AUDIO_THREAD_MARKER, "Using selected audio device %s", currentDevice);
      this.audioDevice = alcOpenDevice(currentDevice);
    } else if(this.defaultDevice != null) {
      LOGGER.info(AUDIO_THREAD_MARKER, "Using default audio device %s", this.defaultDevice);
      this.audioDevice = alcOpenDevice(this.defaultDevice);
    } else if(!devices.isEmpty()) {
      LOGGER.info(AUDIO_THREAD_MARKER, "Using first audio device %s", devices.getFirst());
      this.audioDevice = alcOpenDevice(devices.getFirst());
    } else {
      LOGGER.info(AUDIO_THREAD_MARKER, "No audio devices found");
      this.audioDevice = 0;
    }
  }

  private void addDefaultSources() {
    this.sequencer = this.addSource(new Sequencer(this.stereo, this.voiceCount, this.interpolationPrecision, this.pitchResolution, this.effectsGranularity));
    this.xaPlayer = this.addSource(new XaPlayer());
  }

  public <T extends AudioSource> T addSource(final T source) {
    synchronized(this) {
      this.sources.add(source);

      synchronized(source) {
        if(this.audioDevice != 0) {
          source.init();
        }
      }

      return source;
    }
  }

  public void removeSource(final AudioSource source) {
    synchronized(this) {
      synchronized(source) {
        if(source.isInitialized()) {
          source.destroy();
        }
      }

      this.sources.remove(source);
    }
  }

  @Override
  public void run() {
    synchronized(this) {
      if(this.destroyed) {
        return;
      }
      this.runStarted = true;
      this.running = true;
    }

    try {
      while(this.running) {
        boolean moreToBuffer = false;

        synchronized(this) {
          while(this.paused && !this.deviceChanged && this.running) {
            try {
              this.wait();
            } catch(final InterruptedException ignored) { }
          }

          if(!this.running) {
            break;
          }

          if(this.deviceChanged) {
            this.deviceChanged = false;

            if(this.paused) {
              LOGGER.info("Retrying audio initialization");
              this.reinit();
            } else {
              final String configuredDevice = CONFIG.getConfig(CoreMod.AUDIO_DEVICE_CONFIG.get());

              if(configuredDevice.isEmpty() || "<default>".equals(configuredDevice)) {
                LOGGER.info("Default audio device changed");
                this.reinit();
              }
            }

            if(this.paused) {
              continue;
            }
          }

          final long now = System.nanoTime();
          if(this.alcCapabilities != null && this.alcCapabilities.ALC_EXT_disconnect && this.tmp != null && now - this.lastConnectedPoll >= CONNECTED_POLL_INTERVAL_NANOS) {
            this.lastConnectedPoll = now;
            alcGetIntegerv(this.audioDevice, ALC_CONNECTED, this.tmp);
            final int connected = this.tmp.get(0);

            if(connected == 0) {
              LOGGER.warn("Audio device lost");
              this.reinit();

              if(this.paused) {
                continue;
              }
            }
          }

          // Snapshot under the lock (indexed adds, no toArray allocation), tick outside it
          for(int i = 0; i < this.sources.size(); i++) {
            this.tickSources.add(this.sources.get(i));
          }
        }

        // Ticking outside the AudioThread monitor keeps main-thread audio calls from blocking on the whole tick loop.
        // Sources removed/destroyed (or reinitialized) after the snapshot are uninitialized here, so canBuffer() and
        // handleProcessedBuffers() skip them.
        for(int i = 0; i < this.tickSources.size(); i++) {
          final AudioSource source = this.tickSources.get(i);

          synchronized(source) {
            final boolean sourceCanBuffer = source.canBuffer();
            moreToBuffer = moreToBuffer || sourceCanBuffer && source.generatesAudio();

            if(sourceCanBuffer) {
              source.tick();
            }

            source.handleProcessedBuffers();
          }
        }

        this.tickSources.clear();

        if(!moreToBuffer) {
          DebugHelper.sleep(IDLE_SLEEP_MS);
        }
      }
    } finally {
      synchronized(this) {
        this.destroyInternal();
        this.pendingXa = null;
        if(this.xaPlayer != null) {
          this.xaPlayer.unloadOpusFile();
        }
      }
    }
  }

  public void stop() {
    synchronized(this) {
      this.paused = false;
      this.running = false;
      this.pendingXa = null;
      this.notify();
    }
  }

  private void clearMusicOverride() {
    if(this.musicOverride != null) {
      final MusicOverrideSource previous = this.musicOverride;
      this.musicOverride = null;
      synchronized(previous) {
        previous.close();
      }
      this.removeSource(previous);
    }
  }

  public void loadBackgroundMusic(final BackgroundMusic backgroundMusic) {
    synchronized(this) {
      this.clearMusicOverride();

      if(backgroundMusic != null) {
        final MusicOverrideSource override = MusicOverrideSource.createForSong(backgroundMusic.getSongId());
        if(override != null) {
          if(override.open()) {
            synchronized(this.sequencer) {
              this.sequencer.stopSequence();
              this.sequencer.unloadMusic();
            }
            override.setPlayerVolume(this.lastMusicPlayerVolume);
            override.setMainVolume(this.lastMainVolumeLeft, this.lastMainVolumeRight);
            this.musicOverride = this.addSource(override);
            synchronized(override) {
              override.start();
            }
            return;
          }

          override.close();
        }
      }

      synchronized(this.sequencer) {
        if(this.sequencer.isInitialized()) {
          this.sequencer.loadBackgroundMusic(backgroundMusic);
        }
      }
    }
  }

  public int getSongId() {
    synchronized(this) {
      if(this.musicOverride != null) {
        return this.musicOverride.getSongId();
      }

      synchronized(this.sequencer) {
        return this.sequencer.getSongId();
      }
    }
  }

  public void unloadMusic() {
    synchronized(this) {
      this.clearMusicOverride();
      synchronized(this.sequencer) {
        this.sequencer.unloadMusic();
      }
    }
  }

  public void setMusicPlayerVolume(final float volume) {
    synchronized(this) {
      this.lastMusicPlayerVolume = volume;
      if(this.musicOverride != null) {
        synchronized(this.musicOverride) {
          this.musicOverride.setPlayerVolume(volume);
        }
      }
      synchronized(this.sequencer) {
        this.sequencer.setPlayerVolume(volume);
      }
    }
  }

  public void setXaPlayerVolume(final float volume) {
    synchronized(this) {
      synchronized(this.xaPlayer) {
        this.xaPlayer.setPlayerVolume(volume);
      }
    }
  }

  public void setMainVolume(final int left, final int right) {
    LOGGER.info(AUDIO_THREAD_MARKER, "Setting main volume to %.2f, %.2f", left / 256.0f, right / 256.0f);

    synchronized(this) {
      this.lastMainVolumeLeft = left;
      this.lastMainVolumeRight = right;
      if(this.musicOverride != null) {
        synchronized(this.musicOverride) {
          this.musicOverride.setMainVolume(left, right);
        }
      }
      synchronized(this.sequencer) {
        this.sequencer.setMainVolume(left, right);
      }
    }
  }

  public int getSequenceVolume() {
    synchronized(this) {
      if(this.musicOverride != null) {
        synchronized(this.musicOverride) {
          return this.musicOverride.getSequenceVolume();
        }
      }

      synchronized(this.sequencer) {
        return this.sequencer.getSequenceVolume();
      }
    }
  }

  public int setSequenceVolume(final int volume) {
    LOGGER.info(AUDIO_THREAD_MARKER, "Setting sequence volume to %.2f", volume / 128.0f);

    synchronized(this) {
      if(this.musicOverride != null) {
        synchronized(this.musicOverride) {
          return this.musicOverride.setSequenceVolume(volume);
        }
      }

      synchronized(this.sequencer) {
        return this.sequencer.setSequenceVolume(volume);
      }
    }
  }

  public int changeSequenceVolumeOverTime(final int volume, final int time) {
    LOGGER.info(AUDIO_THREAD_MARKER, "Setting sequence volume to %.2f over %.2fs", volume / 128.0f, time / 60.0f);

    synchronized(this) {
      if(this.musicOverride != null) {
        // Nothing ticks without a device, so the change has to happen right away
        synchronized(this.musicOverride) {
          return this.musicOverride.changeSequenceVolumeOverTime(volume, this.musicOverride.isInitialized() ? time : 0);
        }
      }

      synchronized(this.sequencer) {
        return this.sequencer.changeSequenceVolumeOverTime(volume, this.sequencer.isInitialized() ? time : 0);
      }
    }
  }

  public void setReverbVolume(final int left, final int right) {
    synchronized(this) {
      synchronized(this.sequencer) {
        this.sequencer.setReverbVolume(left, right);
      }
    }
  }

  public void fadeIn(final int time, final int volume) {
    LOGGER.info(AUDIO_THREAD_MARKER, "Fading in to %.2f for %.2fs", volume / 256.0f, time / 60.0f);

    synchronized(this) {
      if(this.musicOverride != null) {
        synchronized(this.musicOverride) {
          this.musicOverride.fadeIn(time, volume);
        }
        return;
      }

      synchronized(this.sequencer) {
        if(this.sequencer.isInitialized()) {
          this.sequencer.fadeIn(time, volume);
        }
      }
    }
  }

  public void fadeOut(final int time) {
    LOGGER.info(AUDIO_THREAD_MARKER, "Fading out for %.2fs", time / 60.0f);

    synchronized(this) {
      if(this.musicOverride != null) {
        synchronized(this.musicOverride) {
          this.musicOverride.fadeOut(time);
        }
        return;
      }

      synchronized(this.sequencer) {
        if(this.sequencer.isInitialized()) {
          this.sequencer.fadeOut(time);
        }
      }
    }
  }

  public void startSequence() {
    LOGGER.info(AUDIO_THREAD_MARKER, "Starting sequence");

    synchronized(this) {
      if(this.musicOverride != null) {
        synchronized(this.musicOverride) {
          this.musicOverride.start();
        }
        return;
      }

      synchronized(this.sequencer) {
        if(this.sequencer.isInitialized()) {
          this.sequencer.startSequence();
        }
      }
    }
  }

  public void stopSequence() {
    LOGGER.info(AUDIO_THREAD_MARKER, "Stopping sequence");

    synchronized(this) {
      if(this.musicOverride != null) {
        synchronized(this.musicOverride) {
          this.musicOverride.pause();
        }
        return;
      }

      synchronized(this.sequencer) {
        if(this.sequencer.isInitialized()) {
          this.sequencer.stopSequence();
        }
      }
    }
  }

  public void loadXa(final FileData fileData) {
    synchronized(this) {
      // Source monitor before XaPlayer.playbackLock, same order as the audio thread's tick
      synchronized(this.xaPlayer) {
        if(this.xaPlayer.isInitialized()) {
          this.xaPlayer.loadXa(fileData);
        } else {
          this.xaPlayer.stop();
          this.xaPlayer.unloadOpusFile();
          this.pendingXa = new FileData(fileData.getBytes());
        }
      }
    }
  }

  public void stopXa() {
    synchronized(this) {
      this.pendingXa = null;
      synchronized(this.xaPlayer) {
        this.xaPlayer.stop();
        this.xaPlayer.unloadOpusFile();
      }
    }
  }

  public boolean isMusicPlaying() {
    synchronized(this) {
      if(this.musicOverride != null) {
        synchronized(this.musicOverride) {
          return this.musicOverride.isActive() && this.musicOverride.isPlaying();
        }
      }

      synchronized(this.sequencer) {
        return this.sequencer.isActive() && this.sequencer.isPlaying();
      }
    }
  }

  public void setReverb(final int config) {
    synchronized(this) {
      synchronized(this.sequencer) {
        this.sequencer.setReverbConfig(config);
      }
    }
  }

  public int getSequenceVolumeOverTimeFlags() {
    synchronized(this) {
      if(this.musicOverride != null) {
        synchronized(this.musicOverride) {
          return this.musicOverride.isInitialized() ? this.musicOverride.getSequenceVolumeOverTimeFlags() : 0;
        }
      }

      synchronized(this.sequencer) {
        // A device loss can suspend an in-progress ramp indefinitely. Release waiting scripts.
        return this.sequencer.isInitialized() ? this.sequencer.getVolumeOverTimeFlags() : 0;
      }
    }
  }

  public void changeInterpolationBitDepth(final InterpolationPrecision bitDepth) {
    synchronized(this) {
      if(this.interpolationPrecision != bitDepth) {
        this.interpolationPrecision = bitDepth;
        synchronized(this.sequencer) {
          this.sequencer.changeInterpolationBitDepth(this.interpolationPrecision);
        }
      }
    }
  }

  public void changePitchResolution(final PitchResolution pitchResolution) {
    synchronized(this) {
      if(this.pitchResolution != pitchResolution) {
        this.pitchResolution = pitchResolution;
        synchronized(this.sequencer) {
          this.sequencer.changePitchResolution(this.pitchResolution);
        }
      }
    }
  }

  public void changeEffectsOverTimeGranularity(final EffectsOverTimeGranularity effectsGranularity) {
    synchronized(this) {
      if(this.effectsGranularity != effectsGranularity) {
        this.effectsGranularity = effectsGranularity;
        synchronized(this.sequencer) {
          this.sequencer.changeEffectsOverTimeGranularity(effectsGranularity);
        }
      }
    }
  }
}
