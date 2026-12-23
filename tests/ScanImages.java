import java.util.Random;

/** Deterministic photos used by the 1.0.24 scan-conversion tests. */
public final class ScanImages {
    private ScanImages() {}

    private static final int[][] FONT = {
        {0x0E,0x11,0x13,0x15,0x19,0x11,0x0E},
        {0x04,0x0C,0x04,0x04,0x04,0x04,0x0E},
        {0x0E,0x11,0x01,0x02,0x04,0x08,0x1F},
        {0x1F,0x02,0x04,0x02,0x01,0x11,0x0E},
        {0x02,0x06,0x0A,0x12,0x1F,0x02,0x02},
        {0x1F,0x10,0x1E,0x01,0x01,0x11,0x0E},
        {0x06,0x08,0x10,0x1E,0x11,0x11,0x0E},
        {0x1F,0x11,0x01,0x02,0x04,0x04,0x04},
        {0x0E,0x11,0x11,0x0E,0x11,0x11,0x0E},
        {0x0E,0x11,0x11,0x0F,0x01,0x02,0x0C},
        {0x0E,0x11,0x11,0x1F,0x11,0x11,0x11},
        {0x1E,0x11,0x11,0x1E,0x11,0x11,0x1E},
        {0x0E,0x11,0x10,0x10,0x10,0x11,0x0E},
        {0x1E,0x11,0x11,0x11,0x11,0x11,0x1E},
        {0x1F,0x10,0x10,0x1E,0x10,0x10,0x1F},
        {0x1F,0x10,0x10,0x1E,0x10,0x10,0x10}
    };

    private static boolean glyph(int id, int gx, int gy) {
        return ((FONT[id & 15][gy] >> (4 - gx)) & 1) != 0;
    }

    private static int clamp(double v) { return (int) Math.max(0, Math.min(255, v)); }

    /** Fine subpixel striping plus strong row-periodic backlight beating, at 1200x1600. */
    public static int[] realisticScreen(int w, int h, boolean[] ink, boolean[] buttonInk) {
        int[] img = new int[w * h];
        Random rnd = new Random(1024);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                double warp = y + 0.08 * x + 2.5 * Math.sin(x / 150.0);
                double fine = 22 * Math.sin(2 * Math.PI * warp / 6.4);
                double slow = 13 * Math.sin(2 * Math.PI * (y + 0.04 * x) / 62.0);
                double tilt = 14.0 * (x / (double) w) - 10.0 * (y / (double) h)
                        + 9 * Math.sin((x + 0.4 * y) / 420.0);
                double base = 228 + fine + slow + tilt + rnd.nextGaussian() * 3;
                if (x > 180 && x < 1020 && y > 170 && y < 1330) base += 8;
                double phase = 2 * Math.PI * x / 3.0;
                int r = clamp(base + 9 * Math.sin(phase));
                int g = clamp(base + 9 * Math.sin(phase + 2 * Math.PI / 3));
                int b = clamp(base + 9 * Math.sin(phase + 4 * Math.PI / 3));
                img[y * w + x] = 0xFF000000 | (r << 16) | (g << 8) | b;
            }
        }
        for (int row = 0; row < 6; row++) {
            for (int col = 0; col < 2; col++) {
                int x0 = 265 + col * 340, y0 = 330 + row * 105;
                for (int ch = 0; ch < 9; ch++) {
                    int id = (row * 5 + col * 3 + ch * 7) & 15;
                    drawGlyph(img, w, ink, x0 + ch * 14, y0, id, 2, 150);
                }
            }
        }
        for (int y = 1130; y < 1215; y++) {
            for (int x = 395; x < 805; x++) {
                img[y * w + x] = 0xFF001E50;
            }
        }
        for (int ch = 0; ch < 27; ch++) {
            int x0 = 420 + ch * 14, id = (ch * 3 + 4) & 15;
            drawGlyph(img, w, buttonInk, x0, 1162, id, 2, 250);
        }
        return img;
    }

    /** Printed sheet with a strong illumination gradient and a soft corner shadow. */
    public static int[] printedPaper(int w, int h, boolean[] ink) {
        int[] img = new int[w * h];
        Random rnd = new Random(71);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                double shade = 238 - 78.0 * x / w - 30.0 * Math.exp(-Math.hypot(x - w, y - h) / 320.0);
                int v = clamp(shade + rnd.nextGaussian() * 4);
                img[y * w + x] = 0xFF000000 | (v << 16) | (v << 8) | v;
            }
        }
        for (int row = 0; row < 6; row++) {
            for (int col = 0; col < 2; col++) {
                int x0 = 265 + col * 340, y0 = 330 + row * 105;
                for (int ch = 0; ch < 9; ch++) {
                    int id = (row * 5 + col * 3 + ch * 7) & 15;
                    drawGlyph(img, w, ink, x0 + ch * 14, y0, id, 2, 32);
                }
            }
        }
        return img;
    }

    private static void drawGlyph(int[] img, int w, boolean[] mask, int x0, int y0,
                                  int id, int scale, int value) {
        for (int gy = 0; gy < 7; gy++) {
            for (int gx = 0; gx < 5; gx++) {
                if (!glyph(id, gx, gy)) continue;
                for (int sy = 0; sy < scale; sy++) {
                    for (int sx = 0; sx < scale; sx++) {
                        int x = x0 + gx * scale + sx, y = y0 + gy * scale + sy;
                        img[y * w + x] = 0xFF000000 | (value << 16) | (value << 8) | value;
                        if (mask != null) mask[y * w + x] = true;
                    }
                }
            }
        }
    }
}
