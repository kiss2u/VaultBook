import com.vaultbook.app.core.WebDavConfig;
/** Thin wrapper so FlowTest can exercise WebDavClient URL helpers without Android types. */
public final class WebDavClient2T {
    public static String fileUrl(WebDavConfig c) throws Exception {
        Class<?> k = Class.forName("com.vaultbook.app.io.WebDavClient");
        java.lang.reflect.Method m = k.getMethod("fileUrl", WebDavConfig.class);
        return (String) m.invoke(null, c);
    }
    public static String att(String name) throws Exception {
        Class<?> k = Class.forName("com.vaultbook.app.io.WebDavClient");
        java.lang.reflect.Method m = k.getMethod("attachmentRemote", WebDavConfig.class, String.class);
        WebDavConfig c = new WebDavConfig();
        c.remotePath = "vaultbook/vault.vbf";
        return (String) m.invoke(null, c, name);
    }
}
