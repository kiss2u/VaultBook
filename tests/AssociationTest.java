import com.vaultbook.app.core.AccountEntry;
import com.vaultbook.app.core.OtpEntry;
import com.vaultbook.app.core.Search;
import com.vaultbook.app.core.VaultDoc;

/** 1.0.36: bidirectional unique association, move/replace, delete and duplicate data. */
public final class AssociationTest {
    private static int failures;
    private static void check(boolean ok, String name) {
        if (!ok) { failures++; System.out.println("FAIL: " + name); }
    }
    private static AccountEntry acc(String title) { AccountEntry a = new AccountEntry(); a.title = title; return a; }
    private static OtpEntry otp(String issuer) {
        OtpEntry e = new OtpEntry(); e.issuer = issuer; e.name = issuer; e.secret = "JBSWY3DPEHPK3PXP"; return e;
    }

    public static void main(String[] args) {
        VaultDoc doc = new VaultDoc();
        AccountEntry a = acc("A"), b = acc("B");
        OtpEntry e = otp("E");
        doc.accounts.add(a); doc.accounts.add(b); doc.otpEntries.add(e);

        check(doc.checkLink(a, e) == VaultDoc.LINK_OK, "unlinked check ok");
        check(doc.linkOtp(a, e, 1L), "link unlinked");
        check(doc.otpFor(a) == e && doc.accountForOtp(e.id) == a, "both directions resolve");

        check(doc.checkLink(b, e) == VaultDoc.LINK_ERR_OTP_OWNED, "otp owned status");
        check(!doc.linkOtp(b, e, 2L), "strict link refuses owned otp");
        check("".equals(b.otpId) && a.id.equals(doc.accountForOtp(e.id).id), "refused link leaves both sides");

        OtpEntry e2 = otp("E2");
        doc.otpEntries.add(e2);
        check(doc.checkLink(a, e2) == VaultDoc.LINK_ERR_ACCOUNT_HAS_OTP, "account has other status");
        check(!doc.linkOtp(a, e2, 3L), "strict link refuses overwrite");
        check(e.id.equals(a.otpId), "refused overwrite keeps old link");

        check(doc.replaceOtp(a, e2, 4L) == VaultDoc.LINK_OK, "explicit replace");
        check(e2.id.equals(a.otpId), "replace points at new otp");
        check(doc.accountForOtp(e.id) == null && doc.findOtp(e.id) != null, "replaced old otp kept standalone");

        AccountEntry c = acc("C");
        doc.accounts.add(c);
        check(doc.moveOtp(c, e2, 5L) == VaultDoc.LINK_OK, "explicit move");
        check(e2.id.equals(c.otpId) && "".equals(a.otpId), "move clears old owner");

        doc.unlinkOtp(c, 6L);
        check("".equals(c.otpId) && doc.findOtp(e2.id) != null, "unlink keeps otp");

        // Delete account keep/delete authenticator.
        check(doc.linkOtp(c, e2, 7L), "relink before delete");
        c.deletedAt = 8L; c.otpId = ""; c.updatedAt = 8L;
        check(doc.otpFor(c) == null && doc.standaloneOtps().contains(e2), "delete account keeps standalone otp");
        c.deletedAt = 0; c.otpId = e2.id;
        c.deletedAt = 9L; e2.deletedAt = 9L;
        check(doc.otpFor(c) == null && doc.accountForOtp(e2.id) == null, "delete account+otp no crash");

        // Delete OTP unlink-only / delete.
        OtpEntry e3 = otp("E3");
        doc.otpEntries.add(e3);
        AccountEntry d = acc("D");
        doc.accounts.add(d);
        check(doc.linkOtp(d, e3, 10L), "link for otp delete");
        doc.unlinkOtp(d, 11L);
        check(doc.findOtp(e3.id) != null && !e3.isDeleted(), "delete otp unlink-only keeps otp");
        check(doc.linkOtp(d, e3, 12L), "relink for delete");
        e3.deletedAt = 13L; e3.updatedAt = 13L;
        doc.pruneOtpLinks(14L);
        check("".equals(d.otpId) && doc.otpFor(d) == null, "deleted otp prunes account link");
        check(doc.accountForOtp(e3.id) == null, "deleted otp has no visible owner");

        // Stale target both directions.
        d.otpId = "missing-otp";
        check(doc.otpFor(d) == null, "stale account->otp no crash");
        check(doc.accountForOtp("missing-otp") == null, "stale otp->account no crash");
        doc.pruneOtpLinks(15L);
        check("".equals(d.otpId), "prune stale link");

        // Existing duplicate data: deterministic, no deletion, no crash.
        VaultDoc dup = new VaultDoc();
        AccountEntry da = acc("Dup A"), db = acc("Dup B");
        OtpEntry de = otp("Dup OTP");
        dup.accounts.add(da); dup.accounts.add(db); dup.otpEntries.add(de);
        da.otpId = de.id; db.otpId = de.id;
        check(dup.accountForOtp(de.id) == da, "duplicate owner first visible deterministic");
        check(dup.otpFor(da) == de && dup.otpFor(db) == de, "both duplicate accounts resolve otp");
        check(!Search.rankedAccounts(dup, "dup").isEmpty(), "duplicate search no crash");
        check(!Search.rankedOtps(dup, "dup").isEmpty(), "duplicate otp search no crash");
        da.deletedAt = 20L;
        check(dup.accountForOtp(de.id) == db, "duplicate owner skips deleted first");
        AccountEntry dc = acc("Dup C");
        dup.accounts.add(dc);
        check(dup.moveOtp(dc, de, 21L) == VaultDoc.LINK_OK, "move resolves duplicate ownership");
        check("".equals(db.otpId) && de.id.equals(dc.otpId), "move clears duplicate links");
        check(dup.findOtp(de.id) != null, "duplicate records not deleted");
        db.otpId = de.id; dc.otpId = de.id;
        check(dup.unlinkAll(de.id, 22L) == 2, "unlinkAll clears duplicate owners");
        check("".equals(db.otpId) && "".equals(dc.otpId) && !de.isDeleted(), "unlinkAll keeps otp");

        // Round-trip after all association operations is safe.
        VaultDoc rt = VaultDoc.fromJsonString(doc.toJsonString(false));
        check(rt.accounts.size() == doc.accounts.size(), "association round-trip");
        check(rt.findOtp(e2.id) != null && rt.findOtp(e2.id).isDeleted(), "tombstone round-trip");

        System.out.println(failures == 0 ? "AssociationTest PASS" : "AssociationTest FAIL " + failures);
        if (failures > 0) System.exit(1);
    }
}
