package com.vaultbook.app.core;

import java.security.SecureRandom;

public final class PasswordGen {
    public static final String LOWER = "abcdefghijklmnopqrstuvwxyz";
    public static final String UPPER = "ABCDEFGHIJKLMNOPQRSTUVWXYZ";
    public static final String DIGITS = "0123456789";
    public static final String SYMBOLS = "!@#$%^&*()-_=+[]{};:,.?/";

    private PasswordGen() {}

    public static String generate(int length, boolean lower, boolean upper, boolean digits, boolean symbols) {
        StringBuilder alphabet = new StringBuilder();
        if (lower) alphabet.append(LOWER);
        if (upper) alphabet.append(UPPER);
        if (digits) alphabet.append(DIGITS);
        if (symbols) alphabet.append(SYMBOLS);
        if (alphabet.length() == 0) alphabet.append(LOWER);
        SecureRandom rnd = new SecureRandom();
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < Math.max(4, length); i++) {
            out.append(alphabet.charAt(rnd.nextInt(alphabet.length())));
        }
        return out.toString();
    }

    /** 0..4 strength score and a label. */
    public static int strength(String pw) {
        if (pw == null || pw.isEmpty()) return 0;
        int score = 0;
        if (pw.length() >= 8) score++;
        if (pw.length() >= 12) score++;
        int classes = 0;
        if (pw.matches(".*[a-z].*")) classes++;
        if (pw.matches(".*[A-Z].*")) classes++;
        if (pw.matches(".*[0-9].*")) classes++;
        if (pw.matches(".*[^A-Za-z0-9].*")) classes++;
        if (classes >= 3) score++;
        if (classes >= 4 && pw.length() >= 14) score++;
        return Math.min(4, score);
    }

    public static String strengthLabel(int score) {
        switch (score) {
            case 0:
            case 1: return Lang.t(19);
            case 2: return Lang.t(20);
            case 3: return Lang.t(21);
            default: return Lang.t(22);
        }
    }

    public static boolean same(char[] a, char[] b) {
        if (a == null || b == null || a.length != b.length) return false;
        for (int i = 0; i < a.length; i++) if (a[i] != b[i]) return false;
        return true;
    }
}
