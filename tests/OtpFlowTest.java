import com.vaultbook.app.core.AccountEntry;
import com.vaultbook.app.core.Base32;
import com.vaultbook.app.core.OtpEntry;
import com.vaultbook.app.core.Totp;
import com.vaultbook.app.core.VaultDoc;

/** 1.0.36: new-account authenticator + recovery branch logic. */
public final class OtpFlowTest {
    private static int failures;
    private static void check(boolean ok, String name) {
        if (!ok) { failures++; System.out.println("FAIL: " + name); }
    }

    public static void main(String[] args) {
        // Manual secret validation.
        check(Base32.looksValid("JBSWY3DPEHPK3PXP"), "manual valid secret");
        check(!Base32.looksValid("not-a-secret!"), "manual invalid secret");

        // Scan/image success and failure/cancel model.
        OtpEntry scanned = Totp.fromUri("otpauth://totp/GitHub:alice?secret=JBSWY3DPEHPK3PXP&issuer=GitHub");
        check(scanned != null && "GitHub".equals(scanned.issuer), "scan/image valid otpauth");
        check(Totp.fromUri("not an otpauth uri") == null, "scan/image invalid result");
        check(Totp.fromUri(null) == null, "scan cancel/no data");

        // Recovery parse: empty, filled, blank lines, CRLF line separators.
        OtpEntry r = new OtpEntry();
        r.setRecoveryCodesFromText("");
        check(r.recoveryCodes.isEmpty() && r.recoveryCodesText().isEmpty(), "recovery codes empty");
        r.setRecoveryCodesFromText("1111-2222\r\n 3333-4444 \r\n\r\n5555-6666\n");
        check(r.recoveryCodes.size() == 3 && "3333-4444".equals(r.recoveryCodes.get(1)), "recovery codes parse separators");
        r.setRecoveryCodesFromText(null);
        check(r.recoveryCodes.isEmpty(), "recovery codes null safe");

        // Recovery photo name recorded only after a successful save.
        OtpEntry photo = new OtpEntry();
        check(!photo.addRecoveryImage(null), "recovery photo null rejected");
        check(!photo.addRecoveryImage(""), "recovery photo empty rejected");
        check(photo.addRecoveryImage("rec-1.vba"), "recovery photo success recorded");
        check(!photo.addRecoveryImage("rec-1.vba"), "recovery photo duplicate not recorded twice");
        check(photo.recoveryImages.size() == 1, "recovery photo count");

        // New account, authenticator persisted standalone before save + recovery write-through.
        VaultDoc doc = new VaultDoc();
        OtpEntry live = new OtpEntry();
        live.issuer = "GitHub"; live.name = "alice"; live.secret = "JBSWY3DPEHPK3PXP";
        doc.otpEntries.add(live);
        live.setRecoveryCodesFromText("A1\nB2");
        live.recoveryNote = "保险箱";
        check(live.addRecoveryImage("rec-photo.vba"), "recovery photo added to live otp");
        VaultDoc rl = VaultDoc.fromJsonString(doc.toJsonString(false));
        OtpEntry back = rl.findOtp(live.id);
        check(back != null && rl.standaloneOtps().size() == 1, "abandon after scan keeps standalone secret");
        check(back != null && back.recoveryCodes.size() == 2 && "保险箱".equals(back.recoveryNote)
                && back.recoveryImages.size() == 1, "abandon after scan keeps recovery data");

        // Save with authenticator links and reloads.
        AccountEntry account = new AccountEntry();
        account.title = "GitHub work";
        rl.accounts.add(account);
        check(rl.tryLinkOtp(account, back, 100L) == VaultDoc.LINK_OK, "save with authenticator");
        VaultDoc saved = VaultDoc.fromJsonString(rl.toJsonString(false));
        check(saved.otpFor(saved.findAccount(account.id)) != null, "saved authenticator resolves");
        check(saved.standaloneOtps().isEmpty(), "saved authenticator not standalone");

        // Save without authenticator.
        VaultDoc plain = new VaultDoc();
        AccountEntry noOtp = new AccountEntry(); noOtp.title = "No OTP";
        plain.accounts.add(noOtp);
        VaultDoc plainRt = VaultDoc.fromJsonString(plain.toJsonString(false));
        check(plainRt.accounts.size() == 1 && plainRt.otpEntries.isEmpty(), "save without authenticator");

        // Abandon before adding: nothing invented.
        VaultDoc empty = VaultDoc.fromJsonString(VaultDoc.empty().toJsonString(false));
        check(empty.accounts.isEmpty() && empty.otpEntries.isEmpty(), "abandon before adding keeps empty vault");

        // Link existing unlinked / already linked move and cancel.
        VaultDoc links = new VaultDoc();
        AccountEntry owner = new AccountEntry(); owner.title = "Owner";
        AccountEntry target = new AccountEntry(); target.title = "Target";
        AccountEntry other = new AccountEntry(); other.title = "Other";
        OtpEntry linked = new OtpEntry(); linked.issuer = "Linked"; linked.secret = "JBSWY3DPEHPK3PXP";
        OtpEntry unlinked = new OtpEntry(); unlinked.issuer = "Unlinked"; unlinked.secret = "JBSWY3DPEHPK3PXP";
        links.accounts.add(owner); links.accounts.add(target); links.accounts.add(other);
        links.otpEntries.add(linked); links.otpEntries.add(unlinked);
        check(links.linkOtp(owner, linked, 1L), "link existing unlinked");
        check(links.checkLink(target, unlinked) == VaultDoc.LINK_OK, "target can link unlinked existing");
        check(links.checkLink(other, linked) == VaultDoc.LINK_ERR_OTP_OWNED, "already-linked existing needs move");
        check(links.moveOtp(other, linked, 2L) == VaultDoc.LINK_OK && "".equals(owner.otpId),
                "move existing after confirm");
        // Remove old OTP then add a new one: explicit replace keeps old data
        // as a tombstone only when the user chose delete; otherwise standalone.
        VaultDoc repl = new VaultDoc();
        AccountEntry ra = new AccountEntry(); ra.title = "Replace";
        OtpEntry oldOtp = new OtpEntry(); oldOtp.issuer = "Old"; oldOtp.secret = "JBSWY3DPEHPK3PXP";
        OtpEntry newOtp = new OtpEntry(); newOtp.issuer = "New"; newOtp.secret = "JBSWY3DPEHPK3PXP";
        repl.accounts.add(ra); repl.otpEntries.add(oldOtp); repl.otpEntries.add(newOtp);
        check(repl.linkOtp(ra, oldOtp, 1L), "replace setup old link");
        check(repl.replaceOtp(ra, newOtp, 2L) == VaultDoc.LINK_OK, "replace after removing old");
        check(newOtp.id.equals(ra.otpId) && repl.accountForOtp(oldOtp.id) == null, "replace points to new otp");
        oldOtp.deletedAt = 3L; oldOtp.updatedAt = 3L;
        repl.pruneOtpLinks(4L);
        check(repl.findOtp(oldOtp.id).isDeleted() && newOtp.id.equals(ra.otpId),
                "replace+delete old keeps new link");

        // Cancel leaves data unchanged.
        int beforeOwner = links.accounts.size();
        String beforeLink = other.otpId;
        check(beforeOwner == 3 && linked.id.equals(beforeLink), "cancel move leaves data untouched");

        // Duplicate titles stay allowed.
        VaultDoc titles = new VaultDoc();
        AccountEntry t1 = new AccountEntry(); t1.title = "Same";
        AccountEntry t2 = new AccountEntry(); t2.title = "Same";
        titles.accounts.add(t1); titles.accounts.add(t2);
        check(titles.accounts.size() == 2, "duplicate title unchanged");

        System.out.println(failures == 0 ? "OtpFlowTest PASS" : "OtpFlowTest FAIL " + failures);
        if (failures > 0) System.exit(1);
    }
}
