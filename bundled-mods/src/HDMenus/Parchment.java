package seraphim.hdmenus;

import legend.core.gpu.Bpp;
import legend.core.renderer.Obj;
import legend.core.renderer.QuadBuilder;
import legend.core.renderer.QueuedModelStandard;
import legend.core.renderer.Texture;
import legend.game.Menus;
import legend.game.types.RenderableMetrics14;
import org.lwjgl.system.MemoryUtil;

import java.io.IOException;
import java.lang.reflect.Field;

/** One sheet for both halves of the Background control. */
final class Parchment {
    private static Texture sheet;
    private static Obj quads;
    private static int vertexCount;
    private static boolean unavailable;

    private static Texture loadSheet() throws IOException {
        try (var stream = Parchment.class.getResourceAsStream("sheet.png")) {
            if (stream == null) throw new IOException("Missing parchment sheet");
            byte[] png = stream.readAllBytes();
            var data = MemoryUtil.memAlloc(png.length);
            try {
                data.put(png).flip();
                Texture tex = Texture.create("HD menu parchment", builder -> {
                    builder.png(data);
                    builder.minFilter(true);
                    builder.magFilter(true);
                    builder.wrapS(false);
                    builder.wrapT(false);
                });
                tex.persistent = true;
                return tex;
            } finally {
                MemoryUtil.memFree(data);
            }
        }
    }

    private static void build() {
        var entries = Menus.uiFile_800bdc3c.uiElements_0000().entries_08;
        vertexCount = 0;
        for (int half = 0; half < 2; half++) {
            vertexCount += entries[0x45 + half].metrics_00().length * 4;
        }
        // Draw the full parchment sheet in one quad from tile 0's local space instead of ~60 separate tile draw calls.
        var p0 = entries[0x45].metrics_00()[0];
        float ox = p0.widthScale_10 < 0 ? p0.x_02 + p0.width_08 : p0.x_02;
        float oy = p0.heightScale_12 < 0 ? p0.y_03 + p0.height_0a : p0.y_03;
        float w = p0.widthScale_10 < 0 ? -p0.width_08 : p0.width_08;
        float h = p0.heightScale_12 < 0 ? -p0.height_0a : p0.height_0a;
        float x0 = (1f - ox) / w, x1 = (381f - ox) / w;
        float y0 = (0f - oy) / h, y1 = (240f - oy) / h;
        float u0 = 0f, u1 = 1f, v0 = 0f, v1 = 1f;
        if (x0 > x1) { float t = x0; x0 = x1; x1 = t; u0 = 1f; u1 = 0f; }
        if (y0 > y1) { float t = y0; y0 = y1; y1 = t; v0 = 1f; v1 = 0f; }
        var builder = new QuadBuilder("HD menu parchment");
        builder.add().bpp(Bpp.BITS_24).pos(x0, y0, 0).posSize(x1 - x0, y1 - y0)
            .uv(u0, v0).uvSize(u1 - u0, v1 - v0);
        quads = builder.build();
        quads.persistent = true;
    }

    static boolean draw(RenderableMetrics14 part, QueuedModelStandard model) {
        if (unavailable) return false;
        var entries = Menus.uiFile_800bdc3c.uiElements_0000().entries_08;
        int start = part.vertexStart - entries[0x45].metrics_00()[0].vertexStart;
        if (start < 0) return false;
        if (sheet == null) {
            try {
                sheet = loadSheet();
                build();
            } catch (IOException | RuntimeException e) {
                System.err.println("HD menus: falling back to original parchment. " + e);
                unavailable = true;
                return false;
            }
        }
        if (start >= vertexCount) return false;
        if (start > 0) {
            model.skip();
            return true;
        }
        model.setObj(quads);
        // Depth-write once across the full menu background.
        model.vertices(0, 4).texture(sheet).translucency(null);
        return true;
    }
}
