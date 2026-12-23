package com.vaultbook.app.core.qr;

/**
 * Camera2 live-frame bridge: copies the Y plane of a YUV_420_888 frame into
 * the ARGB image QrDecoder already understands. The decoder itself is
 * unchanged, so the four-rotation (1.0.13) and perspective (1.0.15) fixes
 * stay in force. No Android classes here: this can be tested without a camera.
 */
public final class YuvFrameDecoder {
    private static final int MAX_SIDE = 1280;

    private YuvFrameDecoder() {}

    /** Hard per-frame budget (1.0.37). The live loop throttles attempts to
     * one per 120 ms behind a single-flight flag, so an uncapped Java
     * fallback frame (measured worst ~4 s on synthetic 1280x720, avg >1 s
     * over hostile frames) stalls every following scan attempt. 600 ms
     * bounds the stall to under 2 attempts/s worst case; the preview never
     * waits either way, and the next frame retries with fresh focus/light.
     * Native calls cannot be interrupted but are fast on device (and
     * absent on the JVM); every Java stage below is deadline-sliced. */
    public static final long FRAME_BUDGET_MS = 600;

    /** Decodes one Y plane; pixelStride/rowStride are from Image.Plane. */
    public static String decode(byte[] yPlane, int width, int height, int rowStride, int pixelStride) {
        return decode(yPlane, width, height, rowStride, pixelStride, FRAME_BUDGET_MS);
    }

    public static String decode(byte[] yPlane, int width, int height, int rowStride,
                         int pixelStride, long budgetMs) {
        if (yPlane == null || width <= 0 || height <= 0 || rowStride <= 0 || pixelStride <= 0) return null;
        long needed = (long) (height - 1) * rowStride + (long) (width - 1) * pixelStride + 1;
        if (needed > yPlane.length) return null;
        long deadline = System.nanoTime() + budgetMs * 1_000_000L;

        int maxSide = Math.max(width, height);
        int outW = width, outH = height;
        if (maxSide > MAX_SIDE) {
            outW = Math.max(1, Math.round(width * (float) MAX_SIDE / maxSide));
            outH = Math.max(1, Math.round(height * (float) MAX_SIDE / maxSide));
        }
        byte[] gray = new byte[outW * outH];
        for (int y = 0; y < outH; y++) {
            int sy = (int) ((long) y * height / outH);
            int row = sy * rowStride;
            for (int x = 0; x < outW; x++) {
                int sx = (int) ((long) x * width / outW);
                int value = yPlane[row + sx * pixelStride] & 0xff;
                // Camera Y is usually video-range (16..235); stretch it so
                // QrDecoder.dark() sees the same black/white levels as a PNG.
                int lum = (value - 16) * 255 / 219;
                if (lum < 0) lum = 0;
                if (lum > 255) lum = 255;
                gray[y * outW + x] = (byte) lum;
            }
        }
        String nativeText = ZxingCppDecoder.decodeGray(gray, outW, outH);
        if (nativeText != null) return nativeText;
        // 1.0.37: the on-screen guide is only ~72% of the screen width, so a
        // small QR (TEST4: 220 px centre frame) fills only part of the frame
        // and the full-frame finder pass misses it. Native guide crop next,
        // cropped straight from the gray plane: preparing the 2x-upscaled
        // ARGB guide + luminance first measured as a large slice of the
        // frame budget on big frames and starved the Java stages.
        int[] guideBox = centerCrop(outW, outH, GUIDE_FRAC);
        byte[] guideGray = new byte[guideBox[2] * guideBox[3]];
        for (int y = 0; y < guideBox[3]; y++) {
            System.arraycopy(gray, (guideBox[1] + y) * outW + guideBox[0],
                    guideGray, y * guideBox[2], guideBox[2]);
        }
        String guideNative = ZxingCppDecoder.decodeGray(guideGray, guideBox[2], guideBox[3]);
        if (guideNative != null) return guideNative;
        QrDecoder.Image full = new QrDecoder.Image(outW, outH, argb(gray, outW, outH));
        // Java full frame before Java guide: when the QR fills the frame
        // the guide crop cuts it, and the partial-finder grid search is
        // the most expensive failing stage measured (~300 ms warm on a
        // 141 px crop); it must not burn the slice the full decode needs.
        // A small centred QR still reaches the guide stage with >half the
        // budget left (guide decode measured 10-24 ms warm).
        String fullText = QrDecoder.decode(full, slice(deadline, 0.45));
        if (fullText != null) return fullText;
        if (System.nanoTime() >= deadline) return null;
        // 2x upscale so the guide crop's modules are sampled reliably (the
        // same helper the 1.0.36 0.66 crop uses).
        QrDecoder.Image guide = bigger(crop(full, guideBox));
        String guideText = QrDecoder.decode(guide, slice(deadline, 0.55));
        if (guideText != null) return guideText;
        if (System.nanoTime() >= deadline) return null;
        // Classic centre crop (66%) enlarged, plus the try-harder variants,
        // rescues blurry monitor codes and screen moire.
        QrDecoder.Image crop66 = bigger(crop(full, centerCrop(outW, outH, 0.66f)));
        String cropped = QrDecoder.decode(crop66, slice(deadline, 0.55));
        if (cropped != null) return cropped;
        if (System.nanoTime() >= deadline) return null;
        return QrDecoder.decodeTryHarder(crop66, deadline);
    }

    /** End of a stage: a fraction of the frame time still left. */
    private static long slice(long deadline, double frac) {
        long now = System.nanoTime();
        if (now >= deadline) return now;
        return now + (long) ((deadline - now) * frac);
    }

    private static int[] argb(byte[] gray, int w, int h) {
        int[] px = new int[w * h];
        for (int i = 0; i < px.length; i++) {
            int lum = gray[i] & 0xff;
            px[i] = 0xFF000000 | (lum << 16) | (lum << 8) | lum;
        }
        return px;
    }

    /** Guide-size crop as a fraction of the frame (matches ScanActivity's
     * 0.72 screen width, with margin for guide-vs-frame aspect mismatch). */
    private static final float GUIDE_FRAC = 0.72f;

    private static int[] centerCrop(int w, int h, float frac) {
        int cw = Math.max(16, Math.round(w * frac)), ch = Math.max(16, Math.round(h * frac));
        return new int[]{(w - cw) / 2, (h - ch) / 2, cw, ch};
    }

    private static QrDecoder.Image crop(QrDecoder.Image img, int[] box) {
        int x0 = box[0], y0 = box[1], cw = box[2], ch = box[3];
        int[] out = new int[cw * ch];
        for (int y = 0; y < ch; y++) {
            System.arraycopy(img.argb, (y0 + y) * img.width + x0, out, y * cw, cw);
        }
        return new QrDecoder.Image(cw, ch, out);
    }

    /** 2x nearest-neighbour upscale: small crops need module pixels to be
     * sampled reliably by the grid reader. */
    private static QrDecoder.Image bigger(QrDecoder.Image img) {
        int w = img.width, h = img.height, nw = w * 2, nh = h * 2;
        int[] out = new int[nw * nh];
        for (int y = 0; y < nh; y++) {
            int row = (y / 2) * w;
            int dst = y * nw;
            for (int x = 0; x < nw; x++) out[dst + x] = img.argb[row + x / 2];
        }
        return new QrDecoder.Image(nw, nh, out);
    }
}
