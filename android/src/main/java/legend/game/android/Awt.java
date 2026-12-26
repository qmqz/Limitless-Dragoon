package legend.game.android;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;

import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.util.HashMap;
import java.util.Map;
import java.util.zip.GZIPInputStream;

/** The parts of java.awt and ImageIO that the HD menus draw with, on top of Canvas. build.gradle points their sources here. */
public final class Awt {
  private Awt() { }

  public static final class ImageIO {
    public static BufferedImage read(final InputStream in) throws IOException {
      final BitmapFactory.Options options = new BitmapFactory.Options();
      options.inScaled = false;
      options.inPremultiplied = false;
      options.inPreferredConfig = Bitmap.Config.ARGB_8888;
      final Bitmap bitmap = BitmapFactory.decodeStream(in, null, options);
      if(bitmap == null) {
        throw new IOException("Unreadable image");
      }
      final BufferedImage image = new BufferedImage(bitmap.getWidth(), bitmap.getHeight(), BufferedImage.TYPE_INT_ARGB);
      image.load(bitmap);
      return image;
    }
  }

  /** Straight alpha, like TYPE_INT_ARGB */
  public static final class BufferedImage {
    public static final int TYPE_INT_ARGB = 2;
    public static final int TYPE_INT_ARGB_PRE = 3;

    private final int width;
    private final int height;
    private final int[] pixels;

    public BufferedImage(final int width, final int height, final int type) {
      this.width = width;
      this.height = height;
      this.pixels = new int[width * height];
    }

    private void load(final Bitmap bitmap) {
      bitmap.getPixels(this.pixels, 0, this.width, 0, 0, this.width, this.height);
      bitmap.recycle();
    }

    public int getWidth() { return this.width; }
    public int getHeight() { return this.height; }
    public int getRGB(final int x, final int y) { return this.pixels[y * this.width + x]; }
    public void setRGB(final int x, final int y, final int colour) { this.pixels[y * this.width + x] = colour; }

    public int[] getRGB(final int x, final int y, final int w, final int h, final int[] out, final int offset, final int stride) {
      final int[] copy = out == null ? new int[offset + h * stride] : out;
      for(int row = 0; row < h; row++) {
        System.arraycopy(this.pixels, (y + row) * this.width + x, copy, offset + row * stride, w);
      }
      return copy;
    }

    /** Starts from an empty image, and the pixels only change on dispose */
    public Graphics2D createGraphics() { return new Graphics2D(this); }
    public Raster getRaster() { return new Raster(new DataBufferInt(this.pixels)); }
  }

  public record Raster(DataBufferInt getDataBuffer) { }
  public record DataBufferInt(int[] getData) { }

  public static final class RenderingHints {
    public static final Object KEY_ANTIALIASING = null, VALUE_ANTIALIAS_ON = null;
    public static final Object KEY_STROKE_CONTROL = null, VALUE_STROKE_PURE = null;
    public static final Object KEY_FRACTIONALMETRICS = null, VALUE_FRACTIONALMETRICS_ON = null;
    public static final Object KEY_INTERPOLATION = null, VALUE_INTERPOLATION_BILINEAR = null, VALUE_INTERPOLATION_BICUBIC = null;
  }

  public static final class AlphaComposite {
    public static final AlphaComposite SrcOver = new AlphaComposite(1f);
    private final float alpha;

    private AlphaComposite(final float alpha) { this.alpha = alpha; }
    public AlphaComposite derive(final float alpha) { return new AlphaComposite(alpha); }
  }

  public static final class Graphics2D {
    private final BufferedImage image;
    private final Bitmap bitmap;
    private final Canvas canvas;
    private final boolean child;
    private final android.graphics.Paint paint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG | android.graphics.Paint.FILTER_BITMAP_FLAG);
    private int clipSave = -1;
    private float compositeAlpha = 1f;
    private int baseAlpha = 255;

    private Graphics2D(final BufferedImage image) {
      this.image = image;
      this.bitmap = Bitmap.createBitmap(image.width, image.height, Bitmap.Config.ARGB_8888);
      this.canvas = new Canvas(this.bitmap);
      this.child = false;
    }

    private Graphics2D(final Graphics2D parent, final int x, final int y, final int w, final int h) {
      this.image = parent.image;
      this.bitmap = parent.bitmap;
      this.canvas = parent.canvas;
      this.child = true;
      this.canvas.save();
      this.canvas.clipRect(x, y, x + w, y + h);
      this.canvas.translate(x, y);
    }

    public Graphics2D create(final int x, final int y, final int w, final int h) {
      return new Graphics2D(this, x, y, w, h);
    }

    public void dispose() {
      if(this.child) {
        this.canvas.restore();
      } else {
        this.image.load(this.bitmap);
      }
    }

    /** Everything is antialiased and filtered */
    public void setRenderingHint(final Object key, final Object value) { }
    public FontRenderContext getFontRenderContext() { return null; }

    public void translate(final double x, final double y) { this.canvas.translate((float)x, (float)y); }
    public void scale(final double x, final double y) { this.canvas.scale((float)x, (float)y); }
    public void rotate(final double angle) { this.canvas.rotate((float)Math.toDegrees(angle)); }
    public void rotate(final double angle, final double x, final double y) { this.canvas.rotate((float)Math.toDegrees(angle), (float)x, (float)y); }
    public void transform(final AffineTransform transform) { this.canvas.concat(transform.matrix); }
    @SuppressWarnings("deprecation")
    public AffineTransform getTransform() {
      final AffineTransform copy = new AffineTransform();
      this.canvas.getMatrix(copy.matrix);
      return copy;
    }
    public void setTransform(final AffineTransform transform) { this.canvas.setMatrix(transform.matrix); }
    public Shape getClip() { return null; }
    public void clip(final Shape shape) {
      if(this.clipSave < 0) {
        this.clipSave = this.canvas.save();
      }
      this.canvas.clipPath(shape.path);
    }
    public void setClip(final Shape shape) {
      if(shape == null && this.clipSave >= 0) {
        this.canvas.restoreToCount(this.clipSave);
        this.clipSave = -1;
      } else if(shape != null) {
        this.clip(shape);
      }
    }

    public void setComposite(final AlphaComposite composite) {
      this.compositeAlpha = composite == null ? 1f : composite.alpha;
      this.paint.setAlpha(Math.round(this.baseAlpha * this.compositeAlpha));
    }

    public void setColor(final Color colour) { this.setPaint(colour); }

    public void setPaint(final Paint ink) {
      if(ink instanceof final Color colour) {
        this.paint.setColor(colour.argb);
        this.baseAlpha = colour.argb >>> 24;
      } else {
        this.paint.setColor(0xff000000);
        this.baseAlpha = 255;
      }
      this.paint.setAlpha(Math.round(this.baseAlpha * this.compositeAlpha));
      this.paint.setShader(ink.shader());
    }

    public void setStroke(final BasicStroke stroke) {
      this.paint.setStrokeWidth(stroke.width);
      this.paint.setStrokeCap(stroke.cap);
      this.paint.setStrokeJoin(stroke.join);
    }

    private android.graphics.Paint style(final android.graphics.Paint.Style style) {
      this.paint.setStyle(style);
      return this.paint;
    }

    public void draw(final Shape shape) { shape.draw(this.canvas, this.style(android.graphics.Paint.Style.STROKE)); }
    public void fill(final Shape shape) { shape.fill(this.canvas, this.style(android.graphics.Paint.Style.FILL)); }
    public void drawLine(final int x1, final int y1, final int x2, final int y2) { this.canvas.drawLine(x1, y1, x2, y2, this.style(android.graphics.Paint.Style.STROKE)); }
    public void drawRect(final int x, final int y, final int w, final int h) { this.canvas.drawRect(x, y, x + w, y + h, this.style(android.graphics.Paint.Style.STROKE)); }
    public void drawOval(final int x, final int y, final int w, final int h) { this.canvas.drawOval(x, y, x + w, y + h, this.style(android.graphics.Paint.Style.STROKE)); }
    public void fillRect(final int x, final int y, final int w, final int h) { this.canvas.drawRect(x, y, x + w, y + h, this.style(android.graphics.Paint.Style.FILL)); }
    public void fillOval(final int x, final int y, final int w, final int h) { this.canvas.drawOval(x, y, x + w, y + h, this.style(android.graphics.Paint.Style.FILL)); }
    public void fillRoundRect(final int x, final int y, final int w, final int h, final int arcW, final int arcH) {
      this.canvas.drawRoundRect(x, y, x + w, y + h, arcW / 2f, arcH / 2f, this.style(android.graphics.Paint.Style.FILL));
    }
    public void drawPolygon(final int[] xs, final int[] ys, final int n) { this.canvas.drawPath(polyPath(xs, ys, n, true), this.style(android.graphics.Paint.Style.STROKE)); }
    public void fillPolygon(final int[] xs, final int[] ys, final int n) { this.canvas.drawPath(polyPath(xs, ys, n, true), this.style(android.graphics.Paint.Style.FILL)); }
    public void drawPolyline(final int[] xs, final int[] ys, final int n) { this.canvas.drawPath(polyPath(xs, ys, n, false), this.style(android.graphics.Paint.Style.STROKE)); }

    private static Path polyPath(final int[] xs, final int[] ys, final int n, final boolean close) {
      final Path p = new Path();
      if(n > 0) {
        p.moveTo(xs[0], ys[0]);
        for(int i = 1; i < n; i++) {
          p.lineTo(xs[i], ys[i]);
        }
        if(close) {
          p.close();
        }
      }
      return p;
    }

    /** AWT measures angles counterclockwise */
    public void drawArc(final int x, final int y, final int w, final int h, final int start, final int sweep) {
      this.canvas.drawArc(x, y, x + w, y + h, -start, -sweep, false, this.style(android.graphics.Paint.Style.STROKE));
    }

    public void drawImage(final BufferedImage source, final int x, final int y, final int w, final int h, final Object observer) {
      final Bitmap from = Bitmap.createBitmap(source.pixels, source.width, source.height, Bitmap.Config.ARGB_8888);
      this.canvas.drawBitmap(from, null, new RectF(x, y, x + w, y + h), this.paint);
      from.recycle();
    }
  }

  public static final class BasicStroke {
    public static final int CAP_BUTT = 0, CAP_ROUND = 1, CAP_SQUARE = 2;
    public static final int JOIN_MITER = 0, JOIN_ROUND = 1;

    private final float width;
    private final android.graphics.Paint.Cap cap;
    private final android.graphics.Paint.Join join;

    public BasicStroke(final float width) { this(width, CAP_SQUARE, JOIN_MITER); }

    public BasicStroke(final float width, final int cap, final int join) {
      this.width = width;
      this.cap = android.graphics.Paint.Cap.values()[cap];
      this.join = android.graphics.Paint.Join.values()[join];
    }
  }

  public interface Paint {
    Shader shader();
  }

  public static final class Color implements Paint {
    public static final Color WHITE = new Color(0xffffff);

    private final int argb;

    public Color(final int rgb) { this(rgb, false); }
    public Color(final int r, final int g, final int b) { this(r << 16 | g << 8 | b); }
    public Color(final int r, final int g, final int b, final int a) { this(a << 24 | r << 16 | g << 8 | b, true); }
    public Color(final int argb, final boolean alpha) { this.argb = alpha ? argb : argb | 0xff000000; }

    public int getRGB() { return this.argb; }
    public int getRed() { return this.argb >> 16 & 0xff; }
    public int getGreen() { return this.argb >> 8 & 0xff; }
    public int getBlue() { return this.argb & 0xff; }

    @Override public Shader shader() { return null; }

    private static int[] argb(final Color[] colours) {
      final int[] argb = new int[colours.length];
      for(int i = 0; i < argb.length; i++) {
        argb[i] = colours[i].argb;
      }
      return argb;
    }
  }

  public record GradientPaint(float x0, float y0, Color from, float x1, float y1, Color to) implements Paint {
    @Override public Shader shader() { return new LinearGradient(this.x0, this.y0, this.x1, this.y1, this.from.argb, this.to.argb, Shader.TileMode.CLAMP); }
  }

  public record LinearGradientPaint(float x0, float y0, float x1, float y1, float[] stops, Color[] colours) implements Paint {
    @Override public Shader shader() { return new LinearGradient(this.x0, this.y0, this.x1, this.y1, Color.argb(this.colours), this.stops, Shader.TileMode.CLAMP); }
  }

  public static final class MultipleGradientPaint {
    public enum CycleMethod { NO_CYCLE }
  }

  public record RadialGradientPaint(Point2D.Float centre, float radius, Point2D.Float focus, float[] stops, Color[] colours, MultipleGradientPaint.CycleMethod cycle) implements Paint {
    public RadialGradientPaint(final float x, final float y, final float radius, final float[] stops, final Color[] colours) {
      this(new Point2D.Float(x, y), radius, new Point2D.Float(x, y), stops, colours, MultipleGradientPaint.CycleMethod.NO_CYCLE);
    }

    @Override public Shader shader() {
      if(this.focus.equals(this.centre)) {
        return new RadialGradient(this.centre.x, this.centre.y, this.radius, Color.argb(this.colours), this.stops, Shader.TileMode.CLAMP);
      }

      // Android only has gradients with a focus from API 31
      final int side = (int)Math.ceil(this.radius * 2);
      final int[] pixels = new int[side * side];
      final float fx = this.focus.x - this.centre.x;
      final float fy = this.focus.y - this.centre.y;
      final double c = fx * fx + fy * fy - this.radius * this.radius;
      for(int i = 0; i < pixels.length; i++) {
        final double dx = i % side + 0.5 - this.radius - fx;
        final double dy = i / side + 0.5 - this.radius - fy;
        final double a = dx * dx + dy * dy;
        final double b = fx * dx + fy * dy;
        pixels[i] = this.colour((float)(a / (Math.sqrt(b * b - a * c) - b)));
      }
      final BitmapShader shader = new BitmapShader(Bitmap.createBitmap(pixels, side, side, Bitmap.Config.ARGB_8888), Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
      final Matrix matrix = new Matrix();
      matrix.setTranslate(this.centre.x - this.radius, this.centre.y - this.radius);
      shader.setLocalMatrix(matrix);
      return shader;
    }

    private int colour(final float at) {
      int i = 1;
      while(i < this.stops.length - 1 && at > this.stops[i]) {
        i++;
      }
      final float f = Math.max(0, Math.min(1, (at - this.stops[i - 1]) / (this.stops[i] - this.stops[i - 1])));
      int argb = 0;
      for(int shift = 0; shift < 32; shift += 8) {
        final int from = this.colours[i - 1].argb >>> shift & 0xff;
        final int to = this.colours[i].argb >>> shift & 0xff;
        argb |= Math.round(from + f * (to - from)) << shift;
      }
      return argb;
    }
  }

  public static final class Point2D {
    public record Float(float x, float y) { }
  }

  public static final class AffineTransform {
    private final Matrix matrix = new Matrix();

    public AffineTransform() { }

    public AffineTransform(final float m00, final float m10, final float m01, final float m11, final float m02, final float m12) {
      this.matrix.setValues(new float[] {m00, m01, m02, m10, m11, m12, 0, 0, 1});
    }

    public static AffineTransform getTranslateInstance(final double x, final double y) {
      final AffineTransform transform = new AffineTransform();
      transform.translate(x, y);
      return transform;
    }

    public void translate(final double x, final double y) { this.matrix.preTranslate((float)x, (float)y); }
    public void scale(final double x, final double y) { this.matrix.preScale((float)x, (float)y); }
    public Shape createTransformedShape(final Outline outline) { return new Outline(outline.glyphs, this.matrix); }
  }

  public abstract static class Shape {
    final Path path = new Path();

    void draw(final Canvas canvas, final android.graphics.Paint paint) { canvas.drawPath(this.path, paint); }
    void fill(final Canvas canvas, final android.graphics.Paint paint) { canvas.drawPath(this.path, paint); }
  }

  public static class Path2D extends Shape {
    public static final class Double extends Path2D {
      public void moveTo(final double x, final double y) { this.path.moveTo((float)x, (float)y); }
      public void lineTo(final double x, final double y) { this.path.lineTo((float)x, (float)y); }
      public void quadTo(final double x1, final double y1, final double x, final double y) { this.path.quadTo((float)x1, (float)y1, (float)x, (float)y); }
      public void curveTo(final double x1, final double y1, final double x2, final double y2, final double x, final double y) { this.path.cubicTo((float)x1, (float)y1, (float)x2, (float)y2, (float)x, (float)y); }
      public void closePath() { this.path.close(); }
    }
  }

  public static class Ellipse2D extends Shape {
    public static final class Double extends Ellipse2D {
      public Double(final double x, final double y, final double w, final double h) {
        this.path.addOval((float)x, (float)y, (float)(x + w), (float)(y + h), Path.Direction.CW);
      }
    }
  }

  public static final class Arc2D extends Shape {
    public static final int OPEN = 0;
    public static final class Double extends Shape {
      public Double(final double x, final double y, final double w, final double h, final double start, final double extent, final int type) {
        this.path.addArc((float)x, (float)y, (float)(x + w), (float)(y + h), (float)-start, (float)-extent);
      }
    }
  }

  public static final class Line2D extends Shape {
    public static final class Double extends Shape {
      public Double(final double x1, final double y1, final double x2, final double y2) {
        this.path.moveTo((float)x1, (float)y1);
        this.path.lineTo((float)x2, (float)y2);
      }
    }
  }

  public static final class RoundRectangle2D {
    public static final class Double extends Shape {
      public Double(final double x, final double y, final double w, final double h, final double arcW, final double arcH) {
        this.path.addRoundRect((float)x, (float)y, (float)(x + w), (float)(y + h), (float)arcW / 2, (float)arcH / 2, Path.Direction.CW);
      }
    }
  }

  public record Rectangle2D(double getX, double getY, double getWidth, double getHeight) {
    public boolean isEmpty() { return this.getWidth <= 0 || this.getHeight <= 0; }
    public double getMinY() { return this.getY; }
    public double getMaxY() { return this.getY + this.getHeight; }
    public double getCenterX() { return this.getX + this.getWidth * 0.5; }
    public double getCenterY() { return this.getY + this.getHeight * 0.5; }

    public static final class Float extends Shape {
      public Float(final float x, final float y, final float w, final float h) {
        this.path.addRect(x, y, x + w, y + h, Path.Direction.CW);
      }
    }

    public static final class Double extends Shape {
      public Double(final double x, final double y, final double w, final double h) {
        this.path.addRect((float)x, (float)y, (float)(x + w), (float)(y + h), Path.Direction.CW);
      }
    }
  }

  public record FontRenderContext(AffineTransform transform, boolean antialiased, boolean fractional) { }

  /** Phones don't have the fonts, so every text the menus set in them is shipped as a mask by tools/MenuLettering.java. */
  public static final class Font {
    public static final int PLAIN = 0, BOLD = 1;
    public static final String DIALOG = "Dialog";
    private static final Map<String, Map<String, GlyphVector>> FACES = new HashMap<>();

    private final String name;
    private final Map<String, GlyphVector> glyphs;

    public Font(final String name, final int style, final int size) {
      if(FACES.isEmpty()) {
        load("/seraphim/hdmenus/lettering.mask");
        load("/seraphim/effects/lettering.mask");
      }
      this.name = style == BOLD && !name.endsWith(" Bold") ? name + " Bold" : name;
      this.glyphs = FACES.getOrDefault(this.name, Map.of());
    }

    public Font deriveFont(final int style) {
      return new Font(this.name, style, 120);
    }

    /** Every font asked for is in the mask */
    public String getFamily() { return this.name; }

    private static void load(final String resource) {
      final InputStream raw = Font.class.getResourceAsStream(resource);
      if(raw == null) {
        return;
      }
      try(final DataInputStream in = new DataInputStream(new GZIPInputStream(raw))) {
        for(int left = in.readInt(); left > 0; left--) {
          final Map<String, GlyphVector> face = FACES.computeIfAbsent(in.readUTF(), key -> new HashMap<>());
          final String text = in.readUTF();
          final float advance = in.readFloat();
          final Rectangle2D bounds = new Rectangle2D(in.readFloat(), in.readFloat(), in.readFloat(), in.readFloat());
          final float scale = in.readFloat();
          final int x = in.readInt();
          final int y = in.readInt();
          final int w = in.readInt();
          final byte[] mask = new byte[w * in.readInt()];
          in.readFully(mask);
          face.put(text, new GlyphVector(advance, bounds, scale, x, y, w, mask));
        }
      } catch(final IOException e) {
        throw new UncheckedIOException(e);
      }
    }

    public boolean canDisplay(final char c) { return this.glyphs.containsKey(String.valueOf(c)); }

    public GlyphVector createGlyphVector(final FontRenderContext context, final String text) {
      final GlyphVector vector = this.glyphs.get(text);
      if(vector == null) {
        throw new IllegalArgumentException("Add \"" + text + "\" to MenuLettering/EffectsLettering (" + this.name + ")");
      }
      return vector;
    }
  }

  /** The mask starts at x, y and has scale pixels to a font unit. Its width is a multiple of four, as Bitmap needs. */
  public record GlyphVector(float getAdvance, Rectangle2D getVisualBounds, float scale, int x, int y, int width, byte[] mask) {
    public GlyphVector getGlyphMetrics(final int glyph) { return this; }
    public Outline getOutline() { return new Outline(this, new Matrix()); }
  }

  public static final class Outline extends Shape {
    private final GlyphVector glyphs;
    private final Matrix matrix;

    private Outline(final GlyphVector glyphs, final Matrix matrix) {
      this.glyphs = glyphs;
      this.matrix = matrix;
    }

    public Rectangle2D getBounds2D() { return this.glyphs.getVisualBounds; }

    @Override void draw(final Canvas canvas, final android.graphics.Paint paint) {
      final float r = Math.max(0.25f, paint.getStrokeWidth() * 0.5f);
      final Bitmap mask = Bitmap.createBitmap(this.glyphs.width, this.glyphs.mask.length / this.glyphs.width, Bitmap.Config.ALPHA_8);
      mask.copyPixelsFromBuffer(ByteBuffer.wrap(this.glyphs.mask));
      for(int i = 0; i < 8; i++) {
        final double a = i * Math.PI / 4;
        canvas.save();
        canvas.translate((float)(Math.cos(a) * r), (float)(Math.sin(a) * r));
        canvas.concat(this.matrix);
        canvas.scale(1 / this.glyphs.scale, 1 / this.glyphs.scale);
        canvas.drawBitmap(mask, this.glyphs.x, this.glyphs.y, paint);
        canvas.restore();
      }
      mask.recycle();
    }

    @Override void fill(final Canvas canvas, final android.graphics.Paint paint) {
      final Bitmap mask = Bitmap.createBitmap(this.glyphs.width, this.glyphs.mask.length / this.glyphs.width, Bitmap.Config.ALPHA_8);
      mask.copyPixelsFromBuffer(ByteBuffer.wrap(this.glyphs.mask));
      canvas.save();
      canvas.concat(this.matrix);
      canvas.scale(1 / this.glyphs.scale, 1 / this.glyphs.scale);
      canvas.drawBitmap(mask, this.glyphs.x, this.glyphs.y, paint);
      canvas.restore();
      mask.recycle();
    }
  }
}
