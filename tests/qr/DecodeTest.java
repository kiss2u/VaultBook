import com.vaultbook.app.core.qr.*;

public class DecodeTest {
    static int fails = 0;
    static void check(boolean c, String n) { if (c) System.out.println("  PASS  " + n); else { System.out.println("  FAIL  " + n); fails++; } }

    static QrDecoder.Image render(QrEncoder.Symbol s, int scale, int quiet, boolean rotate90) {
        int n = s.size;
        int dim = (n + 2 * quiet) * scale;
        int[] px = new int[dim * dim];
        for (int y = 0; y < dim; y++) {
            for (int x = 0; x < dim; x++) {
                int mx = x / scale - quiet, my = y / scale - quiet;
                boolean dark = false;
                if (mx >= 0 && my >= 0 && mx < n && my < n) dark = s.get(mx, my);
                px[y * dim + x] = dark ? 0xFF000000 : 0xFFFFFFFF;
            }
        }
        if (rotate90) {
            int[] rot = new int[dim * dim];
            for (int y = 0; y < dim; y++)
                for (int x = 0; x < dim; x++)
                    rot[x * dim + (dim - 1 - y)] = px[y * dim + x];
            px = rot;
        }
        return new QrDecoder.Image(dim, dim, px);
    }

    static QrDecoder.Image rot90(QrDecoder.Image im) {
        int w = im.width, h = im.height;
        int[] rot = new int[w * h];
        for (int y = 0; y < h; y++)
            for (int x = 0; x < w; x++)
                rot[x * h + (h - 1 - y)] = im.argb[y * w + x];
        return new QrDecoder.Image(h, w, rot);
    }

    /** Warps a rendered QR onto a quadrilateral (perspective). The
     * destination image has the same size; dstCorners are the four
     * corners of the source square in the destination image. */
    static QrDecoder.Image warp(QrDecoder.Image src, double[][] dstCorners) {
        int w = src.width, h = src.height;
        double[][] sp = {{0, 0}, {w, 0}, {w, h}, {0, h}};
        double[] hh = homography(dstCorners, sp); // dest -> source
        int[] out = new int[w * h];
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                double ww = hh[6] * x + hh[7] * y + 1.0;
                double sx = (hh[0] * x + hh[1] * y + hh[2]) / ww;
                double sy = (hh[3] * x + hh[4] * y + hh[5]) / ww;
                int ix = (int) Math.round(sx), iy = (int) Math.round(sy);
                int v = 0xFFFFFFFF;
                if (ix >= 0 && iy >= 0 && ix < w && iy < h) v = src.argb[iy * w + ix];
                out[y * w + x] = v;
            }
        }
        return new QrDecoder.Image(w, h, out);
    }

    /** 8x8 homography solver (dest points -> source points). */
    static double[] homography(double[][] sp, double[][] dp) {
        double[][] a = new double[8][8];
        double[] b = new double[8];
        for (int i = 0; i < 4; i++) {
            double gx = sp[i][0], gy = sp[i][1], px = dp[i][0], py = dp[i][1];
            a[2 * i][0] = gx; a[2 * i][1] = gy; a[2 * i][2] = 1; a[2 * i][6] = -px * gx; a[2 * i][7] = -px * gy; b[2 * i] = px;
            a[2 * i + 1][3] = gx; a[2 * i + 1][4] = gy; a[2 * i + 1][5] = 1; a[2 * i + 1][6] = -py * gx; a[2 * i + 1][7] = -py * gy; b[2 * i + 1] = py;
        }
        for (int col = 0; col < 8; col++) {
            int piv = col;
            for (int r = col + 1; r < 8; r++) if (Math.abs(a[r][col]) > Math.abs(a[piv][col])) piv = r;
            if (Math.abs(a[piv][col]) < 1e-9) return null;
            if (piv != col) { double[] t = a[piv]; a[piv] = a[col]; a[col] = t; double tb = b[piv]; b[piv] = b[col]; b[col] = tb; }
            for (int r = col + 1; r < 8; r++) {
                double f = a[r][col] / a[col][col];
                for (int k = col; k < 8; k++) a[r][k] -= f * a[col][k];
                b[r] -= f * b[col];
            }
        }
        double[] x = new double[8];
        for (int r = 7; r >= 0; r--) { double sm = b[r]; for (int k = r + 1; k < 8; k++) sm -= a[r][k] * x[k]; x[r] = sm / a[r][r]; }
        return new double[]{x[0], x[1], x[2], x[3], x[4], x[5], x[6], x[7], 1.0};
    }

    public static void main(String[] a) {
        String[] texts = {
            "otpauth://totp/GitHub:alice?secret=JBSWY3DPEHPK3PXP&issuer=GitHub",
            "otpauth://totp/ACME%20Co:john@example.com?secret=JBSWY3DPEHPK3PXP&issuer=ACME%20Co&algorithm=SHA256&digits=8&period=60",
            "https://example.com/very/long/path/with?query=1",
            "HELLO WORLD",
            "VaultBook 中文测试",
            "a".repeat(300)
        };
        for (String t : texts) {
            for (int ecl = 0; ecl < 4; ecl++) {
                QrEncoder.Symbol s = QrEncoder.encode(t, ecl);
                for (int scale : new int[]{1, 2, 3, 4}) {
                    QrDecoder.Image img = render(s, scale, 4, false);
                    String out = QrDecoder.decode(img);
                    check(t.equals(out), "decode ecl=" + ecl + " scale=" + scale + " len=" + t.length() + " got=" + (out == null ? "null" : out.length() + ":" + (out.length() > 20 ? out.substring(0, 20) : out)));
                }
                QrDecoder.Image rot = render(s, 3, 4, true);
                String outR = QrDecoder.decode(rot);
                check(t.equals(outR), "decode rotated ecl=" + ecl + " len=" + t.length() + " got=" + (outR == null ? "null" : "ok"));
            }
        }
        // Joe's exact 2FA QR (1.0.13): must decode at all four rotations,
        // all EC levels. Regression: 1.0.12 failed this URL at EC L (rot
        // 0/180) and EC H (all rotations) because a data-region ring
        // out-scored a true finder in the triangle selection; the decoder
        // now also retries all four rotations explicitly.
        String joe = "otpauth://totp/Nginx%20Proxy%20Manager:deadbeef%4088.com?secret=IVMIFENX06I3KXJKG3DJIW5VPD6C7E4G&issuer=Nginx%20Proxy%20Manager";
        for (int ecl = 0; ecl < 4; ecl++) {
            QrEncoder.Symbol s = QrEncoder.encode(joe, ecl);
            QrDecoder.Image img = render(s, 3, 4, false);
            QrDecoder.Image cur = img;
            for (int rot = 0; rot < 4; rot++) {
                String out = QrDecoder.decode(cur);
                check(joe.equals(out), "Joe QR ecl=" + ecl + " rot=" + (rot * 90) + " got=" + (out == null ? "null" : "ok"));
                cur = rot90(cur);
            }
        }
        // Joe's CURRENT 2FA QR (1.0.15): the secret changed since 1.0.13
        // (MGIAL4R6IZEE2G4W3475P4PT6KET2LVO, version 6). Same shape as
        // the old one: all four rotations, all EC levels.
        String joe2 = "otpauth://totp/Nginx%20Proxy%20Manager:deadbeef%4088.com?secret=MGIAL4R6IZEE2G4W3475P4PT6KET2LVO&issuer=Nginx%20Proxy%20Manager";
        for (int ecl = 0; ecl < 4; ecl++) {
            QrEncoder.Symbol s = QrEncoder.encode(joe2, ecl);
            QrDecoder.Image img = render(s, 3, 4, false);
            QrDecoder.Image cur = img;
            for (int rot = 0; rot < 4; rot++) {
                String out = QrDecoder.decode(cur);
                check(joe2.equals(out), "Joe QR2 ecl=" + ecl + " rot=" + (rot * 90) + " got=" + (out == null ? "null" : "ok"));
                cur = rot90(cur);
            }
        }
        // Perspective (1.0.15): a handheld photo of a screen is a
        // perspective image. The decoder now re-samples through a
        // homography (three finders + alignment pattern) when the affine
        // grid fails. Mild keystone (~10 percent, the realistic handheld
        // case) must decode at all EC levels, for both the old and the
        // current Joe QR. Without the fix these all returned null.
        for (String qr : new String[]{joe, joe2}) {
            String tag = qr.equals(joe2) ? "QR2" : "QR1";
            for (int ecl = 0; ecl < 4; ecl++) {
                QrEncoder.Symbol s = QrEncoder.encode(qr, ecl);
                QrDecoder.Image img = render(s, 6, 4, false);
                int d = img.width;
                double[][] quad = {{0.10 * d, 0.08 * d}, {0.88 * d, 0.12 * d}, {0.92 * d, 0.90 * d}, {0.06 * d, 0.86 * d}};
                QrDecoder.Image warped = warp(img, quad);
                String out = QrDecoder.decode(warped);
                check(qr.equals(out), "perspective " + tag + " ecl=" + ecl + " v=" + s.version + " got=" + (out == null ? "null" : "ok"));
            }
        }
        System.out.println(fails == 0 ? "ALL DECODE TESTS PASSED" : fails + " FAILED");
        if (fails > 0) System.exit(1);
    }
}
