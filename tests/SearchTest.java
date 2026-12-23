import com.vaultbook.app.core.AccountEntry;
import com.vaultbook.app.core.OtpEntry;
import com.vaultbook.app.core.Search;
import com.vaultbook.app.core.VaultDoc;

import java.util.List;

/** 1.0.36: fabricated-data cross fuzzy search branches. */
public final class SearchTest {
    private static int failures;
    private static void check(boolean ok, String name) {
        if (!ok) { failures++; System.out.println("FAIL: " + name); }
    }

    private static AccountEntry acc(String title, String user) {
        AccountEntry a = new AccountEntry();
        a.title = title; a.username = user;
        return a;
    }

    private static OtpEntry otp(String issuer, String name) {
        OtpEntry e = new OtpEntry();
        e.issuer = issuer; e.name = name; e.secret = "JBSWY3DPEHPK3PXP";
        return e;
    }

    public static void main(String[] args) {
        VaultDoc doc = new VaultDoc();
        AccountEntry cloud = acc("Work login", "alice@example.com");
        AccountEntry git = acc("GitHub", "octocat");
        AccountEntry fuzzy = acc("BUGTHB", "fuzzy");
        AccountEntry fav = acc("GitHub", "favorite");
        fav.favorite = true;
        AccountEntry taobao = acc("淘宝账号", "alice");
        AccountEntry mixed = acc("淘宝 Cloudflare", "混合");
        AccountEntry exact = acc("github", "exact");
        AccountEntry substr = acc("my github backup", "substring");
        AccountEntry percent = acc("100% safe", "p");
        AccountEntry underscore = acc("a_b", "p");
        AccountEntry bracket = acc("x[1]", "p");
        AccountEntry emoji = acc("emoji 😀", "p");
        AccountEntry noMatch = acc("bank", "nobody");
        doc.accounts.add(cloud); doc.accounts.add(git); doc.accounts.add(fuzzy);
        doc.accounts.add(fav); doc.accounts.add(taobao); doc.accounts.add(mixed);
        doc.accounts.add(exact); doc.accounts.add(substr); doc.accounts.add(percent);
        doc.accounts.add(underscore); doc.accounts.add(bracket); doc.accounts.add(emoji);
        doc.accounts.add(noMatch);

        OtpEntry cloudOtp = otp("Cloudflare", "router");
        OtpEntry tbOtp = otp("Alipay", "taobao-otp");
        doc.otpEntries.add(cloudOtp); doc.otpEntries.add(tbOtp);
        check(doc.linkOtp(cloud, cloudOtp, 100L), "setup cross link account->otp");
        check(doc.linkOtp(taobao, tbOtp, 100L), "setup cross link otp->account");

        check(Search.rankedAccounts(doc, "").size() == doc.visibleAccounts().size(), "empty query returns all accounts");
        check(Search.rankedOtps(doc, "   ").size() == doc.visibleOtps().size(), "blank query returns all otps");
        check(Search.rankedAccounts(doc, "zzzz-not-there").isEmpty(), "no match");

        List<AccountEntry> exactHits = Search.rankedAccounts(doc, "github");
        check(exactHits.size() >= 2
                && exactHits.get(0).title.equalsIgnoreCase("github")
                && exactHits.get(1).title.equalsIgnoreCase("github"), "exact ranks first");
        check(exactHits.get(exactHits.size() - 1).title.equals("my github backup"), "substring after exact");
        check(Search.rankedAccounts(doc, "gthb").get(0).title.equals("BUGTHB"), "substring above fuzzy-only");
        check(Search.rankedAccounts(doc, "gthb").size() >= 2, "fuzzy subsequence matches GitHub");
        check(Search.rankedAccounts(doc, "cf").stream().anyMatch(a -> a.title.equals("Work login")),
                "account matches linked OTP issuer (cross)");

        List<OtpEntry> otpByAccount = Search.rankedOtps(doc, "淘宝");
        check(otpByAccount.size() == 1 && otpByAccount.get(0).id.equals(tbOtp.id), "otp matches linked account title (cross)");
        check(Search.rankedOtps(doc, "alice@example.com").size() == 1, "otp matches linked account username (cross)");

        check(!Search.rankedAccounts(doc, "work login").isEmpty(), "multi-token account");
        check(!Search.rankedAccounts(doc, "work alice").isEmpty(), "multi-token across fields");
        check(Search.rankedAccounts(doc, "git zzz").isEmpty(), "multi-token requires every token");

        check(!Search.rankedAccounts(doc, "淘宝").isEmpty(), "Chinese substring");
        check(!Search.rankedAccounts(doc, "淘宝 cloud").isEmpty(), "mixed Chinese/English tokens");
        check(!Search.rankedOtps(doc, "cloudflare").isEmpty(), "English OTP issuer");

        check(!Search.rankedAccounts(doc, "%").isEmpty(), "percent literal");
        check(!Search.rankedAccounts(doc, "_").isEmpty(), "underscore literal");
        check(!Search.rankedAccounts(doc, "[").isEmpty(), "bracket literal");
        check(!Search.rankedAccounts(doc, "😀").isEmpty(), "emoji literal");
        check(Search.rankedAccounts(doc, ".*+?()[]\\").isEmpty(), "regex metacharacters do not match or crash");

        List<AccountEntry> fuzzyResults = Search.rankedAccounts(doc, "gthb");
        int firstFav = -1, lastNonFav = -1;
        for (int i = 0; i < fuzzyResults.size(); i++) {
            if (fuzzyResults.get(i).favorite) firstFav = i;
            else lastNonFav = i;
        }
        check(firstFav < 0 || lastNonFav < 0 || firstFav < lastNonFav, "favorite first within fuzzy tier");

        AccountEntry dupA = acc("Duplicate", "same");
        AccountEntry dupB = acc("Duplicate two", "same");
        OtpEntry dupOtp = otp("Dup", "dup");
        doc.accounts.add(dupA); doc.accounts.add(dupB); doc.otpEntries.add(dupOtp);
        dupA.otpId = dupOtp.id; dupB.otpId = dupOtp.id;
        check(!Search.rankedAccounts(doc, "duplicate").isEmpty(), "duplicate data search no crash");
        check(!Search.rankedOtps(doc, "duplicate").isEmpty(), "duplicate data cross search no crash");
        check(dupA == doc.accountForOtp(dupOtp.id), "duplicate owner deterministic");

        System.out.println(failures == 0 ? "SearchTest PASS" : "SearchTest FAIL " + failures);
        if (failures > 0) System.exit(1);
    }
}
