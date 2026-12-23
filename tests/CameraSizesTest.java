import com.vaultbook.app.core.CameraSizes;

/** Camera-free checks for the 1.0.20 per-output size caps. */
public final class CameraSizesTest {
    private static int failures;

    private static CameraSizes.Size size(int width, int height) {
        return new CameraSizes.Size(width, height);
    }

    private static void check(boolean ok, String message) {
        if (!ok) {
            failures++;
            System.out.println("FAIL: " + message);
        }
    }

    public static void main(String[] args) {
        CameraSizes.Choice choice = CameraSizes.choose(
                new CameraSizes.Size[]{size(3648, 2736), size(1920, 1440), size(1280, 720)},
                new CameraSizes.Size[]{size(3648, 2736), size(1920, 1080), size(1280, 720), size(640, 480)},
                new CameraSizes.Size[]{size(3648, 2736), size(1920, 1440), size(1280, 720)});
        check("1920x1440".equals(choice.preview.toString()), "preview ignores full-sensor sizes[0]");
        check("1280x720".equals(choice.analysis.toString()), "YUV capped at 1280 long side");
        check("1920x1440".equals(choice.still.toString()), "JPEG capped at 1920 wide");

        choice = CameraSizes.choose(
                new CameraSizes.Size[]{size(3648, 2736)},
                new CameraSizes.Size[]{size(3648, 2736)},
                new CameraSizes.Size[]{size(3648, 2736)});
        check("1280x720".equals(choice.preview.toString()), "preview fallback when no size fits");
        check("1280x720".equals(choice.analysis.toString()), "YUV fallback when no size fits");
        check("1280x720".equals(choice.still.toString()), "JPEG fallback when no size fits");

        choice = CameraSizes.choose(
                new CameraSizes.Size[]{size(640, 480)},
                new CameraSizes.Size[]{size(1920, 1080), size(1280, 960), size(640, 480)},
                new CameraSizes.Size[]{size(640, 480)});
        check("1280x960".equals(choice.analysis.toString()), "largest YUV under 1280 long side");

        choice = CameraSizes.choose(null, null, null);
        check("1280x720".equals(choice.preview.toString())
                && "1280x720".equals(choice.analysis.toString())
                && "1280x720".equals(choice.still.toString()), "empty maps fall back");

        System.out.println(failures == 0 ? "CameraSizesTest: OK" : "CameraSizesTest: " + failures + " failed");
        if (failures > 0) System.exit(1);
    }
}
