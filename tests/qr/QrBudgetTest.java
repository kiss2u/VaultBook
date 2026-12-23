import com.vaultbook.app.core.qr.QrDecoder;
import com.vaultbook.app.core.qr.QrEncoder;

import java.util.Random;

/** 1.0.32/1.0.33: the bounded decoder must return within the image-pick
 * hard budget (1 s since 1.0.33). */
public class QrBudgetTest {
    static int fails = 0;
    static void check(boolean c, String n) { if (c) System.out.println("  PASS  " + n); else { System.out.println("  FAIL  " + n); fails++; } }

    /** Large undecodable image: random noise with no QR structure. */
    static QrDecoder.Image noise(int w, int h, long seed) {
        int[] px = new int[w * h];
        Random r = new Random(seed);
        for (int i = 0; i < px.length; i++) {
            int v = r.nextInt(256);
            px[i] = 0xFF000000 | (v << 16) | (v << 8) | v;
        }
        return new QrDecoder.Image(w, h, px);
    }

    static String budgeted(QrDecoder.Image img, long ms) {
        return QrDecoder.decodeTryHarder(img, System.nanoTime() + ms * 1_000_000L);
    }

    public static void main(String[] args) {
        // (a) Undecodable large noisy image returns null within budget.
        QrDecoder.Image big = noise(1600, 1200, 42);
        long t0 = System.nanoTime();
        String got = budgeted(big, 1000);
        long ms = (System.nanoTime() - t0) / 1_000_000;
        System.out.println("  noise 1600x1200 -> " + (got == null ? "null" : "TEXT") + " in " + ms + " ms");
        check(got == null, "undecodable noise returns null");
        check(ms < 1300, "noise decode inside 1s budget + grace (took " + ms + " ms)");

        // (b) Synthetic QR at large size still decodes via the budgeted path.
        String joe = "otpauth://totp/Nginx%20Proxy%20Manager:deadbeef%4088.com?secret=MGIAL4R6IZEE2G4W3475P4PT6KET2LVO&issuer=Nginx%20Proxy%20Manager";
        QrEncoder.Symbol s = QrEncoder.encode(joe, QrEncoder.L);
        int scale = 20, quiet = 4, dim = (s.size + 2 * quiet) * scale;
        int[] px = new int[dim * dim];
        for (int y = 0; y < dim; y++)
            for (int x = 0; x < dim; x++) {
                int mx = x / scale - quiet, my = y / scale - quiet;
                boolean dark = mx >= 0 && my >= 0 && mx < s.size && my < s.size && s.get(mx, my);
                px[y * dim + x] = dark ? 0xFF000000 : 0xFFFFFFFF;
            }
        t0 = System.nanoTime();
        String large = budgeted(new QrDecoder.Image(dim, dim, px), 1000);
        ms = (System.nanoTime() - t0) / 1_000_000;
        System.out.println("  clean QR " + dim + "px -> " + (large == null ? "null" : "ok") + " in " + ms + " ms");
        check(joe.equals(large), "large clean QR decodes under budget");

        // (c) Moire/low-contrast variant still decodes under budget.
        QrEncoder.Symbol s2 = QrEncoder.encode(joe, QrEncoder.M);
        int sc = 10, q2 = 4, d2 = (s2.size + 2 * q2) * sc;
        int[] mpx = new int[d2 * d2];
        for (int y = 0; y < d2; y++)
            for (int x = 0; x < d2; x++) {
                int mx = x / sc - q2, my = y / sc - q2;
                boolean dark = mx >= 0 && my >= 0 && mx < s2.size && my < s2.size && s2.get(mx, my);
                int base = dark ? 70 : 190;
                int moire = (int) (28 * Math.sin(x * 0.9) * Math.cos(y * 0.7));
                int v = Math.max(0, Math.min(255, base + moire));
                mpx[y * d2 + x] = 0xFF000000 | (v << 16) | (v << 8) | v;
            }
        t0 = System.nanoTime();
        String mo = budgeted(new QrDecoder.Image(d2, d2, mpx), 1000);
        ms = (System.nanoTime() - t0) / 1_000_000;
        System.out.println("  moire QR " + d2 + "px -> " + (mo == null ? "null" : "ok") + " in " + ms + " ms");
        check(joe.equals(mo), "moire QR decodes under budget");

        // (d) Budget already spent: immediate null, no work.
        t0 = System.nanoTime();
        String late = budgeted(big, -1000);
        ms = (System.nanoTime() - t0) / 1_000_000;
        check(late == null && ms < 500, "expired budget returns null fast (" + ms + " ms)");

        System.out.println(fails == 0 ? "ALL QR BUDGET TESTS PASSED" : fails + " FAILED");
        if (fails > 0) System.exit(1);
    }
}
