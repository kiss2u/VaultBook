package com.vaultbook.app.core;

/** Pure AF-mode selection: continuous picture, else continuous video, else auto. */
public final class CameraFocus {
    public static final int OFF = 0;
    public static final int AUTO = 1;
    public static final int CONTINUOUS_VIDEO = 3;
    public static final int CONTINUOUS_PICTURE = 4;

    private CameraFocus() {}

    public static int choose(int[] availableModes) {
        if (availableModes == null || availableModes.length == 0) return AUTO;
        if (contains(availableModes, CONTINUOUS_PICTURE)) return CONTINUOUS_PICTURE;
        if (contains(availableModes, CONTINUOUS_VIDEO)) return CONTINUOUS_VIDEO;
        if (contains(availableModes, AUTO)) return AUTO;
        return OFF;
    }

    private static boolean contains(int[] modes, int mode) {
        for (int m : modes) if (m == mode) return true;
        return false;
    }

    /** Metering rect (normalised 0..1 centre + 0.2 half-size) in an
     * active-array rect. Returns null for invalid input. */
    public static int[] region(double cx, double cy, int activeWidth, int activeHeight) {
        if (activeWidth <= 0 || activeHeight <= 0) return null;
        double half = 0.2;
        int l = clamp((int) Math.round((cx - half) * activeWidth), activeWidth);
        int t = clamp((int) Math.round((cy - half) * activeHeight), activeHeight);
        int r = clamp((int) Math.round((cx + half) * activeWidth), activeWidth);
        int b = clamp((int) Math.round((cy + half) * activeHeight), activeHeight);
        if (r - l < 2 || b - t < 2) return null;
        return new int[]{l, t, r, b};
    }

    private static int clamp(int v, int max) { return v < 0 ? 0 : (v > max ? max : v); }

    /** Score a back camera for QR scanning. The first back camera is not
     * always the main one: ultra-wide/tele modules may be fixed-focus or
     * hunt badly at monitor distance. Prefer continuous AF, a real focus
     * motor (minFocusDistance > 0), a normal focal length and a big sensor. */
    public static double cameraScore(boolean back, int[] afModes, float minFocusDistance,
                                     float focalLength, long activeArea) {
        if (!back) return -1;
        double score = 0;
        if (contains(afModes == null ? new int[0] : afModes, CONTINUOUS_PICTURE)) score += 40;
        else if (contains(afModes == null ? new int[0] : afModes, CONTINUOUS_VIDEO)) score += 30;
        else if (contains(afModes == null ? new int[0] : afModes, AUTO)) score += 15;
        if (minFocusDistance > 0) score += 30;
        if (focalLength > 0) score -= Math.abs(focalLength - 5.0) * 4;
        if (activeArea > 0) score += Math.min(20, Math.log10(activeArea) * 2);
        return score;
    }

    public static float clampZoom(float zoom, float maxZoom) {
        float cap = Math.max(1f, Math.min(3f, maxZoom <= 0 ? 1f : maxZoom));
        if (Float.isNaN(zoom) || zoom < 1f) return 1f;
        return Math.min(zoom, cap);
    }

    /** Centered SCALER_CROP_REGION for a digital zoom factor. */
    public static int[] zoomCrop(int activeWidth, int activeHeight, float zoom) {
        if (activeWidth <= 0 || activeHeight <= 0 || zoom <= 1.01f) return null;
        int w = Math.max(2, Math.round(activeWidth / zoom));
        int h = Math.max(2, Math.round(activeHeight / zoom));
        int l = (activeWidth - w) / 2, t = (activeHeight - h) / 2;
        return new int[]{l, t, l + w, t + h};
    }
}
