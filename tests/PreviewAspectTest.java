import com.vaultbook.app.core.PreviewAspect;

public class PreviewAspectTest {
    static int failures = 0;

    static void check(boolean condition, String name) {
        if (condition) System.out.println("  PASS  " + name);
        else { System.out.println("  FAIL  " + name); failures++; }
    }

    static void expect(PreviewAspect.Rect rect, int x, int y, int width, int height, String name) {
        check(rect != null && rect.x == x && rect.y == y && rect.width == width && rect.height == height,
                name + " (got " + (rect == null ? "null" : rect.x + "," + rect.y + " " + rect.width + "x" + rect.height) + ")");
    }

    public static void main(String[] args) {
        expect(PreviewAspect.fit(1920, 1440, 90, 1060, 2277),
                0, 432, 1060, 1413, "SO90 buffer 1920x1440 fits portrait view with letterbox");
        expect(PreviewAspect.fit(1920, 1440, 270, 1060, 2277),
                0, 432, 1060, 1413, "SO270 uses the same effective portrait aspect");
        expect(PreviewAspect.fit(1920, 1440, 0, 1060, 2277),
                0, 741, 1060, 795, "SO0 keeps the buffer landscape");
        expect(PreviewAspect.fit(1920, 1440, 180, 1060, 2277),
                0, 741, 1060, 795, "SO180 keeps the buffer landscape");
        expect(PreviewAspect.fit(1280, 720, 90, 1060, 2277),
                0, 196, 1060, 1884, "fallback buffer follows its own aspect");
        expect(PreviewAspect.fit(1920, 1440, 90, 2000, 1000),
                625, 0, 750, 1000, "wide container is pillarboxed and centered");
        expect(PreviewAspect.fit(1920, 1440, 0, 2277, 1060),
                432, 0, 1413, 1060, "landscape container preserves landscape aspect");
        check(PreviewAspect.fit(0, 1440, 90, 1060, 2277) == null
                && PreviewAspect.fit(1920, 1440, 90, 0, 2277) == null, "invalid inputs return null");

        System.out.println(failures == 0 ? "PreviewAspectTest: OK" : "PreviewAspectTest: " + failures + " failed");
        if (failures > 0) System.exit(1);
    }
}
