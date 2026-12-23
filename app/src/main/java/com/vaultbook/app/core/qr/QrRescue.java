package com.vaultbook.app.core.qr;

/**
 * Last-resort tile search for a small QR in a big photo (1.0.37, TEST4).
 *
 * A 220 px QR in a 4000x3000 photo is ~110 px after the image-pick load
 * (ImageSample.MAX_SIDE 2400 -> sample 2 -> 2000x1500). When the regular
 * QrFastDecode passes miss it (usually a failing full-frame finder pass or a
 * centre-crop that cuts the code), copy overlapping 1000 px tiles at the
 * loaded image's own resolution, centre tile first, native zxing-cpp first.
 * Tiles only run after every cheaper stage, inside whatever time is left of
 * the 1 s image budget, so normal images never pay for them.
 *
 * Pure math + decode; no Android classes.
 */
public final class QrRescue {
    private QrRescue() {}

    /** Tile long edge limit. 1000 px keeps per-tile decode in the tens of ms;
     * offsets at 0, half and end give 50% overlap, so any QR up to ~half a
     * tile edge is covered whole by at least one tile. */
    public static final int TILE_EDGE = 1000;

    /** Centre-first tiles {x0,y0,w,h}; empty when the image fits one tile. */
    public static int[][] tiles(int width, int height) {
        if (width <= 0 || height <= 0) return new int[0][];
        int tw = Math.min(width, TILE_EDGE), th = Math.min(height, TILE_EDGE);
        if (tw >= width && th >= height) return new int[0][];
        int[] xs = offsets(width, tw);
        int[] ys = offsets(height, th);
        int[][] out = new int[xs.length * ys.length][];
        int n = 0, cx = (width - tw) / 2, cy = (height - th) / 2;
        out[n++] = new int[]{cx, cy, tw, th};
        for (int y : ys) {
            for (int x : xs) {
                if (x == cx && y == cy) continue;
                out[n++] = new int[]{x, y, tw, th};
            }
        }
        int[][] trimmed = new int[n][];
        System.arraycopy(out, 0, trimmed, 0, n);
        return trimmed;
    }

    private static int[] offsets(int size, int tile) {
        int end = Math.max(0, size - tile);
        if (end == 0) return new int[]{0};
        int mid = end / 2;
        return mid == 0 ? new int[]{0, end} : new int[]{0, mid, end};
    }

    /** Search tiles centre-first. Each tile gets half of the time still
     * left (the last gets all of it): the centre tile is by far the most
     * likely hit (guide-framed / centred QR; measured 19-88 ms alone for
     * TEST2/TEST4), and the old equal share gave it only 1/9 of a short
     * rescue slice, starving exactly the tile that would have succeeded.
     * Appends "stage=rescue-tile[i]" to diag on success. */
    public static String decode(QrDecoder.Image img, long deadlineNanos, StringBuilder diag) {
        if (img == null || img.argb == null) return null;
        int[][] ts = tiles(img.width, img.height);
        for (int i = 0; i < ts.length; i++) {
            long now = System.nanoTime();
            if (now >= deadlineNanos) return null;
            long end = i == ts.length - 1 ? deadlineNanos
                    : now + (deadlineNanos - now) / 2;
            String r = tile(img, ts[i], end);
            if (r != null) {
                if (diag != null) diag.append("stage=rescue-tile[").append(i).append("];");
                return r;
            }
        }
        return null;
    }

    /** Copy the tile, try native zxing-cpp on its luminance, then the
     * decoder on plain grayscale, adaptive threshold and Otsu. Measured on
     * a 1000 px tile from a 2000 px load (TEST4-like, uneven light):
     * grayscale 8-89 ms and succeeds; Otsu spent 3.8-6.4 s and failed
     * (the tile keeps a bright uneven background), so Otsu is last. */
    static String tile(QrDecoder.Image img, int[] box, long deadlineNanos) {
        int x0 = box[0], y0 = box[1], cw = box[2], ch = box[3];
        int[] px = new int[cw * ch];
        for (int y = 0; y < ch; y++) {
            if ((y & 0x3f) == 0 && System.nanoTime() >= deadlineNanos) return null;
            System.arraycopy(img.argb, (y0 + y) * img.width + x0, px, y * cw, cw);
        }
        QrDecoder.Image t = new QrDecoder.Image(cw, ch, px);
        int[] lum = QrFastDecode.luminance(t, deadlineNanos);
        if (lum == null) return null;
        String r = ZxingCppDecoder.decodeLuminance(lum, cw, ch);
        if (r != null) return r;
        // Grayscale is the measured primary path (centre tile ~200 ms cold,
        // ~22 ms warm); give it most of the tile share and slice the
        // adaptive/Otsu fallbacks into what is left.
        long now = System.nanoTime();
        if (now >= deadlineNanos) return null;
        r = QrDecoder.decode(grey(t, lum), now + (deadlineNanos - now) * 17 / 20);
        if (r != null) return r;
        now = System.nanoTime();
        if (now >= deadlineNanos) return null;
        QrDecoder.Image ad = QrDecoder.binarizeAdaptive(t, lum,
                now + (deadlineNanos - now) * 7 / 10);
        if (ad != null) {
            r = QrDecoder.decode(ad, now + (deadlineNanos - now) * 7 / 10);
            if (r != null) return r;
        }
        if (System.nanoTime() >= deadlineNanos) return null;
        QrDecoder.Image o = QrFastDecode.otsu(t, lum, deadlineNanos);
        return o == null ? null : QrDecoder.decode(o, deadlineNanos);
    }

    private static QrDecoder.Image grey(QrDecoder.Image src, int[] lum) {
        int[] px = new int[lum.length];
        for (int i = 0; i < px.length; i++) px[i] = 0xFF000000 | lum[i] << 16 | lum[i] << 8 | lum[i];
        return new QrDecoder.Image(src.width, src.height, px);
    }
}
