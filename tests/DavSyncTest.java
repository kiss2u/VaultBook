import com.vaultbook.app.core.*;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;

/** Full sync simulation: seal -> PUT -> modify -> GET -> merge -> PUT, plus attachments. */
public class DavSyncTest {
    static int fails = 0;
    static void check(boolean c, String n) {
        if (c) System.out.println("  PASS  " + n); else { System.out.println("  FAIL  " + n); fails++; }
    }
    public static void main(String[] a) throws Exception {
        String base = "http://127.0.0.1:18080";
        WebDavConfig cfg = new WebDavConfig();
        cfg.url = base; cfg.remotePath = "vault2/vault.vbf";
        Class<?> k = Class.forName("com.vaultbook.app.io.WebDavClient");
        Object client = k.getConstructor(WebDavConfig.class, int.class).newInstance(cfg, 5000);

        char[] pw = "test-master-password".toCharArray();

        VaultDoc local = VaultDoc.empty();
        AccountEntry e = new AccountEntry();
        e.title = "GitHub"; e.username = "alice"; e.password = "s3cret";
        e.fields.add(new AccountEntry.ExtraField("手机号", "13800001111"));
        e.updatedAt = 1000; e.createdAt = 900;
        local.accounts.add(e);
        OtpEntry o = new OtpEntry();
        o.issuer="GitHub"; o.name="alice"; o.secret="JBSWY3DPEHPK3PXP";
        o.setRecoveryCodesFromText("aaaa-bbbb\ncccc-dddd");
        o.updatedAt = 1000; o.createdAt = 900;
        local.otpEntries.add(o);

        byte[] env = Crypto.seal(pw, local.toJsonString(false).getBytes(StandardCharsets.UTF_8), 10000).toBytes();
        Object put = k.getMethod("putFile", byte[].class).invoke(client, (Object) env);
        check(status(put) >= 200 && status(put) < 300, "initial upload");

        // remote changed by another device
        VaultDoc remote = VaultDoc.fromJsonString(new String(Crypto.open(pw, env), StandardCharsets.UTF_8));
        remote.vaultId = local.vaultId;
        AccountEntry r2 = new AccountEntry(); r2.title="Mail"; r2.updatedAt=2000; r2.createdAt=1900;
        remote.accounts.add(r2);

        byte[] remoteEnv = Crypto.seal(pw, remote.toJsonString(false).getBytes(StandardCharsets.UTF_8), 10000).toBytes();
        k.getMethod("putFile", byte[].class).invoke(client, (Object) remoteEnv);

        Object get = k.getMethod("getFile").invoke(client);
        byte[] got = (byte[]) respField(get, "body");
        VaultDoc downloaded = VaultDoc.fromJsonString(new String(Crypto.open(pw, got), StandardCharsets.UTF_8));
        check(downloaded.accountCount() == 2, "download sees both accounts");

        Merger.Result mr = Merger.merge(local, downloaded);
        check(mr.merged.accountCount() == 2, "merge keeps local + remote");
        byte[] mergedEnv = Crypto.seal(pw, mr.merged.toJsonString(false).getBytes(StandardCharsets.UTF_8), 10000).toBytes();
        k.getMethod("putFile", byte[].class).invoke(client, (Object) mergedEnv);

        Object get2 = k.getMethod("getFile").invoke(client);
        VaultDoc round = VaultDoc.fromJsonString(new String(Crypto.open(pw, (byte[]) respField(get2, "body")), StandardCharsets.UTF_8));
        check(round.accountCount()==2 && round.otpEntries.get(0).recoveryCodes.size()==2, "merged roundtrip with recovery codes");

        // ---- attachments ----
        k.getMethod("ensureAttachmentsDir", WebDavConfig.class).invoke(client, cfg);
        byte[] att = new byte[] {1,2,3,4,5,6,7,8,9};
        String attUrl = (String) k.getMethod("attachmentUrl", WebDavConfig.class, String.class)
                .invoke(client, cfg, "photo-1.vba");
        k.getMethod("put", String.class, byte[].class).invoke(client, attUrl, (Object) att);
        Object attGet = k.getMethod("get", String.class).invoke(client, attUrl);
        check(java.util.Arrays.equals((byte[]) respField(attGet, "body"), att), "attachment upload/download");

        // wrong password must fail cleanly
        try {
            Crypto.open("wrong".toCharArray(), got);
            check(false, "wrong password rejected");
        } catch (Crypto.WrongPasswordException ex) { check(true, "wrong password rejected"); }

        System.out.println(fails == 0 ? "DAV SYNC ALL PASSED" : "DAV SYNC FAILURES: " + fails);
        if (fails != 0) System.exit(1);
    }
    static int status(Object resp) throws Exception { return (Integer) resp.getClass().getField("status").get(resp); }
    static Object respField(Object o, String n) throws Exception { return o.getClass().getField(n).get(o); }
}
