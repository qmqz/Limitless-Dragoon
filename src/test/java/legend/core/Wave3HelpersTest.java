package legend.core;

import com.opencsv.exceptions.CsvException;
import it.unimi.dsi.fastutil.chars.Char2ObjectMap;
import it.unimi.dsi.fastutil.chars.Char2ObjectOpenHashMap;
import legend.core.font.Font;
import legend.core.font.Glyph;
import legend.core.gpu.Rect4i;
import legend.core.lang.RawText;
import legend.core.platform.Action;
import legend.core.renderer.RenderEngine;
import legend.core.renderer.ScissorStack;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.zip.CRC32;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

class Wave3HelpersTest {
  private static Font makeTestFont() {
    final Char2ObjectMap<Glyph> glyphs = new Char2ObjectOpenHashMap<>();
    glyphs.put('a', new Glyph('a', 0, 0, 5, 10, 0, 0, 5, 10, false));
    glyphs.put('b', new Glyph('b', 0, 0, 7, 10, 0, 0, 7, 10, false));
    glyphs.put('c', new Glyph('c', 0, 0, 3, 10, 0, 0, 3, 10, false));
    glyphs.put('W', new Glyph('W', 0, 0, 11, 10, 0, 0, 11, 10, false));
    return new Font(Path.of("test.font"), new RawText("Test"), glyphs);
  }

  private static int referenceCrc32(final byte[] data) {
    final CRC32 crc = new CRC32();
    crc.update(data);
    return (int)crc.getValue();
  }

  @Test
  void fontTextWidthIgnoresNewlinesAndHandlesEmptyLines() {
    final Font font = makeTestFont();

    assertEquals(0, font.textWidth(""));
    assertEquals(0, font.textWidth("\n"));
    assertEquals(0, font.textWidth("\n\n\n"));

    assertEquals(12, font.textWidth("ab"));
    assertEquals(12, font.textWidth("ab\n"));
    assertEquals(12, font.textWidth("\nab"));
    assertEquals(7, font.textWidth("a\nb"));
    assertEquals(11, font.textWidth("a\n\nW\nbc\n"));
    assertEquals(12, font.textWidth("ab\n?\nW")); // '?' falls back to width 8; "ab" = 12
    assertEquals(15, font.textWidth("ab\n?b")); // 8 + 7 = 15
  }

  @Test
  void colour24To15MasksSingleAlphaBitAndChannels() {
    assertEquals(0x0000, MathHelper.colour24To15(0x00000000));
    assertEquals(0x0000, MathHelper.colour24To15(0x7f000000));
    assertEquals(0x8000, MathHelper.colour24To15(0x80000000));
    assertEquals(0x8000, MathHelper.colour24To15(0xff000000));

    assertEquals(0x001f, MathHelper.colour24To15(0x00ff0000)); // R
    assertEquals(0x03e0, MathHelper.colour24To15(0x0000ff00)); // G
    assertEquals(0x7c00, MathHelper.colour24To15(0x000000ff)); // B
    assertEquals(0xffff, MathHelper.colour24To15(0xffffffff));

    // Verify no bits leak past bit 15 and 3-bit truncation matches 5-bit channels
    assertEquals(0, MathHelper.colour24To15(0xff123456) & ~0xffff);
    assertEquals(0x8000 | (0x0a << 10) | (0x06 << 5) | 0x02, MathHelper.colour24To15(0xff103050));

    // Roundtrip check with colour15To24Bgr
    final int colour15 = 0x8000 | (21 << 10) | (13 << 5) | 5;
    assertEquals(colour15, MathHelper.colour24To15(MathHelper.colour15To24Bgr(colour15)));
  }

  @Test
  void ioHelperCrc32IsThreadSafeAndMatchesUtf8() throws Exception {
    final String[] samples = {
      "",
      "Legend of Dragoon",
      "Café — ドラグーン",
      "Dart, Lavitz, Shana, Rose, Haschel, Albert, Meru, Kongol, Miranda",
    };

    final byte[][] payloads = new byte[samples.length][];
    final int[] expected = new int[samples.length];
    for(int i = 0; i < samples.length; i++) {
      payloads[i] = samples[i].getBytes(StandardCharsets.UTF_8);
      expected[i] = referenceCrc32(payloads[i]);
      assertEquals(expected[i], IoHelper.crc32(payloads[i]));
    }

    final int threads = 8;
    final int iterations = 500;
    final CountDownLatch start = new CountDownLatch(1);

    try(final ExecutorService executor = Executors.newFixedThreadPool(threads)) {
      final List<Future<?>> futures = new ArrayList<>();
      for(int t = 0; t < threads; t++) {
        final int offset = t;
        futures.add(executor.submit(() -> {
          start.await();
          for(int i = 0; i < iterations; i++) {
            final int idx = (offset + i) % payloads.length;
            assertEquals(expected[idx], IoHelper.crc32(payloads[idx]));
          }
          return null;
        }));
      }

      start.countDown();
      for(final Future<?> future : futures) {
        future.get(15, TimeUnit.SECONDS);
      }
    }
  }

  @Test
  void ioHelperUsesExplicitUtf8ForStringsAndCsv() throws IOException, CsvException {
    final String text = "Café — ドラグーン";
    final byte[] utf8 = text.getBytes(StandardCharsets.UTF_8);

    final ByteBuffer buffer = ByteBuffer.allocate(utf8.length + Integer.BYTES);
    IoHelper.write(buffer, text);
    buffer.flip();
    assertEquals(text, IoHelper.readString(buffer));

    buffer.clear();
    buffer.put(utf8);
    buffer.flip();
    assertEquals(text, IoHelper.readAscii(buffer, utf8.length));

    final String csv = "id,name\n1," + text + "\n";
    final List<String[]> rows = IoHelper.loadCsv(new ByteArrayInputStream(csv.getBytes(StandardCharsets.UTF_8)));
    assertEquals(2, rows.size());
    assertEquals(text, rows.get(1)[1]);
  }

  @Test
  void scissorStackGuardsUnderflowAndOverflow() {
    final RenderEngine engine = new RenderEngine();
    final ScissorStack stack = engine.scissorStack;

    // Popping at root must not underflow or throw
    stack.top().set(10, 20, 100, 80);
    stack.pop();
    assertEquals(new Rect4i(10, 20, 100, 80), stack.top());

    // Push -> modify -> pop restores previous region
    stack.push().set(20, 30, 50, 40);
    assertEquals(new Rect4i(20, 30, 50, 40), stack.top());
    stack.pop();
    assertEquals(new Rect4i(10, 20, 100, 80), stack.top());

    // Remaining 99 pushes fill the 100-slot stack; the next push must fail cleanly
    for(int i = 0; i < 99; i++) {
      stack.push();
    }
    assertThrows(IllegalStateException.class, stack::push);

    // Pop all pushed entries and verify extra pops stay safely at root
    for(int i = 0; i < 105; i++) {
      stack.pop();
    }
    assertEquals(new Rect4i(10, 20, 100, 80), stack.top());
  }

  @Test
  void rect4iBoundReturnsDefensiveCopyAndHandlesNulls() {
    final Rect4i original = new Rect4i(4, 8, 16, 32);
    final Rect4i bounded = Rect4i.bound(original);

    assertNotSame(original, bounded);
    assertEquals(original, bounded);

    bounded.set(99, 99, 1, 1);
    assertEquals(new Rect4i(4, 8, 16, 32), original);

    original.set(0, 0, 2, 2);
    assertEquals(new Rect4i(99, 99, 1, 1), bounded);

    assertEquals(new Rect4i(0, 0, 0, 0), Rect4i.bound());
    assertEquals(new Rect4i(0, 0, 0, 0), Rect4i.bound((Rect4i)null));
    assertEquals(new Rect4i(0, 0, 0, 0), Rect4i.bound(null, null));
    assertEquals(new Rect4i(2, 3, 18, 27), Rect4i.bound(new Rect4i(2, 5, 8, 10), null, new Rect4i(10, 3, 10, 27)));
  }

  @Test
  void actionRejectsNonPositiveExpectedFps() {
    assertThrows(IllegalArgumentException.class, () -> new Action(() -> { }, 0));
    assertThrows(IllegalArgumentException.class, () -> new Action(() -> { }, -60));

    final Action action = new Action(() -> { }, 60);
    assertThrows(IllegalArgumentException.class, () -> action.setExpectedFps(0));
    assertThrows(IllegalArgumentException.class, () -> action.setExpectedFps(-1));
    assertEquals(60, action.getExpectedFps());
  }
}
