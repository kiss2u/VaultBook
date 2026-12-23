package com.vaultbook.app.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** A password record (Lang.t(0) style). */
public class AccountEntry {
    public String id = UUID.randomUUID().toString();
    public String title = "";
    public String username = "";
    public String password = "";
    public String url = "";
    public String note = "";
    public String group = "";
    public List<String> tags = new ArrayList<>();
    /** Arbitrary user-defined fields (label -> value), e.g. 手机号/生日/安全问题. */
    public List<ExtraField> fields = new ArrayList<>();
    /** Attachment file names (photos of the card, QR of recovery codes, ...). */
    public List<String> attachments = new ArrayList<>();
    /** Optional link to an OtpEntry in the same vault (merged account+authenticator).
     * Empty for pure accounts. Absent in old files, so the format stays backward compatible. */
    public String otpId = "";
    public boolean favorite = false;
    public long createdAt = System.currentTimeMillis();
    public long updatedAt;
    public long deletedAt = 0;

    public boolean isDeleted() { return deletedAt > 0; }

    public String displayTitle() {
        if (title != null && !title.trim().isEmpty()) return title.trim();
        if (username != null && !username.trim().isEmpty()) return username.trim();
        if (url != null && !url.trim().isEmpty()) return url.trim();
        return Lang.t(1);
    }

    public String initial() {
        String t = displayTitle();
        return t.isEmpty() ? "?" : t.substring(0, 1).toUpperCase();
    }

    public Map<String, Object> toJson() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", id);
        m.put("title", title);
        m.put("username", username);
        m.put("password", password);
        m.put("url", url);
        m.put("note", note);
        m.put("group", group);
        m.put("tags", new ArrayList<Object>(tags));
        List<Object> fjs = new ArrayList<>();
        for (ExtraField f : fields) fjs.add(f.toJson());
        if (!fjs.isEmpty()) m.put("fields", fjs);
        if (!attachments.isEmpty()) m.put("attachments", new ArrayList<Object>(attachments));
        if (otpId != null && !otpId.isEmpty()) m.put("otpId", otpId);
        m.put("favorite", favorite);
        m.put("createdAt", createdAt);
        m.put("updatedAt", updatedAt);
        if (deletedAt > 0) m.put("deletedAt", deletedAt);
        return m;
    }

    public static AccountEntry fromJson(Map<String, Object> m) {
        AccountEntry a = new AccountEntry();
        a.id = Json.str(m, "id", a.id);
        a.title = Json.str(m, "title", Json.str(m, "name", ""));
        a.username = Json.str(m, "username", "");
        a.password = Json.str(m, "password", "");
        a.url = Json.str(m, "url", "");
        a.note = Json.str(m, "note", "");
        a.group = Json.str(m, "group", "");
        a.tags = Json.strings(m.get("tags"));
        for (Object o : Json.list(m.get("fields"))) a.fields.add(ExtraField.fromJson(Json.map(o)));
        a.attachments = Json.strings(m.get("attachments"));
        a.otpId = Json.str(m, "otpId", "");
        a.favorite = Json.bool(m, "favorite", false);
        a.createdAt = Json.lng(m, "createdAt", System.currentTimeMillis());
        a.updatedAt = Json.lng(m, "updatedAt", 0);
        a.deletedAt = Json.lng(m, "deletedAt", 0);
        if (a.id == null || a.id.isEmpty()) a.id = UUID.randomUUID().toString();
        return a;
    }

    public AccountEntry copy() {
        AccountEntry a = new AccountEntry();
        a.id = id; a.title = title; a.username = username; a.password = password;
        a.url = url; a.note = note; a.group = group; a.tags = new ArrayList<>(tags);
        a.favorite = favorite; a.createdAt = createdAt; a.updatedAt = updatedAt; a.deletedAt = deletedAt;
        a.fields = new ArrayList<>();
        for (ExtraField f : fields) a.fields.add(new ExtraField(f.label, f.value, f.secret, f.multiline));
        a.attachments = new ArrayList<>(attachments);
        a.otpId = otpId;
        return a;
    }

    /** A custom key/value row inside an account (Lang.t(2)). */
    public static class ExtraField {
        public String label;
        public String value;
        /** Hidden by default and masked in the UI. */
        public boolean secret;
        public boolean multiline;

        public ExtraField() { }

        public ExtraField(String label, String value) { this.label = label; this.value = value; }

        public ExtraField(String label, String value, boolean secret, boolean multiline) {
            this.label = label; this.value = value; this.secret = secret; this.multiline = multiline;
        }

        public Map<String, Object> toJson() {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("label", label);
            m.put("value", value);
            if (secret) m.put("secret", true);
            if (multiline) m.put("multiline", true);
            return m;
        }

        public static ExtraField fromJson(Map<String, Object> m) {
            return new ExtraField(Json.str(m, "label", ""), Json.str(m, "value", ""),
                    Json.bool(m, "secret", false), Json.bool(m, "multiline", false));
        }
    }
}
