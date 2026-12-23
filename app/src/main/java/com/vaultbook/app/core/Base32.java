package com.vaultbook.app.core;

public final class Base32 {
    private static final String ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";
    private Base32() {}

    /** Decodes RFC 4648 base32 (case-insensitive), ignoring spaces and '=' padding. */
    public static byte[] decode(String in) {
        if (in == null) return new byte[0];
        String s = in.replace(" ", "").replace("-", "").replace("=", "").toUpperCase();
        long buffer = 0;
        int bits = 0;
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        for (int i = 0; i < s.length(); i++) {
            int v = ALPHABET.indexOf(s.charAt(i));
            if (v < 0) throw new IllegalArgumentException("Invalid base32 character: " + s.charAt(i));
            buffer = (buffer << 5) | v;
            bits += 5;
            if (bits >= 8) {
                bits -= 8;
                out.write((int) ((buffer >> bits) & 0xff));
            }
        }
        byte[] r = out.toByteArray();
        return r;
    }

    public static String encode(byte[] data) {
        if (data == null || data.length == 0) return "";
        StringBuilder sb = new StringBuilder();
        int buffer = 0, bits = 0;
        for (byte b : data) {
            buffer = (buffer << 8) | (b & 0xff);
            bits += 8;
            while (bits >= 5) {
                bits -= 5;
                sb.append(ALPHABET.charAt((buffer >> bits) & 31));
            }
        }
        if (bits > 0) sb.append(ALPHABET.charAt((buffer << (5 - bits)) & 31));
        return sb.toString();
    }

    /** Formats secret in readable groups of 4 characters (Aegis/Google style). */
    public static String pretty(String secret) {
        String s = secret == null ? "" : secret.replace(" ", "").toUpperCase();
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            if (i > 0 && i % 4 == 0) sb.append(' ');
            sb.append(s.charAt(i));
        }
        return sb.toString();
    }

    public static boolean looksValid(String secret) {
        String s = (secret == null ? "" : secret).replace(" ", "").replace("=", "").replace("-", "");
        if (s.length() < 8) return false;
        for (int i = 0; i < s.length(); i++) {
            if (ALPHABET.indexOf(Character.toUpperCase(s.charAt(i))) < 0) return false;
        }
        return true;
    }
}
