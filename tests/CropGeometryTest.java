import com.vaultbook.app.core.CropGeometry;
import com.vaultbook.app.core.ScanFx;

/** JVM checks for the FIT_CENTER / letterbox / rotation mapping used by the crop overlay. */
public class CropGeometryTest {
    static int fails = 0;
    static void check(boolean c, String n) {
        if (c) System.out.println("  PASS  " + n); else { System.out.println("  FAIL  " + n); fails++; }
    }
    static boolean near(float a, float b) { return Math.abs(a - b) < 0.001f; }

    public static void main(String[] a) {
        System.out.println("== FIT_CENTER with horizontal letterboxing ==");
        CropGeometry.Fit fit = CropGeometry.fitCenter(1000, 600, 400, 800);
        check(near(fit.scale, 0.75f) && near(fit.offsetX, 350f) && near(fit.offsetY, 0f),
                "scale " + fit.scale + " offsets " + fit.offsetX + "," + fit.offsetY);
        check(near(fit.toViewX(0), 350f) && near(fit.toViewX(400), 650f)
                && near(fit.toViewY(0), 0f) && near(fit.toViewY(800), 600f),
                "bitmap fills the centred 300x600 area");

        System.out.println("== rotation swaps the displayed dimensions ==");
        CropGeometry.Fit rotated = CropGeometry.fitCenter(1000, 600, 800, 400);
        check(near(rotated.scale, 1.25f) && near(rotated.offsetX, 0f) && near(rotated.offsetY, 50f),
                "90-degree bitmap scales with letterbox top/bottom");

        System.out.println("== view <-> source, including the preview's crop origin ==");
        ScanFx.Rect shown = new ScanFx.Rect(100, 200, 299, 499);
        CropGeometry.Fit fitShown = CropGeometry.fitCenter(1000, 600, shown.width(), shown.height());
        check(near(fitShown.scale, 2f) && near(fitShown.offsetX, 300f),
                "cropped preview uses its own FIT_CENTER scale");
        int[] centre = CropGeometry.viewToSource(500, 300, fitShown, shown, 480, 640);
        check(centre[0] == 200 && centre[1] == 350,
                "view centre maps to source " + centre[0] + "," + centre[1]);
        float[] back = CropGeometry.sourceToView(centre[0], centre[1], fitShown, shown);
        check(Math.abs(back[0] - 500) < 1 && Math.abs(back[1] - 300) < 1, "round-trip stays within a pixel");
        int[] letterbox = CropGeometry.viewToSource(10, 300, fitShown, shown, 480, 640);
        check(letterbox[0] == 0 && letterbox[1] == 350, "left letterbox clamps to source edge");
        int[] corner = CropGeometry.viewToSource(698, 598, fitShown, shown, 480, 640);
        check(corner[0] == 299 && corner[1] == 499, "inside bottom-right of displayed crop maps correctly");

        System.out.println("== dragging corners, edges and whole rectangle ==");
        ScanFx.Rect base = new ScanFx.Rect(100, 200, 299, 499);
        ScanFx.Rect shrunk = CropGeometry.resize(base, CropGeometry.RIGHT | CropGeometry.BOTTOM,
                240, 400, 40, 480, 640);
        check(shrunk.left == 100 && shrunk.top == 200 && shrunk.right == 240 && shrunk.bottom == 400,
                "bottom-right corner drag " + shrunk);
        ScanFx.Rect tooSmall = CropGeometry.resize(base, CropGeometry.LEFT, 295, 300, 40, 480, 640);
        check(tooSmall.right - tooSmall.left + 1 == 40, "minimum width enforced");
        ScanFx.Rect moved = CropGeometry.move(base, 400, 400, 480, 640);
        check(moved.left == 280 && moved.top == 340 && moved.right == 479 && moved.bottom == 639,
                "move clamps at image edges " + moved);
        ScanFx.Rect clamped = new ScanFx.Rect(-20, -20, 9999, 9999).clampInside(480, 640);
        check(clamped.left == 0 && clamped.top == 0 && clamped.right == 479 && clamped.bottom == 639,
                "oversized rect clamped to full image");

        System.out.println(fails == 0 ? "CROPGEOMETRY ALL PASSED" : "CROPGEOMETRY FAILURES: " + fails);
        if (fails != 0) System.exit(1);
    }
}
