package com.vaultbook.app.core.qr;

/**
 * QR decoder for clean digital images (screenshots / saved QR pictures).
 * Locates the symbol via its three finder patterns, samples the module grid,
 * undoes masking, de-interleaves blocks, corrects errors with Reed-Solomon and
 * parses the byte-mode payload. Rotation and a quiet zone are tolerated.
 * decode() tries all four rotations (0/90/180/270) so a QR decodes at any
 * orientation, and the finder-triangle selection requires the three finders
 * to share one module size, so a data-region ring cannot out-score a true
 * finder (1.0.13 fix for Joe's QR failing at some rotations).
 */
public final class QrDecoder {
    private QrDecoder() {}

    public static final class Image {
        public final int width;
        public final int height;
        public final int[] argb; // row-major

        public Image(int width, int height, int[] argb) {
            this.width = width; this.height = height; this.argb = argb;
        }

        public boolean dark(int x, int y) {
            if (x < 0 || y < 0 || x >= width || y >= height) return false;
            int p = argb[y * width + x];
            int r = (p >> 16) & 0xff, g = (p >> 8) & 0xff, b = p & 0xff;
            int lum = (r * 30 + g * 59 + b * 11) / 100;
            return lum < 128;
        }
    }

    public static String decode(Image img) { return decode(img, null, Long.MAX_VALUE); }

    public static String decode(Image img, StringBuilder diag) {
        return decode(img, diag, Long.MAX_VALUE);
    }

    /** Deadline overload (absolute System.nanoTime value). Stops between
     * rotations/mirrors once the budget is spent. */
    public static String decode(Image img, long deadlineNanos) {
        return decode(img, null, deadlineNanos);
    }

    public static String decode(Image img, StringBuilder diag, long deadlineNanos) {
        // A QR code has no up/down: try all four rotations so a capture taken
        // at any orientation decodes. (The finder-permutation logic already
        // tolerates rotation, but an explicit retry covers cases where finder
        // detection itself is orientation-sensitive, e.g. a data-region ring
        // out-scoring a true finder at one rotation.)
        Image cur = img;
        for (int rot = 0; rot < 4; rot++) {
            if (expired(deadlineNanos)) return null;
            String r = decodeOnce(cur, diag, deadlineNanos);
            if (r != null) return r;
            cur = rotate90(cur);
        }
        // Retry with mirrored copies to survive orientation edge cases.
        for (int mode = 1; mode <= 3; mode++) {
            if (expired(deadlineNanos)) return null;
            Image m = transform(img, mode);
            String rr = decodeOnce(m, diag, deadlineNanos);
            if (rr != null) return rr;
        }
        return null;
    }

    /** Try-harder for photos of screens (moire, glare, low contrast):
     * contrast stretch, several binarization thresholds and inverted
     * polarity, each through the normal rotation-tolerant decode. */
    public static String decodeTryHarder(Image img) {
        return decodeTryHarder(img, Long.MAX_VALUE);
    }

    /** Budgeted try-harder: stops between binarization variants and inside
     * decode() once the deadline (absolute System.nanoTime) passes. */
    public static String decodeTryHarder(Image img, long deadlineNanos) {
        if (img == null || img.argb == null) return null;
        if (expired(deadlineNanos)) return null;
        String r = decode(img, deadlineNanos);
        if (r != null) return r;
        int[] lum = new int[img.argb.length];
        int lo = 255, hi = 0;
        for (int i = 0; i < lum.length; i++) {
            if ((i & 0x3fff) == 0 && expired(deadlineNanos)) return null;
            int p = img.argb[i];
            int v = (((p >> 16) & 0xff) * 30 + ((p >> 8) & 0xff) * 59 + (p & 0xff) * 11) / 100;
            lum[i] = v;
            if (v < lo) lo = v;
            if (v > hi) hi = v;
        }
        // Contrast-stretched grayscale.
        if (hi > lo) {
            int[] px = new int[lum.length];
            for (int i = 0; i < lum.length; i++) {
                if ((i & 0x3fff) == 0 && expired(deadlineNanos)) return null;
                int v = (lum[i] - lo) * 255 / (hi - lo);
                px[i] = 0xFF000000 | (v << 16) | (v << 8) | v;
            }
            if (expired(deadlineNanos)) return null;
            r = decode(new Image(img.width, img.height, px), deadlineNanos);
            if (r != null) return r;
        }
        // Document-scan style black/white layer (Joe's suggestion): adaptive
        // local threshold first (kills moire/uneven screen light), then
        // global Otsu, then fixed thresholds.
        if (expired(deadlineNanos)) return null;
        Image ad = binarizeAdaptive(img, lum, deadlineNanos);
        if (ad == null) return null;
        r = decode(ad, deadlineNanos);
        if (r != null) return r;
        if (expired(deadlineNanos)) return null;
        r = decode(binarizeOtsu(img, lum), deadlineNanos);
        if (r != null) return r;
        // Hard binarization at several thresholds, both polarities.
        int[] thresholds = {80, 110, 140, 170};
        for (int thr : thresholds) {
            for (int invert = 0; invert < 2; invert++) {
                if (expired(deadlineNanos)) return null;
                int[] px = new int[lum.length];
                for (int i = 0; i < lum.length; i++) {
                    if ((i & 0x3fff) == 0 && expired(deadlineNanos)) return null;
                    boolean dark = lum[i] < thr;
                    if (invert == 1) dark = !dark;
                    px[i] = dark ? 0xFF000000 : 0xFFFFFFFF;
                }
                r = decode(new Image(img.width, img.height, px), deadlineNanos);
                if (r != null) return r;
            }
        }
        return null;
    }

    static boolean expired(long deadlineNanos) {
        return deadlineNanos != Long.MAX_VALUE && System.nanoTime() >= deadlineNanos;
    }

    /** Adaptive threshold via integral image: a pixel is black when it is
     * meaningfully darker than its neighbourhood mean. */
    static Image binarizeAdaptive(Image img, int[] lum) {
        return binarizeAdaptive(img, lum, Long.MAX_VALUE);
    }

    /** Deadline overload (1.0.37): returns null once the deadline passes,
     * so a 1 Mpx integral-image pass cannot overrun a tile/phase slice. */
    static Image binarizeAdaptive(Image img, int[] lum, long deadlineNanos) {
        int w = img.width, h = img.height;
        long[] integral = new long[(w + 1) * (h + 1)];
        for (int y = 0; y < h; y++) {
            if ((y & 0x3f) == 0 && expired(deadlineNanos)) return null;
            long rowSum = 0;
            for (int x = 0; x < w; x++) {
                rowSum += lum[y * w + x];
                integral[(y + 1) * (w + 1) + x + 1] =
                        integral[y * (w + 1) + x + 1] + rowSum;
            }
        }
        int radius = Math.max(8, Math.min(w, h) / 16);
        int[] px = new int[w * h];
        for (int y = 0; y < h; y++) {
            if ((y & 0x3f) == 0 && expired(deadlineNanos)) return null;
            int y0 = Math.max(0, y - radius), y1 = Math.min(h, y + radius + 1);
            for (int x = 0; x < w; x++) {
                int x0 = Math.max(0, x - radius), x1 = Math.min(w, x + radius + 1);
                long sum = integral[y1 * (w + 1) + x1] - integral[y0 * (w + 1) + x1]
                        - integral[y1 * (w + 1) + x0] + integral[y0 * (w + 1) + x0];
                long count = (long) (x1 - x0) * (y1 - y0);
                boolean dark = lum[y * w + x] * count < sum * 92 / 100;
                px[y * w + x] = dark ? 0xFF000000 : 0xFFFFFFFF;
            }
        }
        return new Image(w, h, px);
    }

    /** Global Otsu threshold binarization. */
    static Image binarizeOtsu(Image img, int[] lum) {
        int[] hist = new int[256];
        for (int v : lum) hist[v]++;
        long total = lum.length, sumAll = 0;
        for (int i = 0; i < 256; i++) sumAll += (long) i * hist[i];
        long sumBg = 0, weightBg = 0;
        double best = -1;
        int thr = 128;
        for (int i = 0; i < 256; i++) {
            weightBg += hist[i];
            if (weightBg == 0) continue;
            long weightFg = total - weightBg;
            if (weightFg == 0) break;
            sumBg += (long) i * hist[i];
            double meanBg = (double) sumBg / weightBg;
            double meanFg = (double) (sumAll - sumBg) / weightFg;
            double between = (double) weightBg * weightFg * (meanBg - meanFg) * (meanBg - meanFg);
            if (between > best) { best = between; thr = i; }
        }
        int[] px = new int[lum.length];
        for (int i = 0; i < lum.length; i++) {
            px[i] = lum[i] <= thr ? 0xFF000000 : 0xFFFFFFFF;
        }
        return new Image(img.width, img.height, px);
    }

    /** Rotates the image 90 degrees clockwise (works for non-square images). */
    private static Image rotate90(Image img) {
        int w = img.width, h = img.height;
        int[] out = new int[w * h];
        for (int y = 0; y < h; y++)
            for (int x = 0; x < w; x++)
                out[x * h + (h - 1 - y)] = img.argb[y * w + x];
        return new Image(h, w, out);
    }

    private static Image transform(Image img, int mode) {
        int w = img.width, h = img.height;
        int[] out = new int[w * h];
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int src;
                if (mode == 1) src = y * w + (w - 1 - x);
                else if (mode == 2) src = (h - 1 - y) * w + x;
                else src = (h - 1 - y) * w + (w - 1 - x);
                out[y * w + x] = img.argb[src];
            }
        }
        return new Image(w, h, out);
    }

    private static String decodeOnce(Image img, StringBuilder diag, long deadlineNanos) {
        try {
            if (expired(deadlineNanos)) return null;
            Finder[] finders = findFinderPatterns(img, deadlineNanos);
            if (diag != null) diag.append("finders=").append(finders == null ? "null" : finders.length).append(";");
            if (finders == null) return null;
            if (diag != null) for (Finder f : finders) diag.append(String.format("(%.1f,%.1f,%.1f)", f.x, f.y, f.size));
            if (expired(deadlineNanos)) return null;
            java.util.List<Grid> grids = buildGridCandidates(img, finders, deadlineNanos);
            if (diag != null) diag.append(" grids=").append(grids.size()).append(";");
            for (Grid grid : grids) {
                if (expired(deadlineNanos)) return null;
                String r = readGrid(grid, diag, deadlineNanos);
                if (diag != null) diag.append(" v").append(grid.version).append("=").append(r == null ? "-" : "ok").append(";");
                if (r != null) return r;
            }
            // Fallback (1.0.15): the connected-components pass can return a
            // wrong triple on a moire photo (spurious rings out-score or
            // replace the true finders) that yields no grid. The row-scan
            // detector is independent (1:1:3:1:1 runs), so try its triple
            // before giving up. readGrid still validates format/timing/RS,
            // so a wrong triple cannot produce a false positive.
            if (expired(deadlineNanos)) return null;
            Finder[] alt = scanFinders(img, deadlineNanos);
            if (alt != null) {
                if (diag != null) diag.append(" alt=").append(alt.length).append(";");
                java.util.List<Grid> altGrids = buildGridCandidates(img, alt, deadlineNanos);
                if (diag != null) diag.append(" altGrids=").append(altGrids.size()).append(";");
                for (Grid grid : altGrids) {
                    if (expired(deadlineNanos)) return null;
                    String r = readGrid(grid, diag, deadlineNanos);
                    if (diag != null) diag.append(" av").append(grid.version).append("=").append(r == null ? "-" : "ok").append(";");
                    if (r != null) return r;
                }
            }
            return null;
        } catch (Exception e) {
            if (diag != null) diag.append("EX ").append(e).append(";");
            return null;
        }
    }

    static final class Finder {
        double x, y, size;
        int n = 0;
        Finder(double x, double y, double size) { this.x = x; this.y = y; this.size = size; }
    }

    /**
     * Finds the three finder patterns as connected dark components shaped like a ring
     * (7x7 module square with a centred 3x3 dark core). Robust for screenshots and photos.
     */
    static Finder[] findFinderPatterns(Image img) {
        return findFinderPatterns(img, Long.MAX_VALUE);
    }

    static Finder[] findFinderPatterns(Image img, long deadlineNanos) {
        int w = img.width, h = img.height;
        int n = w * h;
        // Adaptive threshold helps photos where "dark" is not near black.
        int[] lum = new int[n];
        int[] hist = new int[256];
        for (int i = 0; i < n; i++) {
            if ((i & 0x3fff) == 0 && expired(deadlineNanos)) return null;
            int p = img.argb[i];
            int r = (p >> 16) & 0xff, g = (p >> 8) & 0xff, b = p & 0xff;
            int v = (r * 30 + g * 59 + b * 11) / 100;
            lum[i] = v;
            hist[v]++;
        }
        int total = n, acc = 0, thr = 128;
        for (int v = 0; v < 256; v++) {
            acc += hist[v];
            if (acc * 2 >= total) { thr = v; break; }
        }
        thr = Math.max(60, Math.min(200, (thr + 128) / 2));

        boolean[] dark = new boolean[n];
        for (int i = 0; i < n; i++) {
            if ((i & 0x3fff) == 0 && expired(deadlineNanos)) return null;
            dark[i] = lum[i] < thr;
        }

        int[] labels = new int[n];
        java.util.Arrays.fill(labels, -1);
        int[] stack = new int[n];
        java.util.List<int[]> comps = new java.util.ArrayList<>(); // {label, area, minX, minY, maxX, maxY}
        int label = 0;
        for (int i = 0; i < n; i++) {
            if ((i & 0x3fff) == 0 && expired(deadlineNanos)) return null;
            if (!dark[i] || labels[i] >= 0) continue;
            int sp = 0;
            stack[sp++] = i;
            labels[i] = label;
            int area = 0, minX = w, maxX = -1, minY = h, maxY = -1;
            while (sp > 0) {
                if ((area & 0xffff) == 0 && expired(deadlineNanos)) return null;
                int cur = stack[--sp];
                int x = cur % w, y = cur / w;
                area++;
                if (x < minX) minX = x;
                if (x > maxX) maxX = x;
                if (y < minY) minY = y;
                if (y > maxY) maxY = y;
                if (x > 0 && dark[cur - 1] && labels[cur - 1] < 0) { labels[cur - 1] = label; stack[sp++] = cur - 1; }
                if (x + 1 < w && dark[cur + 1] && labels[cur + 1] < 0) { labels[cur + 1] = label; stack[sp++] = cur + 1; }
                if (y > 0 && dark[cur - w] && labels[cur - w] < 0) { labels[cur - w] = label; stack[sp++] = cur - w; }
                if (y + 1 < h && dark[cur + w] && labels[cur + w] < 0) { labels[cur + w] = label; stack[sp++] = cur + w; }
            }
            comps.add(new int[]{label, area, minX, minY, maxX, maxY});
            label++;
        }

        java.util.List<Finder> found = new java.util.ArrayList<>();
        int coreChecks = 0;
        for (int[] c : comps) {
            if (expired(deadlineNanos)) return null;
            int bw = c[4] - c[2] + 1, bh = c[5] - c[3] + 1;
            if (bw < 7 || bh < 7) continue;
            double aspect = (double) bw / bh;
            if (aspect < 0.75 || aspect > 1.33) continue;
            double fill = (double) c[1] / (bw * (double) bh);
            // 7x7 ring = 24/49 ≈ 0.49; alignment rings are ~0.64, solid blocks 1.0
            if (fill < 0.30 || fill > 0.66) continue;
            double cx = (c[2] + c[4]) / 2.0, cy = (c[3] + c[5]) / 2.0;
            double module = bw / 7.0;
            // core: small dark component centred inside the ring, about 3 modules
            boolean core = false;
            for (int[] d : comps) {
                if ((++coreChecks & 0xfff) == 0 && expired(deadlineNanos)) return null;
                if (d == c) continue;
                int dw = d[4] - d[2] + 1, dh = d[5] - d[3] + 1;
                double dcx = (d[2] + d[4]) / 2.0, dcy = (d[3] + d[5]) / 2.0;
                if (Math.abs(dcx - cx) > module * 1.2 || Math.abs(dcy - cy) > module * 1.2) continue;
                double coreAspect = (double) dw / dh;
                if (coreAspect < 0.6 || coreAspect > 1.6) continue;
                double coreFill = (double) d[1] / (dw * (double) dh);
                if (coreFill < 0.8) continue;
                double ratio = dw / (double) bw;
                if (ratio >= 0.22 && ratio <= 0.62) { core = true; break; }
            }
            if (core) found.add(new Finder(cx, cy, module));
        }
        if (found.size() < 3) {
            // fallback: combined bounding boxes of ring + core pairs already covered above;
            // try the row-scan implementation if components did not yield three rings
            return scanFinders(img, deadlineNanos);
        }
        // keep the three largest (a photo may contain other ring-like glyphs)
        java.util.List<Finder> sorted = new java.util.ArrayList<>(found);
        java.util.Collections.sort(sorted, (a, b) -> Double.compare(b.size, a.size));
        if (sorted.size() > 6) sorted = sorted.subList(0, 6);
        Finder[] best = null;
        double bestScore = -1;
        for (int i = 0; i < sorted.size(); i++)
            for (int j = i + 1; j < sorted.size(); j++)
                for (int k = j + 1; k < sorted.size(); k++) {
                    Finder a = sorted.get(i), b = sorted.get(j), c = sorted.get(k);
                    // The three true finders are identical 7x7 patterns at the
                    // same scale, so their module sizes must agree. A data-region
                    // cluster that happens to look like a ring has a different
                    // size; without this check it can form a slightly larger
                    // (but wrong) triangle and win on score=leg, which made
                    // Joe's QR undecodable at some rotations (1.0.12).
                    double minSize = Math.min(a.size, Math.min(b.size, c.size));
                    double maxSize = Math.max(a.size, Math.max(b.size, c.size));
                    if (maxSize > minSize * 1.5) continue;
                    double[] ds = {dist(a, b), dist(a, c), dist(b, c)};
                    java.util.Arrays.sort(ds);
                    double leg = (ds[0] + ds[1]) / 2.0;
                    if (Math.abs(ds[0] - ds[1]) > leg * 0.35) continue;
                    if (Math.abs(ds[2] - leg * Math.sqrt(2)) > leg * 0.4) continue;
                    double score = leg;
                    if (score > bestScore) { bestScore = score; best = new Finder[]{a, b, c}; }
                }
        return best;
    }

    /** 1:1:3:1:1 check with tolerance (in the spirit of ZXing's FinderPatternFinder). */
    private static boolean foundPattern(int[] c) {
        if (c[0] == 0 || c[1] == 0 || c[2] == 0 || c[3] == 0 || c[4] == 0) return false;
        int total = c[0] + c[1] + c[2] + c[3] + c[4];
        if (total < 7) return false;
        double module = total / 7.0;
        double maxVar = module * 0.7;
        return Math.abs(c[0] - module) < maxVar
                && Math.abs(c[1] - module) < maxVar
                && Math.abs(c[2] - 3 * module) < 3 * maxVar
                && Math.abs(c[3] - module) < maxVar
                && Math.abs(c[4] - module) < maxVar;
    }

    /**
     * Cheap sanity test: a finder pattern has a dark ring at radius 2.5 modules in all
     * four directions. Data-region noise rarely does.
     */
    /** Legacy row-scan detector used only when connected components do not yield finders. */
    private static Finder[] scanFinders(Image img) {
        return scanFinders(img, Long.MAX_VALUE);
    }

    static Finder[] scanFinders(Image img, long deadlineNanos) {
        java.util.List<double[]> candidates = new java.util.ArrayList<>();
        for (int y = 0; y < img.height; y++) {
            if ((y & 0x3f) == 0 && expired(deadlineNanos)) return null;
            int x = 0;
            while (x < img.width) {
                if (!img.dark(x, y)) { x++; continue; }
                int st = x;
                while (x < img.width && img.dark(x, y)) x++;
                if (x >= img.width) break;
                int w1 = x;
                while (x < img.width && !img.dark(x, y)) x++;
                if (x >= img.width) break;
                int d2 = x;
                while (x < img.width && img.dark(x, y)) x++;
                if (x >= img.width) break;
                int w2 = x;
                while (x < img.width && !img.dark(x, y)) x++;
                if (x >= img.width) break;
                int d3 = x;
                while (x < img.width && img.dark(x, y)) x++;
                if (x >= img.width) break;
                int[] c = {w1 - st, d2 - w1, w2 - d2, d3 - w2, x - d3};
                if (foundPattern(c)) {
                    double cx = d2 + (w2 - d2 - 1) / 2.0;
                    for (int yy = (int) Math.max(0, y - c[2]); yy <= Math.min(img.height - 1, y + c[2]); yy++) {
                        if (img.dark((int) cx, yy)) continue;
                    }
                    candidates.add(new double[]{cx, y, (c[0] + c[1] + c[2] + c[3] + c[4]) / 7.0});
                }
                x = w2 + 1;
            }
        }
        if (candidates.isEmpty()) return null;
        java.util.List<Finder> found = new java.util.ArrayList<>();
        int mergeChecks = 0;
        for (double[] c : candidates) {
            if (expired(deadlineNanos)) return null;
            boolean merged = false;
            for (Finder f : found) {
                if ((++mergeChecks & 0xfff) == 0 && expired(deadlineNanos)) return null;
                double tol = Math.max(f.size, c[2]) * 4.0;
                if (Math.abs(f.x - c[0]) <= tol && Math.abs(f.y - c[1]) <= tol) {
                    f.x = (f.x * f.n + c[0]) / (f.n + 1);
                    f.y = (f.y * f.n + c[1]) / (f.n + 1);
                    f.n++;
                    merged = true;
                    break;
                }
            }
            if (!merged) { Finder nf = new Finder(c[0], c[1], c[2]); nf.n = 1; found.add(nf); }
        }
        if (found.size() < 3) return null;
        java.util.List<Finder> sorted = new java.util.ArrayList<>(found);
        java.util.Collections.sort(sorted, (x, y) -> y.n - x.n);
        if (sorted.size() > 8) sorted = sorted.subList(0, 8);
        Finder[] best = null;
        double bestScore = -1;
        for (int i = 0; i < sorted.size(); i++)
            for (int j = i + 1; j < sorted.size(); j++)
                for (int k = j + 1; k < sorted.size(); k++) {
                    Finder a = sorted.get(i), b = sorted.get(j), c = sorted.get(k);
                    // Same module-size consistency as findFinderPatterns: the
                    // three true finders share one module size; a spurious
                    // ring must not win the triangle on leg length alone.
                    double minSize = Math.min(a.size, Math.min(b.size, c.size));
                    double maxSize = Math.max(a.size, Math.max(b.size, c.size));
                    if (maxSize > minSize * 1.5) continue;
                    double[] ds = {dist(a, b), dist(a, c), dist(b, c)};
                    java.util.Arrays.sort(ds);
                    double leg = (ds[0] + ds[1]) / 2.0;
                    if (Math.abs(ds[0] - ds[1]) > leg * 0.35) continue;
                    if (Math.abs(ds[2] - leg * Math.sqrt(2)) > leg * 0.42) continue;
                    double score = leg + Math.min(5, a.n + b.n + c.n);
                    if (score > bestScore) { bestScore = score; best = new Finder[]{a, b, c}; }
                }
        return best;
    }

    /** Returns the vertical centre of the finder core through x, or NaN. */
    private static double verticalCentre(Image img, int x, int y) {
        int top = y;
        while (top >= 0 && img.dark(x, top)) top--;
        int bottom = y;
        while (bottom < img.height && img.dark(x, bottom)) bottom++;
        int core = bottom - top - 1;
        if (core < 2) return Double.NaN;
        return top + 1 + (core - 1) / 2.0;
    }

    /** Checks the 7x7 finder template around a candidate centre. */
    private static boolean verifyFinder(Image img, double cx, double cy, double unit) {
        if (unit < 1.0) return true;
        int mismatches = 0, total = 0;
        for (int dy = -3; dy <= 3; dy++) {
            for (int dx = -3; dx <= 3; dx++) {
                int ring = Math.max(Math.abs(dx), Math.abs(dy));
                boolean expected = ring != 1; // ring 1 is white, all other rings are dark
                boolean actual = img.dark((int) Math.round(cx + dx * unit), (int) Math.round(cy + dy * unit));
                total++;
                if (actual != expected) mismatches++;
            }
        }
        return mismatches <= total * 0.3;
    }

    /** Vertical 1:1:3:1:1 through x, centred near y. */
    private static boolean crossCheckVertical(Image img, int x, int y) {
        if (x < 0 || x >= img.width) return false;
        int y2 = y;
        int[] c = new int[5];
        while (y2 >= 0 && img.dark(x, y2)) { c[2]++; y2--; }
        while (y2 >= 0 && !img.dark(x, y2)) { c[1]++; y2--; }
        while (y2 >= 0 && img.dark(x, y2)) { c[0]++; y2--; }
        int y3 = y + 1;
        while (y3 < img.height && img.dark(x, y3)) { c[2]++; y3++; }
        while (y3 < img.height && !img.dark(x, y3)) { c[3]++; y3++; }
        while (y3 < img.height && img.dark(x, y3)) { c[4]++; y3++; }
        return foundPattern(c);
    }

    /** Orders the three finders into (top-left, top-right, bottom-left) and samples modules. */
    static Grid buildGrid(Image img, Finder[] finders) {
        java.util.List<Grid> candidates = buildGridCandidates(img, finders);
        return candidates.isEmpty() ? null : candidates.get(0);
    }

    /**
     * For three finder centres there are 6 ways to pick which one is the right-angle
     * corner; sample every plausible orientation and keep the grids that validate.
     */
    static java.util.List<Grid> buildGridCandidates(Image img, Finder[] finders) {
        return buildGridCandidates(img, finders, Long.MAX_VALUE);
    }

    static java.util.List<Grid> buildGridCandidates(Image img, Finder[] finders, long deadlineNanos) {
        java.util.List<Grid> out = new java.util.ArrayList<>();
        int[][] orders = {{0, 1, 2}, {0, 2, 1}, {1, 0, 2}, {1, 2, 0}, {2, 0, 1}, {2, 1, 0}};
        for (int[] ord : orders) {
            if (expired(deadlineNanos)) return out;
            Finder tl = finders[ord[0]], a = finders[ord[1]], b = finders[ord[2]];
            double leg1 = dist(tl, a), leg2 = dist(tl, b), hyp = dist(a, b);
            double leg = (leg1 + leg2) / 2.0;
            if (Math.abs(leg1 - leg2) > leg * 0.4) continue;
            if (Math.abs(hyp - leg * Math.sqrt(2)) > leg * 0.45) continue;
            Finder tr, bl;
            // preserve orientation: choose assignment by cross product sign
            double cross = (a.x - tl.x) * (b.y - tl.y) - (b.x - tl.x) * (a.y - tl.y);
            if (cross < 0) { tr = b; bl = a; } else { tr = a; bl = b; }
            double moduleSize = (tl.size + tr.size + bl.size) / 3.0;
            if (moduleSize <= 0) continue;
            double sizeEstimate = ((dist(tl, tr) + dist(tl, bl)) / 2.0) / moduleSize + 7.0;
            int guess = (int) Math.round((sizeEstimate - 17.0) / 4.0);
            if (guess < 1 || guess > 40) continue;
            for (int v = Math.max(1, guess - 2); v <= Math.min(40, guess + 2); v++) {
                if (expired(deadlineNanos)) return out;
                Grid g = sampleGrid(img, tl, tr, bl, v);
                // 1.0.15: when the affine grid fails (a handheld photo is
                // a perspective image, not an affine one), try the
                // perspective-correct sampling before giving up on this
                // triple and version.
                if (g == null) g = sampleGridPerspective(img, tl, tr, bl, v);
                if (g != null) out.add(g);
            }
            if (out.size() >= 12) break;
        }
        return out;
    }

    private static double triangleArea(Finder a, Finder b, Finder c) {
        return Math.abs((b.x - a.x) * (c.y - a.y) - (c.x - a.x) * (b.y - a.y)) / 2.0;
    }

    /** Samples a module grid for one candidate version; accepts only when timing validates. */
    private static Grid sampleGrid(Image img, Finder topLeft, Finder topRight, Finder bottomLeft, int version) {
        int size = QrTables.size(version);
        double d1 = dist(topLeft, topRight), d2 = dist(topLeft, bottomLeft);
        double module = (d1 / (size - 7) + d2 / (size - 7)) / 2.0;
        if (module < 0.6) return null;

        double ux = (topRight.x - topLeft.x) / (size - 7);
        double uy = (topRight.y - topLeft.y) / (size - 7);
        double vx = (bottomLeft.x - topLeft.x) / (size - 7);
        double vy = (bottomLeft.y - topLeft.y) / (size - 7);

        Grid g = new Grid();
        g.version = version;
        g.size = size;
        g.modules = new boolean[size][size];
        double startX = topLeft.x - 3.5 * ux - 3.5 * vx;
        double startY = topLeft.y - 3.5 * uy - 3.5 * vy;
        for (int y = 0; y < size; y++)
            for (int x = 0; x < size; x++) {
                double px = startX + (x + 0.5) * ux + (y + 0.5) * vx;
                double py = startY + (x + 0.5) * uy + (y + 0.5) * vy;
                g.modules[y][x] = sample(img, px, py, module);
            }
        int bad = 0;
        for (int i = 8; i < size - 8; i++) {
            if (g.modules[6][i] != (i % 2 == 0)) bad++;
            if (g.modules[i][6] != (i % 2 == 0)) bad++;
        }
        return bad <= Math.max(2, (size - 16) / 6) ? g : null;
    }

    /** Perspective-correct sampling (1.0.15). A handheld photo of a
     * screen is a perspective image, not an affine one: the module size
     * changes across the symbol, so the affine grid in sampleGrid drifts
     * by several modules at the far corner and the timing check fails,
     * even when the finders are right. This runs only when the affine
     * attempt for the same triple and version fails. It locates the
     * alignment pattern (the 5x5 pattern nearest the bottom-right
     * corner) and builds a homography from the three finders plus that
     * fourth point, then re-samples the grid through the homography.
     * The affine path is tried first and is unchanged, so clean images
     * behave exactly as before; readGrid still validates format/timing/
     * Reed-Solomon, so a wrong homography cannot produce a false
     * positive. Returns null when there is no alignment pattern
     * (version 1) or the pattern is not found. */
    private static Grid sampleGridPerspective(Image img, Finder topLeft, Finder topRight, Finder bottomLeft, int version) {
        int size = QrTables.size(version);
        int[] pos = QrTables.alignmentPositions(version);
        if (pos == null || pos.length < 2) return null; // version 1 has no alignment pattern
        int ap = pos[pos.length - 1]; // alignment centre nearest the bottom-right corner
        if (ap <= 6) return null;
        double d1 = dist(topLeft, topRight), d2 = dist(topLeft, bottomLeft);
        double module = (d1 / (size - 7) + d2 / (size - 7)) / 2.0;
        if (module < 0.6) return null;
        double ux = (topRight.x - topLeft.x) / (size - 7);
        double uy = (topRight.y - topLeft.y) / (size - 7);
        double vx = (bottomLeft.x - topLeft.x) / (size - 7);
        double vy = (bottomLeft.y - topLeft.y) / (size - 7);
        double startX = topLeft.x - 3.5 * ux - 3.5 * vx;
        double startY = topLeft.y - 3.5 * uy - 3.5 * vy;
        // Expected alignment centre (affine estimate).
        double expX = startX + (ap + 0.5) * ux + (ap + 0.5) * vx;
        double expY = startY + (ap + 0.5) * uy + (ap + 0.5) * vy;
        double[] apc = findAlignment(img, expX, expY, ux, uy, vx, vy);
        if (apc == null) return null;
        // Homography: grid coords -> image coords. Correspondences are
        // the three finder centres and the alignment centre.
        double[][] c = {
            {3.5, 3.5, topLeft.x, topLeft.y},
            {size - 3.5, 3.5, topRight.x, topRight.y},
            {3.5, size - 3.5, bottomLeft.x, bottomLeft.y},
            {ap + 0.5, ap + 0.5, apc[0], apc[1]}
        };
        double[] h = solveHomography(c);
        if (h == null) return null;
        Grid g = new Grid();
        g.version = version;
        g.size = size;
        g.modules = new boolean[size][size];
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                double[] pt = applyHomography(h, x + 0.5, y + 0.5);
                g.modules[y][x] = sample(img, pt[0], pt[1], module);
            }
        }
        int bad = 0;
        for (int i = 8; i < size - 8; i++) {
            if (g.modules[6][i] != (i % 2 == 0)) bad++;
            if (g.modules[i][6] != (i % 2 == 0)) bad++;
        }
        return bad <= Math.max(2, (size - 16) / 6) ? g : null;
    }

    /** Locates the alignment pattern centre near the affine-expected
     * position by template matching its 5x5 pattern (dark border, white
     * ring, dark centre). Coarse search first, then a fine refinement.
     * The coarse window is +-5 modules: the affine estimate of the
     * alignment centre can be several modules off under perspective
     * (the error grows with the distance from the top-left finder, so
     * higher versions need a wider window).
     * Returns {x, y} in image coordinates, or null when no position
     * scores well enough (21 of 25 cells). */
    private static double[] findAlignment(Image img, double expX, double expY,
            double ux, double uy, double vx, double vy) {
        double[] coarse = searchAlignment(img, expX, expY, ux, uy, vx, vy, 5.0, 0.5);
        if (coarse == null || coarse[2] < 21) return null;
        double[] fine = searchAlignment(img, coarse[0], coarse[1], ux, uy, vx, vy, 0.5, 0.1);
        if (fine == null || fine[2] < 21) return null;
        return new double[] {fine[0], fine[1]};
    }

    /** Scores the 5x5 alignment pattern at every candidate centre in a
     * square window (radius rad modules, step modules) around (cx, cy)
     * and returns {bestX, bestY, bestScore}. A template cell (tx, ty)
     * in {-2..2} is expected dark on the border and at the centre,
     * white on the inner ring. */
    private static double[] searchAlignment(Image img, double cx, double cy,
            double ux, double uy, double vx, double vy, double rad, double step) {
        double bestScore = -1;
        double bestX = cx, bestY = cy;
        for (double dy = -rad; dy <= rad + 1e-9; dy += step) {
            for (double dx = -rad; dx <= rad + 1e-9; dx += step) {
                double px = cx + dx * ux + dy * vx;
                double py = cy + dx * uy + dy * vy;
                int score = 0;
                for (int ty = -2; ty <= 2; ty++) {
                    for (int tx = -2; tx <= 2; tx++) {
                        double qx = px + tx * ux + ty * vx;
                        double qy = py + tx * uy + ty * vy;
                        boolean dark = img.dark((int) Math.round(qx), (int) Math.round(qy));
                        boolean expectDark = Math.max(Math.abs(tx), Math.abs(ty)) == 2 || (tx == 0 && ty == 0);
                        if (dark == expectDark) score++;
                    }
                }
                if (score > bestScore) { bestScore = score; bestX = px; bestY = py; }
            }
        }
        return bestScore < 0 ? null : new double[] {bestX, bestY, bestScore};
    }

    /** Solves for the 3x3 homography (h33 = 1) mapping grid points to
     * image points, from four correspondences {gx, gy, px, py}.
     * Returns the 9 values row-major, or null when singular. */
    private static double[] solveHomography(double[][] c) {
        // Unknowns: h11 h12 h13 h21 h22 h23 h31 h32.
        double[][] a = new double[8][8];
        double[] b = new double[8];
        for (int i = 0; i < 4; i++) {
            double gx = c[i][0], gy = c[i][1], px = c[i][2], py = c[i][3];
            a[2 * i][0] = gx; a[2 * i][1] = gy; a[2 * i][2] = 1;
            a[2 * i][6] = -px * gx; a[2 * i][7] = -px * gy; b[2 * i] = px;
            a[2 * i + 1][3] = gx; a[2 * i + 1][4] = gy; a[2 * i + 1][5] = 1;
            a[2 * i + 1][6] = -py * gx; a[2 * i + 1][7] = -py * gy; b[2 * i + 1] = py;
        }
        // Gaussian elimination with partial pivoting.
        for (int col = 0; col < 8; col++) {
            int piv = col;
            for (int r = col + 1; r < 8; r++) {
                if (Math.abs(a[r][col]) > Math.abs(a[piv][col])) piv = r;
            }
            if (Math.abs(a[piv][col]) < 1e-9) return null;
            if (piv != col) {
                double[] t = a[piv]; a[piv] = a[col]; a[col] = t;
                double tb = b[piv]; b[piv] = b[col]; b[col] = tb;
            }
            for (int r = col + 1; r < 8; r++) {
                double f = a[r][col] / a[col][col];
                for (int k = col; k < 8; k++) a[r][k] -= f * a[col][k];
                b[r] -= f * b[col];
            }
        }
        double[] x = new double[8];
        for (int r = 7; r >= 0; r--) {
            double sum = b[r];
            for (int k = r + 1; k < 8; k++) sum -= a[r][k] * x[k];
            x[r] = sum / a[r][r];
        }
        return new double[] {x[0], x[1], x[2], x[3], x[4], x[5], x[6], x[7], 1.0};
    }

    private static double[] applyHomography(double[] h, double gx, double gy) {
        double w = h[6] * gx + h[7] * gy + 1.0;
        if (Math.abs(w) < 1e-9) return new double[] {0, 0};
        return new double[] {(h[0] * gx + h[1] * gy + h[2]) / w, (h[3] * gx + h[4] * gy + h[5]) / w};
    }

    private static double dist(Finder a, Finder b) {
        return Math.hypot(a.x - b.x, a.y - b.y);
    }

    /** Samples a module by majority vote over its central area. */
    private static boolean sample(Image img, double cx, double cy, double module) {
        if (module < 1.6) {
            return img.dark((int) Math.round(cx), (int) Math.round(cy));
        }
        int votes = 0, total = 0;
        double r = module * 0.28;
        for (double dy = -r; dy <= r; dy += Math.max(0.5, r / 2)) {
            for (double dx = -r; dx <= r; dx += Math.max(0.5, r / 2)) {
                total++;
                if (img.dark((int) Math.round(cx + dx), (int) Math.round(cy + dy))) votes++;
            }
        }
        return total > 0 && votes * 2 > total;
    }

    static final class Grid {
        int version;
        int size;
        boolean[][] modules;
    }

    /** Reads format info, removes the mask, extracts codewords and decodes the payload. */
    static String readGrid(Grid g) { return readGrid(g, null, Long.MAX_VALUE); }

    static String readGrid(Grid g, StringBuilder diag) { return readGrid(g, diag, Long.MAX_VALUE); }

    static String readGrid(Grid g, StringBuilder diag, long deadlineNanos) {
        boolean[][] m = g.modules;
        int size = g.size;
        // format info copy around top-left finder (bits 0..14)
        int bits1 = 0;
        int[] coords1 = {
                8, 0, 8, 1, 8, 2, 8, 3, 8, 4, 8, 5, 8, 7, 8, 8, 7, 8, 5, 8, 4, 8, 3, 8, 2, 8, 1, 8, 0, 8
        };
        for (int i = 0; i < 15; i++) if (m[coords1[2 * i + 1]][coords1[2 * i]]) bits1 |= 1 << i;
        int bits2 = 0;
        for (int i = 0; i < 8; i++) if (m[8][size - 1 - i]) bits2 |= 1 << i;
        for (int i = 8; i < 15; i++) if (m[size - 15 + i][8]) bits2 |= 1 << i;
        int format = pickFormat(bits1, bits2);
        if (diag != null) diag.append("fmt=").append(format).append(" bits1=").append(bits1).append(" bits2=").append(bits2).append(";");
        if (format < 0) return null;
        int eclBits = (format >> 3) & 3;
        int mask = format & 7;
        int ecl = eclFromBits(eclBits);

        // verify timing pattern to validate grid alignment
        for (int i = 8; i < size - 8; i++) {
            boolean expected = i % 2 == 0;
            if (m[6][i] != expected || m[i][6] != expected) { if (diag != null) diag.append("timing@" + i + ";"); return null; }
        }

        boolean[][] unmasked = new boolean[size][size];
        for (int y = 0; y < size; y++)
            for (int x = 0; x < size; x++) {
                if (x == 0 && (y & 0x1f) == 0 && expired(deadlineNanos)) return null;
                boolean fn = isFunction(g.version, x, y);
                unmasked[y][x] = m[y][x] ^ (!fn && QrEncoder.maskBit(mask, x, y));
            }

        int totalCw = QrTables.TOTAL_CODEWORDS[g.version];
        int[] cw = new int[totalCw];
        int bitIndex = 0;
        for (int right = size - 1; right >= 1; right -= 2) {
            if ((right & 0x1f) == 0 && expired(deadlineNanos)) return null;
            if (right == 6) right = 5;
            for (int vert = 0; vert < size; vert++) {
                for (int j = 0; j < 2; j++) {
                    int x = right - j;
                    boolean upward = ((right + 1) & 2) == 0;
                    int y = upward ? size - 1 - vert : vert;
                    if (!isFunction(g.version, x, y) && bitIndex < totalCw * 8) {
                        if (unmasked[y][x]) cw[bitIndex >>> 3] |= 1 << (7 - (bitIndex & 7));
                        bitIndex++;
                    }
                }
            }
        }

        // de-interleave
        int ecPerBlock = QrTables.EC_PER_BLOCK[ecl][g.version];
        int numBlocks = QrTables.NUM_BLOCKS[ecl][g.version];
        int shortBlockTotal = totalCw / numBlocks;
        int numShort = numBlocks - totalCw % numBlocks;
        int shortData = shortBlockTotal - ecPerBlock;
        int[][] dataBlocks = new int[numBlocks][];
        for (int b = 0; b < numBlocks; b++) {
            dataBlocks[b] = new int[shortData + (b >= numShort ? 1 : 0) + ecPerBlock];
        }
        int idx = 0;
        for (int i = 0; i < shortData + 1; i++) {
            for (int b = 0; b < numBlocks; b++) {
                if (i < shortData + (b >= numShort ? 1 : 0)) dataBlocks[b][i] = cw[idx++];
            }
        }
        for (int i = 0; i < ecPerBlock; i++) {
            for (int b = 0; b < numBlocks; b++) dataBlocks[b][shortData + (b >= numShort ? 1 : 0) + i] = cw[idx++];
        }
        for (int b = 0; b < numBlocks; b++) {
            if (expired(deadlineNanos)) return null;
            int ok = ReedSolomon.decode(dataBlocks[b], ecPerBlock);
            if (diag != null) diag.append("blk").append(b).append("=").append(ok).append(";");
            if (ok < 0) return null;
        }
        java.io.ByteArrayOutputStream payload = new java.io.ByteArrayOutputStream();
        for (int b = 0; b < numBlocks; b++) {
            int dataLen = shortData + (b >= numShort ? 1 : 0);
            for (int i = 0; i < dataLen; i++) payload.write(dataBlocks[b][i]);
        }
        return parsePayload(payload.toByteArray(), g.version);
    }

    private static int pickFormat(int a, int b) {
        int best = -1, bestDist = 99;
        for (int data = 0; data < 32; data++) {
            int rem = data;
            for (int i = 0; i < 10; i++) rem = (rem << 1) ^ ((rem >>> 9) & 1) * 0x537;
            int full = ((data << 10) | rem) ^ 0x5412;
            int d = Integer.bitCount(a ^ full);
            if (d < bestDist) { bestDist = d; best = data; }
            int d2 = Integer.bitCount(b ^ full);
            if (d2 < bestDist) { bestDist = d2; best = data; }
        }
        return bestDist <= 3 ? best : -1;
    }

    static int eclFromBits(int bits) {
        switch (bits) {
            case 1: return QrEncoder.L;
            case 0: return QrEncoder.M;
            case 3: return QrEncoder.Q;
            default: return QrEncoder.H;
        }
    }

    /** Function-module map for a version (independent of data). */
    static boolean isFunction(int version, int x, int y) {
        int size = QrTables.size(version);
        if (x < 9 && y < 9) return true;
        if (x >= size - 8 && y < 9) return true;
        if (x < 9 && y >= size - 8) return true;
        if (x == 6 || y == 6) return true;
        int[] pos = QrTables.alignmentPositions(version);
        for (int ax : pos) {
            for (int ay : pos) {
                if ((ax == 6 && ay == 6) || (ax == 6 && ay == pos[pos.length - 1]) || (ax == pos[pos.length - 1] && ay == 6)) continue;
                if (Math.abs(x - ax) <= 2 && Math.abs(y - ay) <= 2) return true;
            }
        }
        if (version >= 7) {
            if (x >= size - 11 && x < size - 8 && y < 6) return true;
            if (y >= size - 11 && y < size - 8 && x < 6) return true;
        }
        return false;
    }

    private static String parsePayload(byte[] data, int version) {
        int pos = 0;
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        int mode = 0;
        while (pos + 4 <= data.length * 8) {
            mode = readBits(data, pos, 4); pos += 4;
            if (mode == 0) break;
            if (mode == 4) { // byte mode
                int lenBits = version <= 9 ? 8 : 16;
                int len = readBits(data, pos, lenBits); pos += lenBits;
                for (int i = 0; i < len; i++) {
                    out.write(readBits(data, pos, 8));
                    pos += 8;
                }
            } else if (mode == 2) { // alphanumeric
                int lenBits = version <= 9 ? 9 : 11;
                int len = readBits(data, pos, lenBits); pos += lenBits;
                String alpha = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ $%*+-./:";
                int i = 0;
                while (i + 1 < len) {
                    int v = readBits(data, pos, 11); pos += 11;
                    out.write(alpha.charAt(v / 45)); out.write(alpha.charAt(v % 45));
                    i += 2;
                }
                if (i < len) { int v = readBits(data, pos, 6); pos += 6; out.write(alpha.charAt(v)); }
            } else if (mode == 1) { // numeric
                int lenBits = version <= 9 ? 10 : 12;
                int len = readBits(data, pos, lenBits); pos += lenBits;
                int i = 0;
                while (i < len) {
                    int n = Math.min(3, len - i);
                    int v = readBits(data, pos, n * 3 + 1); pos += n * 3 + 1;
                    String s = Integer.toString(v);
                    while (s.length() < n) s = "0" + s;
                    for (char ch : s.toCharArray()) out.write(ch);
                    i += n;
                }
            } else if (mode == 8) { // kanji (approximate: skip)
                int lenBits = version <= 9 ? 8 : 10;
                int len = readBits(data, pos, lenBits); pos += lenBits + len * 13;
            } else if (mode == 7) { // ECI
                int first = readBits(data, pos, 8); pos += 8;
                if ((first & 0x80) == 0) { /* 1 byte */ }
                else if ((first & 0xC0) == 0x80) pos += 8;
                else pos += 16;
            } else {
                break;
            }
        }
        return new String(out.toByteArray(), java.nio.charset.StandardCharsets.UTF_8);
    }

    private static int readBits(byte[] data, int pos, int count) {
        int v = 0;
        for (int i = 0; i < count; i++) {
            int b = pos + i;
            if (b >>> 3 >= data.length) return v << (count - i);
            v = (v << 1) | ((data[b >>> 3] >>> (7 - (b & 7))) & 1);
        }
        return v;
    }
}
