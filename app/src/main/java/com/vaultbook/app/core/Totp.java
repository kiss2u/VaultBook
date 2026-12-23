package com.vaultbook.app.core;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/** RFC 6238 TOTP + otpauth:// URI parsing. No external dependencies. */
public final class Totp {
    private Totp() {}

    public static final String ALG_SHA1 = "SHA1";
    public static final String ALG_SHA256 = "SHA256";
    public static final String ALG_SHA512 = "SHA512";

    public static int digitsDefault(String algo) { return 6; }

    /** Computes the code for a given time step. */
    public static String code(byte[] secret, long counter, int digits, String algorithm) {
        try {
            byte[] hash = hmac(normalizeAlg(algorithm), secret, counter);
            int offset = hash[hash.length - 1] & 0x0f;
            int binary = ((hash[offset] & 0x7f) << 24)
                    | ((hash[offset + 1] & 0xff) << 16)
                    | ((hash[offset + 2] & 0xff) << 8)
                    | (hash[offset + 3] & 0xff);
            int modulo = (int) Math.pow(10, digits);
            String s = Integer.toString(binary % modulo);
            while (s.length() < digits) s = "0" + s;
            return s;
        } catch (Exception e) {
            return "";
        }
    }

    public static String codeAt(byte[] secret, long unixSeconds, int period, int digits, String algorithm) {
        if (period <= 0) period = 30;
        return code(secret, unixSeconds / period, digits, algorithm);
    }

    public static long remainingSeconds(long unixSeconds, int period) {
        if (period <= 0) period = 30;
        long r = period - (unixSeconds % period);
        return r == 0 ? period : r;
    }

    private static String normalizeAlg(String a) {
        if (a == null) return ALG_SHA1;
        String u = a.replace("-", "").replace("_", "").toUpperCase();
        if (u.startsWith("SHA")) u = u.substring(3);
        if (u.equals("1") || u.equals("")) return ALG_SHA1;
        return "SHA" + u;
    }

    private static byte[] hmac(String algo, byte[] key, long counter) throws Exception {
        String jce;
        if (algo.equals(ALG_SHA256)) jce = "HmacSHA256";
        else if (algo.equals(ALG_SHA512)) jce = "HmacSHA512";
        else jce = "HmacSHA1";
        javax.crypto.Mac mac = javax.crypto.Mac.getInstance(jce);
        mac.init(new javax.crypto.spec.SecretKeySpec(key, jce));
        byte[] msg = new byte[8];
        for (int i = 7; i >= 0; i--) {
            msg[i] = (byte) (counter & 0xff);
            counter >>>= 8;
        }
        return mac.doFinal(msg);
    }

    /** Parses an otpauth:// URI plus optional Google Authenticator export details. */
    public static OtpEntry fromUri(String uri) {
        if (uri == null) return null;
        uri = uri.trim();
        String lower = uri.toLowerCase();
        int schemeIdx;
        if (lower.startsWith("otpauth://totp/")) schemeIdx = 15;
        else if (lower.startsWith("otpauth://hotp/")) return null; // HOTP not supported here
        else return null;

        String label = "";
        String query = "";
        int q = uri.indexOf('?');
        if (q >= 0) { label = uri.substring(schemeIdx, q); query = uri.substring(q + 1); }
        else label = uri.substring(schemeIdx);

        OtpEntry e = new OtpEntry();
        e.type = "totp";
        e.period = 30;
        e.digits = 6;
        e.algorithm = ALG_SHA1;
        label = urlDecode(label);
        int colon = label.lastIndexOf(':');
        if (colon >= 0) {
            e.issuer = label.substring(0, colon).trim();
            e.name = label.substring(colon + 1).trim();
        } else {
            e.name = label.trim();
        }
        if (e.name.isEmpty()) e.name = e.issuer;
        if (e.issuer == null) e.issuer = "";

        for (String pair : query.split("&")) {
            int eq = pair.indexOf('=');
            if (eq < 0) continue;
            String k = urlDecode(pair.substring(0, eq)).toLowerCase();
            String v = urlDecode(pair.substring(eq + 1));
            switch (k) {
                case "secret": e.secret = v.replace(" ", "").toUpperCase(); break;
                case "issuer": if (!v.isEmpty()) e.issuer = v; break;
                case "algorithm": e.algorithm = v.toUpperCase(); break;
                case "digits": try { e.digits = Integer.parseInt(v); } catch (Exception ignored) { } break;
                case "period": try { e.period = Integer.parseInt(v); } catch (Exception ignored) { } break;
                case "counter": try { e.counter = Long.parseLong(v); } catch (Exception ignored) { } break;
                default: break;
            }
        }
        if (e.secret == null || e.secret.isEmpty()) return null;
        if (e.digits < 4 || e.digits > 10) e.digits = 6;
        if (e.period <= 0 || e.period > 300) e.period = 30;
        return e;
    }

    public static String toUri(OtpEntry e) {
        String issuer = e.issuer == null ? "" : e.issuer;
        String name = e.name == null ? "" : e.name;
        String label = issuer.isEmpty() ? name : (issuer + ":" + name);
        StringBuilder sb = new StringBuilder("otpauth://totp/");
        sb.append(urlEncode(label.isEmpty() ? "account" : label));
        sb.append("?secret=").append(e.secret.replace(" ", "").toUpperCase());
        if (!issuer.isEmpty()) sb.append("&issuer=").append(urlEncode(issuer));
        if (e.algorithm != null && !e.algorithm.equalsIgnoreCase("SHA1"))
            sb.append("&algorithm=").append(e.algorithm.toUpperCase());
        if (e.digits != 6) sb.append("&digits=").append(e.digits);
        if (e.period != 30) sb.append("&period=").append(e.period);
        return sb.toString();
    }

    public static String urlEncode(String s) {
        try {
            return java.net.URLEncoder.encode(s, StandardCharsets.UTF_8.name()).replace("+", "%20");
        } catch (Exception e) { return s; }
    }

    public static String urlDecode(String s) {
        try {
            return java.net.URLDecoder.decode(s, StandardCharsets.UTF_8.name());
        } catch (Exception e) { return s; }
    }

    public static boolean verify(OtpEntry e) {
        try { code(Base32.decode(e.secret), 0, e.digits, e.algorithm); return true; }
        catch (Exception ex) { return false; }
    }

    public static String sampleCode(OtpEntry e, long now) {
        try { return codeAt(Base32.decode(e.secret), now, e.period, e.digits, e.algorithm); }
        catch (Exception ex) { return ""; }
    }
}
