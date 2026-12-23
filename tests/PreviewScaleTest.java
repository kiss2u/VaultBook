import com.vaultbook.app.core.PreviewScale;

/**
 * Unit tests for the 1.0.17 CORRECTED scale-only centerCrop (no rotation).
 *
 * Direction: texture -> view. PreviewScale.map() takes a BUFFER point and
 * returns a VIEW point; PreviewScale.mapInverse() does the reverse.
 *
 * THE GUARD (why this test exists): 1.0.15 computed the INVERSE matrix
 * (view -> texture, the Camera2 sample's setRectToRect convention). The
 * transform TextureView actually applies behaves as a texture -> view
 * placement, so the 1.0.15 matrix mapped the whole 3648x2736 buffer to
 * view coordinates x in [1187,5570] — completely off the 1060x2277 view,
 * hence a BLACK preview on Joe's phone (CHECKPOINT-22). The checks below
 * FAIL on that old direction and PASS on the corrected one.
 *
 * NOTE on the on-screen condition: under a centerCrop the buffer corners
 * are INTENTIONALLY outside the view (that is what "crop" means — the
 * scaled buffer is wider than the view, the sides are cut off). So
 * "all four buffer corners inside the view" is the WRONG check here.
 * The correct on-screen condition is COVERAGE + CENTRE: the mapped
 * buffer must fully cover the view rectangle (its corner extents must
 * bracket the view) and the buffer centre must land on the view centre.
 * Zero coverage is exactly the 1.0.15 black screen.
 */
public class PreviewScaleTest {
    static int fails = 0;
    static void check(boolean c, String n) { if (c) System.out.println("  PASS  " + n); else { System.out.println("  FAIL  " + n); fails++; } }
    static boolean near(double a, double b, double tol) { return Math.abs(a - b) <= tol; }
    /** Apply a raw 9-value row-major matrix to a point (used for the old-direction guard). */
    static double[] mapRaw(double[] m, double x, double y) {
        return new double[] { m[0] * x + m[1] * y + m[2], m[3] * x + m[4] * y + m[5] };
    }
    /** The 1.0.15 matrix (view -> texture), built directly from its formula. */
    static double[] oldMatrix(int viewW, int viewH, int bufW, int bufH) {
        double s = Math.max((double) viewW / bufW, (double) viewH / bufH);
        double inv = 1.0 / s;
        double cx = viewW / 2.0, cy = viewH / 2.0;
        double bcx = bufW / 2.0, bcy = bufH / 2.0;
        return new double[] {
            inv, 0, bcx - cx * inv,
            0, inv, bcy - cy * inv,
            0, 0, 1
        };
    }

    public static void main(String[] a) {
        // ---- Joe's exact state: view 1060x2277, buffer 3648x2736 ----
        // s = max(1060/3648, 2277/2736) = 2277/2736 = 0.83224.
        // tx = 530 - 1824*s = -988, ty = 1138.5 - 1368*s = 0.
        PreviewScale.Transform t = PreviewScale.compute(1060, 2277, 3648, 2736);
        check(near(t.scale, 2277.0 / 2736.0, 1e-9), "Joe state scale = 2277/2736, got " + t.scale);
        check(near(t.m[0], 2277.0 / 2736.0, 1e-9) && near(t.m[4], 2277.0 / 2736.0, 1e-9)
                && near(t.m[2], -988.0, 1e-9) && near(t.m[5], 0.0, 1e-9),
                "Joe state matrix [s,0,-988; 0,s,0], got " + t.m[0] + "," + t.m[2] + "," + t.m[4] + "," + t.m[5]);
        // Scale-only, uniform, positive: no rotation or skew, image upright.
        check(t.m[1] == 0 && t.m[3] == 0 && t.m[6] == 0 && t.m[7] == 0 && t.m[8] == 1 && t.m[0] > 0 && t.m[4] > 0,
                "Joe state matrix is scale-only, uniform, upright");
        // Buffer centre -> view centre.
        double[] c = PreviewScale.map(t, 1824, 1368);
        check(near(c[0], 530, 0.5) && near(c[1], 1138.5, 0.5),
                "Joe state buffer centre -> view centre (530,1138.5), got " + c[0] + "," + c[1]);
        // COVERAGE (the anti-black-screen check): the mapped buffer's corner
        // extents must bracket the whole view, so no part of the view is empty.
        double[] b00 = PreviewScale.map(t, 0, 0);
        double[] bW0 = PreviewScale.map(t, 3648, 0);
        double[] b0H = PreviewScale.map(t, 0, 2736);
        double[] bWH = PreviewScale.map(t, 3648, 2736);
        check(near(b00[0], -988, 0.5) && near(b00[1], 0, 0.5), "Joe state buffer TL -> (-988,0), got " + b00[0] + "," + b00[1]);
        check(near(bW0[0], 2048, 0.5) && near(bW0[1], 0, 0.5), "Joe state buffer TR -> (2048,0), got " + bW0[0] + "," + bW0[1]);
        check(near(b0H[0], -988, 0.5) && near(b0H[1], 2277, 0.5), "Joe state buffer BL -> (-988,2277), got " + b0H[0] + "," + b0H[1]);
        check(near(bWH[0], 2048, 0.5) && near(bWH[1], 2277, 0.5), "Joe state buffer BR -> (2048,2277), got " + bWH[0] + "," + bWH[1]);
        check(b00[0] < 0 && bW0[0] > 1060 && b00[1] <= 0 && b0H[1] >= 2277,
                "Joe state mapped buffer covers the whole view (no black region)");
        // INVERSE coverage: the four view corners map back INSIDE the buffer.
        double[] v00 = PreviewScale.mapInverse(t, 0, 0);
        double[] vW0 = PreviewScale.mapInverse(t, 1060, 0);
        double[] v0H = PreviewScale.mapInverse(t, 0, 2277);
        double[] vWH = PreviewScale.mapInverse(t, 1060, 2277);
        check(near(v00[0], 1187.16, 0.5) && near(v00[1], 0, 0.5), "Joe state view TL -> buffer (1187,0), got " + v00[0] + "," + v00[1]);
        check(near(vW0[0], 2460.84, 0.5) && near(vW0[1], 0, 0.5), "Joe state view TR -> buffer (2461,0), got " + vW0[0] + "," + vW0[1]);
        check(near(v0H[0], 1187.16, 0.5) && near(v0H[1], 2736, 0.5), "Joe state view BL -> buffer (1187,2736), got " + v0H[0] + "," + v0H[1]);
        check(near(vWH[0], 2460.84, 0.5) && near(vWH[1], 2736, 0.5), "Joe state view BR -> buffer (2461,2736), got " + vWH[0] + "," + vWH[1]);
        check(v00[0] >= 0 && vW0[0] <= 3648 && v00[1] >= 0 && v0H[1] <= 2736,
                "Joe state view corners land inside the buffer");
        // Undistorted: the view aspect (1060/2277 = 0.4655) equals the
        // visible buffer aspect (1273.7/2736 = 0.4655).
        double viewAspect = 1060.0 / 2277.0;
        double bufAspect = (vW0[0] - v00[0]) / (v0H[1] - v00[1]);
        check(near(viewAspect, bufAspect, 1e-6), "Joe state undistorted (aspects match): " + viewAspect + " vs " + bufAspect);

        // ---- THE GUARD: the 1.0.15 direction must FAIL these same checks ----
        double[] old = oldMatrix(1060, 2277, 3648, 2736);
        double[] oldC = mapRaw(old, 1824, 1368);
        check(!(oldC[0] >= 0 && oldC[0] <= 1060 && oldC[1] >= 0 && oldC[1] <= 2277),
                "GUARD old direction: buffer centre maps OFF-screen, got " + oldC[0] + "," + oldC[1]);
        double[] old00 = mapRaw(old, 0, 0);
        double[] oldW0 = mapRaw(old, 3648, 0);
        check(!(old00[0] < 0 && oldW0[0] > 1060),
                "GUARD old direction: mapped buffer does NOT cover the view (x " + old00[0] + ".." + oldW0[0] + " vs view 0..1060) -> black");
        // Round-trip: new then old returns the original point (the new matrix
        // is exactly the inverse of the old direction).
        double[] rt = mapRaw(old, PreviewScale.map(t, 100, 200)[0], PreviewScale.map(t, 100, 200)[1]);
        check(near(rt[0], 100, 1e-6) && near(rt[1], 200, 1e-6),
                "new then old round-trips (100,200), got " + rt[0] + "," + rt[1]);

        // ---- Landscape view with a square buffer: full width, central band vertically ----
        PreviewScale.Transform t2 = PreviewScale.compute(1920, 1080, 1000, 1000);
        check(near(t2.scale, 1.92, 1e-9), "landscape scale = 1.92, got " + t2.scale);
        check(near(t2.m[2], 0, 1e-9) && near(t2.m[5], -420, 1e-9),
                "landscape tx=0, ty=-420, got " + t2.m[2] + "," + t2.m[5]);
        double[] lc = PreviewScale.map(t2, 500, 500);
        check(near(lc[0], 960, 0.5) && near(lc[1], 540, 0.5), "landscape centre -> view centre, got " + lc[0] + "," + lc[1]);
        double[] l00 = PreviewScale.map(t2, 0, 0);
        double[] lWH = PreviewScale.map(t2, 1000, 1000);
        check(l00[0] <= 0 && lWH[0] >= 1920 && l00[1] <= 0 && lWH[1] >= 1080,
                "landscape mapped buffer covers the view");
        double[] li00 = PreviewScale.mapInverse(t2, 0, 0);
        double[] liWH = PreviewScale.mapInverse(t2, 1920, 1080);
        check(near(li00[0], 0, 0.5) && near(li00[1], 218.75, 0.5), "landscape view TL -> (0,218.75), got " + li00[0] + "," + li00[1]);
        check(near(liWH[0], 1000, 0.5) && near(liWH[1], 781.25, 0.5), "landscape view BR -> (1000,781.25), got " + liWH[0] + "," + liWH[1]);

        // Invalid input -> identity, never throws.
        PreviewScale.Transform ti = PreviewScale.compute(0, 1080, 1000, 1000);
        check(ti.scale == 1.0 && ti.m[0] == 1 && ti.m[4] == 1 && ti.m[2] == 0 && ti.m[5] == 0, "zero view width -> identity");
        PreviewScale.Transform ti2 = PreviewScale.compute(1080, 1920, -5, 1000);
        check(ti2.scale == 1.0, "negative buffer width -> identity");

        System.out.println(fails == 0 ? "ALL PREVIEW SCALE TESTS PASSED" : fails + " FAILED");
        if (fails > 0) System.exit(1);
    }
}
