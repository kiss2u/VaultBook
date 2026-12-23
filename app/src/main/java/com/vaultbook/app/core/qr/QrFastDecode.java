package com.vaultbook.app.core.qr;

/**
 * Fast image-pick QR pipeline (1.0.35, extended 1.0.37). Hard budget for the whole image decode
 * is 1 second; every phase gets a slice of the remaining time and every loop
 * checks its deadline, so the caller always gets a result inside the budget.
 *
 * Order (benchmark-guided, see BRIEF-1.0.33/34/35):
 *   A. fast path. Non-large images: long edge ~1000 + Otsu decode (native
 *      zxing-cpp first, then pure Java). Large photos (1.0.37 order):
 *      prepare 1000 px + native, prepare 1600 px + native, THEN the two
 *      Java Otsu decodes under caps, so a slow failing Java pass at one
 *      scale cannot starve the native (device) or Java success at the
 *      other scale (TEST2 succeeds Java-1000, TEST4 Java-1600; each fails
 *      the other scale). Phase A is capped at 82% of the budget so
 *      locate/rescue/variants always keep a tail share. A 280 px
 *      QR in a 4000x3000 camera photo becomes ~112 px at 1600, which the
 *      Java decoder handles in ~500-620 ms; it is only ~70 px at 1000, below
 *      the detector's floor. 1200/1400 px fail to detect and a 2000 px first
 *      pass starved later phases, so 1600 is the sweet spot.
 *   B. locate-crop fallback: scanline 1:1:3:1:1 finder detection on the
 *      already-binarized small image (then the 1600-edge image for small QRs),
 *      crop the region from the source image, upscale if tiny, binarize the
 *      crop adaptively/Otsu/inverted and decode.
 *   B2. 1.0.37 tile rescue (QrRescue): overlapping 1000 px tiles at the
 *      image's own resolution, centre first. A 220 px QR in a 4000x3000 photo
 *      (TEST4) loads at 2000x1500 (ImageSample.MAX_SIDE 2400, sample 2) and
 *      is found here when the full-frame finder pass and crop both miss it.
 *   C. remaining variants, cheapest first: grayscale direct, then the existing
 *      decodeTryHarder variant sequence.
 * Pure Java, no Android classes; the camera path uses the same native wrapper.
 */
public final class QrFastDecode {
    private QrFastDecode() {}

    /** Long edge for the fast-path downscale. */
    public static final int FAST_EDGE = 1000;
    /** First-pass long edge for large photos (small QR in a big picture). */
    public static final int LARGE_EDGE = 1600;
    /** Sources whose long edge exceeds this get the 1600 px second pass.
     * 1.0.37: ImageSample now loads big photos at 2000x1500, and a 220 px QR
     * (TEST4) needs the 1600 px pass there. Set below 2000 so 2000 px loads
     * take it; 1920x1080-ish screenshots and phone screenshots still use the
     * cheap single 1000 px pass first. */
    private static final int LARGE_TRIGGER = 1800;
    /** Long edge used by the locate phase when the QR is too small at FAST_EDGE.
     * 1.0.37: 2000 px loads use their own resolution so finder detection sees
     * the same pixels the 1600 px pass had (TEST4: 220 px QR -> ~155 px). */
    public static final int LOCATE_EDGE = 2000;
    /** Crop long edge below this is upscaled before binarization. */
    private static final int MIN_CROP_EDGE = 600;

    /** Budget slices (fraction of the time still left when a phase starts). */
    private static final double PHASE_A = 0.35, PHASE_B = 0.60, PHASE_C = 1.0;
    /** Let a phase-A decode that started just before its slice end finish,
     * but not so long that locate-crop loses its chance (off-centre QRs). */
    private static final long PHASE_A_OVERRUN_NANOS = 150_000_000L;
    /** Phase A share of the large-photo budget; the rest is the guaranteed
     * tail for locate-crop / tile rescue / variants. */
    private static final double PHASE_A_LARGE = 0.82;
    /** Java-1000 share of what is left of phase A after both preparations;
     * Java-1600 gets the rest. Measured cold (kimi JVM): TEST2 Java-1000
     * succeeds in ~278 ms, TEST4 Java-1600 in ~100 ms, each failing the
     * other scale, so neither cap may take the whole phase. */
    private static final double PHASE_A_JAVA1000 = 0.55;
    /** Tile-rescue share of the post-locate remainder; variants keep the rest. */
    private static final double PHASE_RESCUE = 0.65;

    public static String decode(QrDecoder.Image img, long deadlineNanos) {
        return decode(img, deadlineNanos, null);
    }

    /** Same as {@link #decode(QrDecoder.Image, long)}; appends the phase that
     * produced the result ("fast", "locate-crop", "variants") to diag. */
    public static String decode(QrDecoder.Image img, long deadlineNanos, StringBuilder diag) {
        if (img == null || img.argb == null) return null;
        // Reserve margin: a decode call starting just before the deadline can
        // overrun it by tens of ms. Non-large images stop 140 ms early so an
        // undecodable frame (noise, low-contrast TEST3) still returns inside
        // 1 s; large photos keep 90 ms so the failing-grid search also lands
        // inside 1 s (TEST2 still finishes in ~600-800 ms).
        boolean large = Math.max(img.width, img.height) > LARGE_TRIGGER;
        deadlineNanos -= large ? 90_000_000L : 140_000_000L;
        long now = System.nanoTime();
        if (now >= deadlineNanos) return null;
        long phaseA = large ? slice(deadlineNanos, now, PHASE_A_LARGE)
                : slice(deadlineNanos, now, PHASE_A);
        long fastWork = large ? phaseA
                : Math.min(deadlineNanos, phaseA + PHASE_A_OVERRUN_NANOS);
        String r = fastPath(img, phaseA, fastWork);
        if (r != null) { tag(diag, "fast"); return r; }
        if (System.nanoTime() >= deadlineNanos) return null;
        r = locateCrop(img, slice(deadlineNanos, System.nanoTime(), PHASE_B), diag);
        if (r != null) { tag(diag, "locate-crop"); return r; }
        if (System.nanoTime() >= deadlineNanos) return null;
        // 1.0.37 rescue: overlapping 1000 px tiles at the image's own
        // resolution, centre first. A small QR that fills only part of a
        // 2000 px load (TEST4) is found here when the full-frame finder pass
        // and the locate crop both miss it. Only runs after those fail.
        r = QrRescue.decode(img, slice(deadlineNanos, System.nanoTime(), PHASE_RESCUE), diag);
        if (r != null) { tag(diag, "rescue"); return r; }
        if (System.nanoTime() >= deadlineNanos) return null;
        r = remainingVariants(img, slice(deadlineNanos, System.nanoTime(), PHASE_C));
        if (r != null) { tag(diag, "variants"); return r; }
        tag(diag, "fail");
        return null;
    }

    private static void tag(StringBuilder diag, String s) {
        if (diag != null) diag.append("stage=").append(s).append(';');
    }

    /** End of a phase: a fraction of what is left, never past the hard deadline. */
    private static long slice(long deadlineNanos, long now, double frac) {
        if (now >= deadlineNanos) return now;
        long part = (long) ((deadlineNanos - now) * frac);
        long end = now + Math.max(1, part);
        return end < deadlineNanos ? end : deadlineNanos;
    }

    // ---------------------------------------------------------------- phase A

    private static String fastPath(QrDecoder.Image img, long phaseDeadlineNanos,
                                   long hardDeadlineNanos) {
        if (Math.max(img.width, img.height) > LARGE_TRIGGER) {
            // 1.0.37 order: native at both scales before any Java decode.
            // On device the native engine is fast and one of the two scales
            // usually succeeds; running Java-1000 first (1.0.36) could burn
            // its whole cap failing (TEST4) before native-1600 was tried,
            // and the old 45% quick cap cut TEST2's cold Java-1000 success
            // (~278 ms decode + ~100 ms prepare) right at the boundary.
            Prep p1000 = prepare(img, FAST_EDGE, hardDeadlineNanos);
            if (p1000 != null && p1000.text != null) return p1000.text;
            if (System.nanoTime() >= hardDeadlineNanos) return null;
            // With native present, try native-1600 before any Java decode.
            // Without it (JVM tests, Java-fallback devices) preparing 1600
            // first only delays Java-1000 and shrinks Java-1600's share
            // (off-centre small QR regressed to null that way), so run
            // Java-1000 under its cap first, then prepare + Java-1600.
            Prep p1600 = null;
            if (ZxingCppDecoder.available()) {
                p1600 = prepare(img, LARGE_EDGE, hardDeadlineNanos);
                if (p1600 != null && p1600.text != null) return p1600.text;
            }
            if (p1000 != null) {
                long cap = slice(hardDeadlineNanos, System.nanoTime(), PHASE_A_JAVA1000);
                String r = javaPass(p1000, cap);
                if (r != null) return r;
            }
            if (p1600 == null && System.nanoTime() < hardDeadlineNanos) {
                p1600 = prepare(img, LARGE_EDGE, hardDeadlineNanos);
                if (p1600 != null && p1600.text != null) return p1600.text;
            }
            if (p1600 != null && System.nanoTime() < hardDeadlineNanos) {
                return javaPass(p1600, hardDeadlineNanos);
            }
            return null;
        }
        // Phase A is a start gate: a decode that began just before it can
        // still finish, but the hard deadline is the absolute stop.
        return pass(img, FAST_EDGE, phaseDeadlineNanos, hardDeadlineNanos);
    }

    /** A prepared scale: downscaled image + luminance, plus the native
     * result when the native engine already decoded it. */
    private static final class Prep {
        final QrDecoder.Image small;
        final int[] lum;
        final String text;
        Prep(QrDecoder.Image small, int[] lum, String text) {
            this.small = small; this.lum = lum; this.text = text;
        }
    }

    private static Prep prepare(QrDecoder.Image img, int maxEdge, long deadlineNanos) {
        QrDecoder.Image small = downscale(img, maxEdge, deadlineNanos);
        if (small == null) return null;
        int[] lum = luminance(small, deadlineNanos);
        if (lum == null) return null;
        String text = ZxingCppDecoder.decodeLuminance(lum, small.width, small.height);
        return new Prep(small, lum, text);
    }

    private static String javaPass(Prep p, long capNanos) {
        QrDecoder.Image bin = otsu(p.small, p.lum, capNanos);
        if (bin == null) return null;
        return QrDecoder.decode(bin, capNanos);
    }

    /** Downscale to maxEdge, try native then Otsu + Java decode. */
    private static String pass(QrDecoder.Image img, int maxEdge, long gateNanos,
                               long workNanos) {
        QrDecoder.Image small = downscale(img, maxEdge, gateNanos);
        if (small == null) return null;
        int[] lum = luminance(small, gateNanos);
        if (lum == null) return null;
        String r = ZxingCppDecoder.decodeLuminance(lum, small.width, small.height);
        if (r != null) return r;
        QrDecoder.Image bin = otsu(small, lum, gateNanos);
        if (bin == null) return null;
        return QrDecoder.decode(bin, workNanos);
    }

    // ---------------------------------------------------------------- phase B

    /** Finder detection on the binarized locate image (long edge 1600 or
     * the original when smaller), then crop the region from the source image
     * at its own resolution. Locating at 1600 first (instead of 1000) keeps
     * small QRs above the ~2 px/module floor where detection collapses. */
    private static String locateCrop(QrDecoder.Image img, long deadlineNanos, StringBuilder diag) {
        // Locate at the source's own resolution when it is already bounded
        // (<= 2400 edge) so a 2000 px TEST4/TEST2 load keeps its ~110-140 px
        // QR; huge sources still downscale to 1600 (a 2000 px downscale of a
        // 4000 px photo costs ~400 ms and starves the crop).
        int edge = Math.max(img.width, img.height) <= LARGE_TRIGGER + 600
                ? Math.max(img.width, img.height) : LOCATE_EDGE;
        QrDecoder.Image where = downscale(img, edge, deadlineNanos);
        if (where == null) return null;
        int[] lum = luminance(where, deadlineNanos);
        if (lum == null) return null;
        QrDecoder.Image bin = otsu(where, lum, deadlineNanos);
        if (bin == null) return null;
        QrDecoder.Finder[] f = QrDecoder.scanFinders(bin, deadlineNanos);
        if (f == null || f.length < 3) return null;
        double sx = img.width / (double) where.width;
        double sy = img.height / (double) where.height;
        int[] box = finderBox(f, where.width, where.height, sx, sy, img.width, img.height);
        if (box == null) return null;
        QrDecoder.Image crop = crop(img, box, deadlineNanos);
        if (crop == null) return null;
        QrDecoder.Image big = upscale(crop, MIN_CROP_EDGE, deadlineNanos);
        if (big == null) return null;
        int[] cl = luminance(big, deadlineNanos);
        if (cl == null) return null;
        String r;
        if (System.nanoTime() < deadlineNanos) {
            QrDecoder.Image ad = QrDecoder.binarizeAdaptive(big, cl, deadlineNanos);
            r = ad == null ? null : QrDecoder.decode(ad, deadlineNanos);
            if (r != null) return r;
        }
        if (System.nanoTime() < deadlineNanos) {
            QrDecoder.Image o = otsu(big, cl, deadlineNanos);
            if (o != null) {
                r = QrDecoder.decode(o, deadlineNanos);
                if (r != null) return r;
            }
        }
        if (System.nanoTime() < deadlineNanos) {
            QrDecoder.Image o = otsu(big, cl, deadlineNanos);
            if (o != null) {
                r = QrDecoder.decode(invert(o, deadlineNanos), deadlineNanos);
                if (r != null) return r;
            }
        }
        if (System.nanoTime() < deadlineNanos) {
            QrDecoder.Image s = Binarize.sauvola(big, cl, 20, 0.1, deadlineNanos);
            if (s != null) {
                r = QrDecoder.decode(s, deadlineNanos);
                if (r != null) return r;
            }
        }
        if (System.nanoTime() < deadlineNanos) {
            QrDecoder.Image w = Binarize.wolf(big, cl, 16, 0.2, deadlineNanos);
            if (w != null) {
                r = QrDecoder.decode(w, deadlineNanos);
                if (r != null) return r;
            }
        }
        return null;
    }

    /** Axis-aligned box {x0,y0,x1,y1} in source pixels around the three
     * finder centres: union of the centres expanded by 3.5 modules
     * (finder half-width) + ~5 modules of quiet zone, mapped through the
     * small→source scale. */
    private static int[] finderBox(QrDecoder.Finder[] f, int w, int h,
                                   double sx, double sy, int imgW, int imgH) {
        double minX = w, maxX = -1, minY = h, maxY = -1;
        double m = 0;
        for (QrDecoder.Finder p : f) {
            if (p == null) continue;
            if (p.x < minX) minX = p.x;
            if (p.x > maxX) maxX = p.x;
            if (p.y < minY) minY = p.y;
            if (p.y > maxY) maxY = p.y;
            m += p.size;
        }
        m /= 3.0;
        if (maxX < 0 || m <= 0) return null;
        double pad = 15.0 * m; // 3.5 half-finder + 4 quiet + slack for finder-centre bias, in modules
        double x0 = (minX - pad) * sx, x1 = (maxX + pad) * sx;
        double y0 = (minY - pad) * sy, y1 = (maxY + pad) * sy;
        int ix0 = (int) Math.max(0, Math.floor(x0));
        int iy0 = (int) Math.max(0, Math.floor(y0));
        int ix1 = (int) Math.min(imgW - 1, Math.ceil(x1));
        int iy1 = (int) Math.min(imgH - 1, Math.ceil(y1));
        if (ix1 - ix0 < 8 || iy1 - iy0 < 8) return null;
        return new int[]{ix0, iy0, ix1, iy1};
    }

    private static QrDecoder.Image crop(QrDecoder.Image img, int[] box, long deadlineNanos) {
        int x0 = box[0], y0 = box[1], x1 = box[2], y1 = box[3];
        int cw = x1 - x0 + 1, ch = y1 - y0 + 1;
        int[] out = new int[cw * ch];
        for (int y = 0; y < ch; y++) {
            if ((y & 0x3f) == 0 && System.nanoTime() >= deadlineNanos) return null;
            System.arraycopy(img.argb, (y0 + y) * img.width + x0, out, y * cw, cw);
        }
        return new QrDecoder.Image(cw, ch, out);
    }

    // ---------------------------------------------------------------- phase C

    private static String remainingVariants(QrDecoder.Image img, long deadlineNanos) {
        QrDecoder.Image small = downscale(img, FAST_EDGE, deadlineNanos);
        if (small == null) return null;
        int[] lum = luminance(small, deadlineNanos);
        if (lum == null) return null;
        QrDecoder.Image grey = grey(small, lum);
        String r = null;
        if (grey != null) {
            r = QrDecoder.decode(grey, deadlineNanos);
            if (r != null) return r;
        }
        if (System.nanoTime() >= deadlineNanos) return null;
        r = QrDecoder.decodeTryHarder(grey, deadlineNanos);
        if (r != null) return r;
        if (System.nanoTime() < deadlineNanos) {
            QrDecoder.Image bin = Binarize.sauvola(small, lum, 20, 0.1, deadlineNanos);
            if (bin != null) {
                r = QrDecoder.decode(bin, deadlineNanos);
                if (r != null) return r;
            }
        }
        if (System.nanoTime() < deadlineNanos) {
            QrDecoder.Image bin = Binarize.wolf(small, lum, 16, 0.2, deadlineNanos);
            if (bin != null) r = QrDecoder.decode(bin, deadlineNanos);
        }
        return r;
    }

    // ---------------------------------------------------------------- utilities

    /** Box-average downscale so the long edge lands at maxEdge. Returns the
     * source image unchanged when it is already small enough. */
    static QrDecoder.Image downscale(QrDecoder.Image img, int maxEdge, long deadlineNanos) {
        int w = img.width, h = img.height, m = Math.max(w, h);
        if (m <= maxEdge) return img;
        double f = (double) maxEdge / m;
        int nw = Math.max(1, (int) Math.round(w * f));
        int nh = Math.max(1, (int) Math.round(h * f));
        int[] out = new int[nw * nh];
        for (int y = 0; y < nh; y++) {
            if ((y & 0x0f) == 0 && System.nanoTime() >= deadlineNanos) return null;
            int sy0 = (int) ((long) y * h / nh);
            int sy1 = Math.max(sy0 + 1, (int) ((long) (y + 1) * h / nh));
            for (int x = 0; x < nw; x++) {
                int sx0 = (int) ((long) x * w / nw);
                int sx1 = Math.max(sx0 + 1, (int) ((long) (x + 1) * w / nw));
                long r = 0, g = 0, b = 0, n = 0;
                for (int yy = sy0; yy < sy1; yy++) {
                    int row = yy * w;
                    for (int xx = sx0; xx < sx1; xx++) {
                        int p = img.argb[row + xx];
                        r += (p >> 16) & 0xff;
                        g += (p >> 8) & 0xff;
                        b += p & 0xff;
                        n++;
                    }
                }
                out[y * nw + x] = 0xFF000000 | (int) (r / n) << 16 | (int) (g / n) << 8 | (int) (b / n);
            }
        }
        return new QrDecoder.Image(nw, nh, out);
    }

    /** Nearest-neighbour upscale to maxEdge for tiny crops (integer work only). */
    static QrDecoder.Image upscale(QrDecoder.Image img, int maxEdge, long deadlineNanos) {
        int w = img.width, h = img.height, m = Math.max(w, h);
        if (m >= maxEdge) return img;
        double f = (double) maxEdge / m;
        if (f > 8) f = 8; // a smaller crop gains nothing from a huge blow-up
        int nw = Math.max(1, (int) Math.round(w * f));
        int nh = Math.max(1, (int) Math.round(h * f));
        int[] out = new int[nw * nh];
        for (int y = 0; y < nh; y++) {
            if ((y & 0x3f) == 0 && System.nanoTime() >= deadlineNanos) return null;
            int sy = (int) ((long) y * h / nh);
            int row = sy * w;
            for (int x = 0; x < nw; x++) {
                out[y * nw + x] = img.argb[row + (int) ((long) x * w / nw)];
            }
        }
        return new QrDecoder.Image(nw, nh, out);
    }

    /** Grayscale values, 0..255. Returns null on deadline. */
    static int[] luminance(QrDecoder.Image img, long deadlineNanos) {
        int[] lum = new int[img.argb.length];
        for (int i = 0; i < lum.length; i++) {
            if ((i & 0x3fff) == 0 && System.nanoTime() >= deadlineNanos) return null;
            int p = img.argb[i];
            lum[i] = (((p >> 16) & 0xff) * 30 + ((p >> 8) & 0xff) * 59 + (p & 0xff) * 11) / 100;
        }
        return lum;
    }

    /** Otsu binarization with a deadline check per row. */
    static QrDecoder.Image otsu(QrDecoder.Image img, int[] lum, long deadlineNanos) {
        int[] hist = new int[256];
        for (int i = 0; i < lum.length; i++) {
            if ((i & 0x3fff) == 0 && System.nanoTime() >= deadlineNanos) return null;
            hist[lum[i]]++;
        }
        long total = lum.length, sumAll = 0;
        for (int i = 0; i < 256; i++) sumAll += (long) i * hist[i];
        long sumBg = 0, wBg = 0;
        double best = -1;
        int thr = 128;
        for (int i = 0; i < 256; i++) {
            wBg += hist[i];
            if (wBg == 0) continue;
            long wFg = total - wBg;
            if (wFg == 0) break;
            sumBg += (long) i * hist[i];
            double mb = (double) sumBg / wBg, mf = (double) (sumAll - sumBg) / wFg;
            double between = (double) wBg * wFg * (mb - mf) * (mb - mf);
            if (between > best) { best = between; thr = i; }
        }
        int[] px = new int[lum.length];
        for (int i = 0; i < lum.length; i++) {
            if ((i & 0x3fff) == 0 && System.nanoTime() >= deadlineNanos) return null;
            px[i] = lum[i] <= thr ? 0xFF000000 : 0xFFFFFFFF;
        }
        return new QrDecoder.Image(img.width, img.height, px);
    }

    private static QrDecoder.Image grey(QrDecoder.Image img, int[] lum) {
        int[] px = new int[lum.length];
        for (int i = 0; i < px.length; i++) px[i] = 0xFF000000 | lum[i] << 16 | lum[i] << 8 | lum[i];
        return new QrDecoder.Image(img.width, img.height, px);
    }

    private static QrDecoder.Image invert(QrDecoder.Image img, long deadlineNanos) {
        int[] px = new int[img.argb.length];
        for (int i = 0; i < px.length; i++) {
            if ((i & 0x3fff) == 0 && System.nanoTime() >= deadlineNanos) return img;
            px[i] = img.argb[i] ^ 0x00FFFFFF;
        }
        return new QrDecoder.Image(img.width, img.height, px);
    }
}
