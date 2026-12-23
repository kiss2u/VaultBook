import com.vaultbook.app.core.CameraFocus;
import com.vaultbook.app.core.CameraSizes;
import com.vaultbook.app.core.PreviewAspect;
import com.vaultbook.app.core.PreviewMatrix;

/** 1.0.28 camera math: view-space cover correction (no rotation), aspect-picked preview size, AF. */
public final class PreviewMatrixTest {
    static int fails;
    static final double EPS = 1e-6;

    static void check(boolean c, String n) {
        if (!c) { fails++; System.out.println("FAIL: " + n); }
    }
    static boolean near(double a, double b, double t) { return Math.abs(a - b) <= t; }
    static final double[] ID = {1, 0, 0, 0, 1, 0, 0, 0, 1};
    static boolean same(double[] a, double[] b) {
        for (int i = 0; i < 9; i++) if (!near(a[i], b[i], EPS)) return false;
        return true;
    }

    public static void main(String[] a) {
        int vw = 1060, vh = 1413;      // Joe's view
        int bw = 1920, bh = 1440;      // 1.0.26 buffer

        // Joe's device (1.0.27 overlay): view 1060x2277, buffer 1584x720, rotation 90.
        double[] m = PreviewMatrix.compute(1060, 2277, 1584, 720, 90);
        check(near(m[0], 1.0, EPS), "Joe: kx == 1, got " + m[0]);
        check(near(m[4], 1.024, 1e-3), "Joe: ky ~= 1.024, got " + m[4]);
        check(m[1] == 0 && m[3] == 0, "Joe: no rotation term");
        check(near(m[6], 0, EPS) && near(m[7], 0, EPS) && near(m[8], 1, EPS), "Joe: affine tail");
        check(near(m[2], 1060 / 2.0 * (1 - m[0]), EPS) && near(m[5], 2277 / 2.0 * (1 - m[4]), EPS),
                "Joe: scales about the view centre");
        double[] c = PreviewMatrix.map(m, 1060 / 2.0, 2277 / 2.0);
        check(near(c[0], 1060 / 2.0, EPS) && near(c[1], 2277 / 2.0, EPS), "Joe: centre maps to centre");
        check(m[0] >= 1 && m[4] >= 1, "Joe: still covers the view (crop, no gap)");
        // Displayed scale must be uniform: stretch (view/effective) * correction == s.
        double s = Math.max(1060 / 720.0, 2277 / 1584.0);
        check(near(m[0] * 1060 / 720.0, s, EPS) && near(m[4] * 2277 / 1584.0, s, EPS),
                "Joe: displayed scale uniform, s=" + s);
        check(near(PreviewMatrix.compute(1060, 2277, 1584, 720, 450)[4], m[4], EPS), "450 normalises to 90");

        // rot 0: landscape buffer into a portrait view, no swap -> ky == 1, kx crops.
        double[] l = PreviewMatrix.compute(1060, 2277, 1584, 720, 0);
        check(near(l[4], 1.0, EPS), "rot 0: ky == 1, got " + l[4]);
        check(l[0] > 1 && l[1] == 0 && l[3] == 0, "rot 0: kx crops, no rotation");
        double s0 = Math.max(1060 / 1584.0, 2277 / 720.0);
        check(near(l[0] * 1060 / 1584.0, s0, EPS) && near(l[4] * 2277 / 720.0, s0, EPS), "rot 0: displayed scale uniform");
        double[] lc = PreviewMatrix.map(l, 1060 / 2.0, 2277 / 2.0);
        check(near(lc[0], 1060 / 2.0, EPS) && near(lc[1], 2277 / 2.0, EPS), "rot 0: centre maps to centre");

        // rot 270 swaps like 90; rot 180 does not swap like 0.
        double[] r270 = PreviewMatrix.compute(1060, 2277, 1584, 720, 270);
        double[] r180 = PreviewMatrix.compute(1060, 2277, 1584, 720, 180);
        check(same(r270, m), "rot 270 == rot 90 (swap)");
        check(same(r180, l), "rot 180 == rot 0 (no swap)");

        // Invalid input -> identity.
        check(same(PreviewMatrix.compute(0, 1080, 1000, 1000, 90), ID), "zero view -> identity");
        check(same(PreviewMatrix.compute(1080, 1920, -1, 1000, 0), ID), "negative buffer -> identity");

        // Preview size picker: prefers the 3:4 (1440x1080) over 4:3 1920x1440.
        CameraSizes.Size pick = CameraSizes.previewFor(new CameraSizes.Size[]{
                new CameraSizes.Size(1920, 1440), new CameraSizes.Size(1280, 720),
                new CameraSizes.Size(640, 480)}, 4.0 / 3.0);
        check("1920x1440".equals(pick.toString()), "4:3 target picks 1920x1440, got " + pick);
        pick = CameraSizes.previewFor(new CameraSizes.Size[]{
                new CameraSizes.Size(1920, 1440), new CameraSizes.Size(1280, 720),
                new CameraSizes.Size(640, 480)}, 16.0 / 9.0);
        check("1280x720".equals(pick.toString()), "16:9 target picks 1280x720, got " + pick);
        pick = CameraSizes.previewFor(new CameraSizes.Size[]{new CameraSizes.Size(1920, 1440)}, Double.NaN);
        check("1920x1440".equals(pick.toString()), "invalid aspect falls back to largest");

        // Center-crop cover rect is not clamped (clamping would stretch).
        PreviewAspect.Rect cover = PreviewAspect.cover(1440, 1080, 90, 1060, 1413);
        check(cover.width >= 1060 && cover.height >= 1413, "cover fills the view");
        check(cover.x <= 0 || cover.y <= 0, "cover overflows (crop), does not stretch");

        // AF mode preference.
        check(CameraFocus.choose(new int[]{1, 3, 4}) == CameraFocus.CONTINUOUS_PICTURE, "prefers continuous picture");
        check(CameraFocus.choose(new int[]{1, 3}) == CameraFocus.CONTINUOUS_VIDEO, "falls back to continuous video");
        check(CameraFocus.choose(new int[]{1}) == CameraFocus.AUTO, "then auto");
        check(CameraFocus.choose(null) == CameraFocus.AUTO, "null modes -> auto");
        int[] r = CameraFocus.region(0.5, 0.5, 4000, 3000);
        check(r != null && r[0] == 1200 && r[1] == 900 && r[2] == 2800 && r[3] == 2100, "metering region centred");
        check(CameraFocus.region(0.5, 0.5, 0, 3000) == null, "invalid active array -> null");

        // Tap mapping for 90deg: tap right edge -> sensor bottom.
        double[] p = PreviewAspect.metering(1.0, 0.5, 90);
        check(near(p[0], 0.5, EPS) && near(p[1], 0.0, EPS), "90deg tap right -> sensor top? got " + p[0] + "," + p[1]);

        System.out.println(fails == 0 ? "PreviewMatrixTest: OK" : "PreviewMatrixTest: " + fails + " failed");
        if (fails > 0) System.exit(1);
    }
}
