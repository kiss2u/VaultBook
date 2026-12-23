import com.vaultbook.app.core.CameraFocus;
import com.vaultbook.app.core.ImageSample;

/** AF camera choice, zoom crop and bounded image sampling (1.0.30). */
public final class CameraFocusTest {
    private static int failures;
    private static void check(boolean ok, String msg) {
        if (!ok) { failures++; System.out.println("FAIL: " + msg); }
    }
    public static void main(String[] args) {
        int[] cont = {1, 3, 4};
        double main = CameraFocus.cameraScore(true, cont, 10f, 5.0f, 4000L * 3000);
        double ultraFixed = CameraFocus.cameraScore(true, new int[]{0}, 0f, 2.0f, 4000L * 3000);
        double tele = CameraFocus.cameraScore(true, cont, 10f, 12f, 4000L * 3000);
        check(main > ultraFixed, "main camera beats fixed-focus ultra-wide");
        check(main > tele, "main camera beats tele");
        check(CameraFocus.cameraScore(false, cont, 10f, 5f, 1) < 0, "front rejected");

        check(CameraFocus.clampZoom(0.5f, 10f) == 1f, "zoom floor 1x");
        check(CameraFocus.clampZoom(9f, 10f) == 3f, "zoom cap 3x");
        check(CameraFocus.clampZoom(2f, 1.5f) == 1.5f, "zoom cap by device");
        int[] crop = CameraFocus.zoomCrop(4000, 3000, 2f);
        check(crop != null && crop[0] == 1000 && crop[1] == 750
                && crop[2] == 3000 && crop[3] == 2250, "2x centre crop");
        check(CameraFocus.zoomCrop(4000, 3000, 1f) == null, "1x no crop");

        // The 1.0.29 OOM: 4000x3000 gallery photo must sample down.
        check(ImageSample.sampleSize(4000, 3000, 1600) == 4, "4000x3000 -> sample 4");
        check(ImageSample.sampleSize(8000, 6000, 1600) == 8, "8000x6000 -> sample 8");
        check(ImageSample.sampleSize(1200, 900, 1600) == 1, "small image untouched");
        check(ImageSample.sampleSize(0, 0, 1600) == 1, "invalid dims safe");
        check(4000 / ImageSample.sampleSize(4000, 3000, 1600) <= 1600, "long side bounded");

        System.out.println(failures == 0 ? "CameraFocusTest: OK"
                : "CameraFocusTest: " + failures + " failed");
        if (failures > 0) System.exit(1);
    }
}
