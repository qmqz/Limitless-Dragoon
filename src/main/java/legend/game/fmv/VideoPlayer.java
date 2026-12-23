package legend.game.fmv;

import legend.core.Config;
import legend.core.audio.AudioSource;
import legend.core.gpu.Bpp;
import legend.core.platform.WindowEvents;
import legend.core.renderer.Obj;
import legend.core.renderer.QuadBuilder;
import legend.core.renderer.QueuedModelStandard;
import legend.core.renderer.Texture;
import legend.core.renderer.TextureDataFormat;
import legend.core.renderer.TextureDataType;
import legend.core.renderer.TextureInternalFormat;
import legend.core.renderer.WidescreenMode;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.bytedeco.ffmpeg.global.avutil;
import org.bytedeco.javacv.FFmpegFrameGrabber;
import org.bytedeco.javacv.Frame;
import org.joml.Matrix4f;
import org.joml.Vector2i;
import org.joml.Vector3i;
import org.lwjgl.system.MemoryUtil;

import javax.annotation.Nullable;
import java.io.IOException;
import java.nio.Buffer;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.nio.ShortBuffer;
import java.nio.file.Path;
import java.util.Arrays;

import static legend.core.GameEngine.AUDIO_THREAD;
import static legend.core.GameEngine.CONFIG;
import static legend.core.GameEngine.DISCORD;
import static legend.core.GameEngine.PLATFORM;
import static legend.core.GameEngine.RENDERER;
import static legend.game.Graphics.clearBlue_800babc0;
import static legend.game.Graphics.clearGreen_800bb104;
import static legend.game.Graphics.clearRed_8007a3a8;
import static legend.game.modding.coremod.CoreMod.FMV_VOLUME_CONFIG;
import static legend.game.modding.coremod.CoreMod.MASTER_VOLUME_CONFIG;
import static legend.game.modding.coremod.CoreMod.WIDESCREEN_MODE_CONFIG;
import static org.lwjgl.openal.AL10.AL_BUFFERS_PROCESSED;
import static org.lwjgl.openal.AL10.AL_FORMAT_MONO16;
import static org.lwjgl.openal.AL10.AL_FORMAT_STEREO16;
import static org.lwjgl.openal.AL10.AL_GAIN;
import static org.lwjgl.openal.AL10.AL_PLAYING;
import static org.lwjgl.openal.AL10.AL_SOURCE_STATE;
import static org.lwjgl.openal.AL10.alBufferData;
import static org.lwjgl.openal.AL10.alDeleteBuffers;
import static org.lwjgl.openal.AL10.alDeleteSources;
import static org.lwjgl.openal.AL10.alGenBuffers;
import static org.lwjgl.openal.AL10.alGenSources;
import static org.lwjgl.openal.AL10.alGetSourcef;
import static org.lwjgl.openal.AL10.alGetSourcei;
import static org.lwjgl.openal.AL10.alSourcePlay;
import static org.lwjgl.openal.AL10.alSourceQueueBuffers;
import static org.lwjgl.openal.AL10.alSourceStop;
import static org.lwjgl.openal.AL10.alSourceUnqueueBuffers;
import static org.lwjgl.openal.AL10.alSourcef;
import static org.lwjgl.openal.AL11.AL_SEC_OFFSET;

public final class VideoPlayer {
  private VideoPlayer() { }

  private static final Logger LOGGER = LogManager.getFormatterLogger(VideoPlayer.class);

  private static final long SYNC_TOLERANCE_MICRO = 15_000L; // 15 ms tolerance
  private static final int AUDIO_BUFFER_COUNT = 24;

  private static Runnable oldRenderer;
  private static WidescreenMode oldWidescreenMode;
  private static int oldFps;
  private static boolean stateCaptured;

  private static FFmpegFrameGrabber grabber;
  private static FFmpegFrameGrabber audioGrabber;
  private static Frame currentFrame;

  private static int videoWidth;
  private static int videoHeight;
  private static long lastUploadedPts = Long.MIN_VALUE;
  private static boolean hasUploadedFrame;
  private static boolean frameNeedsUpload;

  private static StreamingAudioSource source;
  private static ByteBuffer pcmBuffer;
  private static ByteBuffer tightFrameBuffer;
  private static int audioSourceChannels;
  private static int audioOutputChannels;
  private static int audioFrameBytes;
  private static int audioTargetChunkBytes;
  private static boolean audioEof;

  private static boolean wallClockActive;
  private static double wallClockBaseSeconds;
  private static long wallClockStartNanos;
  private static double lastKnownPlaybackSeconds;

  private static WindowEvents.KeyPressed keyPress;
  private static WindowEvents.ButtonPressed buttonPressed;
  private static WindowEvents.Click click;
  private static volatile boolean shouldStop;
  private static boolean playing;
  private static boolean stopping;

  private static Obj texturedObj;
  private static Texture displayTexture;
  private static final Vector2i oldProjectionSize = new Vector2i();
  private static final Vector3i oldClearColour = new Vector3i();
  private static final Matrix4f transforms = new Matrix4f();

  private static Runnable onRender;
  private static Runnable onFinish;

  public static void play(final Path video, @Nullable final Runnable onRender, @Nullable final Runnable onFinish) throws IOException {
    play(video, onRender, onFinish, true);
  }

  public static void play(final Path video, @Nullable final Runnable onRender, @Nullable final Runnable onFinish, final boolean handleDefaultSkip) throws IOException {
    if(playing) {
      cleanupResources(stateCaptured, true);
    }

    LOGGER.info("Playing FMV %s", video);

    VideoPlayer.onRender = onRender;
    VideoPlayer.onFinish = onFinish;
    shouldStop = false;
    stopping = false;
    stateCaptured = false;
    lastUploadedPts = Long.MIN_VALUE;
    hasUploadedFrame = false;
    frameNeedsUpload = false;
    audioEof = false;
    wallClockActive = false;
    wallClockBaseSeconds = 0.0;
    wallClockStartNanos = 0L;
    lastKnownPlaybackSeconds = 0.0;

    try {
      grabber = new FFmpegFrameGrabber(video.toFile());
      // Tell FFmpeg to do the YUV -> RGB conversion for us
      grabber.setPixelFormat(avutil.AV_PIX_FMT_RGB24);
      grabber.start();

      if(!grabber.hasVideo()) {
        throw new IOException("Video file has no video stream: " + video);
      }

      videoWidth = grabber.getImageWidth();
      videoHeight = grabber.getImageHeight();
      if(videoWidth <= 0 || videoHeight <= 0) {
        throw new IOException("Invalid video dimensions " + videoWidth + "x" + videoHeight + " for " + video);
      }

      LOGGER.info("Video size %dx%d", videoWidth, videoHeight);

      currentFrame = grabber.grabImage();
      if(currentFrame == null) {
        throw new IOException("Video contains no decodable frames: " + video);
      }
      frameNeedsUpload = true;

      initAudioStream(video);

      displayTexture = Texture.create("Video", builder -> {
        builder.size(videoWidth, videoHeight);
        builder.internalFormat(TextureInternalFormat.RGB_8);
        builder.dataFormat(TextureDataFormat.RGB);
        builder.minFilter(true);
        builder.magFilter(true);
      });

      oldWidescreenMode = CONFIG.getConfig(WIDESCREEN_MODE_CONFIG.get());
      oldFps = RENDERER.window().getFpsLimit();
      oldProjectionSize.set(RENDERER.getNativeWidth(), RENDERER.getNativeHeight());
      oldClearColour.set(clearRed_8007a3a8, clearGreen_800bb104, clearBlue_800babc0);
      stateCaptured = true;

      CONFIG.setConfig(WIDESCREEN_MODE_CONFIG.get(), WidescreenMode.WIDESCREEN);
      RENDERER.setProjectionSize(320, 240);
      RENDERER.api().clearColour(0.0f, 0.0f, 0.0f);

      if(handleDefaultSkip) {
        keyPress = RENDERER.events().onKeyPress((window, key, scancode, mods, repeat) -> shouldStop = true);
        buttonPressed = RENDERER.events().onButtonPress((window, action, repeat) -> shouldStop = true);
        click = RENDERER.events().onMouseRelease((window, x, y, button, mods) -> shouldStop = true);
      }

      if(source != null && source.isInitialized()) {
        pumpAudio();
      } else {
        wallClockActive = true;
        wallClockBaseSeconds = 0.0;
        wallClockStartNanos = System.nanoTime();
      }

      playing = true;
      oldRenderer = RENDERER.setRenderCallback(VideoPlayer::renderFrame);
    } catch(final Throwable t) {
      cleanupResources(stateCaptured, true);
      throw t;
    }
  }

  private static void initAudioStream(final Path video) {
    if(!grabber.hasAudio() || grabber.getSampleRate() <= 0 || grabber.getAudioChannels() <= 0) {
      return;
    }

    FFmpegFrameGrabber newAudioGrabber = null;
    try {
      newAudioGrabber = new FFmpegFrameGrabber(video.toFile());
      newAudioGrabber.setSampleFormat(avutil.AV_SAMPLE_FMT_S16);
      newAudioGrabber.start();

      final int sampleRate = newAudioGrabber.getSampleRate();
      final int channels = newAudioGrabber.getAudioChannels();
      if(!newAudioGrabber.hasAudio() || sampleRate <= 0 || channels <= 0) {
        closeGrabberQuietly(newAudioGrabber);
        return;
      }

      audioGrabber = newAudioGrabber;
      newAudioGrabber = null;

      audioSourceChannels = channels;
      audioOutputChannels = channels == 1 ? 1 : 2;
      audioFrameBytes = audioOutputChannels * Short.BYTES;

      final int alFormat = audioOutputChannels == 1 ? AL_FORMAT_MONO16 : AL_FORMAT_STEREO16;
      final int targetChunkFrames = Math.max(1024, Math.min(4096, Math.max(1, sampleRate / 25)));
      audioTargetChunkBytes = targetChunkFrames * audioFrameBytes;

      pcmBuffer = MemoryUtil.memAlloc(audioTargetChunkBytes * 2).order(ByteOrder.nativeOrder());
      pcmBuffer.position(0).limit(0);

      final float initialVolume = computeTargetGain();
      final StreamingAudioSource newSource = new StreamingAudioSource(alFormat, sampleRate, AUDIO_BUFFER_COUNT);
      newSource.setGain(initialVolume);
      source = AUDIO_THREAD.addSource(newSource);

      LOGGER.info("Streaming FMV audio: %d Hz, %d ch -> %s", sampleRate, channels, audioOutputChannels == 1 ? "mono16" : "stereo16");
    } catch(final Exception e) {
      LOGGER.warn("Failed to open FMV audio stream for %s; continuing without audio", video, e);
      closeGrabberQuietly(newAudioGrabber);
      closeGrabberQuietly(audioGrabber);
      audioGrabber = null;
      if(pcmBuffer != null) {
        MemoryUtil.memFree(pcmBuffer);
        pcmBuffer = null;
      }
      if(source != null) {
        AUDIO_THREAD.removeSource(source);
        source = null;
      }
    }
  }

  private static void renderFrame() {
    if(onRender != null) {
      onRender.run();
    }

    if(shouldStop) {
      stop();
      return;
    }

    RENDERER.window().setFpsLimit(60 * Config.getGameSpeedMultiplier());
    PLATFORM.setInputTickRate(60 * Config.getGameSpeedMultiplier());

    if(source != null && source.isInitialized()) {
      pumpAudio();

      if(audioEof && !wallClockActive && source.getQueuedBufferCount() == 0 && !source.isPlaying()) {
        wallClockBaseSeconds = source.getAudioClockSeconds();
        wallClockStartNanos = System.nanoTime();
        wallClockActive = true;
      }
    }

    final long audioTimeMicro = getPlaybackTimeMicros();

    try {
      while(true) {
        if(currentFrame == null) {
          stop();
          return;
        }

        final long rawPts = currentFrame.timestamp;
        final long videoTimeMicro = rawPts == Long.MIN_VALUE ? audioTimeMicro : rawPts;

        if(hasUploadedFrame && videoTimeMicro < audioTimeMicro - SYNC_TOLERANCE_MICRO) {
          // BEHIND: skip frames until we catch up
          currentFrame = grabber.grabImage();
          if(currentFrame == null) {
            stop();
            return;
          }
          frameNeedsUpload = true;
          continue;
        }

        if(hasUploadedFrame && videoTimeMicro > audioTimeMicro + SYNC_TOLERANCE_MICRO) {
          // AHEAD: wait for the next loop tick, keep displaying the previously uploaded texture
          break;
        }

        // IN SYNC (or first frame): upload only if this frame's PTS has not already been uploaded
        if(!hasUploadedFrame || (frameNeedsUpload && videoTimeMicro != lastUploadedPts)) {
          uploadFrame(currentFrame);
          lastUploadedPts = videoTimeMicro;
          hasUploadedFrame = true;
          frameNeedsUpload = false;
        }
        break;
      }
    } catch(final Exception e) {
      LOGGER.warn("Error while playing video", e);
      stop();
      return;
    }

    if(texturedObj == null) {
      texturedObj = new QuadBuilder("FMV")
        .bpp(Bpp.BITS_24)
        .size(1.0f, 1.0f)
        .build();
    }

    displayTexture.use();

    final float windowHeight = RENDERER.getNativeHeight();
    final float windowWidth = windowHeight * RENDERER.getRenderAspectRatio();

    final float scaleW = windowWidth / (float)videoWidth;
    final float scaleH = windowHeight / (float)videoHeight;
    final float scale = Math.min(scaleW, scaleH);

    final float w = videoWidth * scale;
    final float h = videoHeight * scale;

    final float l = (windowWidth - w) / 2.0f;
    final float t = (windowHeight - h) / 2.0f;

    transforms
      .translation(l, t, 100.0f)
      .scale(w, h, 1.0f)
    ;

    RENDERER.queueOrthoModel(texturedObj, transforms, QueuedModelStandard.class)
      .texture(displayTexture)
    ;

    DISCORD.tick();
  }

  private static void uploadFrame(final Frame frame) {
    if(frame.image == null || frame.image.length == 0 || !(frame.image[0] instanceof final ByteBuffer buffer)) {
      return;
    }

    final int rowBytes = videoWidth * 3;
    final int totalBytes = rowBytes * videoHeight;
    final int stride = frame.imageStride;
    final int startPos = buffer.position();

    // GlTexture/GlesTexture set GL_UNPACK_ALIGNMENT for tightly packed width * 3 rows,
    // so only tightly packed buffers can be uploaded directly without row repacking.
    if(stride <= 0 || stride == rowBytes) {
      if(buffer.remaining() < totalBytes) {
        LOGGER.warn("Truncated video frame buffer: remaining=%d expected=%d", buffer.remaining(), totalBytes);
        return;
      }
      displayTexture.data(0, 0, videoWidth, videoHeight, TextureDataType.UBYTE, buffer);
      buffer.position(startPos);
      return;
    }

    if(stride < rowBytes) {
      LOGGER.warn("Unexpected video imageStride %d < rowBytes %d", stride, rowBytes);
      return;
    }

    final long requiredBytes = (long)(videoHeight - 1) * stride + rowBytes;
    if(buffer.remaining() < requiredBytes) {
      LOGGER.warn("Truncated strided video frame buffer: remaining=%d expected=%d", buffer.remaining(), requiredBytes);
      return;
    }

    if(tightFrameBuffer == null || tightFrameBuffer.capacity() < totalBytes) {
      if(tightFrameBuffer != null) {
        MemoryUtil.memFree(tightFrameBuffer);
      }
      tightFrameBuffer = MemoryUtil.memAlloc(totalBytes);
    }

    if(buffer.isDirect()) {
      final long srcBase = MemoryUtil.memAddress(buffer);
      final long dstBase = MemoryUtil.memAddress(tightFrameBuffer);
      for(int y = 0; y < videoHeight; y++) {
        MemoryUtil.memCopy(srcBase + (long)y * stride, dstBase + (long)y * rowBytes, rowBytes);
      }
    } else {
      for(int y = 0; y < videoHeight; y++) {
        final int srcRowStart = startPos + y * stride;
        buffer.position(srcRowStart);
        for(int x = 0; x < rowBytes; x++) {
          tightFrameBuffer.put(y * rowBytes + x, buffer.get(srcRowStart + x));
        }
      }
      buffer.position(startPos);
    }

    tightFrameBuffer.position(0).limit(totalBytes);
    displayTexture.data(0, 0, videoWidth, videoHeight, TextureDataType.UBYTE, tightFrameBuffer);
  }

  private static void pumpAudio() {
    if(source == null || !source.isInitialized()) {
      return;
    }

    final float volume = computeTargetGain();
    source.setGain(volume);

    while(source.canBuffer()) {
      if(pcmBuffer != null && pcmBuffer.remaining() >= audioTargetChunkBytes) {
        queuePendingChunk(audioTargetChunkBytes);
        continue;
      }

      if(audioEof) {
        if(pcmBuffer != null && pcmBuffer.hasRemaining()) {
          queuePendingChunk(pcmBuffer.remaining());
        }
        break;
      }

      if(audioGrabber == null) {
        audioEof = true;
        continue;
      }

      final Frame audioFrame;
      try {
        audioFrame = audioGrabber.grabSamples();
      } catch(final IOException e) {
        LOGGER.warn("Error while decoding FMV audio", e);
        audioEof = true;
        continue;
      }

      if(audioFrame == null) {
        audioEof = true;
        continue;
      }

      appendAudioFrameAsPcm16(audioFrame);
    }
  }

  private static void queuePendingChunk(final int bytes) {
    final int alignedBytes = bytes - (bytes % audioFrameBytes);
    if(alignedBytes <= 0) {
      pcmBuffer.position(pcmBuffer.position() + bytes);
      return;
    }

    final int startPos = pcmBuffer.position();
    final int savedLimit = pcmBuffer.limit();
    pcmBuffer.limit(startPos + alignedBytes);
    source.queueBuffer(pcmBuffer, alignedBytes / audioFrameBytes);
    pcmBuffer.limit(savedLimit);
    pcmBuffer.position(startPos + alignedBytes);
  }

  private static void appendAudioFrameAsPcm16(final Frame audioFrame) {
    if(audioFrame.samples == null || audioFrame.samples.length == 0 || audioFrame.samples[0] == null) {
      return;
    }

    final int frameChannels = audioFrame.audioChannels > 0 ? audioFrame.audioChannels : audioSourceChannels;
    if(frameChannels <= 0) {
      return;
    }

    final boolean planar = audioFrame.samples.length >= frameChannels && frameChannels > 1;
    final int samplesPerChannel = planar
      ? audioFrame.samples[0].remaining()
      : audioFrame.samples[0].remaining() / frameChannels;
    if(samplesPerChannel <= 0) {
      return;
    }

    final int incomingBytes = samplesPerChannel * audioFrameBytes;
    final int unreadBytes = pcmBuffer.remaining();
    final int requiredCapacity = unreadBytes + incomingBytes;

    if(requiredCapacity > pcmBuffer.capacity()) {
      final int newCapacity = Math.max(requiredCapacity, pcmBuffer.capacity() * 2);
      final ByteBuffer grown = MemoryUtil.memAlloc(newCapacity).order(ByteOrder.nativeOrder());
      if(unreadBytes > 0) {
        MemoryUtil.memCopy(MemoryUtil.memAddress(pcmBuffer), MemoryUtil.memAddress(grown), unreadBytes);
      }
      MemoryUtil.memFree(pcmBuffer);
      pcmBuffer = grown;
      pcmBuffer.position(unreadBytes).limit(newCapacity);
    } else {
      pcmBuffer.compact();
    }

    // Fast path for already-interleaved direct ShortBuffer matching output channel count
    if(!planar && frameChannels == audioOutputChannels && audioFrame.samples[0] instanceof final ShortBuffer sb && sb.isDirect() && sb.order() == ByteOrder.nativeOrder()) {
      MemoryUtil.memCopy(MemoryUtil.memAddress(sb), MemoryUtil.memAddress(pcmBuffer), incomingBytes);
      pcmBuffer.position(pcmBuffer.position() + incomingBytes);
      pcmBuffer.flip();
      return;
    }

    for(int i = 0; i < samplesPerChannel; i++) {
      if(audioOutputChannels == 1) {
        pcmBuffer.putShort(readSampleAsShort(audioFrame.samples, 0, i, frameChannels, planar));
      } else if(frameChannels == 1) {
        final short sample = readSampleAsShort(audioFrame.samples, 0, i, 1, false);
        pcmBuffer.putShort(sample);
        pcmBuffer.putShort(sample);
      } else if(frameChannels == 2) {
        pcmBuffer.putShort(readSampleAsShort(audioFrame.samples, 0, i, 2, planar));
        pcmBuffer.putShort(readSampleAsShort(audioFrame.samples, 1, i, 2, planar));
      } else {
        float left = readSampleAsFloat(audioFrame.samples, 0, i, frameChannels, planar);
        float right = readSampleAsFloat(audioFrame.samples, 1, i, frameChannels, planar);
        float weight = 1.0f;

        if(frameChannels >= 3) {
          final float center = readSampleAsFloat(audioFrame.samples, 2, i, frameChannels, planar) * 0.70710677f;
          left += center;
          right += center;
          weight += 0.70710677f;
        }

        // Fold surround/rear pairs (skip LFE channel 3)
        for(int ch = 4; ch + 1 < frameChannels; ch += 2) {
          left += readSampleAsFloat(audioFrame.samples, ch, i, frameChannels, planar) * 0.5f;
          right += readSampleAsFloat(audioFrame.samples, ch + 1, i, frameChannels, planar) * 0.5f;
          weight += 0.5f;
        }

        final float invWeight = 1.0f / weight;
        pcmBuffer.putShort(clampToShort(Math.round(left * invWeight * 32767.0f)));
        pcmBuffer.putShort(clampToShort(Math.round(right * invWeight * 32767.0f)));
      }
    }

    pcmBuffer.flip();
  }

  private static short readSampleAsShort(final Buffer[] samples, final int channel, final int sampleIndex, final int frameChannels, final boolean planar) {
    final int planeIndex = planar ? channel : 0;
    if(planeIndex >= samples.length || samples[planeIndex] == null) {
      return 0;
    }

    final Buffer buf = samples[planeIndex];
    final int idx = buf.position() + (planar ? sampleIndex : sampleIndex * frameChannels + channel);
    if(idx >= buf.limit()) {
      return 0;
    }

    return switch(buf) {
      case final ShortBuffer sb -> sb.get(idx);
      case final FloatBuffer fb -> clampToShort(Math.round(fb.get(idx) * 32767.0f));
      case final IntBuffer ib -> clampToShort(ib.get(idx) >> 16);
      case final ByteBuffer bb -> (short)(((bb.get(idx) & 0xff) - 128) << 8);
      default -> 0;
    };
  }

  private static float readSampleAsFloat(final Buffer[] samples, final int channel, final int sampleIndex, final int frameChannels, final boolean planar) {
    final int planeIndex = planar ? channel : 0;
    if(planeIndex >= samples.length || samples[planeIndex] == null) {
      return 0.0f;
    }

    final Buffer buf = samples[planeIndex];
    final int idx = buf.position() + (planar ? sampleIndex : sampleIndex * frameChannels + channel);
    if(idx >= buf.limit()) {
      return 0.0f;
    }

    return switch(buf) {
      case final ShortBuffer sb -> sb.get(idx) / 32768.0f;
      case final FloatBuffer fb -> fb.get(idx);
      case final IntBuffer ib -> ib.get(idx) / 2147483648.0f;
      case final ByteBuffer bb -> ((bb.get(idx) & 0xff) - 128) / 128.0f;
      default -> 0.0f;
    };
  }

  private static float computeTargetGain() {
    // Match retail FMV headroom (Fmv.java halves XA ADPCM amplitude via >> 1) so MP4/HD FMVs
    // sit at the same loudness as in-game audio instead of blasting at 0 dBFS.
    return Math.max(0.0f, CONFIG.getConfig(FMV_VOLUME_CONFIG.get()) * CONFIG.getConfig(MASTER_VOLUME_CONFIG.get()) * 0.5f);
  }

  private static short clampToShort(final int value) {
    return (short)Math.clamp(value, Short.MIN_VALUE, Short.MAX_VALUE);
  }

  public static double getPlaybackTimeSeconds() {
    if(!wallClockActive) {
      if(source != null && source.isInitialized()) {
        final double audioSeconds = source.getAudioClockSeconds();
        if(audioSeconds > lastKnownPlaybackSeconds) {
          lastKnownPlaybackSeconds = audioSeconds;
        }
        return lastKnownPlaybackSeconds;
      }

      // Latch wall-clock cleanly if audio device vanished mid-playback
      wallClockBaseSeconds = lastKnownPlaybackSeconds;
      wallClockStartNanos = System.nanoTime();
      wallClockActive = true;
    }

    final double elapsed = wallClockBaseSeconds + Math.max(0L, System.nanoTime() - wallClockStartNanos) / 1_000_000_000.0;
    if(elapsed > lastKnownPlaybackSeconds) {
      lastKnownPlaybackSeconds = elapsed;
    }
    return lastKnownPlaybackSeconds;
  }

  public static long getPlaybackTimeMicros() {
    return (long)(getPlaybackTimeSeconds() * 1_000_000.0);
  }

  public static boolean isPlaying() {
    return playing;
  }

  public static void requestStop() {
    shouldStop = true;
  }

  public static void stop() {
    if(!playing || stopping) {
      return;
    }
    stopping = true;

    RENDERER.setRenderCallback(() -> {
      final Runnable renderCallback = onRender;
      final Runnable finishCallback = onFinish;

      try {
        cleanupResources(stateCaptured, true);
      } finally {
        // Run callbacks only after all resources and static state are fully torn down
        if(renderCallback != null) {
          renderCallback.run();
        }
        if(finishCallback != null) {
          finishCallback.run();
        }
      }
    });
  }

  private static void cleanupResources(final boolean restoreRenderer, final boolean clearCallbacks) {
    if(texturedObj != null) {
      texturedObj.delete();
      texturedObj = null;
    }

    if(displayTexture != null) {
      displayTexture.delete();
      displayTexture = null;
    }

    if(keyPress != null) {
      RENDERER.events().removeKeyPress(keyPress);
      keyPress = null;
    }

    if(click != null) {
      RENDERER.events().removeMouseRelease(click);
      click = null;
    }

    if(buttonPressed != null) {
      RENDERER.events().removeButtonPress(buttonPressed);
      buttonPressed = null;
    }

    if(restoreRenderer) {
      CONFIG.setConfig(WIDESCREEN_MODE_CONFIG.get(), oldWidescreenMode);
      RENDERER.setRenderCallback(oldRenderer);
      RENDERER.window().setFpsLimit(oldFps);
      PLATFORM.setInputTickRate(oldFps);
      RENDERER.setProjectionSize(oldProjectionSize.x, oldProjectionSize.y);
      clearRed_8007a3a8 = oldClearColour.x;
      clearGreen_800bb104 = oldClearColour.y;
      clearBlue_800babc0 = oldClearColour.z;
      oldRenderer = null;
      stateCaptured = false;
    }

    closeGrabberQuietly(grabber);
    grabber = null;

    closeGrabberQuietly(audioGrabber);
    audioGrabber = null;

    if(pcmBuffer != null) {
      MemoryUtil.memFree(pcmBuffer);
      pcmBuffer = null;
    }

    if(tightFrameBuffer != null) {
      MemoryUtil.memFree(tightFrameBuffer);
      tightFrameBuffer = null;
    }

    if(source != null) {
      AUDIO_THREAD.removeSource(source);
      source = null;
    }

    currentFrame = null;
    videoWidth = 0;
    videoHeight = 0;
    lastUploadedPts = Long.MIN_VALUE;
    hasUploadedFrame = false;
    frameNeedsUpload = false;
    audioSourceChannels = 0;
    audioOutputChannels = 0;
    audioFrameBytes = 0;
    audioTargetChunkBytes = 0;
    audioEof = false;
    wallClockActive = false;
    wallClockBaseSeconds = 0.0;
    wallClockStartNanos = 0L;
    lastKnownPlaybackSeconds = 0.0;
    shouldStop = false;
    playing = false;
    stopping = false;

    if(clearCallbacks) {
      onRender = null;
      onFinish = null;
    }
  }

  private static void closeGrabberQuietly(@Nullable final FFmpegFrameGrabber frameGrabber) {
    if(frameGrabber == null) {
      return;
    }
    try {
      frameGrabber.stop();
    } catch(final FFmpegFrameGrabber.Exception e) {
      LOGGER.warn("Failed to stop ffmpeg grabber", e);
    }
    try {
      frameGrabber.release();
    } catch(final FFmpegFrameGrabber.Exception e) {
      LOGGER.warn("Failed to release ffmpeg grabber", e);
    }
  }

  /** Ring-queued streaming OpenAL source with exact cumulative audio-clock tracking. */
  private static final class StreamingAudioSource extends AudioSource {
    private final int format;
    private final int sampleRate;
    private final int capacity;
    private final int[] alBuffers;
    private final int[] freeBuffers;
    private final int[] queuedBufferIds;
    private final int[] queuedSampleCounts;

    private int freeTop = -1;
    private int queueHead;
    private int queueTail;
    private int queuedCount;
    private int sourceId;
    private IntBuffer tmp;

    private float gain = 1.0f;
    private long completedSamples;
    private double maxReportedSeconds;

    StreamingAudioSource(final int format, final int sampleRate, final int bufferCount) {
      super(bufferCount);
      this.format = format;
      this.sampleRate = sampleRate;
      this.capacity = bufferCount;
      this.alBuffers = new int[bufferCount];
      this.freeBuffers = new int[bufferCount];
      this.queuedBufferIds = new int[bufferCount];
      this.queuedSampleCounts = new int[bufferCount];
    }

    /** Audio is pushed in by the video decoder */
    @Override
    protected boolean generatesAudio() {
      return false;
    }

    @Override
    protected boolean isInitialized() {
      return this.sourceId != 0;
    }

    @Override
    protected void init() {
      this.sourceId = alGenSources();
      this.tmp = MemoryUtil.memAllocInt(1);
      alGenBuffers(this.alBuffers);
      System.arraycopy(this.alBuffers, 0, this.freeBuffers, 0, this.capacity);
      this.freeTop = this.capacity - 1;
      this.queueHead = 0;
      this.queueTail = 0;
      this.queuedCount = 0;
      alSourcef(this.sourceId, AL_GAIN, this.gain);
      this.setActive(true);
    }

    @Override
    protected void destroy() {
      this.setActive(false);
      if(!this.isInitialized()) {
        return;
      }

      alSourceStop(this.sourceId);

      alGetSourcei(this.sourceId, AL_BUFFERS_PROCESSED, this.tmp);
      final int processed = this.tmp.get(0);
      for(int i = 0; i < processed; i++) {
        alSourceUnqueueBuffers(this.sourceId);
      }

      alDeleteSources(this.sourceId);
      alDeleteBuffers(this.alBuffers);

      if(this.tmp != null) {
        MemoryUtil.memFree(this.tmp);
        this.tmp = null;
      }

      Arrays.fill(this.alBuffers, 0);
      Arrays.fill(this.freeBuffers, 0);
      Arrays.fill(this.queuedBufferIds, 0);
      Arrays.fill(this.queuedSampleCounts, 0);
      this.freeTop = -1;
      this.queueHead = 0;
      this.queueTail = 0;
      this.queuedCount = 0;
      this.sourceId = 0;
    }

    @Override
    public boolean canBuffer() {
      return this.isActive() && this.isInitialized() && this.freeTop >= 0;
    }

    @Override
    public void tick() {
      if(this.isActive() && this.isInitialized() && this.queuedCount > 0) {
        this.play();
      }
    }

    @Override
    protected void handleProcessedBuffers() {
      if(!this.isInitialized() || this.queuedCount == 0) {
        return;
      }

      alGetSourcei(this.sourceId, AL_BUFFERS_PROCESSED, this.tmp);
      final int processed = this.tmp.get(0);

      for(int i = 0; i < processed; i++) {
        final int unqueuedId = alSourceUnqueueBuffers(this.sourceId);
        if(this.queuedCount > 0) {
          if(this.queuedBufferIds[this.queueHead] == unqueuedId) {
            this.completedSamples += this.queuedSampleCounts[this.queueHead];
            this.queuedBufferIds[this.queueHead] = 0;
            this.queuedSampleCounts[this.queueHead] = 0;
            this.queueHead = (this.queueHead + 1) % this.capacity;
            this.queuedCount--;
          } else {
            this.consumeMatchingQueuedBuffer(unqueuedId);
          }
        }
        if(this.freeTop + 1 < this.capacity) {
          this.freeBuffers[++this.freeTop] = unqueuedId;
        }
      }
    }

    private void consumeMatchingQueuedBuffer(final int unqueuedId) {
      for(int offset = 0; offset < this.queuedCount; offset++) {
        final int idx = (this.queueHead + offset) % this.capacity;
        if(this.queuedBufferIds[idx] == unqueuedId) {
          this.completedSamples += this.queuedSampleCounts[idx];
          for(int j = offset; j > 0; j--) {
            final int dst = (this.queueHead + j) % this.capacity;
            final int src = (this.queueHead + j - 1) % this.capacity;
            this.queuedBufferIds[dst] = this.queuedBufferIds[src];
            this.queuedSampleCounts[dst] = this.queuedSampleCounts[src];
          }
          this.queuedBufferIds[this.queueHead] = 0;
          this.queuedSampleCounts[this.queueHead] = 0;
          this.queueHead = (this.queueHead + 1) % this.capacity;
          this.queuedCount--;
          return;
        }
      }
    }

    void queueBuffer(final ByteBuffer data, final int sampleFrames) {
      synchronized(this) {
        if(!this.isInitialized() || this.freeTop < 0) {
          return;
        }

        final int bufferId = this.freeBuffers[this.freeTop--];
        alBufferData(bufferId, this.format, data, this.sampleRate);
        alSourceQueueBuffers(this.sourceId, bufferId);

        this.queuedBufferIds[this.queueTail] = bufferId;
        this.queuedSampleCounts[this.queueTail] = sampleFrames;
        this.queueTail = (this.queueTail + 1) % this.capacity;
        this.queuedCount++;

        this.setActive(true);
        // Ensure playback starts even when the entire ring fills before AudioThread ticks
        this.play();
      }
    }

    void setGain(final float gain) {
      synchronized(this) {
        this.gain = gain;
        if(this.isInitialized()) {
          alSourcef(this.sourceId, AL_GAIN, gain);
        }
      }
    }

    int getQueuedBufferCount() {
      synchronized(this) {
        this.handleProcessedBuffers();
        return this.queuedCount;
      }
    }

    boolean isPlaying() {
      synchronized(this) {
        if(!this.isInitialized()) {
          return false;
        }
        alGetSourcei(this.sourceId, AL_SOURCE_STATE, this.tmp);
        return this.tmp.get(0) == AL_PLAYING;
      }
    }

    double getAudioClockSeconds() {
      synchronized(this) {
        this.handleProcessedBuffers();
        double seconds = this.completedSamples / (double)this.sampleRate;
        if(this.isInitialized() && this.queuedCount > 0) {
          final double headDuration = this.queuedSampleCounts[this.queueHead] / (double)this.sampleRate;
          final double offset = Math.clamp(alGetSourcef(this.sourceId, AL_SEC_OFFSET), 0.0f, (float)headDuration);
          seconds += offset;
        }
        if(seconds > this.maxReportedSeconds) {
          this.maxReportedSeconds = seconds;
        }
        return this.maxReportedSeconds;
      }
    }

    @Override
    protected void play() {
      alGetSourcei(this.sourceId, AL_SOURCE_STATE, this.tmp);
      if(this.tmp.get(0) != AL_PLAYING) {
        alSourcePlay(this.sourceId);
      }
    }

    @Override
    protected void stop() {
      this.setActive(false);
      if(this.isInitialized()) {
        alSourceStop(this.sourceId);
      }
    }

    @Override
    public float getPosition() {
      return (float)this.getAudioClockSeconds();
    }
  }
}
