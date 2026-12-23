package com.vaultbook.app.core;

import java.util.List;
import java.util.Map;

/**
 * Pure-Java in-app update logic (1.0.38): parse a GitHub Releases API
 * "latest release" payload, compare versions, and verify a downloaded APK
 * before install. No Android dependencies so every branch is unit-testable
 * with fabricated fixtures (tests/UpdateCheckTest.java).
 *
 * Release contract (see .github/workflows/build.yml): tag "v<versionName>"
 * (e.g. v1.0.38), one asset named VaultBook-<versionName>.apk signed with
 * the release keystore. The app never trusts the network alone: size,
 * SHA-256 (when GitHub provides asset digest), package name and signing
 * certificate must all match before the installer is launched.
 */
public final class UpdateCheck {
    private UpdateCheck() {}

    public static final String LATEST_RELEASE_URL =
            "https://api.github.com/repos/kiss2u/VaultBook/releases/latest";
    public static final String PACKAGE_NAME = "com.vaultbook.app";

    public enum Decision { UP_TO_DATE, UPDATE_AVAILABLE, NO_APK_ASSET, BAD_PAYLOAD }

    public enum VerifyResult {
        OK, SIZE_MISMATCH, SHA256_MISMATCH, PACKAGE_MISMATCH, SIGNATURE_MISMATCH, MISSING_FILE
    }

    public static final class Release {
        public String tag = "";
        public String versionName = "";
        public String notes = "";
        public String apkUrl = "";
        public String apkName = "";
        public long apkSize = -1;
        /** Lowercase hex SHA-256 from the asset "digest" field, or "" if absent. */
        public String sha256 = "";
    }

    /** Parse the releases/latest JSON. Returns null on any malformed payload. */
    public static Release parseRelease(String json) {
        if (json == null || json.trim().isEmpty()) return null;
        Object root;
        try {
            root = Json.parse(json);
        } catch (RuntimeException e) {
            return null;
        }
        if (!(root instanceof Map)) return null;
        Map<?, ?> m = (Map<?, ?>) root;
        if (Boolean.TRUE.equals(m.get("draft")) || Boolean.TRUE.equals(m.get("prerelease"))) {
            return null;
        }
        Release r = new Release();
        r.tag = str(m.get("tag_name"));
        r.versionName = versionFromTag(r.tag);
        if (r.versionName.isEmpty()) return null;
        r.notes = str(m.get("body")).trim();
        Object assets = m.get("assets");
        if (assets instanceof List) {
            for (Object o : (List<?>) assets) {
                if (!(o instanceof Map)) continue;
                Map<?, ?> a = (Map<?, ?>) o;
                String name = str(a.get("name"));
                if (!name.toLowerCase().endsWith(".apk")) continue;
                String url = str(a.get("browser_download_url"));
                if (!url.startsWith("https://")) continue;
                r.apkName = name;
                r.apkUrl = url;
                Object size = a.get("size");
                r.apkSize = size instanceof Number ? ((Number) size).longValue() : -1;
                r.sha256 = shaFromDigest(str(a.get("digest")));
                break;
            }
        }
        return r;
    }

    /** "v1.0.38" -> "1.0.38"; "1.0.38" -> "1.0.38"; anything else -> "". */
    public static String versionFromTag(String tag) {
        if (tag == null) return "";
        String t = tag.trim();
        if (t.startsWith("v") || t.startsWith("V")) t = t.substring(1);
        return isVersion(t) ? t : "";
    }

    public static boolean isVersion(String v) {
        if (v == null || v.isEmpty()) return false;
        String[] parts = v.split("\\.", -1);
        if (parts.length < 2 || parts.length > 4) return false;
        for (String p : parts) {
            if (p.isEmpty() || p.length() > 6) return false;
            for (int i = 0; i < p.length(); i++) {
                if (!Character.isDigit(p.charAt(i))) return false;
            }
        }
        return true;
    }

    /** Numeric dotted compare: 1.0.10 > 1.0.9, 1.1 == 1.1.0. Invalid sorts lowest. */
    public static int compareVersions(String a, String b) {
        long[] pa = parts(a), pb = parts(b);
        int n = Math.max(pa.length, pb.length);
        for (int i = 0; i < n; i++) {
            long x = i < pa.length ? pa[i] : 0;
            long y = i < pb.length ? pb[i] : 0;
            if (x != y) return x < y ? -1 : 1;
        }
        return 0;
    }

    private static long[] parts(String v) {
        if (!isVersion(v)) return new long[0];
        String[] s = v.split("\\.");
        long[] out = new long[s.length];
        for (int i = 0; i < s.length; i++) out[i] = Long.parseLong(s[i]);
        return out;
    }

    public static Decision decide(String currentVersion, Release r) {
        if (r == null || r.versionName.isEmpty()) return Decision.BAD_PAYLOAD;
        if (compareVersions(r.versionName, currentVersion) <= 0) return Decision.UP_TO_DATE;
        if (r.apkUrl.isEmpty()) return Decision.NO_APK_ASSET;
        return Decision.UPDATE_AVAILABLE;
    }

    /** "sha256:<hex>" -> lowercase hex; anything else -> "". */
    public static String shaFromDigest(String digest) {
        if (digest == null) return "";
        String d = digest.trim().toLowerCase();
        if (!d.startsWith("sha256:")) return "";
        String hex = d.substring("sha256:".length());
        if (hex.length() != 64) return "";
        for (int i = 0; i < hex.length(); i++) {
            char c = hex.charAt(i);
            if (!((c >= '0' && c <= '9') || (c >= 'a' && c <= 'f'))) return "";
        }
        return hex;
    }

    /**
     * Verify a downloaded APK before install. Any mismatch aborts the update.
     * expectedSize/sha256 may be unknown (-1 / "") when GitHub omits them;
     * package name and signing certificate are always required to match.
     */
    public static VerifyResult verify(long expectedSize, long actualSize,
                                      String expectedSha256, String actualSha256,
                                      String apkPackage, String apkCertSha256,
                                      String installedCertSha256) {
        if (actualSize <= 0) return VerifyResult.MISSING_FILE;
        if (expectedSize > 0 && actualSize != expectedSize) return VerifyResult.SIZE_MISMATCH;
        if (expectedSha256 != null && !expectedSha256.isEmpty()) {
            if (actualSha256 == null || !expectedSha256.equalsIgnoreCase(actualSha256.trim())) {
                return VerifyResult.SHA256_MISMATCH;
            }
        }
        if (!PACKAGE_NAME.equals(apkPackage)) return VerifyResult.PACKAGE_MISMATCH;
        if (apkCertSha256 == null || apkCertSha256.isEmpty()
                || installedCertSha256 == null || installedCertSha256.isEmpty()
                || !apkCertSha256.equalsIgnoreCase(installedCertSha256.trim())) {
            return VerifyResult.SIGNATURE_MISMATCH;
        }
        return VerifyResult.OK;
    }

    /** Free space must cover the APK plus headroom for the installer. */
    public static boolean hasEnoughSpace(long freeBytes, long apkSize) {
        if (apkSize <= 0) return freeBytes > 0;
        long need = apkSize + Math.max(10L * 1024 * 1024, apkSize / 2);
        return freeBytes >= need;
    }

    /** Silent check throttle: at most once per interval, never when disabled. */
    public static boolean shouldSilentCheck(boolean enabled, long lastCheckAt, long now,
                                            long intervalMs) {
        if (!enabled) return false;
        if (lastCheckAt <= 0) return true;
        return now - lastCheckAt >= intervalMs;
    }

    private static String str(Object o) {
        return o instanceof String ? (String) o : "";
    }
}
