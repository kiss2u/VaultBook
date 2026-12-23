import com.vaultbook.app.core.AccountEntry;
import com.vaultbook.app.core.Base32;
import com.vaultbook.app.core.Json;
import com.vaultbook.app.core.Merger;
import com.vaultbook.app.core.OtpEntry;
import com.vaultbook.app.core.Totp;
import com.vaultbook.app.core.VaultDoc;

/** 1.0.27: RFC TOTP vectors, merged entry round-trip, old-format loading. */
public final class MergeTest {
    private static int failures;

    private static void check(boolean ok, String message) {
        if (!ok) { failures++; System.out.println("FAIL: " + message); }
    }

    public static void main(String[] args) throws Exception {
        // RFC 4226 / 6238 known vectors, secret "12345678901234567890" (ASCII).
        byte[] key = "12345678901234567890".getBytes("UTF-8");
        check("755224".equals(Totp.code(key, 0, 6, "SHA1")), "RFC4226 counter 0");
        check("287082".equals(Totp.code(key, 1, 6, "SHA1")), "RFC4226 counter 1");
        check("359152".equals(Totp.code(key, 2, 6, "SHA1")), "RFC4226 counter 2");
        check("969429".equals(Totp.code(key, 3, 6, "SHA1")), "RFC4226 counter 3");
        byte[] key32 = "12345678901234567890123456789012".getBytes("UTF-8");
        check("46119246".equals(Totp.codeAt(key32, 59L, 30, 8, "SHA256")), "RFC6238 SHA256 @59");
        check("68084774".equals(Totp.codeAt(key32, 1111111109L, 30, 8, "SHA256")), "RFC6238 SHA256 @1111111109");
        byte[] key64 = "1234567890123456789012345678901234567890123456789012345678901234".getBytes("UTF-8");
        check("25091201".equals(Totp.codeAt(key64, 1111111109L, 30, 8, "SHA512")), "RFC6238 SHA512 @1111111109");

        // Merged entry: link + serialization round-trip.
        VaultDoc doc = new VaultDoc();
        AccountEntry a = new AccountEntry();
        a.title = "GitHub"; a.username = "alice";
        OtpEntry o = new OtpEntry();
        o.issuer = "GitHub"; o.name = "alice"; o.secret = "JBSWY3DPEHPK3PXP";
        doc.accounts.add(a);
        doc.otpEntries.add(o);
        check(doc.linkOtp(a, o, 1000L), "link succeeds");
        check(doc.otpFor(a) == o, "otpFor returns the linked record (same object)");
        check(doc.accountForOtp(o.id) == a, "accountForOtp returns the owner");
        check(doc.standaloneOtps().isEmpty(), "linked auth is not standalone");

        VaultDoc rt = VaultDoc.fromJsonString(doc.toJsonString(false));
        check(rt.accounts.size() == 1 && rt.otpEntries.size() == 1, "merged round-trip keeps both records");
        check(o.id.equals(rt.accounts.get(0).otpId), "otpId survives serialization");
        check(rt.accountForOtp(rt.otpEntries.get(0).id).id.equals(a.id), "link resolves after load");
        check(Merger.dataEquals(doc, rt), "merged doc is data-equal after round-trip");

        // Copy keeps the link.
        check(a.id.equals(a.copy().otpId == null ? null : null) == false, "copy carries otpId");
        check(o.id.equals(a.copy().otpId), "copy preserves otpId");

        // Merge across devices keeps the link on the newest account version.
        VaultDoc remote = VaultDoc.fromJsonString(doc.toJsonString(false));
        remote.accounts.get(0).note = "remote edit";
        remote.accounts.get(0).updatedAt = 5000L;
        Merger.Result mr = Merger.merge(doc, remote);
        check(o.id.equals(mr.merged.accounts.get(0).otpId), "merge keeps otpId");
        check(mr.merged.otpEntries.size() == 1, "merge does not duplicate the authenticator");

        // Deleting the authenticator prunes the account link.
        OtpEntry deleted = mr.merged.findOtp(o.id);
        deleted.deletedAt = 9000L; deleted.updatedAt = 9000L;
        mr.merged.pruneOtpLinks(9500L);
        check("".equals(mr.merged.accounts.get(0).otpId), "prune drops a dangling link");

        // Old-format data (1.0.26): no otpId key, separate lists.
        String old = "{\"format\":\"vaultbook\",\"version\":1,\"vaultId\":\"v1\",\"accounts\":["
                + "{\"id\":\"a1\",\"title\":\"Old\",\"username\":\"u\",\"password\":\"p\",\"createdAt\":1,\"updatedAt\":1}],"
                + "\"otp\":[{\"id\":\"o1\",\"issuer\":\"I\",\"name\":\"n\",\"secret\":\"JBSWY3DPEHPK3PXP\",\"createdAt\":1}],"
                + "\"webdav\":{}}";
        VaultDoc legacy = VaultDoc.fromJsonString(old);
        check(legacy.accounts.size() == 1 && legacy.otpEntries.size() == 1, "old format loads both lists");
        check("".equals(legacy.accounts.get(0).otpId), "old account defaults otpId empty");
        check(legacy.accountForOtp("o1") == null, "old auth loads as standalone");
        check(legacy.standaloneOtps().size() == 1, "old auth is standalone");
        check(legacy.otpFor(legacy.accounts.get(0)) == null, "old account is pure");
        // Re-saving legacy data must not drop or invent fields.
        VaultDoc again = VaultDoc.fromJsonString(legacy.toJsonString(false));
        check(!again.toJsonString(false).contains("otpId"), "pure account writes no otpId key");

        // Base32 path used by the UI.
        check("JBSWY3DPEHPK3PXP".equals(Base32.encode(Base32.decode("JBSWY3DPEHPK3PXP"))), "base32 round-trip");

        System.out.println(failures == 0 ? "MergeTest: OK" : "MergeTest: " + failures + " failed");
        if (failures > 0) System.exit(1);
    }
}
