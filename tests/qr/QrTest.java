import com.vaultbook.app.core.qr.*;

public class QrTest {
    static int fails = 0;
    static void check(boolean c, String n) { if (c) System.out.println("  PASS  " + n); else { System.out.println("  FAIL  " + n); fails++; } }
    public static void main(String[] a) throws Exception {
        System.out.println("== Reed-Solomon ==");
        int[] data = {32, 91, 11, 120, 209, 114, 220, 77, 67, 64, 236, 17, 236, 17, 236, 17};
        int[] ec = ReedSolomon.encode(data, 10);
        // Known QR example: version1-L "HELLO WORLD" style not byte mode, so just validate math invariants
        int[] block = new int[data.length + ec.length];
        System.arraycopy(data, 0, block, 0, data.length);
        System.arraycopy(ec, 0, block, data.length, ec.length);
        check(ReedSolomon.decode(block.clone(), ec.length) == 0, "no-error decode");
        int[] bad = block.clone();
        bad[3] ^= 0x55; bad[9] ^= 0xA3; bad[12] ^= 0x01;
        int fixed = ReedSolomon.decode(bad, ec.length);
        check(fixed == 3, "correct 3 errors (got " + fixed + ")");
        boolean eq = true;
        for (int i = 0; i < block.length; i++) if (bad[i] != block[i]) eq = false;
        check(eq, "corrected data matches");
        int[] bad2 = block.clone();
        // A (n,k) code corrects at most floor(ec/2) errors; with ec=10 keep it to <=5.
        int[] masks = {0x01,0x23,0x45,0x67,0x89};
        for (int i = 0; i < 5; i++) bad2[i] ^= masks[i];
        int r6 = ReedSolomon.decode(bad2, ec.length);
        check(r6 == 5, "correct 5 errors (got " + r6 + ")");
        boolean eq6 = true;
        for (int i = 0; i < block.length; i++) if (bad2[i] != block[i]) eq6 = false;
        check(eq6, "5-error corrected data matches");

        System.out.println("== QR encode vs reference ==");
        for (String text : new String[]{"HELLO", "otpauth://totp/GitHub:alice?secret=JBSWY3DPEHPK3PXP&issuer=GitHub", "https://example.com/a/b?x=1&y=2", "密匣 VaultBook 测试"}) {
            for (int ecl : new int[]{QrEncoder.L, QrEncoder.M, QrEncoder.Q, QrEncoder.H}) {
                QrEncoder.Symbol s = QrEncoder.encode(text, ecl);
                System.out.println("SYM\t" + ecl + "\t" + s.version + "\t" + s.mask + "\t" + s.size + "\t" + text);
                StringBuilder row = new StringBuilder();
                for (int y = 0; y < s.size; y++) {
                    for (int x = 0; x < s.size; x++) row.append(s.get(x, y) ? '1' : '0');
                    if (y != s.size - 1) row.append(',');
                }
                System.out.println(row);
            }
        }
        System.out.println(fails == 0 ? "ALL PASSED" : fails + " FAILED");
        if (fails > 0) System.exit(1);
    }
}
