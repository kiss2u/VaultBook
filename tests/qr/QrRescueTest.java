import com.vaultbook.app.core.qr.QrDecoder;
import com.vaultbook.app.core.qr.QrEncoder;
import com.vaultbook.app.core.qr.QrRescue;

/** 1.0.37 tile math: crop rects, centre-first order, overlap coverage,
 * degenerate sizes. Pure logic, no decode. */
public class QrRescueTest {
    static int fails = 0;
    static void check(boolean ok, String name) {
        System.out.println((ok ? "  PASS  " : "  FAIL  ") + name);
        if (!ok) fails++;
    }

    static boolean covers(int[][] tiles, int w, int h) {
        // every pixel of the image inside at least one tile
        int[][] seen = new int[h][w];
        for (int[] t : tiles)
            for (int y = t[1]; y < t[1] + t[3]; y++)
                for (int x = t[0]; x < t[0] + t[2]; x++) seen[y][x]++;
        for (int[] row : seen) for (int c : row) if (c == 0) return false;
        return true;
    }

    /** 2000x1500 light canvas with a qrPx QR centred at (cx,cy). */
    static QrDecoder.Image canvas(String payload, int qrPx, int cx, int cy) {
        int w = 2000, h = 1500;
        int[] px = new int[w * h];
        for (int i = 0; i < px.length; i++) px[i] = 0xFFF2F2F2;
        QrEncoder.Symbol sym = QrEncoder.encode(payload, QrEncoder.L);
        int scale = Math.max(1, qrPx / (sym.size + 8));
        int dim = (sym.size + 8) * scale;
        int ox = cx - dim / 2, oy = cy - dim / 2;
        for (int y = 0; y < dim; y++) {
            for (int x = 0; x < dim; x++) {
                int mx = x / scale - 4, my = y / scale - 4;
                boolean dark = mx >= 0 && my >= 0 && mx < sym.size && my < sym.size
                        && sym.get(mx, my);
                int X = ox + x, Y = oy + y;
                if (X >= 0 && Y >= 0 && X < w && Y < h) {
                    px[Y * w + X] = dark ? 0xFF101010 : 0xFFFFFFFF;
                }
            }
        }
        return new QrDecoder.Image(w, h, px);
    }

    public static void main(String[] args) {
        int[][] t = QrRescue.tiles(2000, 1500);
        check(t.length == 9, "2000x1500 -> 9 tiles (centre + 3x3 offsets), got " + t.length);
        check(t[0][0] == (2000 - 1000) / 2 && t[0][1] == (1500 - 1000) / 2,
                "centre tile first");
        check(t[0][2] == 1000 && t[0][3] == 1000, "tile edge 1000");
        check(covers(t, 2000, 1500), "all pixels covered");
        boolean inBounds = true;
        for (int[] r : t) {
            if (r[0] < 0 || r[1] < 0 || r[0] + r[2] > 2000 || r[1] + r[3] > 1500) inBounds = false;
            if (r[2] != 1000 && r[2] != 2000) inBounds = false;
        }
        check(inBounds, "tiles inside the image");

        int[][] small = QrRescue.tiles(900, 700);
        check(small.length == 0, "image smaller than one tile -> no tiles");

        int[][] narrow = QrRescue.tiles(2000, 400);
        check(narrow.length == 3, "2000x400 -> 3 horizontal tiles, got " + narrow.length);
        check(covers(narrow, 2000, 400), "narrow image covered");

        check(QrRescue.tiles(0, 0).length == 0 && QrRescue.tiles(-5, 10).length == 0,
                "invalid sizes -> no tiles");

        check(QrRescue.decode(null, System.nanoTime(), null) == null, "null image -> null");
        long expired = System.nanoTime() - 1000;
        check(QrRescue.decode(new com.vaultbook.app.core.qr.QrDecoder.Image(2000, 1500,
                new int[2000 * 1500]), expired, null) == null, "expired deadline -> null");

        // Decode behaviour: centre QR found inside a short rescue slice
        // (centre tile gets half the slice, not 1/9), corner QR found with
        // a generous slice.
        String payload = "otpauth://totp/VaultBookTest:rescue?secret=JBSWY3DPEHPK3PXP"
                + "&issuer=VaultBookTest";
        // Warm the decoder first: in the app rescue only runs after the
        // Java fast/locate stages, so a cold-JIT centre tile (measured
        // 369-407 ms standalone, null under CPU throttling in-suite) is
        // not the representative case.
        QrRescue.decode(canvas(payload, 400, 1000, 750),
                System.nanoTime() + 3_000_000_000L, null);
        long t0 = System.nanoTime();
        String centre = QrRescue.decode(canvas(payload, 220, 1000, 750),
                t0 + 600_000_000L, null);
        long centreMs = (System.nanoTime() - t0) / 1_000_000;
        System.out.println("  centre qr220 rescue -> " + (centre == null ? "null" : "ok")
                + " in " + centreMs + " ms");
        check(payload.equals(centre), "centre small QR decodes in 600 ms rescue slice");
        check(centreMs <= 700, "centre rescue inside slice + grace (" + centreMs + " ms)");

        t0 = System.nanoTime();
        String corner = QrRescue.decode(canvas(payload, 220, 200, 200),
                t0 + 3_000_000_000L, null);
        long cornerMs = (System.nanoTime() - t0) / 1_000_000;
        System.out.println("  corner qr220 rescue -> " + (corner == null ? "null" : "ok")
                + " in " + cornerMs + " ms");
        check(payload.equals(corner), "corner small QR decodes via tiles");

        System.out.println(fails == 0 ? "ALL QR RESCUE TESTS PASSED" : fails + " FAILED");
        if (fails > 0) System.exit(1);
    }
}
