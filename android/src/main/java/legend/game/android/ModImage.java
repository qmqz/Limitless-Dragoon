package legend.game.android;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;

import java.io.IOException;
import java.io.InputStream;

/** Stands in for ImageIO and BufferedImage in the bundled mods. */
public final class ModImage {
  private final Bitmap bitmap;

  private ModImage(final Bitmap bitmap) {
    this.bitmap = bitmap;
  }

  public static ModImage read(final InputStream in) throws IOException {
    final BitmapFactory.Options options = new BitmapFactory.Options();
    options.inScaled = false;
    options.inPremultiplied = false;
    options.inPreferredConfig = Bitmap.Config.ARGB_8888;
    final Bitmap bitmap = BitmapFactory.decodeStream(in, null, options);
    if(bitmap == null) {
      throw new IOException("Unreadable image");
    }
    return new ModImage(bitmap);
  }

  public int getWidth() { return this.bitmap.getWidth(); }
  public int getHeight() { return this.bitmap.getHeight(); }

  public int[] getRGB(final int x, final int y, final int w, final int h, final int[] out, final int offset, final int stride) {
    final int[] pixels = out == null ? new int[offset + h * stride] : out;
    this.bitmap.getPixels(pixels, offset, stride, x, y, w, h);
    return pixels;
  }
}
