package com.vaultbook.app.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** In-memory snapshot of an unsaved edit form. Never written to disk. */
public final class FormDraft {
    public static final String FORM_OTP = "otp";
    public static final String FORM_ACCOUNT = "account";

    public final String form;
    public final String entryId;
    public final Map<String, Object> entry;
    public final Map<String, String> fields;
    public final List<Map<String, Object>> extraFields;
    public final List<String> stagedAttachments;
    public final List<String> removedAttachments;
    public final boolean passwordVisible;
    /** Pending authenticator added in the account editor (account form only). */
    public Map<String, Object> pendingOtp;

    public FormDraft(String form, String entryId, Map<String, Object> entry,
            Map<String, String> fields, List<Map<String, Object>> extraFields,
            List<String> stagedAttachments, List<String> removedAttachments, boolean passwordVisible) {
        this.form = form;
        this.entryId = entryId;
        this.entry = copyMap(entry);
        this.fields = new LinkedHashMap<>(fields);
        this.extraFields = new ArrayList<>();
        for (Map<String, Object> f : extraFields) this.extraFields.add(copyMap(f));
        this.stagedAttachments = new ArrayList<>(stagedAttachments);
        this.removedAttachments = new ArrayList<>(removedAttachments);
        this.passwordVisible = passwordVisible;
    }

    private static Map<String, Object> copyMap(Map<String, Object> source) {
        return Json.map(Json.parse(Json.stringify(source == null ? Json.obj() : source)));
    }

    public boolean matches(String expectedForm, String expectedId) {
        if (!form.equals(expectedForm)) return false;
        String a = entryId == null ? "" : entryId;
        String b = expectedId == null ? "" : expectedId;
        return a.equals(b);
    }

    public OtpEntry otpEntry() { return OtpEntry.fromJson(entry); }
    public AccountEntry accountEntry() { return AccountEntry.fromJson(entry); }

    public Map<String, Object> toJson() {
        Map<String, Object> m = Json.obj();
        m.put("form", form);
        m.put("entryId", entryId == null ? "" : entryId);
        m.put("entry", entry);
        m.put("fields", fields);
        m.put("extraFields", extraFields);
        m.put("stagedAttachments", stagedAttachments);
        m.put("removedAttachments", removedAttachments);
        m.put("passwordVisible", passwordVisible);
        if (pendingOtp != null) m.put("pendingOtp", pendingOtp);
        return m;
    }

    public static FormDraft fromJson(Map<String, Object> m) {
        Map<String, String> fields = new LinkedHashMap<>();
        Map<String, Object> rawFields = Json.map(m.get("fields"));
        for (Map.Entry<String, Object> f : rawFields.entrySet()) {
            fields.put(f.getKey(), f.getValue() == null ? "" : String.valueOf(f.getValue()));
        }
        List<Map<String, Object>> extra = new ArrayList<>();
        for (Object o : Json.list(m.get("extraFields"))) extra.add(Json.map(o));
        FormDraft fd = new FormDraft(Json.str(m, "form", ""), Json.str(m, "entryId", ""),
                Json.map(m.get("entry")), fields, extra,
                Json.strings(m.get("stagedAttachments")),
                Json.strings(m.get("removedAttachments")),
                Json.bool(m, "passwordVisible", true));
        Map<String, Object> pend = Json.map(m.get("pendingOtp"));
        if (!pend.isEmpty()) fd.pendingOtp = pend;
        return fd;
    }
}
