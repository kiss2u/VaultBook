package com.vaultbook.app.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** The plaintext payload of the vault (accounts + TOTP entries + settings). */
public class VaultDoc {
    public static final String FORMAT = "vaultbook";
    public static final int VERSION = 1;

    public static final int LINK_OK = 0;
    public static final int LINK_ERR_MISSING = 1;
    public static final int LINK_ERR_ACCOUNT_HAS_OTP = 2;
    public static final int LINK_ERR_OTP_OWNED = 3;

    public String vaultId = UUID.randomUUID().toString();
    public List<AccountEntry> accounts = new ArrayList<>();
    public List<OtpEntry> otpEntries = new ArrayList<>();
    public WebDavConfig webdav = new WebDavConfig();

    public static VaultDoc empty() { return new VaultDoc(); }

    public Map<String, Object> toJson() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("format", FORMAT);
        m.put("version", VERSION);
        m.put("vaultId", vaultId);
        List<Object> acc = new ArrayList<>();
        for (AccountEntry a : accounts) acc.add(a.toJson());
        m.put("accounts", acc);
        List<Object> otp = new ArrayList<>();
        for (OtpEntry o : otpEntries) otp.add(o.toJson());
        m.put("otp", otp);
        m.put("webdav", webdav.toJson());
        return m;
    }

    public String toJsonString(boolean pretty) { return Json.stringify(toJson(), pretty); }

    public static VaultDoc fromJson(Map<String, Object> m) {
        VaultDoc d = new VaultDoc();
        String format = Json.str(m, "format", "");
        if (!format.isEmpty() && !FORMAT.equals(format)) throw new IllegalArgumentException("不是 VaultBook 数据文件");
        d.vaultId = Json.str(m, "vaultId", d.vaultId);
        for (Object o : Json.list(m.get("accounts"))) d.accounts.add(AccountEntry.fromJson(Json.map(o)));
        for (Object o : Json.list(m.get("otp"))) d.otpEntries.add(OtpEntry.fromJson(Json.map(o)));
        Map<String, Object> w = Json.map(m.get("webdav"));
        if (!w.isEmpty()) d.webdav = WebDavConfig.fromJson(w);
        return d;
    }

    public static VaultDoc fromJsonString(String s) {
        Object o = Json.parse(s);
        if (!(o instanceof Map)) throw new IllegalArgumentException("数据格式错误");
        return fromJson(Json.map(o));
    }

    public AccountEntry findAccount(String id) {
        for (AccountEntry a : accounts) if (a.id.equals(id)) return a;
        return null;
    }

    public OtpEntry findOtp(String id) {
        for (OtpEntry e : otpEntries) if (e.id.equals(id)) return e;
        return null;
    }

    public List<AccountEntry> visibleAccounts() {
        List<AccountEntry> out = new ArrayList<>();
        for (AccountEntry a : accounts) if (!a.isDeleted()) out.add(a);
        return out;
    }

    public List<OtpEntry> visibleOtps() {
        List<OtpEntry> out = new ArrayList<>();
        for (OtpEntry e : otpEntries) if (e.deletedAt <= 0) out.add(e);
        return out;
    }

    public int accountCount() { return visibleAccounts().size(); }
    public int otpCount() { return visibleOtps().size(); }

    /** The live TOTP entry linked to an account, or null (pure account, or a
     * dangling/removed link). One record, never a copy. */
    public OtpEntry otpFor(AccountEntry a) {
        if (a == null || a.otpId == null || a.otpId.isEmpty()) return null;
        OtpEntry e = findOtp(a.otpId);
        return e == null || e.isDeleted() ? null : e;
    }

    /** The account that owns an authenticator, or null when it is standalone.
     * Duplicate data from sync resolves to the first visible account, which
     * makes navigation deterministic without deleting either record. */
    public AccountEntry accountForOtp(String otpId) {
        if (otpId == null || otpId.isEmpty()) return null;
        OtpEntry e = findOtp(otpId);
        if (e == null || e.isDeleted()) return null;
        for (AccountEntry a : accounts) {
            if (!a.isDeleted() && otpId.equals(a.otpId)) return a;
        }
        return null;
    }

    /** Visible authenticators not linked to any account. */
    public List<OtpEntry> standaloneOtps() {
        List<OtpEntry> out = new ArrayList<>();
        for (OtpEntry e : visibleOtps()) if (accountForOtp(e.id) == null) out.add(e);
        return out;
    }

    /** Validates a link without changing either side. Distinguishes "account
     * already has another OTP" from "OTP already belongs to another account"
     * so the UI can offer replace vs move. */
    public int checkLink(AccountEntry a, OtpEntry e) {
        if (a == null || e == null || e.isDeleted()) return LINK_ERR_MISSING;
        AccountEntry owner = accountForOtp(e.id);
        if (owner != null && !owner.id.equals(a.id)) return LINK_ERR_OTP_OWNED;
        if (a.otpId != null && !a.otpId.isEmpty() && !a.otpId.equals(e.id))
            return LINK_ERR_ACCOUNT_HAS_OTP;
        return LINK_OK;
    }

    /** Strict link: never silently moves an OTP from another account and never
     * silently overwrites the account's existing OTP. */
    public int tryLinkOtp(AccountEntry a, OtpEntry e, long now) {
        int status = checkLink(a, e);
        if (status != LINK_OK) return status;
        a.otpId = e.id;
        a.updatedAt = now;
        return LINK_OK;
    }

    /** Backwards-compatible strict boolean entry point. */
    public boolean linkOtp(AccountEntry a, OtpEntry e, long now) {
        return tryLinkOtp(a, e, now) == LINK_OK;
    }

    public void unlinkOtp(AccountEntry a, long now) {
        if (a == null || a.otpId == null || a.otpId.isEmpty()) return;
        a.otpId = "";
        a.updatedAt = now;
    }

    /** Clears every account pointing at one authenticator. Used when the user
     * unlinks/deletes an OTP that duplicate sync data attached to two accounts. */
    public int unlinkAll(String otpId, long now) {
        if (otpId == null || otpId.isEmpty()) return 0;
        int count = 0;
        for (AccountEntry a : accounts) {
            if (a.isDeleted() || !otpId.equals(a.otpId)) continue;
            a.otpId = "";
            a.updatedAt = now;
            count++;
        }
        return count;
    }

    /** Explicit replace after the user confirmed that the account's current
     * OTP becomes standalone. Refuses an OTP owned by another account. */
    public int replaceOtp(AccountEntry a, OtpEntry e, long now) {
        if (a == null || e == null || e.isDeleted()) return LINK_ERR_MISSING;
        AccountEntry owner = accountForOtp(e.id);
        if (owner != null && !owner.id.equals(a.id)) return LINK_ERR_OTP_OWNED;
        a.otpId = e.id;
        a.updatedAt = now;
        return LINK_OK;
    }

    /** Explicit move after the user confirmed unlinking the current owner.
     * Any duplicate owners are cleared too; records themselves are kept. */
    public int moveOtp(AccountEntry a, OtpEntry e, long now) {
        if (a == null || e == null || e.isDeleted()) return LINK_ERR_MISSING;
        for (AccountEntry other : accounts) {
            if (other.isDeleted() || other.id.equals(a.id)) continue;
            if (e.id.equals(other.otpId)) {
                other.otpId = "";
                other.updatedAt = now;
            }
        }
        a.otpId = e.id;
        a.updatedAt = now;
        return LINK_OK;
    }

    /** Drops links pointing at missing/deleted authenticators (data from an older
     * device may have deleted one side first). */
    public void pruneOtpLinks(long now) {
        for (AccountEntry a : accounts) {
            if (a.otpId == null || a.otpId.isEmpty()) continue;
            OtpEntry e = findOtp(a.otpId);
            if (e == null || e.isDeleted()) {
                a.otpId = "";
                a.updatedAt = now;
            }
        }
    }
}
