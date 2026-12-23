import com.vaultbook.app.ui.JpegPass;

import java.io.File;
import java.util.Arrays;

/** Unit tests for JpegPass (temp-file JPEG handoff between activities). */
public class JpegPassTest {
    static int fails = 0;
    static void check(boolean c, String n) {
        if (c) System.out.println("  PASS  " + n);
        else { System.out.println("  FAIL  " + n); fails++; }
    }

    public static void main(String[] a) throws Exception {
        File dir = new File(System.getProperty("java.io.tmpdir"), "vb-jpegpass-test-" + System.nanoTime());
        byte[] data = new byte[123456];
        for (int i = 0; i < data.length; i++) data[i] = (byte) (i * 31);

        String path = JpegPass.save(dir, data);
        check(path != null && new File(path).exists(), "save creates file");
        check(path != null && path.endsWith(".jpg"), "saved path ends with .jpg");
        byte[] back = JpegPass.read(path);
        check(back != null && Arrays.equals(data, back), "read returns identical bytes");
        JpegPass.delete(path);
        check(!new File(path).exists(), "delete removes file");
        check(JpegPass.read(path) == null, "read after delete returns null");
        check(JpegPass.read(null) == null, "read null path returns null");
        check(JpegPass.read("/nonexistent/vb-jpeg-test.jpg") == null, "read missing file returns null");
        check(JpegPass.save(null, data) == null, "save null dir returns null");
        check(JpegPass.save(dir, null) == null, "save null bytes returns null");
        JpegPass.delete(null); // must not throw
        check(true, "delete null does not throw");

        // Two saves must not collide.
        String p1 = JpegPass.save(dir, data);
        String p2 = JpegPass.save(dir, data);
        check(p1 != null && p2 != null && !p1.equals(p2), "two saves give distinct paths");
        JpegPass.delete(p1);
        JpegPass.delete(p2);
        dir.delete();

        System.out.println(fails == 0 ? "ALL JPEGPASS TESTS PASSED" : fails + " FAILED");
        if (fails > 0) System.exit(1);
    }
}
