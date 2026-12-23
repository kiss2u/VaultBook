import com.vaultbook.app.core.*;

/** End-to-end plain-Java checks of the data flows the UI relies on. */
public class FlowTest {
    static int fails = 0;
    static void check(boolean c, String n) {
        if (c) System.out.println("  PASS  " + n); else { System.out.println("  FAIL  " + n); fails++; }
    }

    public static void main(String[] args) throws Exception {
        System.out.println("== WebDAV url building ==");
        WebDavConfig cfg = new WebDavConfig();
        cfg.url = "https://dav.example.com/remote.php/dav/files/me/";
        cfg.remotePath = "vaultbook/vault.vbf";
        check(WebDavClient2T.fileUrl(cfg).equals("https://dav.example.com/remote.php/dav/files/me/vaultbook/vault.vbf"), "file url");
        check(WebDavClient2T.att("123-abc.vba").endsWith("vaultbook/attachments/123-abc.vba"), "attachment path");

        System.out.println("== scan -> attachment -> recovery ==");
        // simulate a photo: 300x400 paper with ink bars
        int w = 300, h = 400;
        int[] img = new int[w*h];
        java.util.Random r = new java.util.Random(1);
        for (int y=0;y<h;y++) for (int x=0;x<w;x++) {
            int v = 220 - (int)(50.0*x/w) + r.nextInt(10);
            img[y*w+x] = 0xFF000000 | (v<<16) | (v<<8) | v;
        }
        for (int y=100;y<300;y++) for (int x=60;x<240;x++) if (y%24<10) img[y*w+x]=0xFF101010;
        ScanFx.Result sr = ScanFx.process(img, w, h);
        check(sr.width > 0 && sr.cropped, "scan crop works");

        System.out.println("== vault + webdav merge convergence ==");
        VaultDoc a = VaultDoc.empty();
        AccountEntry e1 = new AccountEntry(); e1.title="A"; e1.updatedAt = 1000; e1.createdAt = 900;
        a.accounts.add(e1);
        VaultDoc b = VaultDoc.empty();
        b.vaultId = a.vaultId;
        AccountEntry e2 = new AccountEntry(); e2.title="B"; e2.updatedAt = 2000; e2.createdAt = 1900;
        b.accounts.add(e2);
        b.accounts.add(e1.copy()); // same id, older
        Merger.Result m1 = Merger.merge(a, b);
        Merger.Result m2 = Merger.merge(m1.merged, b);
        check(m1.merged.accountCount()==2, "merge adds remote");
        check(!m2.changed, "merge is idempotent");
        AccountEntry del = e1.copy(); del.deletedAt = 5000; del.updatedAt = 5000;
        VaultDoc c = VaultDoc.empty(); c.vaultId = a.vaultId; c.accounts.add(del);
        Merger.Result m3 = Merger.merge(m1.merged, c);
        check(m3.merged.findAccount(e1.id).isDeleted(), "tombstone propagates");

        System.out.println("== crypto envelope inspect ==");
        char[] pw = "a-strong-passphrase".toCharArray();
        byte[] env = Crypto.seal(pw, "{\"x\":1}".getBytes("UTF-8"), 10000).toBytes();
        java.util.Map<String,Object> meta = Crypto.inspect(env);
        check(meta.get("iterations").equals(10000L) || meta.get("iterations").equals(10000), "inspect iterations");
        check(Crypto.envelopeCreatedAt(env) > 0, "createdAt present");

        System.out.println(fails == 0 ? "FLOW ALL PASSED" : "FLOW FAILURES: " + fails);
        if (fails != 0) System.exit(1);
    }
}
