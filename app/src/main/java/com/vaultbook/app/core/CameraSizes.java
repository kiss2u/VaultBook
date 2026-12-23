package com.vaultbook.app.core;

/** Pure size selection for the three camera outputs. No Android classes here:
 * the same rules can be tested without a camera. */
public final class CameraSizes {
    public static final int PREVIEW_MAX_WIDTH = 1920;
    public static final int ANALYSIS_MAX_SIDE = 1280;
    public static final int STILL_MAX_WIDTH = 1920;
    public static final int FALLBACK_WIDTH = 1280;
    public static final int FALLBACK_HEIGHT = 720;

    public static final class Size {
        public final int width;
        public final int height;

        public Size(int width, int height) {
            this.width = width;
            this.height = height;
        }

        @Override public String toString() { return width + "x" + height; }
    }

    public static final class Choice {
        public final Size preview;
        public final Size analysis;
        public final Size still;

        private Choice(Size preview, Size analysis, Size still) {
            this.preview = preview;
            this.analysis = analysis;
            this.still = still;
        }
    }

    private CameraSizes() {}

    /** Preview size closest (in aspect) to targetAspect and under the width cap;
     * area breaks ties. Invalid target falls back to the plain largest rule. */
    public static Size previewFor(Size[] sizes, double targetAspect) {
        if (sizes == null) return new Size(FALLBACK_WIDTH, FALLBACK_HEIGHT);
        if (!(targetAspect > 0) || Double.isInfinite(targetAspect) || Double.isNaN(targetAspect)) {
            return largest(sizes, PREVIEW_MAX_WIDTH, Integer.MAX_VALUE);
        }
        Size best = null;
        double bestScore = Double.MAX_VALUE;
        long bestArea = 0;
        for (Size size : sizes) {
            if (size == null || size.width <= 0 || size.height <= 0) continue;
            if (size.width > PREVIEW_MAX_WIDTH) continue;
            double aspect = (double) size.width / size.height;
            double score = Math.abs(Math.log(aspect / targetAspect));
            long area = (long) size.width * size.height;
            double tolerance = 0.35;
            if (score > tolerance) continue;
            if (score < bestScore - 1e-9 || (Math.abs(score - bestScore) <= 1e-9 && area > bestArea)) {
                best = size;
                bestScore = score;
                bestArea = area;
            }
        }
        return best == null ? largest(sizes, PREVIEW_MAX_WIDTH, Integer.MAX_VALUE) : best;
    }

    public static Choice choose(Size[] previewSizes, Size[] analysisSizes, Size[] stillSizes) {
        return new Choice(
                largest(previewSizes, PREVIEW_MAX_WIDTH, Integer.MAX_VALUE),
                analysis(analysisSizes),
                largest(stillSizes, STILL_MAX_WIDTH, Integer.MAX_VALUE));
    }

    private static Size analysis(Size[] sizes) {
        if (sizes != null) {
            for (Size size : sizes) {
                if (size != null && size.width == FALLBACK_WIDTH && size.height == FALLBACK_HEIGHT) {
                    return new Size(FALLBACK_WIDTH, FALLBACK_HEIGHT);
                }
            }
        }
        return largest(sizes, Integer.MAX_VALUE, ANALYSIS_MAX_SIDE);
    }

    private static Size largest(Size[] sizes, int maxWidth, int maxSide) {
        Size best = null;
        long bestArea = 0;
        if (sizes != null) {
            for (Size size : sizes) {
                if (size == null || size.width <= 0 || size.height <= 0) continue;
                if (size.width > maxWidth || Math.max(size.width, size.height) > maxSide) continue;
                long area = (long) size.width * size.height;
                if (best == null || area > bestArea) {
                    best = size;
                    bestArea = area;
                }
            }
        }
        return best == null ? new Size(FALLBACK_WIDTH, FALLBACK_HEIGHT) : best;
    }
}
