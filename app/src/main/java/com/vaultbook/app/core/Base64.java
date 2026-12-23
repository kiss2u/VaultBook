package com.vaultbook.app.core;

/** Pure-Java Base64 (no android.util.Base64 dependency, unit-testable). */
public final class Base64 {
    private static final String STD = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/";
    private Base64() {}

    public static String encode(byte[] data) {
        if (data == null) return "";
        StringBuilder sb = new StringBuilder((data.length + 2) / 3 * 4);
        for (int i = 0; i < data.length; i += 3) {
            int b1 = data[i] & 0xff;
            int b2 = i + 1 < data.length ? data[i + 1] & 0xff : 0;
            int b3 = i + 2 < data.length ? data[i + 2] & 0xff : 0;
            sb.append(STD.charAt(b1 >> 2));
            sb.append(STD.charAt(((b1 & 3) << 4) | (b2 >> 4)));
            sb.append(i + 1 < data.length ? STD.charAt(((b2 & 15) << 2) | (b3 >> 6)) : '=');
            sb.append(i + 2 < data.length ? STD.charAt(b3 & 63) : '=');
        }
        return sb.toString();
    }

    public static byte[] decode(String s) {
        if (s == null) return new byte[0];
        String t = s.replaceAll("[^A-Za-z0-9+/]", "");
        int len = t.length();
        if (len % 4 != 0) { // tolerate unpadded input
            int pad = 4 - len % 4;
            StringBuilder sb = new StringBuilder(t);
            for (int i = 0; i < pad; i++) sb.append('=');
            t = sb.toString();
        }
        byte[] out = new byte[t.length() / 4 * 3];
        int o = 0;
        for (int i = 0; i < t.length(); i += 4) {
            int c1 = STD.indexOf(t.charAt(i));
            int c2 = STD.indexOf(t.charAt(i + 1));
            char c3ch = t.charAt(i + 2);
            char c4ch = t.charAt(i + 3);
            int c3 = c3ch == '=' ? 0 : STD.indexOf(c3ch);
            int c4 = c4ch == '=' ? 0 : STD.indexOf(c4ch);
            out[o++] = (byte) ((c1 << 2) | (c2 >> 4));
            if (c3ch != '=') out[o++] = (byte) (((c2 & 15) << 4) | (c3 >> 2));
            if (c4ch != '=') out[o++] = (byte) (((c3 & 3) << 6) | c4);
        }
        if (o < out.length) {
            byte[] r = new byte[o];
            System.arraycopy(out, 0, r, 0, o);
            return r;
        }
        return out;
    }
}
