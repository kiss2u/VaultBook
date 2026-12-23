package com.vaultbook.app.ui;

import android.app.Activity;
import com.vaultbook.app.core.Lang;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import android.widget.ProgressBar;
import android.widget.TextView;

import com.vaultbook.app.core.UpdateCheck;
import com.vaultbook.app.io.Prefs;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * In-app update via GitHub Releases (1.0.38). Manual check from Settings,
 * optional silent check on launch (throttled, only speaks up when an update
 * exists). Download -> size/SHA-256/package/signature verification -> system
 * installer. Every failure path aborts with a plain message; a signature
 * mismatch never reaches the installer.
 */
public final class UpdateManager {
    private UpdateManager() {}

    private static final long SILENT_INTERVAL_MS = 24L * 60 * 60 * 1000;

    public static String currentVersion(Activity a) {
        try {
            String v = a.getPackageManager().getPackageInfo(a.getPackageName(), 0).versionName;
            return v == null ? "0.0.0" : v;
        } catch (Exception e) {
            return "0.0.0";
        }
    }

    /** Settings entry: always reports the outcome. */
    public static void checkManual(BaseActivity a) {
        AlertDialog wait = Dialogs.progress(a, Lang.t(567));
        new Thread(() -> {
            Result res = fetchLatest();
            a.runOnUiThread(() -> {
                wait.dismiss();
                if (a.isFinishing()) return;
                if (res.error != null) {
                    Dialogs.info(a, Lang.t(568), res.error);
                    return;
                }
                UpdateCheck.Decision d = UpdateCheck.decide(currentVersion(a), res.release);
                if (d == UpdateCheck.Decision.UP_TO_DATE) {
                    Dialogs.info(a, Lang.t(569), Lang.t(570) + currentVersion(a) + "。");
                } else if (d == UpdateCheck.Decision.NO_APK_ASSET) {
                    Dialogs.info(a, Lang.t(571), Lang.t(572) + res.release.versionName
                            + Lang.t(573));
                } else if (d == UpdateCheck.Decision.BAD_PAYLOAD) {
                    Dialogs.info(a, Lang.t(568), Lang.t(574));
                } else {
                    showUpdateDialog(a, res.release);
                }
            });
        }, "update-check").start();
    }

    /** Launch entry: throttled, silent unless an update is available. */
    public static void checkSilent(BaseActivity a, Prefs prefs) {
        long now = System.currentTimeMillis();
        if (!UpdateCheck.shouldSilentCheck(prefs.silentUpdateCheck(),
                prefs.lastUpdateCheckAt(), now, SILENT_INTERVAL_MS)) {
            return;
        }
        prefs.setLastUpdateCheckAt(now);
        new Thread(() -> {
            Result res = fetchLatest();
            if (res.error != null || res.release == null) return;
            if (UpdateCheck.decide(currentVersion(a), res.release)
                    != UpdateCheck.Decision.UPDATE_AVAILABLE) {
                return;
            }
            // Don't nag repeatedly about the same version.
            if (res.release.versionName.equals(prefs.lastNotifiedUpdate())) return;
            prefs.setLastNotifiedUpdate(res.release.versionName);
            a.runOnUiThread(() -> {
                if (!a.isFinishing()) showUpdateDialog(a, res.release);
            });
        }, "update-silent").start();
    }

    private static void showUpdateDialog(BaseActivity a, UpdateCheck.Release r) {
        String msg = Lang.t(460) + currentVersion(a) + Lang.t(575) + r.versionName
                + (r.apkSize > 0 ? Lang.t(576) + Math.max(1, r.apkSize / 1024 / 1024) + " MB）" : "")
                + (r.notes.isEmpty() ? "" : "\n\n" + truncate(r.notes, 600));
        Dialogs.confirm(a, Lang.t(571), msg, Lang.t(577), Lang.t(578), false,
                () -> downloadAndInstall(a, r));
    }

    private static void downloadAndInstall(BaseActivity a, UpdateCheck.Release r) {
        File dir = UpdateFileProvider.updateDir(a);
        long free = dir.getUsableSpace();
        if (!UpdateCheck.hasEnoughSpace(free, r.apkSize)) {
            Dialogs.info(a, Lang.t(579), Lang.t(580));
            return;
        }
        if (Build.VERSION.SDK_INT >= 26
                && !a.getPackageManager().canRequestPackageInstalls()) {
            Dialogs.confirm(a, Lang.t(581),
                    Lang.t(582),
                    Lang.t(377), Lang.t(164), false, () -> {
                        try {
                            a.startActivity(new Intent(
                                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                    Uri.parse("package:" + a.getPackageName())));
                        } catch (Exception e) {
                            a.toast(Lang.t(583));
                        }
                    });
            return;
        }

        ProgressBar bar = new ProgressBar(a, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(100);
        TextView label = Ui.text(a, Lang.t(584), 14, Ui.text(a), false);
        android.widget.LinearLayout box = Ui.column(a);
        int pad = Ui.dp(a, 24);
        box.setPadding(pad, Ui.dp(a, 16), pad, Ui.dp(a, 8));
        box.addView(label);
        box.addView(Ui.space(a, 12));
        box.addView(bar);
        AtomicBoolean cancelled = new AtomicBoolean(false);
        AlertDialog dlg = Dialogs.builder(a).setTitle(Lang.t(585) + r.versionName)
                .setView(box).setCancelable(false)
                .setNegativeButton(Lang.t(164), (d, w) -> cancelled.set(true))
                .create();
        dlg.show();
        Dialogs.paint(dlg, false);

        File out = new File(dir, "VaultBook-" + r.versionName + ".apk");
        new Thread(() -> {
            String error = download(r, out, cancelled, pct ->
                    a.runOnUiThread(() -> {
                        bar.setProgress(pct);
                        label.setText(Lang.t(586) + pct + "%");
                    }));
            a.runOnUiThread(() -> {
                dlg.dismiss();
                if (a.isFinishing()) return;
                if (cancelled.get()) {
                    out.delete();
                    a.toast(Lang.t(587));
                    return;
                }
                if (error != null) {
                    out.delete();
                    Dialogs.info(a, Lang.t(588), error);
                    return;
                }
                verifyAndInstall(a, r, out);
            });
        }, "update-download").start();
    }

    private interface Progress { void onPct(int pct); }

    private static String download(UpdateCheck.Release r, File out,
                                   AtomicBoolean cancelled, Progress progress) {
        HttpURLConnection conn = null;
        try {
            conn = open(r.apkUrl);
            int code = conn.getResponseCode();
            if (code != 200) return Lang.t(528) + code + Lang.t(589);
            long total = conn.getContentLengthLong();
            if (total <= 0) total = r.apkSize;
            try (InputStream in = conn.getInputStream();
                 FileOutputStream fos = new FileOutputStream(out)) {
                byte[] buf = new byte[64 * 1024];
                long done = 0;
                int n, lastPct = -1;
                while ((n = in.read(buf)) != -1) {
                    if (cancelled.get()) return "cancelled";
                    fos.write(buf, 0, n);
                    done += n;
                    if (total > 0) {
                        int pct = (int) Math.min(100, done * 100 / total);
                        if (pct != lastPct) { lastPct = pct; progress.onPct(pct); }
                    }
                }
            }
            return null;
        } catch (Exception e) {
            return Lang.t(590) + safeMsg(e);
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private static void verifyAndInstall(BaseActivity a, UpdateCheck.Release r, File apk) {
        new Thread(() -> {
            String actualSha = sha256File(apk);
            PackageManager pm = a.getPackageManager();
            PackageInfo archive = null;
            try {
                archive = pm.getPackageArchiveInfo(apk.getAbsolutePath(), signingFlags());
            } catch (Exception ignored) {}
            String apkPackage = archive == null ? "" : archive.packageName;
            String apkCert = certSha256(archive);
            String installedCert = "";
            try {
                installedCert = certSha256(pm.getPackageInfo(a.getPackageName(), signingFlags()));
            } catch (Exception ignored) {}
            UpdateCheck.VerifyResult v = UpdateCheck.verify(
                    r.apkSize, apk.length(), r.sha256, actualSha,
                    apkPackage, apkCert, installedCert);
            a.runOnUiThread(() -> {
                if (a.isFinishing()) return;
                if (v != UpdateCheck.VerifyResult.OK) {
                    apk.delete();
                    Dialogs.info(a, Lang.t(591), verifyMessage(v)
                            + Lang.t(592));
                    return;
                }
                Intent install = new Intent(Intent.ACTION_VIEW);
                install.setDataAndType(UpdateFileProvider.uriFor(apk),
                        "application/vnd.android.package-archive");
                install.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                        | Intent.FLAG_ACTIVITY_NEW_TASK);
                try {
                    a.startActivity(install);
                } catch (Exception e) {
                    Dialogs.info(a, Lang.t(593), safeMsg(e));
                }
            });
        }, "update-verify").start();
    }

    private static String verifyMessage(UpdateCheck.VerifyResult v) {
        switch (v) {
            case SIZE_MISMATCH: return Lang.t(594);
            case SHA256_MISMATCH: return Lang.t(595);
            case PACKAGE_MISMATCH: return Lang.t(596);
            case SIGNATURE_MISMATCH: return Lang.t(597);
            case MISSING_FILE: return Lang.t(598);
            default: return Lang.t(599);
        }
    }

    private static int signingFlags() {
        return Build.VERSION.SDK_INT >= 28
                ? PackageManager.GET_SIGNING_CERTIFICATES
                : PackageManager.GET_SIGNATURES;
    }

    private static String certSha256(PackageInfo info) {
        if (info == null) return "";
        try {
            Signature[] sigs;
            if (Build.VERSION.SDK_INT >= 28 && info.signingInfo != null) {
                sigs = info.signingInfo.getApkContentsSigners();
            } else {
                sigs = info.signatures;
            }
            if (sigs == null || sigs.length == 0) return "";
            return hex(MessageDigest.getInstance("SHA-256").digest(sigs[0].toByteArray()));
        } catch (Exception e) {
            return "";
        }
    }

    private static String sha256File(File f) {
        try (InputStream in = new FileInputStream(f)) {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] buf = new byte[64 * 1024];
            int n;
            while ((n = in.read(buf)) != -1) md.update(buf, 0, n);
            return hex(md.digest());
        } catch (Exception e) {
            return "";
        }
    }

    private static String hex(byte[] bytes) {
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) sb.append(String.format("%02x", b & 0xff));
        return sb.toString();
    }

    private static final class Result {
        UpdateCheck.Release release;
        String error;
    }

    private static Result fetchLatest() {
        Result res = new Result();
        HttpURLConnection conn = null;
        try {
            conn = open(UpdateCheck.LATEST_RELEASE_URL);
            conn.setRequestProperty("Accept", "application/vnd.github+json");
            int code = conn.getResponseCode();
            if (code == 404) {
                res.error = Lang.t(600);
                return res;
            }
            if (code != 200) {
                res.error = Lang.t(528) + code + Lang.t(589);
                return res;
            }
            String body;
            try (InputStream in = conn.getInputStream()) {
                ByteArrayOutputStream bos = new ByteArrayOutputStream();
                byte[] buf = new byte[16 * 1024];
                int n;
                while ((n = in.read(buf)) != -1) {
                    bos.write(buf, 0, n);
                    if (bos.size() > 1024 * 1024) break;
                }
                body = bos.toString("UTF-8");
            }
            res.release = UpdateCheck.parseRelease(body);
            if (res.release == null) res.error = Lang.t(574);
            return res;
        } catch (Exception e) {
            res.error = Lang.t(590) + safeMsg(e);
            return res;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private static HttpURLConnection open(String url) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        conn.setConnectTimeout(15000);
        conn.setReadTimeout(30000);
        conn.setRequestProperty("User-Agent", "VaultBook-Android");
        return conn;
    }

    private static String truncate(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max) + "…";
    }

    private static String safeMsg(Exception e) {
        String m = e.getMessage();
        return m == null || m.isEmpty() ? e.getClass().getSimpleName() : m;
    }
}
