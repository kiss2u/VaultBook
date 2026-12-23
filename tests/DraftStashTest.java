import com.vaultbook.app.core.AccountEntry;
import com.vaultbook.app.core.DraftStash;
import com.vaultbook.app.core.FormDraft;
import com.vaultbook.app.core.Json;
import com.vaultbook.app.core.OtpEntry;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Draft stash behaviour across the auto-lock / unlock round trip. */
public class DraftStashTest {
    static int fails = 0;

    static void check(boolean ok, String name) {
        if (ok) System.out.println("  PASS  " + name);
        else { System.out.println("  FAIL  " + name); fails++; }
    }

    static final class Source implements DraftStash.Source {
        FormDraft draft;
        boolean alive = true;
        Source(FormDraft draft) { this.draft = draft; }
        public FormDraft captureDraft() { return draft; }
        public boolean isAlive() { return alive; }
    }

    static FormDraft otpDraft(String id, String secret, String note) {
        OtpEntry entry = new OtpEntry();
        entry.id = id == null ? entry.id : id;
        entry.secret = secret;
        entry.note = note;
        entry.recoveryCodes.add("1234-5678");
        entry.recoveryImages.add("existing.vba");
        entry.recoveryImages.add("staged.vba");
        Map<String, String> fields = new LinkedHashMap<>();
        fields.put("secret", "  jbsw y3dp  ");
        fields.put("recoveryCodes", "1234-5678\n  \n9AB3-CD21");
        return new FormDraft(FormDraft.FORM_OTP, id, entry.toJson(), fields,
                new ArrayList<Map<String, Object>>(),
                listOf("staged.vba"), listOf("removed.vba"), true);
    }

    static List<String> listOf(String... values) {
        List<String> out = new ArrayList<>();
        for (String value : values) out.add(value);
        return out;
    }

    static FormDraft accountDraft(String id, String password) {
        AccountEntry entry = new AccountEntry();
        entry.id = id == null ? entry.id : id;
        entry.password = password;
        Map<String, String> fields = new LinkedHashMap<>();
        fields.put("password", password);
        List<Map<String, Object>> extra = new ArrayList<>();
        Map<String, Object> row = Json.obj();
        row.put("label", "安全问题");
        row.put("value", "母亲的生日");
        row.put("secret", true);
        extra.add(row);
        return new FormDraft(FormDraft.FORM_ACCOUNT, id, entry.toJson(), fields, extra,
                listOf("new.vba"), listOf("old.vba"), false);
    }

    public static void main(String[] args) {
        System.out.println("== lock stashes the live form ==");
        DraftStash stash = new DraftStash();
        Source otpSource = new Source(otpDraft("otp-1", "JBSWY3DPEHPK3PXP", "before"));
        stash.setActive(otpSource);
        otpSource.draft = otpDraft("otp-1", "JBSWY3DPEHPK3PXP", "after edit");
        stash.onLock();
        check(stash.peek() != null && "after edit".equals(stash.peek().otpEntry().note),
                "lock captures latest draft before vault clears");
        check("otp-1".equals(stash.peek().entryId), "entry id kept for restore target");

        System.out.println("== unlock restores once ==");
        FormDraft restored = stash.take(FormDraft.FORM_OTP, "otp-1");
        check(restored != null && "after edit".equals(restored.otpEntry().note), "restore returns stashed draft");
        check(stash.peek() == null, "pending cleared after restore");
        check(stash.take(FormDraft.FORM_OTP, "otp-1") == null, "second restore cannot replay draft");

        System.out.println("== save / discard / normal exit clear ==");
        stash = new DraftStash();
        Source accountSource = new Source(accountDraft("acc-1", "pw-1"));
        stash.setActive(accountSource);
        stash.onLock();
        check(stash.peek() != null, "account draft stashed on lock");
        stash.clearAll();
        stash.onLock();
        check(stash.peek() == null, "save clears stash before finishing form");
        stash = new DraftStash();
        accountSource = new Source(accountDraft("acc-1", "pw-2"));
        stash.capture(accountSource);
        stash.discard(accountSource);
        stash.onLock();
        check(stash.peek() == null, "discard clears candidate before lock");
        stash = new DraftStash();
        Source closed = new Source(null);
        stash.setActive(closed);
        stash.onLock();
        check(stash.peek() == null, "saved form cannot be re-stashed on pause");

        System.out.println("== lock finish does not erase pending ==");
        stash = new DraftStash();
        Source locking = new Source(otpDraft(null, "JBSWY3DPEHPK3PXP", "new"));
        stash.setActive(locking);
        stash.onLock();
        stash.capture(locking);
        stash.discard(locking);
        check(stash.peek() != null, "finished activity's onDestroy keeps locked draft");
        check(stash.take(FormDraft.FORM_OTP, null) != null, "new form restores with null id");

        System.out.println("== no cross-form leakage ==");
        stash = new DraftStash();
        stash.setActive(new Source(otpDraft("otp-1", "JBSWY3DPEHPK3PXP", "x")));
        stash.onLock();
        check(stash.take(FormDraft.FORM_ACCOUNT, null) == null, "otp draft not restored into account form");
        check(stash.peek() == null, "mismatched take clears stash");
        stash = new DraftStash();
        stash.setActive(new Source(otpDraft("otp-1", "JBSWY3DPEHPK3PXP", "x")));
        stash.onLock();
        check(stash.take(FormDraft.FORM_OTP, "otp-2") == null, "draft not restored into another entry");
        stash = new DraftStash();
        stash.setActive(new Source(accountDraft("acc-1", "pw")));
        stash.onLock();
        stash.clearForEntry(FormDraft.FORM_ACCOUNT, "acc-2");
        check(stash.peek() != null, "deleting another entry keeps draft");
        stash.clearForEntry(FormDraft.FORM_ACCOUNT, "acc-1");
        check(stash.peek() == null, "deleting target entry clears draft");

        System.out.println("== paused form and snapshot round trip ==");
        stash = new DraftStash();
        Source paused = new Source(accountDraft("acc-9", "paused-pw"));
        stash.capture(paused);
        stash.onLock();
        check(stash.take(FormDraft.FORM_ACCOUNT, "acc-9") != null, "paused picker form is promoted on lock");

        System.out.println("== singleTask relaunch: form destroyed before onLock ==");
        stash = new DraftStash();
        Source relaunched = new Source(otpDraft("otp-7", "JBSWY3DPEHPK3PXP", "typed before return"));
        stash.activityResumed();                 // edit form onResume
        stash.setActive(relaunched);
        stash.activityPaused();                  // edit form onPause, app now backgrounded
        stash.capture(relaunched);
        stash.clearActive(relaunched);
        relaunched.alive = false;
        check(!stash.isForeground(), "form is destroyed while no activity is resumed");
        stash.discardOnDestroy(relaunched);      // finished by MainActivity's singleTask relaunch
        stash.activityResumed();                 // MainActivity resumes, timed out
        stash.onLock();                          // runs before UnlockActivity
        check(stash.peek() != null && "typed before return".equals(stash.peek().otpEntry().note),
                "candidate survives background destroy and is promoted on lock");
        FormDraft relaunchedDraft = stash.take(FormDraft.FORM_OTP, "otp-7");
        check(relaunchedDraft != null && "typed before return".equals(relaunchedDraft.otpEntry().note),
                "unlock restores the draft into the original form and entry");
        check(stash.peek() == null, "restored draft is consumed once");

        System.out.println("== return before timeout: stale candidate is dropped ==");
        stash = new DraftStash();
        Source stale = new Source(otpDraft("otp-8", "JBSWY3DPEHPK3PXP", "old edit"));
        stash.activityResumed();
        stash.setActive(stale);
        stash.activityPaused();
        stash.capture(stale);
        stash.clearActive(stale);
        stale.alive = false;
        stash.discardOnDestroy(stale);           // relaunch finished the form while backgrounded
        stash.activityResumed();                 // MainActivity resumes before the timeout
        stash.dropDestroyedCandidate();          // AppLifecycleCallbacks guard, no lock
        stash.activityPaused();
        stash.activityResumed();
        stash.onLock();                          // a much later lock must not restore it
        check(stash.peek() == null, "later lock cannot restore a stale destroyed form's draft");

        System.out.println("== normal foreground leave still discards ==");
        stash = new DraftStash();
        Source left = new Source(accountDraft("acc-7", "discard me"));
        stash.activityResumed();                 // edit form onResume
        stash.setActive(left);
        stash.capture(left);
        stash.activityPaused();                  // onPause while leaving
        stash.clearActive(left);
        stash.activityResumed();                 // MainActivity resumed before form onDestroy
        left.alive = false;
        stash.discardOnDestroy(left);            // normal Back press
        stash.onLock();
        check(stash.peek() == null, "foreground Back discard clears the candidate");

        FormDraft original = otpDraft("otp-2", "JBSWY3DPEHPK3PXP", "note");
        FormDraft roundTripped = FormDraft.fromJson(Json.map(Json.parse(Json.stringify(original.toJson()))));
        check(roundTripped.matches(FormDraft.FORM_OTP, "otp-2"), "form kind and id round trip");
        check("JBSWY3DPEHPK3PXP".equals(roundTripped.otpEntry().secret), "TOTP secret round trips");
        check(roundTripped.otpEntry().recoveryCodes.size() == 1, "recovery codes round trip");
        check("  jbsw y3dp  ".equals(roundTripped.fields.get("secret")), "raw field text round trips");
        check(roundTripped.stagedAttachments.contains("staged.vba")
                && roundTripped.removedAttachments.contains("removed.vba"), "photo refs round trip");
        FormDraft account = FormDraft.fromJson(Json.map(Json.parse(Json.stringify(accountDraft("acc-3", "pw").toJson()))));
        check("pw".equals(account.accountEntry().password) && !account.passwordVisible,
                "password and visibility round trip");
        check(account.extraFields.size() == 1 && "母亲的生日".equals(account.extraFields.get(0).get("value")),
                "custom fields round trip");

        System.out.println(fails == 0 ? "DRAFTSTASH ALL PASSED" : "DRAFTSTASH FAILURES: " + fails);
        if (fails != 0) System.exit(1);
    }
}
