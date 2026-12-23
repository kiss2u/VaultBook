import com.vaultbook.app.core.UpdateCheck;

/** 1.0.38: fabricated-data in-app update branches (GitHub Release fixtures). */
public final class UpdateCheckTest {
    private static int failures;
    private static void check(boolean ok, String name) {
        if (!ok) { failures++; System.out.println("FAIL: " + name); }
    }

    private static final String SHA =
            "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef";
    private static final String CERT =
            "993774bc000000000000000000000000000000000000000000000000000b925e";

    private static String releaseJson(String tag, boolean withApk, boolean withDigest) {
        String assets = withApk
                ? "[{\"name\":\"VaultBook-1.0.38.apk\",\"size\":1066019,"
                + "\"browser_download_url\":\"https://github.com/kiss2u/VaultBook/releases/download/"
                + tag + "/VaultBook-1.0.38.apk\""
                + (withDigest ? ",\"digest\":\"sha256:" + SHA + "\"" : "") + "}]"
                : "[]";
        return "{\"tag_name\":\"" + tag + "\",\"name\":\"VaultBook " + tag + "\","
                + "\"body\":\"更新说明\",\"draft\":false,\"prerelease\":false,\"assets\":" + assets + "}";
    }

    public static void main(String[] args) {
        // --- parse branches ---
        UpdateCheck.Release r = UpdateCheck.parseRelease(releaseJson("v1.0.38", true, true));
        check(r != null, "parse ok");
        check(r != null && "1.0.38".equals(r.versionName), "tag v-prefix stripped");
        check(r != null && r.apkSize == 1066019L, "asset size");
        check(r != null && SHA.equals(r.sha256), "asset digest sha256");
        check(r != null && r.apkUrl.startsWith("https://github.com/"), "asset url");
        check(r != null && "更新说明".equals(r.notes), "release notes");

        UpdateCheck.Release noDigest = UpdateCheck.parseRelease(releaseJson("v1.0.38", true, false));
        check(noDigest != null && noDigest.sha256.isEmpty(), "missing digest tolerated");

        UpdateCheck.Release noApk = UpdateCheck.parseRelease(releaseJson("v1.0.38", false, false));
        check(noApk != null && noApk.apkUrl.isEmpty(), "no apk asset parsed");
        check(UpdateCheck.decide("1.0.37", noApk) == UpdateCheck.Decision.NO_APK_ASSET,
                "newer but no apk -> NO_APK_ASSET");

        check(UpdateCheck.parseRelease(null) == null, "null payload");
        check(UpdateCheck.parseRelease("") == null, "empty payload");
        check(UpdateCheck.parseRelease("not json") == null, "garbage payload");
        check(UpdateCheck.parseRelease("[1,2]") == null, "array payload");
        check(UpdateCheck.parseRelease("{\"tag_name\":\"release-x\"}") == null, "bad tag");
        check(UpdateCheck.parseRelease("{\"tag_name\":\"v1.0.38\",\"draft\":true}") == null, "draft skipped");
        check(UpdateCheck.parseRelease("{\"tag_name\":\"v1.0.38\",\"prerelease\":true}") == null,
                "prerelease skipped");
        check(UpdateCheck.parseRelease(
                "{\"tag_name\":\"v1.0.38\",\"assets\":[{\"name\":\"notes.txt\","
                + "\"browser_download_url\":\"https://example.com/notes.txt\"}]}").apkUrl.isEmpty(),
                "non-apk asset ignored");
        check(UpdateCheck.parseRelease(
                "{\"tag_name\":\"v1.0.38\",\"assets\":[{\"name\":\"x.apk\","
                + "\"browser_download_url\":\"http://example.com/x.apk\"}]}").apkUrl.isEmpty(),
                "http asset url rejected");

        // --- version compare branches ---
        check(UpdateCheck.compareVersions("1.0.38", "1.0.37") > 0, "newer patch");
        check(UpdateCheck.compareVersions("1.0.37", "1.0.37") == 0, "equal");
        check(UpdateCheck.compareVersions("1.0.36", "1.0.37") < 0, "older");
        check(UpdateCheck.compareVersions("1.0.10", "1.0.9") > 0, "numeric not lexical");
        check(UpdateCheck.compareVersions("1.1", "1.1.0") == 0, "trailing zero equal");
        check(UpdateCheck.compareVersions("2.0.0", "1.9.9") > 0, "major bump");
        check(UpdateCheck.compareVersions("bad", "1.0.0") < 0, "invalid sorts lowest");
        check("1.0.38".equals(UpdateCheck.versionFromTag("V1.0.38")), "capital V tag");
        check(UpdateCheck.versionFromTag("v1").isEmpty(), "single part rejected");
        check(UpdateCheck.versionFromTag(null).isEmpty(), "null tag");

        // --- decide branches ---
        check(UpdateCheck.decide("1.0.37", r) == UpdateCheck.Decision.UPDATE_AVAILABLE, "update available");
        check(UpdateCheck.decide("1.0.38", r) == UpdateCheck.Decision.UP_TO_DATE, "same version up to date");
        check(UpdateCheck.decide("1.0.39", r) == UpdateCheck.Decision.UP_TO_DATE, "ahead up to date");
        check(UpdateCheck.decide("1.0.37", null) == UpdateCheck.Decision.BAD_PAYLOAD, "null release");

        // --- digest parsing branches ---
        check(SHA.equals(UpdateCheck.shaFromDigest("sha256:" + SHA.toUpperCase())), "digest uppercase hex");
        check(UpdateCheck.shaFromDigest("md5:" + SHA).isEmpty(), "wrong algo rejected");
        check(UpdateCheck.shaFromDigest("sha256:xyz").isEmpty(), "short digest rejected");
        check(UpdateCheck.shaFromDigest(null).isEmpty(), "null digest");

        // --- verify branches (every abort path) ---
        check(UpdateCheck.verify(1066019, 1066019, SHA, SHA, "com.vaultbook.app", CERT, CERT)
                == UpdateCheck.VerifyResult.OK, "verify ok");
        check(UpdateCheck.verify(-1, 1066019, "", "", "com.vaultbook.app", CERT, CERT)
                == UpdateCheck.VerifyResult.OK, "verify ok unknown size/sha");
        check(UpdateCheck.verify(1066019, 0, SHA, SHA, "com.vaultbook.app", CERT, CERT)
                == UpdateCheck.VerifyResult.MISSING_FILE, "missing file abort");
        check(UpdateCheck.verify(1066019, 999, SHA, SHA, "com.vaultbook.app", CERT, CERT)
                == UpdateCheck.VerifyResult.SIZE_MISMATCH, "size mismatch abort");
        check(UpdateCheck.verify(1066019, 1066019, SHA, CERT, "com.vaultbook.app", CERT, CERT)
                == UpdateCheck.VerifyResult.SHA256_MISMATCH, "sha mismatch abort");
        check(UpdateCheck.verify(1066019, 1066019, SHA, null, "com.vaultbook.app", CERT, CERT)
                == UpdateCheck.VerifyResult.SHA256_MISMATCH, "sha missing abort");
        check(UpdateCheck.verify(1066019, 1066019, SHA, SHA, "com.evil.app", CERT, CERT)
                == UpdateCheck.VerifyResult.PACKAGE_MISMATCH, "package mismatch abort");
        check(UpdateCheck.verify(1066019, 1066019, SHA, SHA, "com.vaultbook.app", SHA, CERT)
                == UpdateCheck.VerifyResult.SIGNATURE_MISMATCH, "signature mismatch abort");
        check(UpdateCheck.verify(1066019, 1066019, SHA, SHA, "com.vaultbook.app", "", CERT)
                == UpdateCheck.VerifyResult.SIGNATURE_MISMATCH, "unsigned apk abort");
        check(UpdateCheck.verify(1066019, 1066019, SHA, SHA, "com.vaultbook.app", CERT, "")
                == UpdateCheck.VerifyResult.SIGNATURE_MISMATCH, "installed cert unknown abort");

        // --- storage + silent-check branches ---
        check(UpdateCheck.hasEnoughSpace(100L * 1024 * 1024, 1066019), "plenty space");
        check(!UpdateCheck.hasEnoughSpace(1024, 1066019), "insufficient space");
        check(!UpdateCheck.hasEnoughSpace(0, -1), "no space unknown size");
        check(UpdateCheck.shouldSilentCheck(true, 0, 1000, 86400000), "first silent check");
        check(!UpdateCheck.shouldSilentCheck(false, 0, 1000, 86400000), "silent disabled");
        check(!UpdateCheck.shouldSilentCheck(true, 1000, 2000, 86400000), "silent throttled");
        check(UpdateCheck.shouldSilentCheck(true, 1000, 1000 + 86400000, 86400000), "silent interval elapsed");

        System.out.println(failures == 0 ? "UpdateCheckTest OK" : "UpdateCheckTest FAILURES=" + failures);
        if (failures > 0) System.exit(1);
    }
}
