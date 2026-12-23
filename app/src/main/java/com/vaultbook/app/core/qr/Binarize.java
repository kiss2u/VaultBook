package com.vaultbook.app.core.qr;

/**
 * Local-threshold fallbacks for uneven lighting (1.0.34). Sauvola and Wolf use
 * an integral image plus an integral square image, so each window costs O(1).
 * Both return null on deadline or when the image is too large for two long
 * integral buffers; the caller then keeps using the cheaper variants.
 */
public final class Binarize {
    private static final double R = 128.0;
    private static final long MAX_PIXELS = 3_000_000L;

    private Binarize() {}

    public static QrDecoder.Image sauvola(QrDecoder.Image img, int[] lum, int radius,
                                          double k, long deadlineNanos) {
        if (!usable(img, lum)) return null;
        int w = img.width, h = img.height;
        long[] sum = new long[(w + 1) * (h + 1)];
        long[] sq = new long[sum.length];
        if (!integral(lum, w, h, sum, sq, deadlineNanos)) return null;
        int[] out = new int[w * h];
        for (int y = 0; y < h; y++) {
            if ((y & 0x3f) == 0 && System.nanoTime() >= deadlineNanos) return null;
            int y0 = Math.max(0, y - radius), y1 = Math.min(h - 1, y + radius);
            for (int x = 0; x < w; x++) {
                int x0 = Math.max(0, x - radius), x1 = Math.min(w - 1, x + radius);
                long count = (long) (x1 - x0 + 1) * (y1 - y0 + 1);
                double mean = window(sum, w, x0, y0, x1, y1) / (double) count;
                double var = window(sq, w, x0, y0, x1, y1) / (double) count - mean * mean;
                double std = Math.sqrt(var > 0 ? var : 0);
                double threshold = mean * (1.0 + k * (std / R - 1.0));
                out[y * w + x] = lum[y * w + x] <= threshold ? 0xFF000000 : 0xFFFFFFFF;
            }
        }
        return new QrDecoder.Image(w, h, out);
    }

    public static QrDecoder.Image wolf(QrDecoder.Image img, int[] lum, int radius,
                                       double k, long deadlineNanos) {
        if (!usable(img, lum)) return null;
        int w = img.width, h = img.height;
        int min = 255;
        for (int v : lum) if (v < min) min = v;
        long[] sum = new long[(w + 1) * (h + 1)];
        long[] sq = new long[sum.length];
        if (!integral(lum, w, h, sum, sq, deadlineNanos)) return null;
        int[] out = new int[w * h];
        for (int y = 0; y < h; y++) {
            if ((y & 0x3f) == 0 && System.nanoTime() >= deadlineNanos) return null;
            int y0 = Math.max(0, y - radius), y1 = Math.min(h - 1, y + radius);
            for (int x = 0; x < w; x++) {
                int x0 = Math.max(0, x - radius), x1 = Math.min(w - 1, x + radius);
                long count = (long) (x1 - x0 + 1) * (y1 - y0 + 1);
                double mean = window(sum, w, x0, y0, x1, y1) / (double) count;
                double var = window(sq, w, x0, y0, x1, y1) / (double) count - mean * mean;
                double std = Math.sqrt(var > 0 ? var : 0);
                double threshold = mean + k * (std / R - 1.0) * (mean - min);
                out[y * w + x] = lum[y * w + x] <= threshold ? 0xFF000000 : 0xFFFFFFFF;
            }
        }
        return new QrDecoder.Image(w, h, out);
    }

    private static boolean usable(QrDecoder.Image img, int[] lum) {
        return img != null && lum != null && img.width > 0 && img.height > 0
                && lum.length >= (long) img.width * img.height
                && (long) img.width * img.height <= MAX_PIXELS;
    }

    private static boolean integral(int[] lum, int w, int h, long[] sum, long[] sq,
                                    long deadlineNanos) {
        int stride = w + 1;
        for (int y = 0; y < h; y++) {
            if ((y & 0x3f) == 0 && System.nanoTime() >= deadlineNanos) return false;
            long rowSum = 0, rowSq = 0;
            int src = y * w, prev = y * stride, cur = (y + 1) * stride;
            for (int x = 0; x < w; x++) {
                int v = lum[src + x];
                rowSum += v;
                rowSq += (long) v * v;
                sum[cur + x + 1] = sum[prev + x + 1] + rowSum;
                sq[cur + x + 1] = sq[prev + x + 1] + rowSq;
            }
        }
        return true;
    }

    private static long window(long[] integral, int w, int x0, int y0, int x1, int y1) {
        int stride = w + 1;
        return integral[(y1 + 1) * stride + x1 + 1]
                - integral[y0 * stride + x1 + 1]
                - integral[(y1 + 1) * stride + x0]
                + integral[y0 * stride + x0];
    }
}
