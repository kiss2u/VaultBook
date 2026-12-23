package com.vaultbook.app.core;

/**
 * Scale-only centerCrop for the camera preview (1.0.17, corrected).
 *
 * The 1.0.14 rollback removed every transform, so the landscape camera
 * buffer (e.g. 3648x2736) is stretched into the portrait view
 * (e.g. 1060x2277) and the preview looks squashed sideways. This class
 * computes a UNIFORM scale + centre crop that shows the buffer
 * undistorted and upright — NO rotation, NO skew.
 *
 * Matrix convention (1.0.17, CORRECTED): texture -> view. The matrix
 * maps a BUFFER point to a VIEW point:
 *
 *   [ s  0  tx ]
 *   [ 0  s  ty ]
 *   [ 0  0  1  ]
 *
 * where s = max(viewW/bufW, viewH/bufH) (the uniform scale that makes
 * the buffer cover the view), tx = viewW/2 - bufW*s/2 and
 * ty = viewH/2 - bufH*s/2 (so the scaled buffer is centred in the view).
 *
 * Why this direction (see CHECKPOINT-22): 1.0.15 computed the INVERSE
 * matrix (view -> texture, the Camera2 sample's setRectToRect
 * convention). But the transform TextureView actually applies behaves
 * as a texture -> view placement, so the 1.0.15 matrix mapped the whole
 * 3648x2736 buffer to view coordinates x in [1187,5570] — completely
 * off the 1060x2277 view, hence a BLACK preview (camera STREAMING,
 * frames counting, nothing visible). Identity (1.0.14) is its own
 * inverse so it stayed visible; rotations about the centre also stayed
 * visible. Only the pure scale+translate with a +1187px x-offset went
 * off-screen. 1.0.16 rolled the transform back (visible but stretched);
 * 1.0.17 applies this corrected direction. PreviewScaleTest guards it:
 * the centre/coverage checks FAIL on the 1.0.15 direction and PASS on
 * this one.
 *
 * Trade-off (honest): the crop shows only the central band of the
 * buffer. For Joe's state (view 1060x2277, buffer 3648x2736)
 * s = 2277/2736 = 0.8322, so only the central ~35% of the buffer
 * width is visible (buffer x 1187..2461, full height). The QR has to
 * be aimed at the centre of the preview.
 *
 * Pure Java (no android.* imports) so the unit tests can run it on
 * the JVM. CameraActivity converts the 9 doubles into an
 * android.graphics.Matrix via setValues().
 */
public final class PreviewScale {

    private PreviewScale() {}

    /** The 9 values of the texture->view matrix, row-major (as for Matrix.setValues). */
    public static final class Transform {
        public final double scale;   // uniform scale s (view pixels per buffer pixel)
        public final double[] m;     // 9 values, row-major
        public Transform(double scale, double[] m) { this.scale = scale; this.m = m; }
    }

    /**
     * @return the scale-only centerCrop transform (texture -> view), or the
     *         identity transform when the inputs are invalid (never throws).
     */
    public static Transform compute(int viewW, int viewH, int bufW, int bufH) {
        if (viewW <= 0 || viewH <= 0 || bufW <= 0 || bufH <= 0) {
            return identity();
        }
        double s = Math.max((double) viewW / bufW, (double) viewH / bufH);
        if (!(s > 0) || Double.isInfinite(s) || Double.isNaN(s)) {
            return identity();
        }
        double tx = viewW / 2.0 - bufW * s / 2.0;
        double ty = viewH / 2.0 - bufH * s / 2.0;
        double[] m = new double[] {
            s, 0, tx,
            0, s, ty,
            0, 0, 1
        };
        return new Transform(s, m);
    }

    /** Identity (no transform). Used for invalid input. */
    public static Transform identity() {
        return new Transform(1.0, new double[] {1, 0, 0, 0, 1, 0, 0, 0, 1});
    }

    /** Maps a BUFFER point (bx,by) to VIEW coordinates through the transform. */
    public static double[] map(Transform t, double x, double y) {
        double[] m = t.m;
        return new double[] { m[0] * x + m[1] * y + m[2], m[3] * x + m[4] * y + m[5] };
    }

    /**
     * Maps a VIEW point (x,y) back to BUFFER coordinates (the inverse of
     * {@link #map}). Only valid for the scale-only matrices compute()
     * produces (uniform positive scale, no rotation/skew); returns the
     * input unchanged when the scale is 0.
     */
    public static double[] mapInverse(Transform t, double x, double y) {
        double[] m = t.m;
        if (m[0] == 0 || m[4] == 0) return new double[] { x, y };
        return new double[] { (x - m[2]) / m[0], (y - m[5]) / m[4] };
    }
}
