package com.vaultbook.app.core;

import java.util.Arrays;

/**
 * Turns a photo into a clean, high-contrast "scanner" look: illumination
 * flattened, background pushed to white, ink pushed to black, plus an optional
 * auto-crop. Tuned for two cases:
 *
 *  1. a hand-held photo of a printed sheet (recovery codes, backup key, ID card);
 *  2. a hand-held photo of a SCREEN (e.g. a 2FA backup-codes dialog in a browser).
 *
 * Screens break a paper pipeline: the panel's backlight beats with the camera
 * shutter and produces horizontal banding, while the text has little contrast
 * against the panel. Step 0 detects that banding and divides it out. Step 1
 * clips 0.5% at each end of the histogram before stretching to 0..255, and
 * step 2 bins each pixel against the local mean of a 1/8-page window (longest
 * edge 640) with a 15% bias. Output is strictly black or white, so faint
 * text is not washed out by grey edge ramps or a single bright speck.
 *
 * Kept dependency-free (plain int[] ARGB) so it can be unit-tested on the JVM.
 */
public final class ScanFx {
    private ScanFx() {}

    private static final int FIELD_MAX_EDGE = 640;
    private static final float CLIP_FRACTION = 0.005f;
    private static final float BRADLEY_BIAS = 0.15f;

    /** A crop rectangle in image pixels, edges inclusive. */
    public static final class Rect {
        public final int left, top, right, bottom;
        public Rect(int left, int top, int right, int bottom) {
            this.left = left; this.top = top; this.right = right; this.bottom = bottom;
        }
        public int width() { return right - left + 1; }
        public int height() { return bottom - top + 1; }
        public boolean isEmpty() { return right < left || bottom < top; }
        /** Clamp inside the image, keeping the top-left corner fixed. */
        public Rect clampInside(int w, int h) {
            int l = clampInt(left, 0, w - 1), t = clampInt(top, 0, h - 1);
            return new Rect(l, t, clampInt(right, l, w - 1), clampInt(bottom, t, h - 1));
        }
        public String toString() { return left + "," + top + ".." + right + "," + bottom; }
    }

    public static final class Result {
        public final int[] argb;
        public final int width;
        public final int height;
        public final boolean cropped;
        /** Detected content box in SOURCE pixels (before any crop), or null. */
        public final Rect contentBox;
        /** Source region actually used for {@link #argb}: manual or auto crop, else null. */
        public final Rect appliedCrop;
        /** Whole-photo banding score used for the descreen decision. */
        public final float screenScore;
        /** True when the whole-photo decision selected the descreen path. */
        public final boolean descreened;

        Result(int[] argb, int width, int height, boolean cropped, Rect contentBox,
               Rect appliedCrop, float screenScore, boolean descreened) {
            this.argb = argb; this.width = width; this.height = height; this.cropped = cropped;
            this.contentBox = contentBox; this.appliedCrop = appliedCrop;
            this.screenScore = screenScore; this.descreened = descreened;
        }
    }

    /** Banding score at or above this mark switches on the descreen step. */
    public static final float SCREEN_THRESHOLD = 0.018f;

    /** Screen decision measured on a whole photo, reusable for every crop/re-process. */
    public static final class ScreenDecision {
        public final float score;
        public final boolean screen;
        private ScreenDecision(float score) {
            this.score = score;
            this.screen = score >= SCREEN_THRESHOLD;
        }
    }

    /** Measure banding once on the whole image, before any crop is applied. */
    public static ScreenDecision detectScreen(int[] argb, int width, int height) {
        validate(argb, width, height);
        Background bg = analyzeBackground(gray(argb, width, height),
                raw(argb, width, height), width, height);
        return new ScreenDecision(bg.score);
    }

    /** Default pipeline: descreen when needed, adaptive B&W threshold, auto-crop. */
    public static Result process(int[] argb, int width, int height) {
        return process(argb, width, height, 0.18f, true, true);
    }

    /**
     * @param contrast  0..1, higher = more aggressive ink/paper separation
     * @param soften    keep a little grey on glyph edges so small text stays readable
     * @param autoCrop  crop to the detected content box (with a white margin)
     */
    public static Result process(int[] argb, int width, int height,
                                 float contrast, boolean soften, boolean autoCrop) {
        return enhance(argb, width, height, contrast, soften, autoCrop, null);
    }

    /**
     * Full pipeline. {@code crop} (source pixels, null = whole image) is applied
     * BEFORE enhancement, so a manual crop never sees neighbouring content and
     * the auto-crop never overrides it.
     */
    public static Result enhance(int[] argb, int width, int height,
                                 float contrast, boolean soften, boolean autoCrop, Rect crop) {
        return enhance(argb, width, height, contrast, soften, autoCrop, crop, null);
    }

    /**
     * Same pipeline, but with a screen decision already measured on the whole
     * photo. Cropping, rotating and tuning then keep that decision instead of
     * re-detecting banding in each cropped region.
     */
    public static Result enhance(int[] argb, int width, int height,
                                 float contrast, boolean soften, boolean autoCrop, Rect crop,
                                 ScreenDecision decision) {
        validate(argb, width, height);

        Rect manual = crop == null ? null : crop.clampInside(width, height);
        int x0 = manual == null ? 0 : manual.left, y0 = manual == null ? 0 : manual.top;
        int w = manual == null ? width : manual.width();
        int h = manual == null ? height : manual.height();
        int[] px = argb;
        if (manual != null) {
            px = new int[w * h];
            for (int y = 0; y < h; y++) {
                System.arraycopy(argb, (y0 + y) * width + x0, px, y * w, w);
            }
        }

        int[] gray = gray(px, w, h);

        // 0) Screen photos: use the whole-photo decision when supplied; the
        //    background field itself is still needed to flatten this region.
        Background bg = analyzeBackground(gray, decision == null ? raw(px, w, h) : null, w, h);
        ScreenDecision effective = decision == null ? new ScreenDecision(bg.score) : decision;
        float score = effective.score;
        boolean screen = effective.screen;
        int[] src = screen ? descreen(gray, w, h, bg) : gray;

        // 1) Percentile auto-levels: one dust speck or highlight cannot pin the range.
        int[] flat = autoLevels(src);

        // 2) Bradley-Roth: compare against the local mean, evaluated on a
        //    downscaled field and sampled back up (OpenScan's approach).
        int[] mean = localMeanField(flat, w, h);
        float level = contrast < 0 ? 0 : contrast > 1 ? 1 : contrast;
        float bias = Math.max(0.08f, Math.min(0.25f,
                BRADLEY_BIAS + (level - 0.18f) * 0.15f + (soften ? 0f : 0.02f)));
        int[] bin = new int[flat.length];
        for (int i = 0; i < bin.length; i++) {
            bin[i] = flat[i] < mean[i] * (1f - bias) ? 0 : 255;
        }

        // 3) Pure binary output: the "soften" control only nudges the ink bias,
        //    so it still affects thin strokes without reintroducing grey.
        int[] out = new int[bin.length];
        for (int i = 0; i < out.length; i++) {
            int v = bin[i];
            out[i] = 0xFF000000 | (v << 16) | (v << 8) | v;
        }

        // The detected box is reported in source pixels whatever we crop to.
        Rect detected = null;
        int[] box = contentBox(bin, w, h);
        if (box != null) detected = new Rect(box[0] + x0, box[1] + y0, box[2] + x0, box[3] + y0);

        if (manual != null)
            return new Result(out, w, h, false, detected, manual, score, screen);
        if (!autoCrop || detected == null)
            return new Result(out, w, h, false, detected, null, score, screen);

        int pad = Math.max(8, Math.min(w, h) / 40);
        int cx0 = Math.max(0, detected.left - pad), cy0 = Math.max(0, detected.top - pad);
        int cx1 = Math.min(w - 1, detected.right + pad), cy1 = Math.min(h - 1, detected.bottom + pad);
        int cw = cx1 - cx0 + 1, ch = cy1 - cy0 + 1;
        // Bail out when the detected box is nearly the whole frame (no useful crop).
        if (cw > w * 0.97f && ch > h * 0.97f) return new Result(out, w, h, false, detected, null, score, screen);
        if (cw < w / 4 || ch < h / 4) return new Result(out, w, h, false, detected, null, score, screen);
        int[] crop2 = new int[cw * ch];
        for (int y = 0; y < ch; y++) {
            System.arraycopy(out, (cy0 + y) * w + cx0, crop2, y * cw, cw);
        }
        Rect applied = new Rect(cx0, cy0, cx1, cy1);
        return new Result(crop2, cw, ch, true, detected, applied, score, screen);
    }

    private static void validate(int[] argb, int width, int height) {
        if (argb == null || width <= 0 || height <= 0 || argb.length < width * height)
            throw new IllegalArgumentException("invalid image");
    }

    /** Row-wise 90th-percentile background, its median across tiles and the banding score. */
    private static final class Background {
        final int tiles;
        final int[] tileP90;
        final float[] rowMedian;
        final float score;
        Background(int tiles, int[] tileP90, float[] rowMedian, float score) {
            this.tiles = tiles; this.tileP90 = tileP90; this.rowMedian = rowMedian; this.score = score;
        }
    }

    private static final int BG_TILE = 64;

    private static Background analyzeBackground(int[] gray, int[] raw, int w, int h) {
        int tiles = (w + BG_TILE - 1) / BG_TILE;
        int[] tileP90 = new int[h * tiles];
        int[] hist = new int[256];
        for (int tile = 0; tile < tiles; tile++) {
            int xs = tile * BG_TILE, xe = Math.min(w, xs + BG_TILE);
            int target = (int) Math.ceil(0.90 * (xe - xs));
            for (int y = 0; y < h; y++) {
                Arrays.fill(hist, 0);
                int base = y * w;
                for (int x = xs; x < xe; x++) hist[clampVal(gray[base + x])]++;
                int cum = 0, p90 = 255;
                for (int v = 0; v < 256; v++) {
                    cum += hist[v];
                    if (cum >= target) { p90 = v; break; }
                }
                tileP90[y * tiles + tile] = p90;
            }
        }
        float[] profile = new float[h];
        int[] values = new int[tiles];
        for (int y = 0; y < h; y++) {
            System.arraycopy(tileP90, y * tiles, values, 0, tiles);
            Arrays.sort(values);
            profile[y] = (tiles & 1) == 1 ? values[tiles / 2]
                    : (values[tiles / 2 - 1] + values[tiles / 2]) * 0.5f;
        }
        float score = 0f;
        if (raw != null) {
            float banding = bandingScore(profile);
            float stripe = fineStripeScore(raw, w, h);
            float periodic = periodicScore(profile);
            score = Math.max(banding, Math.max(stripe * 0.03f, periodic * 0.025f));
        }
        return new Background(tiles, tileP90, profile, score);
    }

    /** Periodicity of adjacent-row jumps in bright pixels: real screen moire
     *  survives where gamma-compressed row percentiles flatten it, while paper
     *  noise has no such rhythm. */
    private static float fineStripeScore(int[] raw, int w, int h) {
        if (h < 32) return 0f;
        float[] jumps = new float[h - 1];
        for (int y = 0; y + 1 < h; y++) {
            long sum = 0, count = 0;
            int row = y * w, next = row + w;
            for (int x = 0; x < w; x++) {
                int a = raw[row + x], b = raw[next + x];
                if (a < 150 || b < 150) continue;
                sum += Math.abs(a - b);
                count++;
            }
            jumps[y] = count == 0 ? 0f : sum / (float) count;
        }
        return autocorrelation(jumps, 3, 15);
    }

    /** Best normalised autocorrelation over the given lag range. */
    private static float autocorrelation(float[] values, int minLag, int maxLag) {
        float mean = 0f;
        for (float v : values) mean += v;
        mean /= values.length;
        float best = 0f;
        for (int lag = minLag; lag <= maxLag && lag < values.length / 4; lag++) {
            float numerator = 0f, energy = 0f;
            for (int i = 0; i + lag < values.length; i++) {
                float a = values[i] - mean, b = values[i + lag] - mean;
                numerator += a * b;
                energy += a * a;
            }
            if (energy > 1f) best = Math.max(best, numerator / energy);
        }
        return best;
    }

    /** Autocorrelation of the detrended row background over moire periods. */
    private static float periodicScore(float[] profile) {
        int n = profile.length;
        if (n < 32) return 0f;
        float[] trend = blur1(profile, 16);
        float[] detrended = new float[n];
        float mean = 0f;
        for (int i = 0; i < n; i++) {
            detrended[i] = profile[i] - trend[i];
            mean += detrended[i];
        }
        mean /= n;
        float best = 0f;
        for (int lag = 3; lag <= 16 && lag < n / 4; lag++) {
            float numerator = 0f, energy = 0f;
            for (int i = 0; i + lag < n; i++) {
                float a = detrended[i] - mean, b = detrended[i + lag] - mean;
                numerator += a * b;
                energy += a * a;
            }
            if (energy > 1f) best = Math.max(best, numerator / energy);
        }
        return best;
    }

    /** Linear luminance, used only for screen detection (gamma hides fine bands). */
    private static int[] raw(int[] argb, int w, int h) {
        int[] out = new int[w * h];
        for (int i = 0; i < out.length; i++) {
            int p = argb[i];
            out[i] = (((p >> 16) & 0xFF) * 77 + ((p >> 8) & 0xFF) * 150 + (p & 0xFF) * 29) >> 8;
        }
        return out;
    }

    /** Histogram bounds at 0.5%/99.5%, stretched onto 0..255. */
    public static int[] autoLevels(int[] src) {
        int[] hist = new int[256];
        for (int v : src) hist[clampVal(v)]++;
        int target = (int) (src.length * CLIP_FRACTION), seen = 0;
        int low = 0, high = 255;
        for (int v = 0; v < 256; v++) {
            seen += hist[v];
            if (seen > target) { low = v; break; }
        }
        seen = 0;
        for (int v = 255; v >= 0; v--) {
            seen += hist[v];
            if (seen > target) { high = v; break; }
        }
        int[] out = new int[src.length];
        if (high <= low) {
            Arrays.fill(out, 255);
            return out;
        }
        for (int i = 0; i < src.length; i++) {
            out[i] = clampVal((src[i] - low) * 255f / (high - low));
        }
        return out;
    }

    /** Box-blurred local mean on a downscaled field, sampled back at full size. */
    static int[] localMeanField(int[] src, int w, int h) {
        int longest = Math.max(w, h);
        int fw = w, fh = h;
        int[] small = src;
        if (longest > FIELD_MAX_EDGE) {
            float scale = FIELD_MAX_EDGE / (float) longest;
            fw = Math.max(1, Math.round(w * scale));
            fh = Math.max(1, Math.round(h * scale));
            small = new int[fw * fh];
            for (int y = 0; y < fh; y++) {
                int y0 = y * h / fh, y1 = Math.max(y0 + 1, (y + 1) * h / fh);
                for (int x = 0; x < fw; x++) {
                    int x0 = x * w / fw, x1 = Math.max(x0 + 1, (x + 1) * w / fw);
                    int sum = 0, count = 0;
                    for (int sy = y0; sy < y1; sy++) {
                        int base = sy * w;
                        for (int sx = x0; sx < x1; sx++) { sum += src[base + sx]; count++; }
                    }
                    small[y * fw + x] = sum / Math.max(1, count);
                }
            }
        }
        int radius = Math.max(2, fw / 16);
        int[] blurred = boxBlur(small, fw, fh, radius);
        int[] mean = new int[w * h];
        for (int y = 0; y < h; y++) {
            int my = Math.min(fh - 1, y * fh / h) * fw;
            int row = y * w;
            for (int x = 0; x < w; x++) mean[row + x] = blurred[my + Math.min(fw - 1, x * fw / w)];
        }
        return mean;
    }


    /**
     * A photo of a screen has a row background that wiggles: short-period beats
     * (moire lines) and longer-period backlight bands. A printed sheet's row
     * background is smooth even when it holds dense text. Compare the high-pass
     * (second difference) and the low-pass (detrended standard deviation)
     * components of that profile against its mean; take the larger.
     */
    private static float bandingScore(float[] profile) {
        int h = profile.length;
        if (h < 4) return 0f;
        float mean = 0f;
        for (float v : profile) mean += v;
        mean = Math.max(1f, mean / h);
        float hf = 0f;
        for (int y = 1; y < h - 1; y++)
            hf += Math.abs(profile[y - 1] - 2f * profile[y] + profile[y + 1]);
        hf /= h - 2;
        float[] trend = blur1(profile, 16);
        float variance = 0f;
        for (int y = 0; y < h; y++) {
            float d = profile[y] - trend[y];
            variance += d * d;
        }
        return Math.max(hf, (float) Math.sqrt(variance / h)) / mean;
    }

    private static float[] blur1(float[] src, int r) {
        int n = src.length;
        float[] prefix = new float[n + 1];
        for (int i = 0; i < n; i++) prefix[i + 1] = prefix[i] + src[i];
        float[] out = new float[n];
        for (int i = 0; i < n; i++) {
            int lo = Math.max(0, i - r), hi = Math.min(n - 1, i + r);
            out[i] = (prefix[hi + 1] - prefix[lo]) / (hi - lo + 1);
        }
        return out;
    }

    /**
     * Divide out the row-periodic background. The 90th percentile per 64px tile
     * is the local "white" (text is dark and cannot pull it down). Tiles that
     * are too densely covered with text fall back to the row median. Bilinear
     * interpolation across tiles keeps band curvature without block seams; the
     * final grey stretch gives thin screen ink enough separation to threshold.
     */
    private static int[] descreen(int[] gray, int w, int h, Background bg) {
        float target = percentile(gray, 0.90f);
        int[] out = new int[w * h];
        for (int y = 0; y < h; y++) {
            float rowRef = bg.rowMedian[y] - 25f;
            int tileRow = y * bg.tiles;
            for (int x = 0; x < w; x++) {
                int tile = x / BG_TILE, next = Math.min(tile + 1, bg.tiles - 1);
                float frac = (x - tile * (float) BG_TILE) / BG_TILE;
                float b0 = Math.max(bg.tileP90[tileRow + tile], rowRef);
                float b1 = Math.max(bg.tileP90[tileRow + next], rowRef);
                float background = b0 + (b1 - b0) * frac;
                float norm = gray[y * w + x] * target / Math.max(8f, background);
                out[y * w + x] = clampVal(200f + (clampVal(norm) - 200f) * 3f);
            }
        }
        return out;
    }

    private static float percentile(int[] gray, float p) {
        int[] hist = new int[256];
        for (int v : gray) hist[clampVal(v)]++;
        int target = (int) Math.ceil(p * gray.length), cum = 0;
        for (int v = 0; v < 256; v++) {
            cum += hist[v];
            if (cum >= target) return v;
        }
        return 255;
    }

    /** Luminance with a mild gamma lift so dark ink doesn't clamp to 0 too early. */
    static int[] gray(int[] argb, int w, int h) {
        int[] g = new int[w * h];
        for (int i = 0; i < g.length; i++) {
            int p = argb[i];
            int r = (p >> 16) & 0xFF, gg = (p >> 8) & 0xFF, b = p & 0xFF;
            int y = (r * 77 + gg * 150 + b * 29) >> 8;
            g[i] = (int) Math.sqrt(y * 255f);
        }
        return g;
    }

    /** O(1)-per-pixel box blur using a summed-area table. */
    static int[] boxBlur(int[] src, int w, int h, int r) {
        long[] sum = new long[(w + 1) * (h + 1)];
        for (int y = 0; y < h; y++) {
            long row = 0;
            int base = y * w, sbase = (y + 1) * (w + 1);
            long[] prev = sum;
            for (int x = 0; x < w; x++) {
                row += src[base + x];
                sum[sbase + x + 1] = prev[sbase - (w + 1) + x + 1] + row;
            }
        }
        int[] out = new int[w * h];
        for (int y = 0; y < h; y++) {
            int y0 = Math.max(0, y - r), y1 = Math.min(h - 1, y + r);
            int rows = y1 - y0 + 1;
            int base = y * w;
            for (int x = 0; x < w; x++) {
                int x0 = Math.max(0, x - r), x1 = Math.min(w - 1, x + r);
                long a = sum[y0 * (w + 1) + x0];
                long b = sum[y0 * (w + 1) + x1 + 1];
                long c = sum[(y1 + 1) * (w + 1) + x0];
                long d = sum[(y1 + 1) * (w + 1) + x1 + 1];
                long total = d - b - c + a;
                int n = rows * (x1 - x0 + 1);
                out[base + x] = (int) (total / Math.max(1, n));
            }
        }
        return out;
    }

    /** Bounding box of ink (0) pixels, ignoring the outer 2% frame. Null when blank. */
    static int[] contentBox(int[] bin, int w, int h) {
        int mx = Math.max(2, w / 50), my = Math.max(2, h / 50);
        int x0 = w, y0 = h, x1 = -1, y1 = -1;
        long ink = 0;
        for (int y = my; y < h - my; y++) {
            int base = y * w;
            for (int x = mx; x < w - mx; x++) {
                if (bin[base + x] == 0) {
                    ink++;
                    if (x < x0) x0 = x;
                    if (x > x1) x1 = x;
                    if (y < y0) y0 = y;
                    if (y > y1) y1 = y;
                }
            }
        }
        // Too little ink (blank page) or far too much (a dark photo): don't crop.
        long area = (long) (w - 2 * mx) * (h - 2 * my);
        if (x1 < 0 || ink < area / 500 || ink > area / 2) return null;
        return new int[]{x0, y0, x1, y1};
    }

    private static int clampInt(int v, int lo, int hi) { return v < lo ? lo : v > hi ? hi : v; }
    private static int clampVal(int v) { return v < 0 ? 0 : v > 255 ? 255 : v; }
    private static int clampVal(float v) { return v < 0 ? 0 : v > 255 ? 255 : (int) v; }
}
