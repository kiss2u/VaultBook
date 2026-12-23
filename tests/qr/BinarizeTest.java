import com.vaultbook.app.core.qr.Binarize;
import com.vaultbook.app.core.qr.QrDecoder;
import com.vaultbook.app.core.qr.QrEncoder;

/** 1.0.34: Sauvola/Wolf must recover a QR under illumination that crosses the
 * global black/white levels, where one Otsu threshold cannot separate them. */
public class BinarizeTest {
    static final String PAYLOAD = "otpauth://totp/VaultBook:local?secret=JBSWY3DPEHPK3PXP&issuer=VaultBook";
    static int fails = 0;

    static void check(boolean c, String n) {
        System.out.println((c ? "  PASS  " : "  FAIL  ") + n);
        if (!c) fails++;
    }

    /** Light background ramps 80..215 left-to-right; dark modules sit 55
     * below the local background, so global dark and light ranges overlap. */
    static QrDecoder.Image uneven(int w, int h, int qrPx, int ox, int oy) {
        int[] px = new int[w * h];
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int v = 80 + 135 * x / Math.max(1, w - 1);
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
                int light = 80 + 135 * X / Math.max(1, w - 1);
                int v = dark ? light - 55 : light;
                px[Y * w + X] = 0xFF000000 | (v << 16) | (v << 8) | v;
            }
        }
        return new QrDecoder.Image(w, h, px);
    }

    static int[] lum(QrDecoder.Image img) {
        int[] out = new int[img.argb.length];
        for (int i = 0; i < out.length; i++) {
            int p = img.argb[i];
            out[i] = (((p >> 16) & 0xff) * 30 + ((p >> 8) & 0xff) * 59 + (p & 0xff) * 11) / 100;
        }
        return out;
    }

    public static void main(String[] args) {
        QrDecoder.Image img = uneven(1200, 1200, 600, 300, 300);
        int[] l = lum(img);
        long deadline = System.nanoTime() + 2_000_000_000L;

        long t0 = System.nanoTime();
        QrDecoder.Image sauvola = Binarize.sauvola(img, l, 20, 0.1, deadline);
        String s = sauvola == null ? null : QrDecoder.decode(sauvola, deadline);
        long sauvolaMs = (System.nanoTime() - t0) / 1_000_000;

        t0 = System.nanoTime();
        QrDecoder.Image wolf = Binarize.wolf(img, l, 16, 0.2, deadline);
        String w = wolf == null ? null : QrDecoder.decode(wolf, deadline);
        long wolfMs = (System.nanoTime() - t0) / 1_000_000;

        System.out.println("  Sauvola       " + (PAYLOAD.equals(s) ? "ok" : "null") + "  " + sauvolaMs + " ms");
        System.out.println("  Wolf          " + (PAYLOAD.equals(w) ? "ok" : "null") + "  " + wolfMs + " ms");
        check(PAYLOAD.equals(s), "Sauvola decodes uneven-lighting QR");
        check(PAYLOAD.equals(w), "Wolf decodes uneven-lighting QR");

        long past = System.nanoTime() - 1;
        check(Binarize.sauvola(img, l, 20, 0.1, past) == null, "Sauvola honours expired deadline");
        check(Binarize.wolf(img, l, 16, 0.2, past) == null, "Wolf honours expired deadline");

        System.out.println(fails == 0 ? "ALL BINARIZE TESTS PASSED" : fails + " FAILED");
        if (fails > 0) System.exit(1);
    }
}
