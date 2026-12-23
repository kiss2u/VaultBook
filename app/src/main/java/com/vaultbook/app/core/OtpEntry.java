package com.vaultbook.app.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** An authenticator (TOTP) entry: Aegis-style fields. */
public class OtpEntry {
    public String id = UUID.randomUUID().toString();
    public String issuer = "";
    public String name = "";
    public String secret = "";
    public String algorithm = "SHA1";
    public int digits = 6;
    public int period = 30;
    public String type = "totp";
    public long counter = 0;
    public String group = "";
    public String note = "";
    public String icon = "";
    /** Backup / recovery codes (one-time codes issued by the service) and related notes. */
    public List<String> recoveryCodes = new ArrayList<>();
    public String recoveryNote = "";
    /** Photos of printed recovery codes / backup sheets, saved as encrypted attachments. */
    public List<String> recoveryImages = new ArrayList<>();
    public boolean favorite = false;
    public long createdAt = System.currentTimeMillis();
    public long updatedAt;
    public long deletedAt = 0;

    public boolean isDeleted() { return deletedAt > 0; }

    public OtpEntry copy() {
        return OtpEntry.fromJson(toJson());
    }

    /** Parses one or more recovery codes from pasted text (one per line, separators normalised). */
    public void setRecoveryCodesFromText(String text) {
        recoveryCodes.clear();
        if (text == null) return;
        for (String line : text.split("\r?\n")) {
            String t = line.trim();
            if (t.isEmpty()) continue;
            recoveryCodes.add(t);
        }
    }

    public String recoveryCodesText() {
        StringBuilder sb = new StringBuilder();
        for (String c : recoveryCodes) {
            if (sb.length() > 0) sb.append('\n');
            sb.append(c);
        }
        return sb.toString();
    }

    public int remainingRecoveryCodes() { return recoveryCodes.size(); }

    /** Records a successfully saved recovery photo. Empty/failed capture
     * results must not add a name. */
    public boolean addRecoveryImage(String name) {
        if (name == null || name.isEmpty()) return false;
        if (recoveryImages == null) recoveryImages = new ArrayList<>();
        if (recoveryImages.contains(name)) return false;
        recoveryImages.add(name);
        return true;
    }

    public String displayTitle() {
        if (name != null && !name.isEmpty()) return name;
        if (issuer != null && !issuer.isEmpty()) return issuer;
        return Lang.t(18);
    }

    public String displaySubtitle() {
        if (issuer != null && !issuer.isEmpty() && !issuer.equals(name)) return issuer;
        return "";
    }

    public Map<String, Object> toJson() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", id);
        m.put("issuer", issuer);
        m.put("name", name);
        m.put("secret", secret);
        m.put("algorithm", algorithm);
        m.put("digits", digits);
        m.put("period", period);
        m.put("type", type);
        m.put("counter", counter);
        m.put("group", group);
        m.put("note", note);
        m.put("icon", icon);
        List<Object> rcs = new ArrayList<>(recoveryCodes);
        if (!rcs.isEmpty()) m.put("recoveryCodes", rcs);
        if (recoveryNote != null && !recoveryNote.isEmpty()) m.put("recoveryNote", recoveryNote);
        if (!recoveryImages.isEmpty()) m.put("recoveryImages", new ArrayList<Object>(recoveryImages));
        m.put("favorite", favorite);
        m.put("createdAt", createdAt);
        m.put("updatedAt", updatedAt);
        if (deletedAt > 0) m.put("deletedAt", deletedAt);
        return m;
    }

    public static OtpEntry fromJson(Map<String, Object> m) {
        OtpEntry e = new OtpEntry();
        e.id = Json.str(m, "id", e.id);
        e.issuer = Json.str(m, "issuer", "");
        e.name = Json.str(m, "name", "");
        e.secret = Json.str(m, "secret", "").replace(" ", "").toUpperCase();
        e.algorithm = Json.str(m, "algorithm", "SHA1");
        e.digits = Json.integer(m, "digits", 6);
        e.period = Json.integer(m, "period", 30);
        e.type = Json.str(m, "type", "totp");
        e.counter = Json.lng(m, "counter", 0);
        e.group = Json.str(m, "group", "");
        e.note = Json.str(m, "note", "");
        e.icon = Json.str(m, "icon", "");
        e.favorite = Json.bool(m, "favorite", false);
        e.createdAt = Json.lng(m, "createdAt", System.currentTimeMillis());
        e.updatedAt = Json.lng(m, "updatedAt", 0);
        e.deletedAt = Json.lng(m, "deletedAt", 0);
        e.recoveryCodes = Json.strings(m.get("recoveryCodes"));
        e.recoveryNote = Json.str(m, "recoveryNote", "");
        e.recoveryImages = Json.strings(m.get("recoveryImages"));
        if (e.digits < 4 || e.digits > 10) e.digits = 6;
        if (e.period <= 0 || e.period > 300) e.period = 30;
        if (e.id == null || e.id.isEmpty()) e.id = UUID.randomUUID().toString();
        return e;
    }
}
