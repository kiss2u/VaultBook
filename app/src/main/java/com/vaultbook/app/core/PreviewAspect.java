package com.vaultbook.app.core;

public final class PreviewAspect {
    public static final class Rect {
        public final int x;
        public final int y;
        public final int width;
        public final int height;

        Rect(int x, int y, int width, int height) {
            this.x = x;
            this.y = y;
            this.width = width;
            this.height = height;
        }
    }

    private PreviewAspect() {}

    /** Center-crop (COVER) layout: the preview fills the container, scaled
     * uniformly by the same factor in both axes, and the overflow is cropped
     * by the parent. Stretching is impossible by construction. x/y may be
     * negative; clamping the rectangle instead would stretch the preview. */
    public static Rect cover(int previewWidth, int previewHeight, int sensorOrientation,
                             int containerWidth, int containerHeight) {
        if (previewWidth <= 0 || previewHeight <= 0 || containerWidth <= 0 || containerHeight <= 0) {
            return null;
        }
        int quarter = ((sensorOrientation % 180) + 180) % 180;
        int effectiveWidth = quarter == 90 ? previewHeight : previewWidth;
        int effectiveHeight = quarter == 90 ? previewWidth : previewHeight;
        double scale = Math.max((double) containerWidth / effectiveWidth,
                (double) containerHeight / effectiveHeight);
        int width = Math.max(containerWidth, (int) Math.round(effectiveWidth * scale));
        int height = Math.max(containerHeight, (int) Math.round(effectiveHeight * scale));
        return new Rect((containerWidth - width) / 2, (containerHeight - height) / 2, width, height);
    }

    /** Maps a touch point in the preview view (fraction 0..1) to the camera
     * sensor coordinate space (fraction 0..1) so AF/AE metering regions land
     * where the user tapped. rotation is the sensor orientation. */
    public static double[] metering(double vx, double vy, int sensorOrientation) {
        double x = Math.max(0, Math.min(1, vx));
        double y = Math.max(0, Math.min(1, vy));
        int quarter = ((sensorOrientation % 360) + 360) % 360;
        double sx, sy;
        if (quarter == 90) { sx = y; sy = 1 - x; }
        else if (quarter == 180) { sx = 1 - x; sy = 1 - y; }
        else if (quarter == 270) { sx = 1 - y; sy = x; }
        else { sx = x; sy = y; }
        return new double[] {sx, sy};
    }

    public static Rect fit(int previewWidth, int previewHeight, int sensorOrientation,
                           int containerWidth, int containerHeight) {
        if (previewWidth <= 0 || previewHeight <= 0 || containerWidth <= 0 || containerHeight <= 0) {
            return null;
        }
        int quarter = ((sensorOrientation % 180) + 180) % 180;
        boolean portrait = quarter == 90;
        int effectiveWidth = portrait ? previewHeight : previewWidth;
        int effectiveHeight = portrait ? previewWidth : previewHeight;

        int width;
        int height;
        if ((long) effectiveWidth * containerHeight > (long) effectiveHeight * containerWidth) {
            width = containerWidth;
            height = Math.max(1, (int) Math.round((double) containerWidth * effectiveHeight / effectiveWidth));
        } else {
            height = containerHeight;
            width = Math.max(1, (int) Math.round((double) containerHeight * effectiveWidth / effectiveHeight));
        }
        width = Math.min(width, containerWidth);
        height = Math.min(height, containerHeight);
        return new Rect((containerWidth - width) / 2, (containerHeight - height) / 2, width, height);
    }
}
