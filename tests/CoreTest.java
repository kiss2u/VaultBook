import com.vaultbook.app.core.*;
import java.util.*;

public class CoreTest {
    static int fails = 0;
    static void check(boolean c, String name) {
        if (c) System.out.println("  PASS  " + name);
        else { System.out.println("  FAIL  " + name); fails++; }
    }
    public static void main(String[] a) throws Exception {
        System.out.println("== JSON ==");
        String s = "{\"a\":1,\"b\":[true,false,null,\"x\\u4e2d\"],\"c\":{\"d\":-2.5}}";
        Map<String,Object> m = Json.map(Json.parse(s));
        check(Json.lng(m,"a",0)==1, "int parse");
        check(Json.list(m.get("b")).size()==4 && Json.list(m.get("b")).get(3).equals("x中") && Json.strings(m.get("b")).size()==3, "list/unicode");
        check(Json.stringify(Json.parse(Json.stringify(m))).equals(Json.stringify(m)), "roundtrip");
        check(Json.clean("a\u0000b\tc", 10).equals("abc"), "clean control chars");

        System.out.println("== Base32 ==");
        // RFC 4648 vectors
        check(Base32.encode("foobar".getBytes("US-ASCII")).equals("MZXW6YTBOI"), "encode foobar");
        check(new String(Base32.decode("MZXW6YTBOI"),"US-ASCII").equals("foobar"), "decode foobar");
        check(Base32.encode(java.util.Base64.getDecoder().decode("")).equals(""), "empty");
        check(Base32.looksValid("JBSWY3DPEHPK3PXP"), "looksValid");

        System.out.println("== TOTP RFC 6238 ==");
        // RFC 6238 seed = "12345678901234567890" (ASCII)
        byte[] key20 = "12345678901234567890".getBytes("US-ASCII");
        byte[] key32 = "12345678901234567890123456789012".getBytes("US-ASCII");
        byte[] key64 = "1234567890123456789012345678901234567890123456789012345678901234".getBytes("US-ASCII");
        long[] times = {59L, 1111111109L, 1111111111L, 1234567890L, 2000000000L, 20000000000L};
        String[] sha1 = {"94287082","07081804","14050471","89005924","69279037","65353130"};
        String[] sha256 = {"46119246","68084774","67062674","91819424","90698825","77737706"};
        String[] sha512 = {"90693936","25091201","99943326","93441116","38618901","47863826"};
        for (int i=0;i<times.length;i++) {
            check(Totp.codeAt(key20,times[i],30,8,"SHA1").equals(sha1[i]), "sha1 t="+times[i]);
            check(Totp.codeAt(key32,times[i],30,8,"SHA256").equals(sha256[i]), "sha256 t="+times[i]);
            check(Totp.codeAt(key64,times[i],30,8,"SHA512").equals(sha512[i]), "sha512 t="+times[i]);
        }
        check(Totp.codeAt(key20,59,30,6,"SHA1").equals("287082"), "6 digit");
        check(Totp.remainingSeconds(59,30)==1, "remaining 1");
        check(Totp.remainingSeconds(60,30)==30, "remaining 30");

        System.out.println("== otpauth URI ==");
        OtpEntry e = Totp.fromUri("otpauth://totp/ACME%20Co:john@example.com?secret=JBSWY3DPEHPK3PXP&issuer=ACME%20Co&algorithm=SHA256&digits=8&period=60");
        check(e != null && e.name.equals("john@example.com") && e.issuer.equals("ACME Co") && e.digits==8 && e.period==60 && e.algorithm.equals("SHA256"), "parse uri");
        String round = Totp.toUri(e);
        OtpEntry e2 = Totp.fromUri(round);
        check(e2 != null && e2.secret.equals(e.secret) && e2.name.equals(e.name), "uri roundtrip");
        check(Totp.fromUri("https://example.com") == null, "reject non-otpauth");

        System.out.println("== Entry roundtrips ==");
        AccountEntry acc = new AccountEntry();
        acc.title = "淘宝"; acc.username = "alice"; acc.password = "pw";
        acc.fields.add(new AccountEntry.ExtraField("手机号", "13800000000"));
        acc.fields.add(new AccountEntry.ExtraField("安全问题", "蓝色", true, false));
        acc.attachments.add("123-abc.vba");
        AccountEntry acc2 = AccountEntry.fromJson(Json.map(Json.parse(Json.stringify(acc.toJson()))));
        check(acc2.title.equals(acc.title) && acc2.fields.size()==2
                && acc2.fields.get(1).secret && acc2.fields.get(0).value.equals("13800000000")
                && acc2.attachments.size()==1, "account fields/attachments roundtrip");
        AccountEntry copy = acc.copy();
        copy.fields.get(0).value = "x";
        check(acc.fields.get(0).value.equals("13800000000"), "account deep copy");

        OtpEntry otp = new OtpEntry();
        otp.issuer = "GitHub"; otp.name = "alice"; otp.secret = "JBSWY3DPEHPK3PXP";
        otp.setRecoveryCodesFromText("1111-2222\n 3333-4444 \n\n5555-6666");
        otp.recoveryNote = "纸质备份";
        otp.recoveryImages.add("rec-1.vba");
        OtpEntry otp2 = OtpEntry.fromJson(Json.map(Json.parse(Json.stringify(otp.toJson()))));
        check(otp2.recoveryCodes.size()==3 && otp2.recoveryCodes.get(1).equals("3333-4444")
                && otp2.recoveryNote.equals("纸质备份") && otp2.recoveryImages.size()==1,
                "otp recovery roundtrip");

        System.out.println("== Crypto ==");
        char[] pw = "correct horse battery staple".toCharArray();
        byte[] plain = "{\"hello\":\"世界\"}".getBytes("UTF-8");
        Crypto.Envelope env = Crypto.seal(pw, plain, 20000);
        byte[] bytes = env.toBytes();
        check(Crypto.open(pw, bytes).length == plain.length, "seal/open");
        byte[] tampered = bytes.clone();
        tampered[tampered.length-3] ^= 1;
        try { Crypto.open(pw, tampered); check(false, "tamper detected"); }
        catch (Crypto.WrongPasswordException x) { check(true, "tamper detected"); }
        catch (Exception x) { check(true, "tamper detected: "+x.getClass().getSimpleName()); }
        try { Crypto.open("wrong".toCharArray(), bytes); check(false, "wrong pw rejected"); }
        catch (Crypto.WrongPasswordException x) { check(true, "wrong pw rejected"); }
        check(Crypto.envelopeCreatedAt(bytes)==env.createdAt, "createdAt");

        System.out.println("== VaultDoc + Merger ==");
        VaultDoc local = VaultDoc.empty();
        AccountEntry a1 = new AccountEntry(); a1.title="本地A"; a1.username="u1"; a1.createdAt=1; a1.updatedAt=100;
        AccountEntry a2 = new AccountEntry(); a2.title="共享"; a2.password="v1"; a2.createdAt=1; a2.updatedAt=100;
        local.accounts.add(a1); local.accounts.add(a2);
        OtpEntry o1 = new OtpEntry(); o1.name="OTP-local"; o1.secret="JBSWY3DPEHPK3PXP"; o1.createdAt=1; o1.updatedAt=100;
        local.otpEntries.add(o1);
        VaultDoc remote = VaultDoc.empty();
        AccountEntry r1 = new AccountEntry(); r1.title="云端B"; r1.createdAt=2; r1.updatedAt=200;
        AccountEntry r2 = a2.copy(); r2.password="v2-remote"; r2.updatedAt=300;
        remote.accounts.add(r1); remote.accounts.add(r2);
        OtpEntry ro1 = o1.copy(); ro1.secret="GEZDGNBVGY3TQOJQ"; ro1.updatedAt=400;
        remote.otpEntries.add(ro1);
        Merger.Result mr = Merger.merge(local, remote);
        VaultDoc merged = mr.merged;
        check(merged.accounts.size()==3, "union accounts = 3");
        check(merged.findAccount(a2.id).password.equals("v2-remote"), "newest wins (remote)");
        check(merged.findOtp(o1.id).secret.equals("GEZDGNBVGY3TQOJQ"), "otp newest wins");
        check(mr.changed, "changed detected");
        // convergence
        Merger.Result mr2 = Merger.merge(merged, remote);
        check(!mr2.changed, "merge is convergent/idempotent");
        // tombstone propagates
        AccountEntry del = a2.copy(); del.deletedAt = 999; del.updatedAt = 999;
        VaultDoc remote2 = VaultDoc.empty(); remote2.accounts.add(del);
        Merger.Result mr3 = Merger.merge(merged, remote2);
        check(mr3.merged.findAccount(a2.id).isDeleted(), "tombstone wins");
        check(mr3.merged.visibleAccounts().size()==2, "visible accounts after delete");
        // json roundtrip doc
        VaultDoc rt = VaultDoc.fromJsonString(merged.toJsonString(false));
        check(rt.accounts.size()==merged.accounts.size(), "doc json roundtrip");

        System.out.println("== Envelope in doc flow ==");
        byte[] docBytes = merged.toJsonString(false).getBytes("UTF-8");
        Crypto.Envelope e3 = Crypto.seal(pw, docBytes, 20000);
        VaultDoc back = VaultDoc.fromJsonString(new String(Crypto.open(pw, e3.toBytes()), "UTF-8"));
        check(back.accounts.size()==3 && back.otpEntries.size()==1, "encrypted doc roundtrip");

        System.out.println(fails == 0 ? "\nALL TESTS PASSED" : "\n" + fails + " TEST(S) FAILED");
        if (fails > 0) System.exit(1);
    }
}
