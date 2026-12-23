package com.vaultbook.app.io;

import android.content.Context;
import android.os.Build;

import com.vaultbook.app.core.VaultDoc;
import com.vaultbook.app.core.WebDavConfig;

import java.nio.charset.StandardCharsets;

/** Local save + WebDAV pull/merge/push. Never touches the network on the main thread. */
public final class SyncService {
    private final Store store;
    private final Context ctx;

    public SyncService(Context ctx) { this.ctx = ctx.getApplicationContext(); this.store = new Store(ctx); }

    public static final class SyncResult {
        public boolean ok;
        public String message = "";
        public boolean changed;
        public VaultDoc doc;
    }

    public SyncResult runOnce(com.vaultbook.app.ui.Session session, boolean forceUpload) {
        SyncResult r = new SyncResult();
        VaultDoc local = session.vaultDoc();
        r.doc = local;
        if (local.webdav.wifiOnly) {
            android.net.ConnectivityManager cm = (android.net.ConnectivityManager)
                    ctx.getSystemService(android.net.ConnectivityManager.class);
            android.net.NetworkInfo ni = cm != null ? cm.getActiveNetworkInfo() : null;
            if (ni == null || !ni.isConnectedOrConnecting()) {
                r.ok = false; r.message = "仅 Wi-Fi 同步，当前网络不可用"; return r;
            }
            if (ni.getType() != android.net.ConnectivityManager.TYPE_WIFI) {
                r.ok = false; r.message = "仅 Wi-Fi 同步，请切换到 Wi-Fi"; return r;
            }
        }
        if (local.webdav == null || !local.webdav.configured()) {
            r.ok = false; r.message = "未配置 WebDAV";
            return r;
        }
        WebDavClient client = new WebDavClient(local.webdav);
        try {
            WebDavClient.Response head = client.headFile();
            String remoteEtag = head.ok() ? safe(head.etag()) : "";
            boolean remoteMissing = head.missing();

            if (!remoteMissing && !forceUpload && !remoteEtag.isEmpty()
                    && remoteEtag.equals(local.webdav.remoteEtag)) {
                r.ok = true; r.changed = false; r.message = "云端没有变化";
                local.webdav.lastSyncAt = System.currentTimeMillis();
                store.save(session.password(), local);
                return r;
            }

            if (!remoteMissing) {
                WebDavClient.Response get = client.getFile();
                if (!get.ok()) {
                    r.ok = false;
                    r.message = "下载失败: " + get.statusLine + hint(get.status);
                    return r;
                }
                byte[] remoteBytes = get.body;
                byte[] plain;
                try {
                    plain = com.vaultbook.app.core.Crypto.open(session.password(), remoteBytes);
                } catch (com.vaultbook.app.core.Crypto.WrongPasswordException e) {
                    r.ok = false;
                    r.message = "云端文件无法用当前主密码解密（可能来自另一套密码）";
                    return r;
                } catch (Exception e) {
                    r.ok = false;
                    r.message = "云端文件格式错误: " + e.getMessage();
                    return r;
                }
                VaultDoc remote = VaultDoc.fromJsonString(new String(plain, StandardCharsets.UTF_8));
                com.vaultbook.app.core.Merger.Result mr = com.vaultbook.app.core.Merger.merge(local, remote);
                local.webdav.remoteEtag = remoteEtag;
                local.webdav.lastSyncAt = System.currentTimeMillis();
                VaultDoc merged = mr.merged;
                merged.webdav = local.webdav;
                byte[] out = com.vaultbook.app.core.Crypto.seal(session.password(), merged.toJsonString(false).getBytes(StandardCharsets.UTF_8), com.vaultbook.app.core.Crypto.DEFAULT_ITERATIONS).toBytes();
                store.save(session.password(), merged);
                session.unlock(merged, session.password());

                if (forceUpload || mr.changed || !plainEquals(merged, remote)) {
                    WebDavClient.Response put = client.putFile(out);
                    if (!put.ok()) {
                        r.ok = false;
                        r.message = "上传失败: " + put.statusLine + hint(put.status);
                        return r;
                    }
                    local.webdav.remoteEtag = safe(put.etag());
                    session.vaultDoc().webdav.remoteEtag = local.webdav.remoteEtag;
                    store.save(session.password(), session.vaultDoc());
                }
                r.ok = true;
                r.changed = mr.changed;
                r.message = mr.summary() + syncAttachments(
                        ctx instanceof com.vaultbook.app.App ? ((com.vaultbook.app.App) ctx).attachments() : null, local);
                r.doc = session.vaultDoc();
                return r;
            } else {
                // nothing remote: initial upload
                local.webdav.lastSyncAt = System.currentTimeMillis();
                store.save(session.password(), local);
                byte[] out = com.vaultbook.app.core.Crypto.seal(session.password(), local.toJsonString(false).getBytes(StandardCharsets.UTF_8), com.vaultbook.app.core.Crypto.DEFAULT_ITERATIONS).toBytes();
                client.ensureParent();
                WebDavClient.Response put = client.putFile(out);
                if (!put.ok()) {
                    r.ok = false;
                    r.message = "上传失败: " + put.statusLine + hint(put.status);
                    return r;
                }
                local.webdav.remoteEtag = safe(put.etag());
                store.save(session.password(), local);
                r.ok = true; r.changed = false; r.message = "已上传到云端（首次同步）";
                return r;
            }
        } catch (java.net.UnknownHostException e) {
            r.ok = false; r.message = "无法连接服务器，请检查地址与网络";
        } catch (java.net.ConnectException e) {
            r.ok = false; r.message = "连接被拒绝，请检查 WebDAV 地址与端口";
        } catch (javax.net.ssl.SSLException e) {
            r.ok = false; r.message = "TLS 证书校验失败：" + e.getMessage();
        } catch (WebDavClient.WebDavException e) {
            r.ok = false; r.message = e.getMessage() + hint(e.status);
        } catch (Exception e) {
            r.ok = false; r.message = "同步失败: " + (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage());
        }
        return r;
    }

    private String syncAttachments(com.vaultbook.app.io.Attachments atts, VaultDoc local) {
        WebDavConfig cfg = local.webdav;
        if (atts == null || !cfg.configured()) return "";
        java.util.List<String> localNames = atts.listNames();
        java.util.Set<String> wanted = new java.util.HashSet<>();
        for (com.vaultbook.app.core.AccountEntry a : local.accounts)
            for (String n : a.attachments) wanted.add(n);
        for (com.vaultbook.app.core.OtpEntry o : local.otpEntries)
            for (String n : o.recoveryImages) wanted.add(n);
        java.util.List<String> localDown = new java.util.ArrayList<>();
        java.util.List<String> remoteUp = new java.util.ArrayList<>();
        try {
            for (String name : localNames) if (wanted.contains(name)) remoteUp.add(name);
            for (String name : wanted) {
                if (atts.exists(name)) continue;
                localDown.add(name);
            }
            if (remoteUp.isEmpty() && localDown.isEmpty()) return "";
            com.vaultbook.app.io.WebDavClient client = new com.vaultbook.app.io.WebDavClient(cfg);
            client.ensureAttachmentsDir(cfg);
            StringBuilder sb = new StringBuilder("，附件：");
            for (String n : localDown) {
                String url = client.attachmentUrl(cfg, n);
                WebDavClient.Response g = null;
                try { g = client.get(url); } catch (Exception ignored) {}
                if (g != null && g.ok()) {
                    try { atts.putRaw(n, g.body); sb.append("已下载「").append(n).append("」"); }
                    catch (Exception ignored) { sb.append("忽略「").append(n).append("」"); }
                } else sb.append("未下载「").append(n).append("」");
            }
            for (String n : remoteUp) {
                if (!atts.exists(n)) continue;
                String url = client.attachmentUrl(cfg, n);
                try {
                    client.put(url, atts.rawEnvelope(n));
                    sb.append("已上传「").append(n).append("」");
                } catch (Exception ignored) { sb.append("未上传「").append(n).append("」"); }
            }
            return sb.toString();
        } catch (Exception e) {
            return "，附件同步失败: " + (e.getMessage() == null ? "" : e.getMessage());
        }
    }

    private static boolean plainEquals(VaultDoc a, VaultDoc b) {
        return com.vaultbook.app.core.Merger.dataEquals(a, b);
    }

    private static String safe(String s) { return s == null ? "" : s.replace("\"", "").trim(); }

    public static String hint(int status) {
        switch (status) {
            case 401: return "（认证失败：用户名或密码错误）";
            case 403: return "（无权限：检查账号权限或目录）";
            case 404: return "（文件/目录不存在）";
            case 409: return "（远程目录缺失）";
            case 413: return "（文件过大被服务器拒绝）";
            case 423: return "（资源被锁定）";
            case 507: return "（云端空间不足）";
            default: return "";
        }
    }

    /**
     * Background entry point used by App when the app is not around to build a Session.
     * Reads the local vault, syncs, and writes back. Returns a human-readable status.
     */
    public String runBackground(char[] password) {
        try {
            VaultDoc doc = store.open(password);
            if (!doc.webdav.configured()) return "未配置 WebDAV";
            WebDavClient client = new WebDavClient(doc.webdav);
            WebDavClient.Response head = client.headFile();
            String etag = head.ok() ? safe(head.etag()) : "";
            if (!head.missing() && !etag.isEmpty() && etag.equals(doc.webdav.remoteEtag)) {
                return "云端没有变化";
            }
            VaultDoc remote = null;
            if (!head.missing()) {
                WebDavClient.Response get = client.getFile();
                if (!get.ok()) return "下载失败: " + get.statusLine;
                byte[] plain = com.vaultbook.app.core.Crypto.open(password, get.body);
                remote = VaultDoc.fromJsonString(new String(plain, StandardCharsets.UTF_8));
            }
            com.vaultbook.app.core.Merger.Result mr = com.vaultbook.app.core.Merger.merge(doc, remote);
            VaultDoc merged = mr.merged;
            merged.webdav = doc.webdav;
            merged.webdav.lastSyncAt = System.currentTimeMillis();
            merged.webdav.remoteEtag = etag;
            byte[] out = com.vaultbook.app.core.Crypto.seal(password, merged.toJsonString(false).getBytes(StandardCharsets.UTF_8), com.vaultbook.app.core.Crypto.DEFAULT_ITERATIONS).toBytes();
            store.save(password, merged);
            if (mr.changed || remote == null) {
                client.ensureParent();
                WebDavClient.Response put = client.putFile(out);
                if (put.ok() && put.etag() != null) {
                    merged.webdav.remoteEtag = safe(put.etag());
                    store.save(password, merged);
                }
            }
            return mr.summary();
        } catch (Exception e) {
            return "同步失败: " + (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage());
        }
    }
}
