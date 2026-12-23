import com.vaultbook.app.core.qr.QrDecoder;
import com.vaultbook.app.core.qr.ZxingCppDecoder;

/** 1.0.34: on the JVM the arm64 zxing-cpp library cannot load. The wrapper
 * must report unavailable, never throw, and the Java pipeline stays intact. */
public class ZxingCppTest {
    static int fails = 0;
    static void check(boolean c, String n) {
        System.out.println((c ? "  PASS  " : "  FAIL  ") + n);
        if (!c) fails++;
    }

    public static void main(String[] args) {
        boolean available;
        try {
            available = ZxingCppDecoder.available();
        } catch (Throwable t) {
            System.out.println("  FAIL  available() threw " + t);
            fails++;
            available = true;
        }
        check(!available, "native engine unavailable on JVM");
        check(ZxingCppDecoder.available() == available, "availability is cached");

        check(ZxingCppDecoder.decodeGray(new byte[64 * 64], 64, 64) == null,
                "decodeGray returns null without native");
        check(ZxingCppDecoder.decodeArgb(new int[64 * 64], 64, 64) == null,
                "decodeArgb returns null without native");
        check(ZxingCppDecoder.decodeGray(null, 0, 0) == null, "null gray rejected");
        check(ZxingCppDecoder.decodeGray(new byte[4], 8, 8) == null, "short gray rejected");

        System.out.println(fails == 0 ? "ALL ZXING-CPP WRAPPER TESTS PASSED" : fails + " FAILED");
        if (fails > 0) System.exit(1);
    }
}
