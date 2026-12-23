import com.vaultbook.app.core.qr.QrDecoder;
import com.vaultbook.app.core.qr.QrEncoder;
import com.vaultbook.app.core.qr.QrFastDecode;
import com.vaultbook.app.core.ImageSample;
import com.vaultbook.app.core.qr.ZxingCppDecoder;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.Random;

/**
 * 1.0.35/1.0.37: real gallery photos (TEST1-TEST6) plus synthetic small QRs
 * in a 4000x3000 canvas, all through QrFastDecode's hard 1 s budget.
 * Every image is loaded the way QrImages loads it (BitmapFactory inSampleSize
 * from ImageSample), so the test sees the same pixels the app sees.
 * Prints measured ms and the pipeline stage for every case.
 *
 * TEST1/TEST2 must decode on the pure-Java path. TEST3 is low-contrast and
 * rotated: the Java decoder returns null (native zxing-cpp handles it on
 * device), so the JVM test only requires that it returns inside the budget.
 * The 280 px synthetic case matches TEST2 and must decode; 200/240 px are
 * below/near the Java floor and are reported, with a budget assertion only.
 */
public class QrRealImageTest {
    static final String SYNTH_PAYLOAD = "otpauth://totp/Nginx%20Proxy%20Manager:deadbeef%4088.com"
            + "?secret=MGIAL4R6IZEE2G4W3475P4PT6KET2LVO&issuer=Nginx%20Proxy%20Manager";
    static final String TEST1 = "otpauth://totp/VaultBookTest:test1?secret=JBSWY3DPEHPK3PXP"
            + "&issuer=VaultBookTest";
    static final String TEST2 = "otpauth://totp/VaultBookTest:test2?secret=JBSWY3DPEHPK3PXQ"
            + "&issuer=VaultBookTest";
    static final String TEST4 = "otpauth://totp/VaultBookTest:TEST4?secret=JBSWY3DPEHPK3PXQ"
            + "&issuer=VaultBookTest";
    static final String TEST5 = "otpauth://totp/VaultBookTest:TEST5?secret=JBSWY3DPEHPK3PXR"
            + "&issuer=VaultBookTest";
    static final String TEST6 = "otpauth://totp/VaultBookTest:TEST6?secret=JBSWY3DPEHPK3PXS"
            + "&issuer=VaultBookTest";
    static final long BUDGET_MS = 1000;
    static int fails = 0;

    static void check(boolean c, String n) {
        if (c) System.out.println("  PASS  " + n);
        else { System.out.println("  FAIL  " + n); fails++; }
    }

    static long ms(long t0) { return (System.nanoTime() - t0) / 1_000_000; }

    static QrDecoder.Image read(File f) throws Exception {
        BufferedImage b = ImageIO.read(f);
        if (b == null) return null;
        int w = b.getWidth(), h = b.getHeight();
        int[] px = new int[w * h];
        b.getRGB(0, 0, w, h, px, 0, w);
        return new QrDecoder.Image(w, h, px);
    }

    /** Same pixel loss as QrImages: ImageSample sample size, then subsample. */
    static QrDecoder.Image load(File f) throws Exception {
        QrDecoder.Image full = read(f);
        if (full == null) return null;
        int s = ImageSample.sampleSize(full.width, full.height, ImageSample.MAX_SIDE);
        if (s <= 1) return full;
        int nw = full.width / s, nh = full.height / s;
        int[] px = new int[nw * nh];
        for (int y = 0; y < nh; y++)
            for (int x = 0; x < nw; x++) px[y * nw + x] = full.argb[(y * s) * full.width + x * s];
        return new QrDecoder.Image(nw, nh, px);
    }

    static QrDecoder.Image sample(QrDecoder.Image img) {
        int s = ImageSample.sampleSize(img.width, img.height, ImageSample.MAX_SIDE);
        if (s <= 1) return img;
        int nw = img.width / s, nh = img.height / s;
        int[] px = new int[nw * nh];
        for (int y = 0; y < nh; y++)
            for (int x = 0; x < nw; x++) px[y * nw + x] = img.argb[(y * s) * img.width + x * s];
        return new QrDecoder.Image(nw, nh, px);
    }

    static QrDecoder.Image clean(int w, int h, int qrPx, int ox, int oy) {
        int[] px = new int[w * h];
        for (int i = 0; i < px.length; i++) px[i] = 0xFFF2F2F2;
        QrEncoder.Symbol s = QrEncoder.encode(SYNTH_PAYLOAD, QrEncoder.L);
        int scale = Math.max(1, (int) Math.round(qrPx / (double) (s.size + 8)));
        int dim = (s.size + 8) * scale;
        for (int y = 0; y < dim; y++) {
            for (int x = 0; x < dim; x++) {
                int mx = x / scale - 4, my = y / scale - 4;
                boolean dark = mx >= 0 && my >= 0 && mx < s.size && my < s.size && s.get(mx, my);
                int X = ox + x, Y = oy + y;
                if (X >= 0 && Y >= 0 && X < w && Y < h) {
                    px[Y * w + X] = dark ? 0xFF101010 : 0xFFFFFFFF;
                }
            }
        }
        return new QrDecoder.Image(w, h, px);
    }

    static QrDecoder.Image noise(int w, int h, long seed) {
        int[] px = new int[w * h];
        Random r = new Random(seed);
        for (int i = 0; i < px.length; i++) {
            int v = r.nextInt(256);
            px[i] = 0xFF000000 | (v << 16) | (v << 8) | v;
        }
        return new QrDecoder.Image(w, h, px);
    }

    static final class Run {
        String text;
        long ms;
        String diag;
    }

    static Run run(QrDecoder.Image img) {
        Run out = new Run();
        StringBuilder diag = new StringBuilder();
        long t0 = System.nanoTime();
        out.text = QrFastDecode.decode(img, t0 + BUDGET_MS * 1_000_000L, diag);
        out.ms = ms(t0);
        out.diag = diag.toString();
        return out;
    }

    static void real(File dir, String name, String expected, boolean mustDecode) throws Exception {
        File f = new File(dir, name);
        if (!f.isFile()) {
            System.out.println("  SKIP  " + name + " (missing)");
            return;
        }
        Run r = run(load(f));
        String got = r.text == null ? "null" : (expected != null && expected.equals(r.text) ? "ok" : "OTHER");
        System.out.printf("  %-46s %-6s %4d ms  %s%n", name, got, r.ms, r.diag);
        if (mustDecode) check(expected != null && expected.equals(r.text), name + ": decodes expected payload");
        check(r.ms <= BUDGET_MS, name + ": within " + BUDGET_MS + " ms budget (took " + r.ms + " ms)");
    }

    static void synth(int qrPx, boolean mustDecode) {
        QrDecoder.Image img = sample(clean(4000, 3000, qrPx,
                (4000 - qrPx) / 2, (3000 - qrPx) / 2));
        Run r = run(img);
        String got = r.text == null ? "null" : (SYNTH_PAYLOAD.equals(r.text) ? "ok" : "OTHER");
        System.out.printf("  synthetic qr%3dpx in 4000x3000%s %-6s %4d ms  %s%n",
                qrPx, mustDecode ? " (must)" : "      ", got, r.ms, r.diag);
        if (mustDecode) check(SYNTH_PAYLOAD.equals(r.text), "synthetic " + qrPx + " px: decodes");
        else System.out.println("  INFO  synthetic " + qrPx + " px decoded=" + (r.text != null)
                + " (below/near Java floor; budget only)");
        check(r.ms <= BUDGET_MS, "synthetic " + qrPx + " px: within " + BUDGET_MS
                + " ms budget (took " + r.ms + " ms)");
    }

    public static void main(String[] args) throws Exception {
        System.out.println("== real gallery images (hard 1000 ms) ==");
        File dir = new File("tmp/testimgs");
        real(dir, "vaultbook-test1-clean-v1.png", TEST1, true);
        real(dir, "vaultbook-test2-small-in-photo-v1.jpg", TEST2, true);
        // TEST3 needs native zxing-cpp on device; on the JVM only enforce the
        // budget (the Java decoder is expected to return null).
        real(dir, "vaultbook-test3-lowcontrast-rotated-v1.png", null,
                ZxingCppDecoder.available());
        // TEST4-6 (Joe, 2026-12-22): 220 px QR, screen moire, rotated shadow.
        real(dir, "vaultbook-test4-small220-v1.jpg", TEST4, true);
        real(dir, "vaultbook-test5-moire-glare-v1.jpg", TEST5, true);
        real(dir, "vaultbook-test6-rotated-shadow-v3.jpg", TEST6, true);

        System.out.println("== synthetic small QR in 4000x3000 canvas ==");
        synth(280, true);
        synth(240, false);
        synth(220, false);
        synth(200, false);
        synth(180, false);
        synth(160, false);

        System.out.println("== noise ==");
        Run n = run(noise(1600, 1200, 42));
        System.out.printf("  noise 1600x1200 %-6s %4d ms%n", n.text == null ? "null" : "OTHER", n.ms);
        check(n.text == null, "noise: returns null");
        check(n.ms <= BUDGET_MS, "noise: within " + BUDGET_MS + " ms budget (took " + n.ms + " ms)");

        System.out.println(fails == 0 ? "ALL QR REAL-IMAGE TESTS PASSED" : fails + " FAILED");
        if (fails > 0) System.exit(1);
    }
}
