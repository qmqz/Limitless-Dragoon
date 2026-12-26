package legend.core.audio.opus;

import legend.core.audio.AdpcmHelper;
import legend.core.audio.AudioSource;
import legend.game.modding.coremod.CoreMod;
import legend.game.unpacker.FileData;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.lwjgl.BufferUtils;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.util.opus.OpusFile;

import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.nio.ShortBuffer;
import java.util.Arrays;

import static legend.core.GameEngine.CONFIG;
import static org.lwjgl.openal.AL10.AL_FORMAT_MONO16;
import static org.lwjgl.openal.AL10.AL_FORMAT_STEREO16;
import static org.lwjgl.system.MemoryStack.stackPush;
import static org.lwjgl.system.MemoryUtil.NULL;

public final class XaPlayer extends AudioSource {
  private static final Logger LOGGER = LogManager.getFormatterLogger(XaPlayer.class);

  private final Object playbackLock = this;

  private ByteBuffer opusFileData;
  private long opusFile;
  private int channelCount;
  private int format;
  private final int samplesPerTick;
  private short[] pcm;
  private ShortBuffer pcmBuffer;

  private long sampleCount;
  private long samplesRead;

  private volatile float playerVolume;

  public XaPlayer() {
    super(8);

    this.samplesPerTick = 48000 / 100;

    this.channelCount = 1;
    this.format = AL_FORMAT_MONO16;
    this.pcm = new short[this.samplesPerTick];
    this.pcmBuffer = BufferUtils.createShortBuffer(this.samplesPerTick);
    this.playerVolume = CONFIG.getConfig(CoreMod.SFX_VOLUME_CONFIG.get()) * CONFIG.getConfig(CoreMod.MASTER_VOLUME_CONFIG.get());
  }

  public void setPlayerVolume(final float volume) {
    this.playerVolume = volume;
  }

  public void loadXa(final FileData fileData) {
    synchronized(this.playbackLock) {
      // Retire the previous clip's queued PCM before priming a possibly different channel format.
      this.stop();
      this.handleProcessedBuffers();
      this.unloadOpusFile();
      this.opusFileData = BufferUtils.createByteBuffer(fileData.size());
      this.opusFileData.put(fileData.getBytes());
      this.opusFileData.rewind();
      this.samplesRead = 0;

      try(final MemoryStack stack = stackPush()) {
        final IntBuffer error = stack.mallocInt(1);
        this.opusFile = OpusFile.op_open_memory(this.opusFileData, error);

        if(error.get(0) != 0 || this.opusFile == NULL) {
          LOGGER.error("Error opening Opus XA file: 0x%x", error.get(0));
          this.unloadOpusFile();
          this.setActive(false);
          return;
        }
      }

      final int newChannelCount = OpusFile.op_channel_count(this.opusFile, -1);

      if(newChannelCount <= 0 || newChannelCount > 2) {
        LOGGER.error("Unsupported Opus XA channel count: %d", newChannelCount);
        this.unloadOpusFile();
        this.setActive(false);
        return;
      }

      if(this.channelCount != newChannelCount) {
        this.channelCount = newChannelCount;
        this.format = this.channelCount == 2 ? AL_FORMAT_STEREO16 : AL_FORMAT_MONO16;
        this.pcm = new short[this.samplesPerTick * this.channelCount];
        this.pcmBuffer = BufferUtils.createShortBuffer(this.pcm.length);
      }

      this.sampleCount = OpusFile.op_pcm_total(this.opusFile, -1) * newChannelCount;

      if(this.sampleCount < (long)this.samplesPerTick * 4 * newChannelCount) {
        LOGGER.error("XA file is less than 4 buffers in length (40ms)");
        this.unloadOpusFile();
        this.setActive(false);
        return;
      }

      this.setActive(true);

      boolean bufferedAny = false;
      if(this.canBuffer()) {
        for(int i = 0; i < 4 && this.opusFile != NULL; i++) {
          if(this.readFile()) {
            this.bufferOutput(this.format, this.pcm, 48_000);
            bufferedAny = true;
          }
        }
      }

      if(this.isInitialized() && (this.isActive() || bufferedAny)) {
        this.play();
      }
    }
  }

  @Override
  public void tick() {
    synchronized(this.playbackLock) {
      if(this.opusFile == NULL) {
        this.setActive(false);
        return;
      }

      if(this.readFile()) {
        this.bufferOutput(this.format, this.pcm, 48_000);
      }
      super.tick();
    }
  }

  private boolean readFile() {
    this.pcmBuffer.clear();
    int totalSamplesRead = 0;
    boolean eof = false;

    while(this.pcmBuffer.hasRemaining()) {
      final int samplesPerChannelRead = OpusFile.op_read(this.opusFile, this.pcmBuffer, null);
      if(samplesPerChannelRead == 0) {
        eof = true;
        break;
      }

      if(samplesPerChannelRead < 0) {
        LOGGER.error("Error reading Opus XA file: %d", samplesPerChannelRead);
        eof = true;
        break;
      }

      final int samplesReadNow = Math.min(samplesPerChannelRead * this.channelCount, this.pcmBuffer.remaining());
      totalSamplesRead += samplesReadNow;
      this.pcmBuffer.position(totalSamplesRead);
    }

    if(totalSamplesRead == 0) {
      Arrays.fill(this.pcm, (short)0);
      this.setActive(false);
      this.unloadOpusFile();
      return false;
    }

    this.pcmBuffer.rewind();
    this.pcmBuffer.get(this.pcm, 0, totalSamplesRead);
    if(totalSamplesRead < this.pcm.length) {
      Arrays.fill(this.pcm, totalSamplesRead, this.pcm.length, (short)0);
    }

    for(int i = 0; i < totalSamplesRead; i++) {
      this.pcm[i] = AdpcmHelper.clampSample(Math.round(this.pcm[i] * this.playerVolume));
    }

    this.samplesRead += totalSamplesRead;

    this.setActive(!eof && this.samplesRead < this.sampleCount);

    if(!this.isActive()) {
      this.unloadOpusFile();
    }

    return true;
  }

  public void unloadOpusFile() {
    synchronized(this.playbackLock) {
      if(this.opusFile != NULL) {
        OpusFile.op_free(this.opusFile);
        this.opusFile = NULL;
      }
      this.opusFileData = null;
    }
  }

  @Override
  protected void destroy() {
    synchronized(this.playbackLock) {
      this.unloadOpusFile();
      super.destroy();
    }
  }
}
