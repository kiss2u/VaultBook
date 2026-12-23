import com.vaultbook.app.core.qr.QrDecoder;
import com.vaultbook.app.core.qr.QrEncoder;
import com.vaultbook.app.core.qr.QrFastDecode;

import java.util.Random;

/** 1.0.33: fast image-pick pipeline (downscale+Otsu -> locate-crop -> variants)
 * under a hard 1 second budget. Prints measured ms for every case. */
public class QrFastTest {
    static final String PAYLOAD = "otpauth://totp/Nginx%20Proxy%20Manager:deadbeef%4088.com"
            + "?secret=MGIAL4R6IZEE2G4W3475P4PT6KET2LVO&issuer=Nginx%20Proxy%20Manager";
    static int fails = 0;

    static void check(boolean c, String n) {
        if (c) System.out.println("  PASS  " + n);
        else { System.out.println("  FAIL  " + n); fails++; }
    }

    static long ms(long t0) { return (System.nanoTime() - t0) / 1_000_000; }

    /** Draws a clean QR on a light canvas, like a phone screenshot. */
    static QrDecoder.Image clean(int w, int h, int qrPx, int ox, int oy) {
        int[] px = new int[w * h];
        for (int i = 0; i < px.length; i++) px[i] = 0xFFF2F2F2;
        QrEncoder.Symbol s = QrEncoder.encode(PAYLOAD, QrEncoder.L);
        int scale = Math.max(1, qrPx / (s.size + 8));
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

    /** 4000x3000 photo: grainy, uneven backlight, moire across the QR. */
    static QrDecoder.Image photo(int w, int h, int qrPx, int ox, int oy) {
        int[] px = new int[w * h];
        Random rnd = new Random(7);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int v = (int) (210 + 25 * Math.sin(x * 0.21) * Math.cos(y * 0.17)
                        + 18.0 * x / w + rnd.nextGaussian() * 6);
                v = clamp(v);
                px[y * w + x] = 0xFF000000 | (v << 16) | (v << 8) | v;
            }
        }
        QrEncoder.Symbol s = QrEncoder.encode(PAYLOAD, QrEncoder.L);
        int scale = Math.max(1, qrPx / (s.size + 8));
        int dim = (s.size + 8) * scale;
        for (int y = 0; y < dim; y++) {
            for (int x = 0; x < dim; x++) {
                int mx = x / scale - 4, my = y / scale - 4;
                boolean dark = mx >= 0 && my >= 0 && mx < s.size && my < s.size && s.get(mx, my);
                int X = ox + x, Y = oy + y;
                if (X < 0 || Y < 0 || X >= w || Y >= h) continue;
                int base = dark ? 46 : 214;
                int moire = (int) (30 * Math.sin(X * 0.8) * Math.cos(Y * 0.7));
                int v = clamp((int) (base + moire + 12.0 * X / w));
                px[Y * w + X] = 0xFF000000 | (v << 16) | (v << 8) | v;
            }
        }
        return new QrDecoder.Image(w, h, px);
    }

    static int clamp(int v) { return Math.max(0, Math.min(255, v)); }

    static QrDecoder.Image noise(int w, int h, long seed) {
        int[] px = new int[w * h];
        Random r = new Random(seed);
        for (int i = 0; i < px.length; i++) {
            int v = r.nextInt(256);
            px[i] = 0xFF000000 | (v << 16) | (v << 8) | v;
        }
        return new QrDecoder.Image(w, h, px);
    }

    static String budgeted(QrDecoder.Image img, StringBuilder diag) {
        return QrFastDecode.decode(img, System.nanoTime() + 1000L * 1_000_000L, diag);
    }

    static void caseRun(String name, QrDecoder.Image img, int limitMs, boolean wantText) {
        StringBuilder diag = new StringBuilder();
        long t0 = System.nanoTime();
        String got = budgeted(img, diag);
        long ms = ms(t0);
        boolean ok = wantText ? PAYLOAD.equals(got) : got == null;
        System.out.printf("  %-34s %-12s %4d ms  stage=%s%n",
                name + " " + img.width + "x" + img.height,
                got == null ? "null" : (ok ? "ok" : "WRONG"), ms, diag);
        check(wantText ? PAYLOAD.equals(got) : got == null, name + ": " + (wantText ? "decodes" : "returns null"));
        check(ms <= limitMs, name + ": within " + limitMs + " ms budget (took " + ms + " ms)");
    }

    public static void main(String[] args) {
        System.out.println("== fast path budget (hard 1000 ms) ==");
        caseRun("screenshot 1080x2400 qr600", clean(1080, 2400, 600, 240, 700), 1000, true);
        caseRun("photo 4000x3000 qr800", photo(4000, 3000, 800, 1500, 900), 1000, true);
        caseRun("photo 4000x3000 moire", photo(4000, 3000, 640, 2600, 1500), 1000, true);
        caseRun("noise 1600x1200", noise(1600, 1200, 42), 1000, false);
        caseRun("off-center small qr", clean(1080, 2400, 220, 700, 1900), 1000, true);
        caseRun("small qr in big photo", photo(4000, 3000, 400, 200, 400), 1000, true);
        // 1.0.34 smallest-QR probe on the Java fallback path (native is
        // unavailable on the JVM, so this measures QrFastDecode end to end).
        // Measured floor on this photo (Java fallback): 400 px near the
        // centre decodes, 400 px at 1000,900 returns null at the 1 s
        // deadline (see CHECKPOINT-1.0.34.md).
        caseRun("smallest qr 400px in 4000x3000", photo(4000, 3000, 400, 600, 600), 1000, true);
        caseRun("rotated 90 screenshot", rotate(clean(1080, 2400, 600, 240, 700)), 1000, true);

        // Expired budget: immediate null, no work.
        long t0 = System.nanoTime();
        String late = QrFastDecode.decode(clean(1080, 2400, 600, 240, 700), System.nanoTime() - 1000L);
        check(late == null && ms(t0) < 200, "expired budget returns null fast (" + ms(t0) + " ms)");

        System.out.println(fails == 0 ? "ALL QR FAST TESTS PASSED" : fails + " FAILED");
        if (fails > 0) System.exit(1);
    }

    static QrDecoder.Image rotate(QrDecoder.Image img) {
        int w = img.width, h = img.height;
        int[] out = new int[w * h];
        for (int y = 0; y < h; y++)
            for (int x = 0; x < w; x++)
                out[x * h + (h - 1 - y)] = img.argb[y * w + x];
        return new QrDecoder.Image(h, w, out);
    }
}
