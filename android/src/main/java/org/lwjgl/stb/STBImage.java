package org.lwjgl.stb;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;

import org.lwjgl.BufferUtils;

import java.nio.ByteBuffer;
import java.nio.IntBuffer;

/** STBImage replacement backed by BitmapFactory. Returns RGBA byte buffers. */
public final class STBImage {
  public static final int STBI_default = 0;
  public static final int STBI_grey = 1;
  public static final int STBI_grey_alpha = 2;
  public static final int STBI_rgb = 3;
  public static final int STBI_rgb_alpha = 4;

  private static String failureReason = "";
  private static boolean flipVertically;

  private STBImage() { }

  public static void stbi_set_flip_vertically_on_load(final boolean flag) {
    flipVertically = flag;
  }

  public static ByteBuffer stbi_load_from_memory(final ByteBuffer imageBuffer, final IntBuffer x, final IntBuffer y, final IntBuffer channels_in_file, final int desired_channels) {
    final int length = imageBuffer.remaining();
    final byte[] encoded;
    final int offset;
    if(imageBuffer.hasArray()) {
      encoded = imageBuffer.array();
      offset = imageBuffer.arrayOffset() + imageBuffer.position();
    } else {
      encoded = new byte[length];
      imageBuffer.duplicate().get(encoded);
      offset = 0;
    }

    // The game's textures use alpha 0 as "opaque" (it is the PS1 translucency
    // flag), so colour under alpha 0 is real art. Android's default decode
    // premultiplies, which erases it and makes characters invisible. Decode
    // straight RGBA like the desktop stb_image does.
    final BitmapFactory.Options options = new BitmapFactory.Options();
    options.inScaled = false;
    options.inPremultiplied = false;
    options.inPreferredConfig = Bitmap.Config.ARGB_8888;

    final Bitmap bitmap = BitmapFactory.decodeByteArray(encoded, offset, length, options);
    if(bitmap == null) {
      failureReason = "BitmapFactory failed to decode image";
      return null;
    }

    final int w = bitmap.getWidth();
    final int h = bitmap.getHeight();
    final int stride = w * 4;

    final ByteBuffer out;
    try {
      if(bitmap.getConfig() != Bitmap.Config.ARGB_8888 || bitmap.getRowBytes() != stride) {
        failureReason = "Unexpected bitmap layout " + bitmap.getConfig();
        return null;
      }

      // ARGB_8888 is laid out as R, G, B, A bytes in memory. getPixels() isn't
      // used because it would premultiply/unpremultiply on the way out.
      out = BufferUtils.createByteBuffer(stride * h);
      bitmap.copyPixelsToBuffer(out);
      out.flip();
    } finally {
      bitmap.recycle();
    }

    x.put(x.position(), w);
    y.put(y.position(), h);
    if(channels_in_file != null) {
      channels_in_file.put(channels_in_file.position(), 4);
    }

    if(flipVertically) {
      final byte[] top = new byte[stride];
      final byte[] bottom = new byte[stride];
      for(int row = 0; row < h / 2; row++) {
        final int topOffset = row * stride;
        final int bottomOffset = (h - 1 - row) * stride;
        out.position(topOffset);
        out.get(top);
        out.position(bottomOffset);
        out.get(bottom);
        out.position(topOffset);
        out.put(bottom);
        out.position(bottomOffset);
        out.put(top);
      }
      out.position(0);
    }

    return out;
  }

  public static void stbi_image_free(final ByteBuffer image) {
    // Java-side buffer; nothing to free.
  }

  public static String stbi_failure_reason() {
    return failureReason;
  }
}
