package com.vaultbook.app.core;

import java.net.URI;
import java.util.regex.Pattern;

/**
 * Format checks for account-entry fields. Pure Java (no Android imports) so
 * unit tests can run on the JVM. Warnings, not hard blocks: a vault must
 * still accept plain usernames, phone numbers and unusual links, so a
 * suspicious value only asks once before saving.
 */
public final class FieldValidate {
    private FieldValidate() {}

    private static final Pattern EMAIL = Pattern.compile(
            "^[A-Za-z0-9._%+\\-]+@[A-Za-z0-9.\\-]+\\.[A-Za-z]{2,}$");
    private static final Pattern IPV4 = Pattern.compile(
            "^(25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)\\.(25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)\\.(25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)\\.(25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)$");
    private static final Pattern HOST_LABEL = Pattern.compile(
            "^[A-Za-z0-9]([A-Za-z0-9\\-]*[A-Za-z0-9])?$");

    public static String trim(String s) {
        return s == null ? "" : s.trim();
    }

    /** True when the value looks like an email address was intended (contains '@'). */
    public static boolean looksLikeEmail(String s) {
        return trim(s).contains("@");
    }

    /** Pragmatic email check: local@domain.tld, no spaces, no consecutive dots. */
    public static boolean isValidEmail(String s) {
        String v = trim(s);
        if (v.isEmpty() || v.contains(" ") || v.contains("..")) return false;
        if (!EMAIL.matcher(v).matches()) return false;
        int at = v.indexOf('@');
        String local = v.substring(0, at);
        String domain = v.substring(at + 1);
        if (local.startsWith(".") || local.endsWith(".")) return false;
        if (domain.startsWith(".") || domain.endsWith(".")
                || domain.startsWith("-") || domain.endsWith("-")) return false;
        return true;
    }

    /**
     * Normalize a user-typed URL: empty stays empty; a bare scheme alone is
     * treated as empty; a bare host (no scheme) gets https:// prepended.
     * Anything else is returned trimmed as-is so isValidWebUrl can flag it.
     */
    public static String normalizeUrl(String raw) {
        String v = trim(raw);
        if (v.isEmpty()) return "";
        String lower = v.toLowerCase();
        if (lower.equals("http://") || lower.equals("https://")) return "";
        if (lower.startsWith("http://") || lower.startsWith("https://")) return v;
        if (v.contains(" ")) return v;
        if (looksLikeBareHost(v)) return "https://" + v;
        return v;
    }

    private static boolean looksLikeBareHost(String v) {
        // The authority is before the first / ? #.
        int end = v.length();
        for (int i = 0; i < v.length(); i++) {
            char c = v.charAt(i);
            if (c == '/' || c == '?' || c == '#') { end = i; break; }
        }
        String auth = v.substring(0, end);
        if (auth.isEmpty()) return false;
        // Strip a :port suffix for the host check.
        String host = auth;
        int colon = auth.lastIndexOf(':');
        if (colon >= 0) {
            String port = auth.substring(colon + 1);
            if (port.isEmpty()) return false;
            for (int i = 0; i < port.length(); i++) {
                if (!Character.isDigit(port.charAt(i))) return false;
            }
            host = auth.substring(0, colon);
        }
        if (host.isEmpty()) return false;
        if (host.equalsIgnoreCase("localhost")) return true;
        if (IPV4.matcher(host).matches()) return true;
        if (!host.contains(".")) return false;
        if (host.startsWith(".") || host.endsWith(".") || host.contains("..")) return false;
        for (String label : host.split("\\.")) {
            if (!HOST_LABEL.matcher(label).matches()) return false;
        }
        return true;
    }

    /** True only for a well-formed http(s) URL with a usable host. */
    public static boolean isValidWebUrl(String url) {
        String v = trim(url);
        if (v.isEmpty() || v.contains(" ")) return false;
        URI uri;
        try {
            uri = new URI(v);
        } catch (Exception e) {
            return false;
        }
        String scheme = uri.getScheme();
        if (scheme == null) return false;
        scheme = scheme.toLowerCase();
        if (!scheme.equals("http") && !scheme.equals("https")) return false;
        String host = uri.getHost();
        if (host == null || host.isEmpty()) return false;
        if (host.equalsIgnoreCase("localhost")) return true;
        if (IPV4.matcher(host).matches()) return true;
        if (!host.contains(".")) return false;
        if (host.startsWith(".") || host.endsWith(".") || host.contains("..")) return false;
        for (String label : host.split("\\.")) {
            if (!HOST_LABEL.matcher(label).matches()) return false;
        }
        return true;
    }
}
