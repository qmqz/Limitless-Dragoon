package org.bytedeco.javacv;

import android.graphics.Rect;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.Image;

import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.ShortBuffer;

/**
 * Android replacement for javacv's FFmpegFrameGrabber, backed by
 * MediaExtractor + MediaCodec. Implements the members upstream VideoPlayer
 * uses with the same semantics:
 * <ul>
 *   <li>grabFrame() returns the next decoded frame (audio or video); audio
 *       frames carry an interleaved PCM16 ShortBuffer in samples[0], video
 *       frames a tightly packed RGB24 ByteBuffer in image[0].</li>
 *   <li>grabImage() returns the next decoded video frame only.</li>
 *   <li>setFrameNumber(0) rewinds to the start (seek + codec flush).</li>
 * </ul>
 * Two extractors are used so the audio and video streams can be drained
 * independently.
 */
public class FFmpegFrameGrabber implements AutoCloseable {
  static {
    // libscopus also carries the YUV->RGB helper (native: Java-side per-pixel
    // conversion over direct buffers is far too slow for 720p)
    System.loadLibrary("scopus");
  }

  private static native void yuv2rgb(
      ByteBuffer yBuf, int yOff, int yRow, int yPix,
      ByteBuffer uBuf, int uOff, int uRow, int uPix,
      ByteBuffer vBuf, int vOff, int vRow, int vPix,
      ByteBuffer out, int width, int height);

  public static class Exception extends IOException {
    public Exception(final String message) {
      super(message);
    }

    public Exception(final String message, final Throwable cause) {
      super(message, cause);
    }
  }

  private static final long TIMEOUT_US = 10_000;

  private final File file;

  private MediaExtractor videoExtractor;
  private MediaExtractor audioExtractor;
  private MediaCodec videoDecoder;
  private MediaCodec audioDecoder;

  private int imageWidth;
  private int imageHeight;
  private int sampleRate;
  private int audioChannels;
  private long lengthInTime;
  private boolean videoOnly;
  private boolean hasAudioTrack;
  private boolean closeInputStream;
  private boolean audioOnly;

  private final MediaCodec.BufferInfo videoInfo = new MediaCodec.BufferInfo();
  private final MediaCodec.BufferInfo audioInfo = new MediaCodec.BufferInfo();
  private boolean videoInputDone;
  private boolean videoOutputDone;
  private boolean audioInputDone;
  private boolean audioOutputDone;

  /** Reused RGB24 output buffer (width*height*3, tightly packed). */
  private ByteBuffer rgbBuffer;
  /** Reused audio staging buffer. */
  private ByteBuffer audioBuffer;

  public FFmpegFrameGrabber(final File file) {
    this.file = file;
  }

  public void setPixelFormat(final int pixelFormat) {
    // VideoPlayer uses separate grabbers. Its image reader only needs audio
    // metadata to decide whether to open the sample reader.
    this.videoOnly = true;
  }

  /**
   * Only VideoPlayer's separate audio grabber asks for a sample format (always
   * PCM16, which is what MediaCodec produces), so skip opening a second video
   * decoder for it.
   */
  public void setSampleFormat(final int sampleFormat) {
    this.audioOnly = true;
  }

  public boolean hasVideo() {
    return this.videoDecoder != null;
  }

  public boolean hasAudio() {
    return this.hasAudioTrack;
  }

  public void setCloseInputStream(final boolean closeInputStream) {
    this.closeInputStream = closeInputStream;
  }

  public void start() throws Exception {
    try {
      // File.getAbsolutePath() resolves against user.dir ("/"), not the real cwd
      final String path = legend.game.android.JdkCompat.absolute(this.file.toPath()).toString();
      final MediaExtractor tracks;
      if(this.audioOnly) {
        tracks = this.audioExtractor = new MediaExtractor();
      } else {
        tracks = this.videoExtractor = new MediaExtractor();
      }
      tracks.setDataSource(path);
      final int videoTrack = this.audioOnly ? -1 : findTrack(tracks, "video/");
      final int audioTrack = findTrack(tracks, "audio/");

      if(videoTrack >= 0) {
        this.startVideo(videoTrack);
      }

      if(audioTrack >= 0) {
        this.hasAudioTrack = true;
        final MediaFormat audioFormat = tracks.getTrackFormat(audioTrack);
        this.sampleRate = audioFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE);
        this.audioChannels = audioFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
        if(audioFormat.containsKey(MediaFormat.KEY_DURATION)) {
          this.lengthInTime = Math.max(this.lengthInTime, audioFormat.getLong(MediaFormat.KEY_DURATION));
        }

        if(this.videoOnly && !this.audioOnly) return;
        if(this.audioExtractor == null) {
          this.audioExtractor = new MediaExtractor();
          this.audioExtractor.setDataSource(path);
        }
        this.audioExtractor.selectTrack(audioTrack);
        this.audioDecoder = MediaCodec.createDecoderByType(audioFormat.getString(MediaFormat.KEY_MIME));
        this.audioDecoder.configure(audioFormat, null, null, 0);
        this.audioDecoder.start();
      }
    } catch(final IOException | RuntimeException e) {
      try {
        this.release();
      } catch(final Exception ignored) {
      }
      throw new Exception("Failed to open " + this.file, e);
    }
  }

  private void startVideo(final int videoTrack) throws IOException {
    this.videoExtractor.selectTrack(videoTrack);
    final MediaFormat videoFormat = this.videoExtractor.getTrackFormat(videoTrack);
    this.imageWidth = videoFormat.getInteger(MediaFormat.KEY_WIDTH);
    this.imageHeight = videoFormat.getInteger(MediaFormat.KEY_HEIGHT);
    if(videoFormat.containsKey(MediaFormat.KEY_DURATION)) {
      this.lengthInTime = videoFormat.getLong(MediaFormat.KEY_DURATION);
    }
    videoFormat.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible);

    this.videoDecoder = MediaCodec.createDecoderByType(videoFormat.getString(MediaFormat.KEY_MIME));
    this.videoDecoder.configure(videoFormat, null, null, 0);
    this.videoDecoder.start();
  }

  private static int findTrack(final MediaExtractor extractor, final String prefix) {
    for(int i = 0; i < extractor.getTrackCount(); i++) {
      if(extractor.getTrackFormat(i).getString(MediaFormat.KEY_MIME).startsWith(prefix)) {
        return i;
      }
    }
    return -1;
  }

  public int getImageWidth() {
    return this.imageWidth;
  }

  public int getImageHeight() {
    return this.imageHeight;
  }

  public int getSampleRate() {
    return this.sampleRate;
  }

  public int getAudioChannels() {
    return this.audioChannels;
  }

  public long getLengthInTime() {
    return this.lengthInTime;
  }

  /** Feed one input buffer into the codec from its extractor. */
  private void pumpInput(final MediaCodec codec, final MediaExtractor extractor, final boolean inputDone) throws Exception {
    if(inputDone) {
      return;
    }

    final int index = codec.dequeueInputBuffer(TIMEOUT_US);
    if(index < 0) {
      return;
    }

    final ByteBuffer buffer = codec.getInputBuffer(index);
    final int size = extractor.readSampleData(buffer, 0);
    if(size < 0) {
      codec.queueInputBuffer(index, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
      if(codec == this.videoDecoder) {
        this.videoInputDone = true;
      } else {
        this.audioInputDone = true;
      }
    } else {
      codec.queueInputBuffer(index, 0, size, extractor.getSampleTime(), 0);
      extractor.advance();
    }
  }

  /** Returns the next decoded audio frame, or null once the stream is drained. */
  private Frame nextAudioFrame() throws Exception {
    if(this.audioDecoder == null || this.audioOutputDone) {
      return null;
    }

    int eosRetries = 0;
    while(true) {
      this.pumpInput(this.audioDecoder, this.audioExtractor, this.audioInputDone);

      final int index = this.audioDecoder.dequeueOutputBuffer(this.audioInfo, TIMEOUT_US);
      if(index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
        final MediaFormat fmt = this.audioDecoder.getOutputFormat();
        if(fmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
          this.sampleRate = fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE);
        }
        if(fmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
          this.audioChannels = fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
        }
        continue;
      }

      if(index == MediaCodec.INFO_TRY_AGAIN_LATER) {
        if(this.audioInputDone && ++eosRetries >= 50) {
          this.audioOutputDone = true;
          return null;
        }
        continue;
      }

      if(index < 0) {
        continue;
      }

      eosRetries = 0;
      final boolean eos = (this.audioInfo.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0;
      if(eos) {
        this.audioOutputDone = true;
      }

      try {
        final int size = this.audioInfo.size;
        if(size <= 0) {
          if(eos) {
            return null;
          }
          continue;
        }

        final ByteBuffer out = this.audioDecoder.getOutputBuffer(index);
        if(out == null) {
          if(eos) {
            return null;
          }
          continue;
        }

        final ByteBuffer slice = out.duplicate();
        slice.position(this.audioInfo.offset);
        slice.limit(this.audioInfo.offset + size);

        if(this.audioBuffer == null || this.audioBuffer.capacity() < size) {
          this.audioBuffer = ByteBuffer.allocateDirect(size);
        }
        this.audioBuffer.clear();
        this.audioBuffer.put(slice);
        this.audioBuffer.flip();

        final Frame frame = new Frame();
        frame.timestamp = this.audioInfo.presentationTimeUs;
        frame.audioChannels = this.audioChannels;
        this.audioBuffer.order(ByteOrder.LITTLE_ENDIAN);
        frame.samples = new java.nio.Buffer[] { this.audioBuffer.asShortBuffer() };
        return frame;
      } finally {
        this.audioDecoder.releaseOutputBuffer(index, false);
      }
    }
  }

  /**
   * Returns the next decoded video frame, or null once the stream is drained.
   * When {@code convert} is false the image data is decoded but dropped (the
   * audio-buffering pass doesn't need it), avoiding the RGB conversion cost.
   */
  private Frame nextVideoFrame(final boolean convert) throws Exception {
    if(this.videoDecoder == null || this.videoOutputDone) {
      return null;
    }

    int eosRetries = 0;
    while(true) {
      this.pumpInput(this.videoDecoder, this.videoExtractor, this.videoInputDone);

      final int index = this.videoDecoder.dequeueOutputBuffer(this.videoInfo, TIMEOUT_US);
      if(index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
        final MediaFormat fmt = this.videoDecoder.getOutputFormat();
        if(fmt.containsKey(MediaFormat.KEY_WIDTH)) {
          this.imageWidth = fmt.getInteger(MediaFormat.KEY_WIDTH);
        }
        if(fmt.containsKey(MediaFormat.KEY_HEIGHT)) {
          this.imageHeight = fmt.getInteger(MediaFormat.KEY_HEIGHT);
        }
        continue;
      }

      if(index == MediaCodec.INFO_TRY_AGAIN_LATER) {
        if(this.videoInputDone && ++eosRetries >= 50) {
          this.videoOutputDone = true;
          return null;
        }
        continue;
      }

      if(index < 0) {
        continue;
      }

      eosRetries = 0;
      final boolean eos = (this.videoInfo.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0;
      if(eos) {
        this.videoOutputDone = true;
      }

      Image image = null;
      try {
        if(this.videoInfo.size <= 0) {
          if(eos) {
            return null;
          }
          continue;
        }

        image = this.videoDecoder.getOutputImage(index);
        if(image == null) {
          // Codec delivered a non-image (opaque) buffer; skip it.
          if(eos) {
            return null;
          }
          continue;
        }

        final Frame frame = new Frame();
        frame.timestamp = this.videoInfo.presentationTimeUs;

        if(convert) {
          final int stride = this.toRgb24(image);
          frame.image = new java.nio.Buffer[] { this.rgbBuffer };
          frame.imageStride = stride;
        }

        return frame;
      } finally {
        if(image != null) {
          image.close();
        }
        this.videoDecoder.releaseOutputBuffer(index, false);
      }
    }
  }

  /** YUV_420_888 -> tightly packed RGB24 via the native helper. Returns row stride in bytes. */
  private int toRgb24(final Image image) {
    final Rect crop = image.getCropRect();
    final int cropLeft = crop != null ? crop.left : 0;
    final int cropTop = crop != null ? crop.top : 0;
    final int width = crop != null ? crop.width() : image.getWidth();
    final int height = crop != null ? crop.height() : image.getHeight();
    final int totalBytes = Math.multiplyExact(Math.multiplyExact(width, height), 3);
    this.imageWidth = width;
    this.imageHeight = height;

    if(this.rgbBuffer == null || this.rgbBuffer.capacity() < totalBytes) {
      this.rgbBuffer = ByteBuffer.allocateDirect(totalBytes);
    }

    final Image.Plane[] planes = image.getPlanes();
    final ByteBuffer yBuf = planes[0].getBuffer();
    final ByteBuffer uBuf = planes[1].getBuffer();
    final ByteBuffer vBuf = planes[2].getBuffer();
    final int yRow = planes[0].getRowStride();
    final int yPix = planes[0].getPixelStride();
    final int uRow = planes[1].getRowStride();
    final int uPix = planes[1].getPixelStride();
    final int vRow = planes[2].getRowStride();
    final int vPix = planes[2].getPixelStride();

    final int yOff = planeOffset(yBuf, yRow, yPix, cropLeft, cropTop, width, height);
    final int uOff = planeOffset(uBuf, uRow, uPix, cropLeft >> 1, cropTop >> 1, (width + 1) >> 1, (height + 1) >> 1);
    final int vOff = planeOffset(vBuf, vRow, vPix, cropLeft >> 1, cropTop >> 1, (width + 1) >> 1, (height + 1) >> 1);

    yuv2rgb(
      yBuf, yOff, yRow, yPix,
      uBuf, uOff, uRow, uPix,
      vBuf, vOff, vRow, vPix,
      this.rgbBuffer, width, height);
    this.rgbBuffer.position(0).limit(totalBytes);
    return width * 3;
  }

  // JNI gets raw addresses. Check the last sample the converter will actually
  // read, allowing a final row without trailing stride padding.
  static int planeOffset(final ByteBuffer buf, final int row, final int pixel, final int left, final int top, final int width, final int height) {
    final long start = buf.position() + (long)top * row + (long)left * pixel;
    final long last = start + (height - 1L) * row + (width - 1L) * pixel;
    if(!buf.isDirect() || row <= 0 || pixel <= 0 || left < 0 || top < 0 || width <= 0 || height <= 0 || start >= buf.limit() || last >= buf.limit()) {
      throw new IllegalArgumentException("Invalid YUV plane extent");
    }
    return (int)start;
  }

  /**
   * Grabs the next decoded frame. Audio is drained first (matching javacv's
   * packet-order behaviour closely enough for upstream's audio-buffering
   * pass), then video frames. Returns null at end of stream.
   */
  public Frame grabFrame() throws Exception {
    final Frame audio = this.nextAudioFrame();
    if(audio != null) {
      return audio;
    }
    return this.nextVideoFrame(false);
  }

  /** Grabs the next decoded video frame only. */
  public Frame grabImage() throws Exception {
    return this.nextVideoFrame(true);
  }

  /** Grabs the next decoded audio frame only. */
  public Frame grabSamples() throws Exception {
    return this.nextAudioFrame();
  }

  public void setFrameNumber(final int frameNumber) throws Exception {
    // Upstream only seeks back to the start; seek to the closest sync point
    // before the target timestamp either way.
    if(this.videoDecoder != null) {
      this.videoExtractor.seekTo(0, MediaExtractor.SEEK_TO_CLOSEST_SYNC);
      this.videoDecoder.flush();
    }
    this.videoInputDone = false;
    this.videoOutputDone = false;

    if(this.audioDecoder != null) {
      this.audioExtractor.seekTo(0, MediaExtractor.SEEK_TO_CLOSEST_SYNC);
      this.audioDecoder.flush();
      this.audioInputDone = false;
      this.audioOutputDone = false;
    }
  }

  public void stop() throws Exception {
    if(this.videoDecoder != null) {
      try {
        this.videoDecoder.stop();
      } catch(final IllegalStateException ignored) {
      }
    }

    if(this.audioDecoder != null) {
      try {
        this.audioDecoder.stop();
      } catch(final IllegalStateException ignored) {
      }
    }
  }

  public void release() throws Exception {
    this.hasAudioTrack = false;
    if(this.videoDecoder != null) {
      this.videoDecoder.release();
      this.videoDecoder = null;
    }

    if(this.audioDecoder != null) {
      this.audioDecoder.release();
      this.audioDecoder = null;
    }

    if(this.videoExtractor != null) {
      this.videoExtractor.release();
      this.videoExtractor = null;
    }

    if(this.audioExtractor != null) {
      this.audioExtractor.release();
      this.audioExtractor = null;
    }
  }

  @Override
  public void close() throws Exception {
    this.release();
  }
}
