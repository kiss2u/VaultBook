package com.vaultbook.app.io;

import com.vaultbook.app.core.Base64;
import com.vaultbook.app.core.Lang;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;

/**
 * Minimal HTTP/1.1 client for methods HttpURLConnection refuses (notably WebDAV's MKCOL).
 * One request per connection, "Connection: close", so reading until EOF is safe.
 */
final class RawHttp {
    private RawHttp() {}

    static final class Res {
        int status;
        String statusLine = "";
        final Map<String, String> headers = new LinkedHashMap<>();
        byte[] body = new byte[0];

        String header(String n) {
            for (Map.Entry<String, String> e : headers.entrySet()) {
                if (e.getKey().equalsIgnoreCase(n)) return e.getValue();
            }
            return null;
        }
    }

    static Res request(String method, String urlStr, String user, String pass, int timeoutMs) throws IOException {
        URL url = new URL(urlStr);
        String host = url.getHost();
        int port = url.getPort() > 0 ? url.getPort() : (url.getDefaultPort());
        boolean tls = "https".equalsIgnoreCase(url.getProtocol());
        String path = url.getFile();
        if (path.isEmpty()) path = "/";

        Socket raw = new Socket();
        Socket sock = raw;
        try {
            raw.connect(new InetSocketAddress(host, port), timeoutMs);
            raw.setSoTimeout(timeoutMs);
            if (tls) {
                SSLSocket ssl = (SSLSocket) ((SSLSocketFactory) SSLSocketFactory.getDefault())
                        .createSocket(raw, host, port, true);
                ssl.startHandshake();
                sock = ssl;
            }

            StringBuilder req = new StringBuilder();
            req.append(method).append(' ').append(path).append(" HTTP/1.1\r\n");
            req.append("Host: ").append(host);
            if ((url.getPort() > 0) && url.getPort() != url.getDefaultPort()) req.append(':').append(url.getPort());
            req.append("\r\n");
            req.append("User-Agent: VaultBook/1.0\r\n");
            req.append("Accept: */*\r\n");
            req.append("Connection: close\r\n");
            req.append("Content-Length: 0\r\n");
            if (!user.isEmpty() || !pass.isEmpty()) {
                req.append("Authorization: Basic ")
                   .append(Base64.encode((user + ":" + pass).getBytes(StandardCharsets.UTF_8)))
                   .append("\r\n");
            }
            req.append("\r\n");

            OutputStream out = sock.getOutputStream();
            out.write(req.toString().getBytes(StandardCharsets.UTF_8));
            out.flush();

            InputStream in = sock.getInputStream();
            byte[] all = readAll(in);
            return parse(all);
        } finally {
            try { sock.close(); } catch (IOException ignored) { }
            if (sock != raw) try { raw.close(); } catch (IOException ignored) { }
        }
    }

    private static byte[] readAll(InputStream in) throws IOException {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
        return bos.toByteArray();
    }

    private static Res parse(byte[] all) throws IOException {
        String text = new String(all, StandardCharsets.UTF_8);
        int headEnd = text.indexOf("\r\n\r\n");
        if (headEnd < 0) throw new IOException(Lang.t(28));
        Res r = new Res();
        String[] lines = text.substring(0, headEnd).split("\r\n");
        if (lines.length == 0) throw new IOException(Lang.t(29));
        r.statusLine = lines[0];
        String[] parts = lines[0].split(" ");
        if (parts.length < 2) throw new IOException(Lang.t(30) + lines[0]);
        try { r.status = Integer.parseInt(parts[1]); }
        catch (NumberFormatException e) { throw new IOException(Lang.t(31) + lines[0]); }

        int offset = headEnd + 4;
        for (int i = 1; i < lines.length; i++) {
            int c = lines[i].indexOf(':');
            if (c <= 0) continue;
            r.headers.put(lines[i].substring(0, c).trim(), lines[i].substring(c + 1).trim());
        }
        int contentLength = -1;
        String cl = r.header("Content-Length");
        if (cl != null) {
            try { contentLength = Integer.parseInt(cl.trim()); } catch (NumberFormatException ignored) { }
        }
        if (contentLength >= 0) {
            int end = Math.min(all.length, offset + contentLength);
            r.body = java.util.Arrays.copyOfRange(all, offset, end);
        } else {
            r.body = java.util.Arrays.copyOfRange(all, offset, all.length);
        }
        String te = r.header("Transfer-Encoding");
        if (te != null && te.toLowerCase(Locale.ROOT).contains("chunked")) {
            r.body = dechunk(r.body);
        }
        return r;
    }

    private static byte[] dechunk(byte[] data) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        int i = 0;
        while (i < data.length) {
            int lineEnd = indexOfCrLf(data, i);
            if (lineEnd < 0) break;
            String sizeStr = new String(data, i, lineEnd - i, StandardCharsets.US_ASCII).split(";")[0].trim();
            int size;
            try { size = Integer.parseInt(sizeStr, 16); } catch (Exception e) { break; }
            i = lineEnd + 2;
            if (size == 0) break;
            int end = Math.min(data.length, i + size);
            out.write(data, i, end - i);
            i = end + 2;
        }
        return out.toByteArray();
    }

    private static int indexOfCrLf(byte[] b, int from) {
        for (int i = from; i + 1 < b.length; i++) {
            if (b[i] == '\r' && b[i + 1] == '\n') return i;
        }
        return -1;
    }
}
