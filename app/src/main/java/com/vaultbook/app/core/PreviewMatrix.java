package com.vaultbook.app.core;

/**
 * TextureView transform for the camera preview: undoes the anisotropic
 * stretch of the ALREADY-UPRIGHT SurfaceTexture content, so the picture is
 * shown at one uniform scale (center-crop COVER) with no rotation term.
 *
 * The SurfaceTexture transform applied by the camera HAL already contains the
 * sensor rotation, so what reaches TextureView is upright and merely stretched
 * to fill the view (effective dims bufH x bufW when the rotation is 90/270).
 * 1.0.27 added an explicit Rot(90) in buffer space on top of that, which
 * rotated the picture a second time (preview sideways on Joe's device), and
 * it ignored that setTransform works in VIEW pixel space on the already
 * stretched content.
 *
 * Layout: v = T(viewCenter) * diag(kx,ky) * T(-viewCenter) * p, with one of
 * kx/ky equal to 1 and the other >= 1 (the cropped axis).
 */
public final class PreviewMatrix {
    private PreviewMatrix() {}

    /**
     * @param viewW  view width in pixels
     * @param viewH  view height in pixels
     * @param bufW   preview buffer width (sensor orientation, unrotated)
     * @param bufH   preview buffer height
     * @param rotationDeg clockwise display rotation for the buffer (0/90/180/270)
     * @return 9 row-major values for Matrix.setValues; identity on bad input
     */
    public static double[] compute(int viewW, int viewH, int bufW, int bufH, int rotationDeg) {
        double[] identity = {1, 0, 0, 0, 1, 0, 0, 0, 1};
        if (viewW <= 0 || viewH <= 0 || bufW <= 0 || bufH <= 0) return identity;
        int r = ((rotationDeg % 360) + 360) % 360;
        boolean swapped = r == 90 || r == 270;
        double effW = swapped ? bufH : bufW;
        double effH = swapped ? bufW : bufH;
        double s = Math.max(viewW / effW, viewH / effH);   // uniform displayed scale
        double kx = s * effW / viewW;
        double ky = s * effH / viewH;
        return new double[]{kx, 0, viewW / 2.0 * (1 - kx), 0, ky, viewH / 2.0 * (1 - ky), 0, 0, 1};
    }

    /** Maps a view point through the matrix (stretched view -> corrected view). */
    public static double[] map(double[] m, double x, double y) {
        return new double[]{m[0] * x + m[1] * y + m[2], m[3] * x + m[4] * y + m[5]};
    }
}
