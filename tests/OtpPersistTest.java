import com.vaultbook.app.core.AccountEntry;
import com.vaultbook.app.core.FormDraft;
import com.vaultbook.app.core.OtpEntry;
import com.vaultbook.app.core.VaultDoc;

/** 1.0.31: authenticator added in account editor must survive save+reopen.
 * Simulates persistNewOtp (add to doc + serialize) then account save
 * (link + serialize) then reload, for manual/scan/image (same OtpEntry
 * shape) and link-existing; plus unlink-retain and draft pendingOtp. */
public final class OtpPersistTest {
    private static int failures;
    private static void check(boolean ok, String m) {
        if (!ok) { failures++; System.out.println("FAIL: " + m); }
    }

    public static void main(String[] args) {
        // Manual add in new-account editor: persisted at once as standalone.
        VaultDoc doc = new VaultDoc();
        OtpEntry e = new OtpEntry();
        e.issuer = "test"; e.name = "test"; e.secret = "JBSWY3DPEHPK3PXP";
        e.createdAt = 1000L; e.updatedAt = 1000L;
        doc.otpEntries.add(e);
        VaultDoc rt1 = VaultDoc.fromJsonString(doc.toJsonString(false));
        check(rt1.otpEntries.size() == 1, "manual otp survives reload before account save");
        check(rt1.standaloneOtps().size() == 1, "persisted otp is standalone until linked");

        // Account save links it; reopen resolves.
        AccountEntry a = new AccountEntry();
        a.title = "Amazon"; a.createdAt = 2000L; a.updatedAt = 2000L;
        rt1.accounts.add(a);
        check(rt1.linkOtp(a, rt1.otpEntries.get(0), 2000L), "link on account save");
        VaultDoc rt2 = VaultDoc.fromJsonString(rt1.toJsonString(false));
        check(rt2.otpFor(rt2.accounts.get(0)) != null, "linked otp resolves after reopen");
        check("test".equals(rt2.otpFor(rt2.accounts.get(0)).issuer), "otp data intact after reopen");
        check(rt2.standaloneOtps().isEmpty(), "linked otp not standalone after reopen");

        // Link-existing path: same link+reload.
        VaultDoc doc2 = VaultDoc.fromJsonString(rt2.toJsonString(false));
        AccountEntry a2 = new AccountEntry(); a2.title = "B";
        OtpEntry e2 = new OtpEntry(); e2.issuer = "GitHub"; e2.secret = "JBSWY3DPEHPK3PXP";
        doc2.accounts.add(a2); doc2.otpEntries.add(e2);
        check(doc2.linkOtp(a2, e2, 3000L), "link existing");
        VaultDoc rt3 = VaultDoc.fromJsonString(doc2.toJsonString(false));
        check(rt3.otpFor(rt3.findAccount(a2.id)) != null, "link-existing survives reopen");

        // Unlink retain-standalone: otpId cleared, entry kept.
        AccountEntry ra = rt3.findAccount(a2.id);
        ra.otpId = "";
        VaultDoc rt4 = VaultDoc.fromJsonString(rt3.toJsonString(false));
        check(rt4.otpFor(rt4.findAccount(a2.id)) == null, "unlinked account has no otp");
        check(rt4.findOtp(e2.id) != null && !rt4.findOtp(e2.id).isDeleted(),
                "unlink retains standalone authenticator");

        // Draft stash carries pendingOtp through auto-lock restore.
        FormDraft fd = new FormDraft(FormDraft.FORM_ACCOUNT, null,
                new AccountEntry().toJson(), new java.util.LinkedHashMap<>(),
                new java.util.ArrayList<>(), new java.util.ArrayList<>(),
                new java.util.ArrayList<>(), true);
        fd.pendingOtp = e.toJson();
        FormDraft fd2 = FormDraft.fromJson(fd.toJson());
        check(fd2.pendingOtp != null && e.id.equals(fd2.pendingOtp.get("id")),
                "draft pendingOtp round-trips");

        System.out.println(failures == 0 ? "OtpPersistTest PASS" : "OtpPersistTest FAIL " + failures);
        if (failures > 0) System.exit(1);
    }
}
