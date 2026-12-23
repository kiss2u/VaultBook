import com.vaultbook.app.core.qr.QrDecoder;
import com.vaultbook.app.core.qr.QrEncoder;
import com.vaultbook.app.core.qr.YuvFrameDecoder;

/** Camera-free test for the live-frame path: feeds YUV_420_888-style Y planes. */
public class YuvFrameDecodeTest {
    static int fails = 0;
    static void check(boolean ok, String name) {
        System.out.println((ok ? "  PASS  " : "  FAIL  ") + name);
        if (!ok) fails++;
    }

    /** 1280x720 Y plane (video range) with a qrPx QR centred at (cx,cy)
     * on a mid-grey background, like a small code inside the guide. */
    static byte[] frameWithQr(String payload, int qrPx, int cx, int cy) {
        QrEncoder.Symbol sym = QrEncoder.encode(payload, QrEncoder.L);
        int scale = Math.max(1, qrPx / (sym.size + 8));
        int dim = (sym.size + 8) * scale;
        int ox = cx - dim / 2, oy = cy - dim / 2;
        byte[] y = new byte[1280 * 720];
        for (int i = 0; i < y.length; i++) y[i] = (byte) 200;
        for (int yy = 0; yy < dim; yy++) {
            for (int xx = 0; xx < dim; xx++) {
                int mx = xx / scale - 4, my = yy / scale - 4;
                boolean dark = mx >= 0 && my >= 0 && mx < sym.size && my < sym.size
                        && sym.get(mx, my);
                int X = ox + xx, Y = oy + yy;
                if (X >= 0 && Y >= 0 && X < 1280 && Y < 720) {
                    y[Y * 1280 + X] = (byte) (dark ? 16 : 235);
                }
            }
        }
        return y;
    }

    static byte[] yPlane(QrDecoder.Image img, int rowPad, int pixelStride, int[] strides) {
        int rowStride = img.width * pixelStride + rowPad;
        byte[] plane = new byte[rowStride * img.height];
        for (int y = 0; y < img.height; y++) {
            for (int x = 0; x < img.width; x++) {
                plane[y * rowStride + x * pixelStride] = (byte) (img.dark(x, y) ? 16 : 235);
            }
        }
        strides[0] = rowStride;
        strides[1] = pixelStride;
        return plane;
    }

    static void tryDecode(String expected, QrDecoder.Image img, int rowPad, int pixelStride, String name) {
        int[] strides = new int[2];
        byte[] plane = yPlane(img, rowPad, pixelStride, strides);
        String got = YuvFrameDecoder.decode(plane, img.width, img.height, strides[0], strides[1]);
        check(expected.equals(got), name + " got=" + (got == null ? "null" : "ok"));
    }

    public static void main(String[] args) {
        String joe = "otpauth://totp/Nginx%20Proxy%20Manager:deadbeef%4088.com?secret=MGIAL4R6IZEE2G4W3475P4PT6KET2LVO&issuer=Nginx%20Proxy%20Manager";
        QrEncoder.Symbol symbol = QrEncoder.encode(joe, 0);
        QrDecoder.Image upright = DecodeTest.render(symbol, 4, 4, false);
        tryDecode(joe, upright, 0, 1, "live Y plane");
        tryDecode(joe, upright, 24, 2, "padded rowStride + pixelStride=2");
        tryDecode(joe, DecodeTest.rot90(upright), 8, 1, "rotated live frame");

        QrDecoder.Image big = DecodeTest.render(symbol, 6, 4, false);
        int size = big.width;
        double[][] quad = {{0.10 * size, 0.08 * size}, {0.88 * size, 0.12 * size},
                           {0.92 * size, 0.90 * size}, {0.06 * size, 0.86 * size}};
        tryDecode(joe, DecodeTest.warp(big, quad), 0, 1, "perspective live frame");
        tryDecode(joe, DecodeTest.render(symbol, 32, 4, false), 0, 1, "oversized frame downscaled");

        check(YuvFrameDecoder.decode(new byte[10], 640, 480, 640, 1) == null, "short buffer rejected");

        // 1.0.37: small QR centred in the guide of a 1280x720 frame.
        long t0 = System.nanoTime();
        String small = YuvFrameDecoder.decode(frameWithQr(joe, 220, 640, 360),
                1280, 720, 1280, 1);
        long smallMs = (System.nanoTime() - t0) / 1_000_000;
        System.out.println("  small centre qr220 -> " + (small == null ? "null" : "ok")
                + " in " + smallMs + " ms");
        check(joe.equals(small), "small centre QR in 1280x720 frame decodes");
        check(smallMs <= YuvFrameDecoder.FRAME_BUDGET_MS + 250,
                "small centre QR inside frame budget + grace (" + smallMs + " ms)");

        // 1.0.37: hostile noise frame must return null inside the frame
        // budget (uncapped Java fallback measured seconds per frame).
        byte[] noise = new byte[1280 * 720];
        java.util.Random rnd = new java.util.Random(42);
        for (int i = 0; i < noise.length; i++) noise[i] = (byte) rnd.nextInt(256);
        t0 = System.nanoTime();
        String noiseGot = YuvFrameDecoder.decode(noise, 1280, 720, 1280, 1);
        long noiseMs = (System.nanoTime() - t0) / 1_000_000;
        System.out.println("  noise frame -> " + (noiseGot == null ? "null" : "TEXT")
                + " in " + noiseMs + " ms");
        check(noiseGot == null, "noise frame returns null");
        check(noiseMs <= YuvFrameDecoder.FRAME_BUDGET_MS + 250,
                "noise frame inside frame budget + grace (" + noiseMs + " ms)");

        // Tiny budget: no stage may run away with the frame.
        t0 = System.nanoTime();
        String tiny = YuvFrameDecoder.decode(noise, 1280, 720, 1280, 1, 1);
        long tinyMs = (System.nanoTime() - t0) / 1_000_000;
        check(tiny == null && tinyMs < 400,
                "1 ms budget returns null fast (" + tinyMs + " ms)");

        // Synthetic screen-photo: low contrast + moire stripes over the QR.
        QrDecoder.Image clean = DecodeTest.render(symbol, 10, 4, false);
        int[] px = new int[clean.width * clean.height];
        for (int y = 0; y < clean.height; y++) {
            for (int x = 0; x < clean.width; x++) {
                int base = clean.dark(x, y) ? 70 : 190;
                int moire = (int) (28 * Math.sin(x * 0.9) * Math.cos(y * 0.7));
                int v = Math.max(0, Math.min(255, base + moire));
                px[y * clean.width + x] = 0xFF000000 | (v << 16) | (v << 8) | v;
            }
        }
        String moireGot = QrDecoder.decodeTryHarder(
                new QrDecoder.Image(clean.width, clean.height, px));
        check(joe.equals(moireGot), "moire low-contrast try-harder");
        System.out.println(fails == 0 ? "ALL YUV FRAME TESTS PASSED" : fails + " FAILED");
        if (fails > 0) System.exit(1);
    }
}
