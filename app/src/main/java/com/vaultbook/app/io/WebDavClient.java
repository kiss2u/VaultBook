package com.vaultbook.app.io;

import com.vaultbook.app.core.Base64;
import com.vaultbook.app.core.WebDavConfig;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Small WebDAV client: GET/PUT/HEAD/PROPFIND/MKCOL over HTTP(S) with Basic auth. */
public final class WebDavClient {
    private final String baseUrl;
    private final String user;
    private final String pass;
    private final String remoteRel;
    private final int timeoutMs;

    public WebDavClient(WebDavConfig cfg) { this(cfg, 20000); }

    public WebDavClient(WebDavConfig cfg, int timeoutMs) {
        this.baseUrl = normalizeBase(cfg.url);
        this.user = cfg.username == null ? "" : cfg.username;
        this.pass = cfg.password == null ? "" : cfg.password;
        this.remoteRel = cfg.remotePath == null ? "" : cfg.remotePath;
        this.timeoutMs = timeoutMs;
    }

    public static class Response {
        public int status;
        public byte[] body = new byte[0];
        public Map<String, String> headers = new LinkedHashMap<>();
        public String statusLine = "";

        public String header(String name) {
            for (Map.Entry<String, String> e : headers.entrySet()) {
                if (e.getKey() != null && e.getKey().equalsIgnoreCase(name)) return e.getValue();
            }
            return null;
        }

        public boolean ok() { return status >= 200 && status < 300; }
        public boolean notModified() { return status == 304; }
        public boolean missing() { return status == 404; }
        public String etag() { return header("ETag"); }
        public long contentLength() {
            String l = header("Content-Length");
            if (l == null) return -1;
            try { return Long.parseLong(l.trim()); } catch (Exception e) { return -1; }
        }
        public String text() { return new String(body, StandardCharsets.UTF_8); }
    }

    public static class WebDavException extends IOException {
        public final int status;
        public WebDavException(int status, String msg) { super(msg); this.status = status; }
    }

    public static String normalizeBase(String url) {
        String u = url == null ? "" : url.trim();
        while (u.endsWith("/")) u = u.substring(0, u.length() - 1);
        return u;
    }

    public static String joinPath(String base, String remotePath) {
        String p = remotePath == null ? "" : remotePath.trim();
        while (p.startsWith("/")) p = p.substring(1);
        String b = normalizeBase(base);
        return p.isEmpty() ? b : b + "/" + p;
    }

    /** Encodes a raw path (spaces/CJK) but keeps URL syntax intact. */
    public static String encodeUrl(String full) {
        StringBuilder sb = new StringBuilder();
        String prefix = "";
        int scheme = full.indexOf("://");
        if (scheme > 0) {
            String rest = full.substring(scheme + 3);
            int slash = rest.indexOf('/');
            if (slash < 0) return full;
            prefix = full.substring(0, scheme + 3 + slash);
            full = rest.substring(slash);
        }
        for (char c : full.toCharArray()) {
            if (c == '%' || c == '?' || c == '#' || c == ' ' || c > 0x7e) sb.append(String.format("%%%02X", (int) c));
            else sb.append(c);
        }
        return prefix + sb;
    }

    public static String fileUrl(WebDavConfig cfg) {
        return encodeUrl(joinPath(cfg.url, cfg.remotePath));
    }

    private HttpURLConnection open(String method, String urlStr) throws IOException {
        URL url = new URL(urlStr);
        HttpURLConnection c = (HttpURLConnection) url.openConnection();
        c.setRequestMethod(method);
        c.setConnectTimeout(timeoutMs);
        c.setReadTimeout(timeoutMs);
        c.setInstanceFollowRedirects(false);
        c.setRequestProperty("Accept", "application/xml, text/xml, */*");
        if (!user.isEmpty() || !pass.isEmpty()) {
            c.setRequestProperty("Authorization", "Basic " + Base64.encode((user + ":" + pass).getBytes(StandardCharsets.UTF_8)));
        }
        return c;
    }

    private static Response read(HttpURLConnection c) throws IOException {
        Response r = new Response();
        r.status = c.getResponseCode();
        String msg = c.getResponseMessage();
        r.statusLine = r.status + (msg == null ? "" : " " + msg);
        for (Map.Entry<String, List<String>> e : c.getHeaderFields().entrySet()) {
            if (e.getKey() != null && e.getValue() != null && !e.getValue().isEmpty()) {
                r.headers.put(e.getKey(), e.getValue().get(0));
            }
        }
        InputStream in = null;
        try {
            in = r.status >= 400 ? c.getErrorStream() : c.getInputStream();
            if (in != null) {
                ByteArrayOutputStream bos = new ByteArrayOutputStream();
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
                r.body = bos.toByteArray();
            }
        } catch (IOException ignored) {
        } finally {
            if (in != null) try { in.close(); } catch (IOException ignored) { }
            c.disconnect();
        }
        return r;
    }

    public Response get(String urlStr) throws IOException {
        return read(open("GET", urlStr));
    }

    /** URL of the configured remote file (instance helper; the static overload takes a config). */
    public String fileUrlForConfig() {
        WebDavConfig c = new WebDavConfig();
        c.url = baseUrl; c.remotePath = remoteRel;
        return fileUrl(c);
    }

    public Response getFile() throws IOException { return get(fileUrlForConfig()); }

    public Response headFile() throws IOException {
        return read(open("HEAD", fileUrlForConfig()));
    }

    public Response put(String urlStr, byte[] data) throws IOException {
        HttpURLConnection c = open("PUT", urlStr);
        c.setDoOutput(true);
        c.setFixedLengthStreamingMode(data.length);
        c.setRequestProperty("Content-Type", "application/octet-stream");
        try (OutputStream out = c.getOutputStream()) { out.write(data); }
        return read(c);
    }

    public Response putFile(byte[] data) throws IOException {
        return put(fileUrlForConfig(), data);
    }

    /**
     * Attempts to create the remote collection. HttpURLConnection rejects non-standard
     * methods such as MKCOL, so we use a raw HTTP/1.1 request for this one call.
     * 405/301/409 mean "already exists" and are treated as success by the caller.
     */
    public Response mkcol(String urlStr) throws IOException {
        RawHttp.Res raw = RawHttp.request("MKCOL", urlStr, user, pass, timeoutMs);
        Response r = new Response();
        r.status = raw.status;
        r.statusLine = raw.statusLine;
        r.headers.putAll(raw.headers);
        r.body = raw.body;
        return r;
    }

    public static String parentUrl(WebDavConfig cfg) {
        String full = joinPath(cfg.url, cfg.remotePath);
        int slash = full.lastIndexOf('/');
        if (slash < 0) return null;
        return encodeUrl(full.substring(0, slash));
    }

    /** Best-effort creation of missing parent collections. Existing levels are tolerated. */
    public void ensureParent() throws IOException {
        WebDavConfig c = new WebDavConfig();
        c.url = baseUrl; c.remotePath = remoteRel;
        String parent = parentUrl(c);
        if (parent == null) return;
        int scheme = parent.indexOf("://");
        if (scheme < 0) throw new WebDavException(-1, "地址需要以 http:// 或 https:// 开头");
        int authEnd = parent.indexOf('/', scheme + 3);
        String authority = authEnd < 0 ? parent : parent.substring(0, authEnd);
        String path = authEnd < 0 ? "" : parent.substring(authEnd);
        String acc = authority;
        for (String part : path.split("/")) {
            if (part.isEmpty()) continue;
            acc = acc + "/" + part;
            Response r = mkcol(acc);
            if (r.ok()) continue;
            if (r.status == 405 || r.status == 301 || r.status == 302 || r.status == 403) continue; // exists
            if (r.status == 409) continue;
            throw new WebDavException(r.status, "创建远程目录失败: " + r.statusLine);
        }
    }

    /** Quick connectivity/permission check. */
    public Response probe() throws IOException {
        return headFile();
    }

    public String getBaseUrl() { return baseUrl; }

    /** Relative part under the parent of `remotePath`, e.g. "attachments/foo.vba". */
    public static String attachmentRemote(WebDavConfig cfg, String name) {
        if (cfg == null || cfg.remotePath == null || name == null) return null;
        int slash = cfg.remotePath.lastIndexOf('/');
        String dir = slash >= 0 ? cfg.remotePath.substring(0, slash + 1) : "";
        String safe = new java.io.File(name).getName();
        if (safe.isEmpty() || safe.contains("..")) return null;
        return dir + "attachments/" + safe;
    }

    /** Creates the server-side `attachments/` directory right under the vault file's parent. */
    public void ensureAttachmentsDir(WebDavConfig cfg) throws IOException {
        String url = fileUrl(cfg); // points to vault file
        int slash = url.lastIndexOf('/');
        if (slash <= 0) throw new IOException("remotePath 需含至少一级目录，例如 vaultbook/vault.vbf");
        String dirUrl = encodeUrl(url.substring(0, slash + 1) + "attachments");
        Response r = mkcol(dirUrl);
        if (!r.ok() && r.status != 409 && r.status != 405) {
            throw new WebDavException(r.status, "创建云端附件目录失败: " + r.statusLine);
        }
    }

    public String attachmentUrl(WebDavConfig cfg, String name) {
        String rel = attachmentRemote(cfg, name);
        if (rel == null) throw new IllegalArgumentException("文件名非法: " + name);
        return encodeUrl(joinPath(cfg.url, rel));
    }
}
