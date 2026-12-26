package seraphim.pixel;

import java.nio.ByteBuffer;
import java.nio.IntBuffer;

/** Compacts a nearest-filtered field layer in place, retaining straight RGBA. */
final class Cutout {
    private Cutout() {}

    static void compact(ByteBuffer rgba, int width, int height, int[] rect) {
        // Standard.fsh only discards transparent BLACK. Preserve nonzero RGB even at alpha zero.
        IntBuffer pixels = rgba.asIntBuffer();
        int[] row = new int[width];
        int left = width, right = 0, top = height, bottom = 0;
        for(int y = 0; y < height; y++) {
            pixels.get(row);
            int x = 0;
            while(x < width && row[x] == 0) x++;
            if(x == width) continue;
            left = Math.min(left, x);
            x = width;
            while(row[x - 1] == 0) x--;
            right = Math.max(right, x);
            top = Math.min(top, y);
            bottom = y + 1;
        }
        if(right == 0) {
            left = top = 0;
            right = bottom = 1;
        } else {
            // Keep a transparent guard texel on each trimmed edge.
            left = Math.max(0, left - 1);
            top = Math.max(0, top - 1);
            right = Math.min(width, right + 1);
            bottom = Math.min(height, bottom + 1);
        }
        int w = right - left, h = bottom - top;
        if(w != width || top != 0) {
            IntBuffer dest = rgba.asIntBuffer();
            for(int y = top; y < bottom; y++) {
                pixels.position(y * width + left);
                pixels.get(row, 0, w);
                dest.put(row, 0, w);
            }
        }
        rgba.limit(w * h * 4);
        rect[0] = left;
        rect[1] = top;
        rect[2] = width;
        rect[3] = height;
        rect[4] = w;
        rect[5] = h;
    }
}
