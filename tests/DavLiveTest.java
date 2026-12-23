import com.vaultbook.app.core.*;

/** Exercises WebDavClient against a local HTTP stand-in for a WebDAV server. */
public class DavLiveTest {
    static int fails = 0;
    static void check(boolean c, String n) {
        if (c) System.out.println("  PASS  " + n); else { System.out.println("  FAIL  " + n); fails++; }
    }
    public static void main(String[] a) throws Exception {
        String base = "http://127.0.0.1:18080";
        WebDavConfig cfg = new WebDavConfig();
        cfg.url = base; cfg.remotePath = "vaultbook/vault.vbf";
        cfg.username = "u"; cfg.password = "p";
        Class<?> k = Class.forName("com.vaultbook.app.io.WebDavClient");
        Object client = k.getConstructor(WebDavConfig.class, int.class).newInstance(cfg, 5000);

        java.lang.reflect.Method head = k.getMethod("headFile");
        Object r0 = head.invoke(client);
        check(status(r0) == 404, "missing file -> 404");

        java.lang.reflect.Method mkdir = k.getMethod("ensureParent");
        mkdir.invoke(client);
        java.lang.reflect.Method attDir = k.getMethod("ensureAttachmentsDir", WebDavConfig.class);
        attDir.invoke(client, cfg);

        byte[] payload = "{\"format\":\"vaultbook\",\"version\":1}".getBytes("UTF-8");
        java.lang.reflect.Method put = k.getMethod("putFile", byte[].class);
        Object r1 = put.invoke(client, (Object) payload);
        check(status(r1) >= 200 && status(r1) < 300, "PUT ok (" + status(r1) + ")");

        Object r2 = head.invoke(client);
        check(status(r2) == 200, "HEAD after put -> 200");
        java.lang.reflect.Method get = k.getMethod("getFile");
        Object r3 = get.invoke(client);
        byte[] got = (byte[]) field(r3, "body");
        check(java.util.Arrays.equals(got, payload), "GET returns what we PUT");

        System.out.println(fails == 0 ? "DAV LIVE ALL PASSED" : "DAV LIVE FAILURES: " + fails);
        if (fails != 0) System.exit(1);
    }
    static int status(Object resp) throws Exception {
        return (Integer) resp.getClass().getField("status").get(resp);
    }
    static Object field(Object o, String name) throws Exception {
        return o.getClass().getField(name).get(o);
    }
}
