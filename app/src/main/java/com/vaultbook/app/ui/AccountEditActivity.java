package com.vaultbook.app.ui;

import android.content.Intent;
import com.vaultbook.app.core.Lang;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.vaultbook.app.R;
import com.vaultbook.app.core.AccountEntry;
import com.vaultbook.app.core.AccountEntry.ExtraField;
import com.vaultbook.app.core.OtpEntry;
import com.vaultbook.app.core.Totp;
import com.vaultbook.app.core.DraftStash;
import com.vaultbook.app.core.FieldValidate;
import com.vaultbook.app.core.FormDraft;
import com.vaultbook.app.core.Json;
import com.vaultbook.app.core.PasswordGen;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class AccountEditActivity extends BaseActivity implements DraftStash.Source {
    private static final int REQ_PHOTO = 501;
    private static final int REQ_GALLERY = 502;
    private static final int REQ_SCAN_CAPTURE = 503;
    private static final int REQ_SCAN_PICK = 504;
    private static final int REQ_QR_CAMERA = 505;
    private static final int REQ_QR_IMAGE = 506;
    private static final int REQ_OTP_CAMERA = 507;
    private static final int REQ_OTP_IMAGE = 508;
    private static final int REQ_RECOVERY_CAMERA = 509;
    private static final int REQ_RECOVERY_GALLERY = 510;
    private static final int REQ_RECOVERY_SCAN_CAPTURE = 511;
    private static final int REQ_RECOVERY_SCAN_PICK = 512;

    private String id;
    private AccountEntry draft;
    private Map<String, String> restoredFields;
    private List<Map<String, Object>> restoredExtra;
    private boolean draftClosed;
    private EditText title, username, password, url, group, note;
    private EditText scanTarget;
    private TextView strength;
    boolean passwordVisible = true;
    private LinearLayout fieldsContainer;
    private LinearLayout photosContainer;
    /** The TOTP section: pendingOtp = authenticator to create on save (new secret);
     * existingOtp = authenticator already in the vault, linked on save. */
    private OtpEntry pendingOtp;
    private OtpEntry existingOtp;
    private boolean confirmedMoveOtp;
    private boolean confirmedReplaceOtp;
    private boolean recoveryDirty;
    private boolean recoveryPanelOpen;
    private boolean recoveryAutoOpened;
    private EditText otpRecoveryCodes, otpRecoveryNote;
    private android.widget.ScrollView formScroll;
    private LinearLayout otpSection;
    private EditText otpSecret, otpIssuer;
    private TextView otpAlg, otpDigits, otpPeriod;
    private final List<String> newAttachments = new ArrayList<>();
    /** Existing photos the user removed; files are deleted only after a successful save. */
    private final List<String> removedAttachments = new ArrayList<>();

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        id = getIntent().getStringExtra("id");
        if (restoreDraft()) return;
        if (id != null) {
            AccountEntry a = app.getSession().findAccount(id);
            draft = a == null ? new AccountEntry() : a.copy();
            if (a == null) id = null;
        } else draft = new AccountEntry();
        if (draft.otpId != null && !draft.otpId.isEmpty()) {
            OtpEntry linked = app.getSession().findOtp(draft.otpId);
            if (linked != null && !linked.isDeleted()) existingOtp = linked;
        }
        String prefillNote = getIntent().getStringExtra("prefill_note");
        if (prefillNote != null && draft.note.isEmpty()) {
            draft.note = prefillNote.length() > 4000 ? prefillNote.substring(0, 4000) : prefillNote;
        }
        build();
    }

    /** Applies a draft stashed by auto-lock. Returns true when onCreate must stop. */
    private boolean restoreDraft() {
        if (!getIntent().getBooleanExtra("restore_draft", false)) return false;
        FormDraft saved = app.drafts().peek();
        if (saved == null || !saved.matches(FormDraft.FORM_ACCOUNT, id)) {
            app.drafts().clearAll();
            return false;
        }
        if (id != null && app.getSession().findAccount(id) == null) {
            app.drafts().clearAll();
            toast(Lang.t(91));
            finish();
            return true;
        }
        draft = saved.accountEntry();
        if (id != null) draft.id = id;
        draft.attachments.removeAll(saved.stagedAttachments);
        restoredFields = saved.fields;
        restoredExtra = saved.extraFields;
        passwordVisible = saved.passwordVisible;
        newAttachments.clear();
        newAttachments.addAll(saved.stagedAttachments);
        removedAttachments.clear();
        removedAttachments.addAll(saved.removedAttachments);
        if (draft.otpId != null && !draft.otpId.isEmpty()) {
            OtpEntry linked = app.getSession().findOtp(draft.otpId);
            if (linked != null && !linked.isDeleted()) existingOtp = linked;
        }
        if (existingOtp == null && saved.pendingOtp != null && !saved.pendingOtp.isEmpty()) {
            OtpEntry restored = OtpEntry.fromJson(saved.pendingOtp);
            OtpEntry live = app.getSession().findOtp(restored.id);
            if (live != null && !live.isDeleted()) existingOtp = live;
            else pendingOtp = restored;
        }
        app.drafts().take(FormDraft.FORM_ACCOUNT, id);
        return false;
    }

    @Override public FormDraft captureDraft() {
        if (draftClosed || draft == null || title == null || password == null) return null;
        Map<String, String> fields = new LinkedHashMap<>();
        fields.put("title", title.getText().toString());
        fields.put("username", username.getText().toString());
        fields.put("password", password.getText().toString());
        fields.put("url", url.getText().toString());
        fields.put("group", group.getText().toString());
        fields.put("note", note.getText().toString());
        List<Map<String, Object>> extra = new ArrayList<>();
        for (int i = 0; i < fieldsContainer.getChildCount(); i++) {
            Object tag = fieldsContainer.getChildAt(i).getTag();
            if (!(tag instanceof Object[])) continue;
            Object[] parts = (Object[]) tag;
            if (parts.length < 2) continue;
            Map<String, Object> f = Json.obj();
            f.put("label", ((EditText) parts[0]).getText().toString());
            f.put("value", ((EditText) parts[1]).getText().toString());
            f.put("secret", parts.length > 2 && Boolean.TRUE.equals(parts[2]));
            extra.add(f);
        }
        FormDraft fd = new FormDraft(FormDraft.FORM_ACCOUNT, id, collect().toJson(), fields, extra,
                newAttachments, removedAttachments, passwordVisible);
        OtpEntry pend = pendingOtp != null ? pendingOtp : existingOtp;
        if (pend != null) fd.pendingOtp = pend.toJson();
        return fd;
    }

    @Override public boolean isAlive() { return !isDestroyed(); }

    @Override protected void onResume() {
        super.onResume();
        if (app != null) app.drafts().setActive(this);
    }

    @Override protected void onPause() {
        if (app != null) {
            persistOtpRecovery(false);
            app.drafts().capture(this);
            app.drafts().clearActive(this);
        }
        super.onPause();
    }

    @Override protected void onDestroy() {
        if (app != null) app.drafts().discardOnDestroy(this);
        super.onDestroy();
    }

    private String field(String key, String fallback) {
        if (restoredFields == null) return fallback;
        String value = restoredFields.get(key);
        return value == null ? fallback : value;
    }

    private AccountEntry collect() {
        AccountEntry copy = draft.copy();
        fillFromViews(copy);
        copy.updatedAt = draft.updatedAt;
        return copy;
    }

    private void build() {
        LinearLayout page = Ui.column(this);
        LinearLayout bar = Ui.row(this);
        bar.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 16), Ui.dp(this, 6));
        TextView back = Ui.iconButton(this, R.drawable.ic_back);
        back.setOnClickListener(v -> onBackPressed());
        bar.addView(back);
        bar.addView(topTitle(id == null ? Lang.t(92) : Lang.t(93)));
        TextView save = Ui.text(this, Lang.t(94), 15, Ui.primary(this), true);
        save.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 10));
        save.setOnClickListener(v -> save());
        bar.addView(save);
        page.addView(bar);

        LinearLayout form = Ui.column(this);
        form.setPadding(Ui.dp(this, 20), 0, Ui.dp(this, 20), Ui.dp(this, 24));

        form.addView(Ui.label(this, Lang.t(95)));
        title = Ui.input(this, Lang.t(96));
        title.setText(field("title", id == null ? "" : draft.title));
        form.addView(title);

        form.addView(Ui.label(this, Lang.t(97)));
        LinearLayout userRow = Ui.row(this);
        username = Ui.input(this, Lang.t(98));
        username.setText(field("username", draft.username));
        username.setLayoutParams(Ui.lp(0, Ui.dp(this, 50), 1f));
        userRow.addView(username);
        TextView userScan = Ui.iconButton(this, R.drawable.ic_qr);
        userScan.setOnClickListener(v -> showQrSheet(username));
        userRow.addView(userScan);
        form.addView(userRow);

        form.addView(Ui.label(this, Lang.t(99)));
        LinearLayout pwRow = Ui.row(this);
        password = Ui.input(this, Lang.t(99));
        password.setInputType(InputType.TYPE_CLASS_TEXT | (passwordVisible
                ? InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD : InputType.TYPE_TEXT_VARIATION_PASSWORD));
        password.setText(field("password", draft.password));
        password.setLayoutParams(Ui.lp(0, Ui.dp(this, 50), 1f));
        pwRow.addView(password);
        TextView gen = Ui.iconButton(this, R.drawable.ic_random);
        gen.setOnClickListener(v -> generatePassword());
        pwRow.addView(gen);
        TextView eye = Ui.iconButton(this, R.drawable.ic_eye);
        if (!passwordVisible) {
            eye.setCompoundDrawablesWithIntrinsicBounds(R.drawable.ic_eye_off, 0, 0, 0);
            eye.setCompoundDrawableTintList(android.content.res.ColorStateList.valueOf(Ui.text(this)));
        }
        eye.setOnClickListener(new EyeToggleListener(this, password, eye));
        pwRow.addView(eye);
        form.addView(pwRow);

        strength = Ui.text(this, "", 12, Ui.text2(this), false);
        strength.setPadding(Ui.dp(this, 4), Ui.dp(this, 6), 0, 0);
        form.addView(strength);
        password.addTextChangedListener(new SimpleTextWatcher(new StrengthUpdater(this)));

        form.addView(Ui.label(this, Lang.t(100)));
        LinearLayout urlRow = Ui.row(this);
        url = Ui.input(this, "https://");
        url.setText(field("url", draft.url));
        url.setLayoutParams(Ui.lp(0, Ui.dp(this, 50), 1f));
        urlRow.addView(url);
        TextView urlScan = Ui.iconButton(this, R.drawable.ic_qr);
        urlScan.setOnClickListener(v -> showQrSheet(url));
        urlRow.addView(urlScan);
        form.addView(urlRow);

        form.addView(Ui.label(this, Lang.t(101)));
        group = Ui.input(this, Lang.t(102));
        group.setText(field("group", draft.group));
        form.addView(group);

        form.addView(Ui.label(this, Lang.t(103)));
        LinearLayout noteRow = Ui.row(this);
        note = Ui.multiline(this, Lang.t(104));
        note.setText(field("note", draft.note));
        note.setLayoutParams(Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        noteRow.addView(note);
        TextView noteScan = Ui.iconButton(this, R.drawable.ic_qr);
        LinearLayout.LayoutParams nlp = Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        nlp.gravity = Gravity.TOP;
        noteScan.setLayoutParams(nlp);
        noteScan.setOnClickListener(v -> showQrSheet(note));
        noteRow.addView(noteScan);
        form.addView(noteRow);

        // ---- optional authenticator ----
        form.addView(Ui.label(this, Lang.t(105)));
        otpSection = Ui.column(this);
        form.addView(otpSection);
        rebuildOtpSection();

        // ---- custom fields ----
        form.addView(Ui.label(this, Lang.t(106)));
        fieldsContainer = Ui.column(this);
        form.addView(fieldsContainer);
        if (restoredExtra == null) {
            for (ExtraField f : draft.fields) addFieldRow(f.label, f.value, f.secret);
        } else {
            for (Map<String, Object> f : restoredExtra) {
                addFieldRow(Json.str(f, "label", ""), Json.str(f, "value", ""), Json.bool(f, "secret", false));
            }
        }
        TextView addField = Ui.text(this, Lang.t(107), 13, Ui.primary(this), false);
        addField.setPadding(Ui.dp(this, 4), Ui.dp(this, 10), Ui.dp(this, 4), Ui.dp(this, 10));
        addField.setOnClickListener(v -> addFieldRow("", "", false));
        form.addView(addField);

        // ---- photos ----
        form.addView(Ui.label(this, Lang.t(108)));
        LinearLayout photoButtons = Ui.row(this);
        TextView camera = Ui.ghostButton(this, Lang.t(109));
        camera.setLayoutParams(Ui.lp(0, Ui.dp(this, 46), 1f));
        camera.setOnClickListener(v -> Dialogs.sheet(this, Lang.t(110), new String[]{
                Lang.t(111), Lang.t(112), Lang.t(113), Lang.t(114)}, -1, idx -> {
            int i = Integer.parseInt(idx);
            if (i == 0) takePhoto();
            else if (i == 1) pickGallery();
            else if (i == 2) scanCapture();
            else scanPick();
        }));
        photoButtons.addView(camera);
        form.addView(photoButtons);
        photosContainer = Ui.row(this);
        photosContainer.setPadding(0, Ui.dp(this, 8), 0, 0);
        form.addView(photosContainer);
        rebuildPhotos();

        form.addView(Ui.space(this, 20));
        TextView saveBtn = Ui.primaryButton(this, Lang.t(94));
        saveBtn.setOnClickListener(v -> save());
        form.addView(saveBtn);

        formScroll = Ui.scroll(this, form);
        page.addView(formScroll);
        setBody(page);
        updateStrength();
    }

    // ---- optional TOTP section ----

    private void rebuildOtpSection() {
        if (otpSection == null) return;
        otpSection.removeAllViews();
        OtpEntry linked = existingOtp != null ? existingOtp : pendingOtp;
        if (linked != null) {
            LinearLayout box = Ui.column(this);
            box.setBackground(Ui.stroked(this, Ui.surface(this), Ui.divider(this), 14, 1));
            box.setPadding(Ui.dp(this, 14), Ui.dp(this, 10), Ui.dp(this, 10), Ui.dp(this, 10));
            String title = linked.issuer.isEmpty() ? linked.displayTitle()
                    : linked.issuer + (linked.name.isEmpty() ? "" : " · " + linked.name);
            TextView t = Ui.text(this, title, 14, Ui.text(this), true);
            t.setSingleLine(true);
            box.addView(t);
            boolean alreadyLinked = existingOtp != null && existingOtp.id.equals(draft.otpId);
            TextView sub = Ui.text(this, (alreadyLinked ? Lang.t(115)
                    : existingOtp != null ? Lang.t(116) : Lang.t(117))
                    + " · " + linked.algorithm + " · " + linked.period + Lang.t(118) + linked.digits + Lang.t(119),
                    12, Ui.text2(this), false);
            box.addView(sub);

            if ((!linked.recoveryCodes.isEmpty() || !linked.recoveryNote.isEmpty()) && !recoveryAutoOpened) {
                recoveryPanelOpen = true;
                recoveryAutoOpened = true;
            }
            TextView recoveryToggle = Ui.text(this, recoveryPanelOpen ? Lang.t(120) : Lang.t(121), 13, Ui.primary(this), false);
            recoveryToggle.setPadding(Ui.dp(this, 2), Ui.dp(this, 8), 0, Ui.dp(this, 2));
            recoveryToggle.setOnClickListener(v -> {
                persistOtpRecovery(false);
                recoveryPanelOpen = !recoveryPanelOpen;
                rebuildOtpSection();
            });
            box.addView(recoveryToggle);

            if (recoveryPanelOpen) {
                TextView rl = Ui.text(this, Lang.t(122), 11, Ui.text2(this), true);
                rl.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 4));
                box.addView(rl);
                otpRecoveryCodes = Ui.multiline(this, Lang.t(123));
                otpRecoveryCodes.setText(linked.recoveryCodesText());
                otpRecoveryCodes.setMinLines(3);
                otpRecoveryCodes.setMinHeight(Ui.dp(this, 84));
                otpRecoveryCodes.setGravity(Gravity.TOP | Gravity.START);
                otpRecoveryCodes.addTextChangedListener(new SimpleTextWatcher(text -> recoveryTextChanged()));
                box.addView(otpRecoveryCodes);

                otpRecoveryNote = Ui.input(this, Lang.t(124));
                otpRecoveryNote.setText(linked.recoveryNote);
                otpRecoveryNote.addTextChangedListener(new SimpleTextWatcher(text -> recoveryTextChanged()));
                LinearLayout.LayoutParams nlp = Ui.match(Ui.dp(this, 46));
                nlp.topMargin = Ui.dp(this, 6);
                otpRecoveryNote.setLayoutParams(nlp);
                box.addView(otpRecoveryNote);
            } else {
                otpRecoveryCodes = null;
                otpRecoveryNote = null;
            }

            TextView addPhoto = Ui.ghostButton(this, Lang.t(125));
            LinearLayout.LayoutParams alp = Ui.match(Ui.dp(this, 44));
            alp.topMargin = Ui.dp(this, 8);
            addPhoto.setLayoutParams(alp);
            addPhoto.setOnClickListener(v -> recoveryPhotoSheet());
            box.addView(addPhoto);
            if (!linked.recoveryImages.isEmpty()) {
                TextView pl = Ui.text(this, Lang.t(126) + linked.recoveryImages.size() + Lang.t(127),
                        11, Ui.text2(this), true);
                pl.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 2));
                box.addView(pl);
                LinearLayout strip = Ui.row(this);
                for (String name : linked.recoveryImages) strip.addView(recoveryThumb(name));
                box.addView(strip);
            }

            LinearLayout actions = Ui.row(this);
            TextView saveNow = Ui.text(this, Lang.t(128), 13, Ui.primary(this), true);
            saveNow.setPadding(Ui.dp(this, 2), Ui.dp(this, 10), Ui.dp(this, 14), Ui.dp(this, 6));
            saveNow.setOnClickListener(v -> save());
            actions.addView(saveNow);
            TextView remove = Ui.text(this, Lang.t(129), 13, Ui.danger(this), false);
            remove.setPadding(Ui.dp(this, 2), Ui.dp(this, 10), 0, Ui.dp(this, 6));
            remove.setOnClickListener(v -> confirmRemoveOtp());
            actions.addView(remove);
            box.addView(actions);
            otpSection.addView(box);
            return;
        }
        LinearLayout row = Ui.row(this);
        TextView scan = Ui.ghostButton(this, Lang.t(130));
        scan.setLayoutParams(Ui.lp(0, Ui.dp(this, 46), 1f));
        scan.setOnClickListener(v -> Dialogs.sheet(this, Lang.t(131), new String[]{
                Lang.t(132), Lang.t(133), Lang.t(134), Lang.t(135)}, -1, idx -> {
            int i = Integer.parseInt(idx);
            if (i == 0) startActivityForResult(new Intent(this, CameraActivity.class)
                    .putExtra("qrOnly", true), REQ_OTP_CAMERA);
            else if (i == 1) pickOtpImage();
            else if (i == 2) showManualOtp();
            else pickExistingOtp();
        }));
        row.addView(scan);
        otpSection.addView(row);
        TextView hint = Ui.caption(this, Lang.t(136));
        otpSection.addView(hint);
    }

    private void recoveryTextChanged() {
        OtpEntry target = existingOtp != null ? existingOtp : pendingOtp;
        if (target == null) return;
        if (otpRecoveryCodes != null) target.setRecoveryCodesFromText(otpRecoveryCodes.getText().toString());
        if (otpRecoveryNote != null) {
            target.recoveryNote = com.vaultbook.app.core.Json.clean(otpRecoveryNote.getText().toString(), 500);
        }
        recoveryDirty = true;
    }

    /** Writes recovery codes/notes straight to the persisted authenticator so
     * abandoning the account form cannot lose them. */
    private void persistOtpRecovery(boolean notify) {
        if (!recoveryDirty) return;
        OtpEntry target = existingOtp != null ? existingOtp : pendingOtp;
        if (target == null) { recoveryDirty = false; return; }
        recoveryTextChanged();
        if (existingOtp == null) {
            persistNewOtp(pendingOtp);
            if (existingOtp == null) return;
        } else {
            existingOtp.updatedAt = System.currentTimeMillis();
            try {
                app.store.save(app.getSession().password(), app.getSession().vaultDoc());
                app.requestReSync(4000);
            } catch (Exception ex) {
                toast(Lang.t(137) + ex.getMessage());
            }
        }
        recoveryDirty = false;
        if (notify) toast(Lang.t(138));
    }

    private void scrollToOtp() {
        if (formScroll == null || otpSection == null) return;
        otpSection.post(() -> formScroll.smoothScrollTo(0, Math.max(0, otpSection.getTop() - Ui.dp(this, 12))));
    }

    private OtpEntry liveRecoveryOtp() {
        if (existingOtp != null) return existingOtp;
        if (pendingOtp != null) {
            persistNewOtp(pendingOtp);
            return existingOtp;
        }
        return null;
    }

    private void recoveryPhotoSheet() {
        Dialogs.sheet(this, Lang.t(139), new String[]{
                Lang.t(111), Lang.t(112), Lang.t(113), Lang.t(114)}, -1, idx -> {
            int i = Integer.parseInt(idx);
            if (i == 0) startActivityForResult(new Intent(this, CameraActivity.class), REQ_RECOVERY_CAMERA);
            else if (i == 1) pickRecoveryImage();
            else if (i == 2) startActivityForResult(new Intent(this, CameraActivity.class), REQ_RECOVERY_SCAN_CAPTURE);
            else pickRecoveryScan();
        });
    }

    private void pickRecoveryImage() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("image/*");
        startActivityForResult(i, REQ_RECOVERY_GALLERY);
    }

    private void pickRecoveryScan() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("image/*");
        startActivityForResult(i, REQ_RECOVERY_SCAN_PICK);
    }

    private void addRecoveryBitmap(android.graphics.Bitmap bmp, String label) {
        if (bmp == null) { toast(Lang.t(140)); return; }
        OtpEntry target = liveRecoveryOtp();
        if (target == null) { toast(Lang.t(141)); return; }
        try {
            String name = app.attachments().saveBitmap(bmp, app.getSession().password(), "recovery");
            if (name == null || !target.addRecoveryImage(name)) {
                toast(Lang.t(142));
                return;
            }
            target.updatedAt = System.currentTimeMillis();
            recoveryDirty = true;
            persistOtpRecovery(false);
            rebuildOtpSection();
            scrollToOtp();
            toast(label + Lang.t(143));
        } catch (Exception ex) {
            toast(Lang.t(144) + ex.getMessage());
        }
    }

    private View recoveryThumb(String name) {
        ImageView iv = new ImageView(this);
        android.graphics.Bitmap bmp = app.attachments().load(name, app.getSession().password());
        if (bmp != null) iv.setImageBitmap(bmp);
        else {
            iv.setImageResource(R.drawable.ic_shield);
            iv.setImageTintList(android.content.res.ColorStateList.valueOf(Ui.text2(this)));
        }
        iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        iv.setBackground(Ui.rounded(this, Ui.surfaceHigh(this), 8));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.dp(this, 52), Ui.dp(this, 52));
        lp.rightMargin = Ui.dp(this, 6);
        iv.setLayoutParams(lp);
        iv.setOnClickListener(v -> previewPhoto(name));
        return iv;
    }

    private void pickOtpImage() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("image/*");
        startActivityForResult(i, REQ_OTP_IMAGE);
    }

    private void showManualOtp() {
        LinearLayout col = Ui.column(this);
        int p = Ui.dp(this, 18);
        col.setPadding(p, Ui.dp(this, 6), p, 0);
        otpIssuer = Ui.input(this, Lang.t(145));
        col.addView(otpIssuer);
        otpSecret = Ui.input(this, Lang.t(146));
        otpSecret.setTypeface(android.graphics.Typeface.MONOSPACE);
        col.addView(otpSecret);
        final int[] digits = {6};
        final int[] period = {30};
        final String[] algorithm = {"SHA1"};
        otpAlg = chipRow(col, Lang.t(147), () -> {
            String[] opts = {"SHA1", "SHA256", "SHA512"};
            String[] labels = {Lang.t(148), "SHA256", "SHA512"};
            Dialogs.sheet(this, Lang.t(149), labels, -1, idx -> {
                algorithm[0] = opts[Integer.parseInt(idx)];
                otpAlg.setText(Lang.t(150) + algorithm[0]);
            });
        });
        otpPeriod = chipRow(col, Lang.t(151), () -> {
            int[] vals = {30, 60, 15};
            String[] labels = {Lang.t(152), Lang.t(153), Lang.t(154)};
            Dialogs.sheet(this, Lang.t(155), labels, -1, idx -> {
                period[0] = vals[Integer.parseInt(idx)];
                otpPeriod.setText(Lang.t(156) + period[0] + "s");
            });
        });
        otpDigits = chipRow(col, Lang.t(157), () -> {
            int[] vals = {6, 8};
            String[] labels = {Lang.t(158), Lang.t(159)};
            Dialogs.sheet(this, Lang.t(160), labels, -1, idx -> {
                digits[0] = vals[Integer.parseInt(idx)];
                otpDigits.setText(Lang.t(161) + digits[0]);
            });
        });
        android.app.AlertDialog d = new android.app.AlertDialog.Builder(this)
                .setTitle(Lang.t(162)).setView(col)
                .setPositiveButton(Lang.t(163), null).setNegativeButton(Lang.t(164), null).create();
        d.setOnShowListener(x -> d.getButton(android.app.AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(v -> {
                    String secret = otpSecret.getText().toString().replace(" ", "").replace("-", "").toUpperCase();
                    if (!com.vaultbook.app.core.Base32.looksValid(secret)) { toast(Lang.t(165)); return; }
                    OtpEntry e = new OtpEntry();
                    e.secret = secret;
                    e.issuer = com.vaultbook.app.core.Json.clean(otpIssuer.getText().toString(), 120);
                    e.name = e.issuer;
                    e.algorithm = algorithm[0];
                    e.period = period[0];
                    e.digits = digits[0];
                    persistNewOtp(e);
                    rebuildOtpSection();
                    scrollToOtp();
                    d.dismiss();
                }));
        d.show();
        Dialogs.paint(d, false);
    }

    private TextView chipRow(LinearLayout col, String label, Runnable onClick) {
        TextView chip = Ui.text(this, label, 12, Ui.primary(this), false);
        chip.setPadding(Ui.dp(this, 10), Ui.dp(this, 8), Ui.dp(this, 10), Ui.dp(this, 8));
        chip.setBackground(Ui.ripple(this, Ui.rounded(this, Ui.surfaceHigh(this), 12)));
        chip.setOnClickListener(v -> onClick.run());
        LinearLayout.LayoutParams lp = Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, Ui.dp(this, 36));
        lp.topMargin = Ui.dp(this, 6);
        chip.setLayoutParams(lp);
        col.addView(chip);
        return chip;
    }

    private void pickExistingOtp() {
        final List<OtpEntry> items = app.getSession().vaultDoc().visibleOtps();
        if (items.isEmpty()) { toast(Lang.t(166)); return; }
        String[] labels = new String[items.size()];
        for (int i = 0; i < items.size(); i++) {
            OtpEntry e = items.get(i);
            AccountEntry owner = app.getSession().vaultDoc().accountForOtp(e.id);
            String own = owner == null ? "" : Lang.t(167) + owner.displayTitle() + "」）";
            labels[i] = (e.issuer.isEmpty() ? e.displayTitle() : e.issuer + " · " + e.name) + own;
        }
        Dialogs.sheet(this, Lang.t(135), labels, -1, idx -> chooseExistingOtp(items.get(Integer.parseInt(idx))));
    }

    private void chooseExistingOtp(final OtpEntry e) {
        persistOtpRecovery(false);
        final AccountEntry owner = app.getSession().vaultDoc().accountForOtp(e.id);
        boolean move = owner != null && (draft.id == null || !owner.id.equals(draft.id));
        boolean replace = draft.otpId != null && !draft.otpId.isEmpty() && !draft.otpId.equals(e.id);
        if (!move && !replace) {
            existingOtp = e;
            pendingOtp = null;
            confirmedMoveOtp = false;
            confirmedReplaceOtp = false;
            recoveryPanelOpen = false;
            recoveryAutoOpened = false;
            rebuildOtpSection();
            toast(Lang.t(168));
            return;
        }
        StringBuilder msg = new StringBuilder();
        if (move) msg.append(Lang.t(169)).append(owner.displayTitle()).append(Lang.t(170));
        if (replace && !move) {
            if (msg.length() > 0) msg.append("\n");
            OtpEntry old = app.getSession().findOtp(draft.otpId);
            msg.append(Lang.t(171)).append(old == null ? Lang.t(172) : old.displayTitle())
                    .append(Lang.t(173));
        }
        Dialogs.confirm(this, move ? Lang.t(174) : Lang.t(175), msg.toString(),
                move ? Lang.t(176) : Lang.t(177), true, () -> {
            existingOtp = e;
            pendingOtp = null;
            confirmedMoveOtp = move;
            confirmedReplaceOtp = replace && !move;
            recoveryPanelOpen = false;
            recoveryAutoOpened = false;
            rebuildOtpSection();
            scrollToOtp();
            toast(Lang.t(178));
        });
    }

    private void applyOtpUri(OtpEntry e) {
        if (e == null) { toast(Lang.t(179)); return; }
        persistNewOtp(e);
        rebuildOtpSection();
        scrollToOtp();
        toast(Lang.t(180) + e.displayTitle() + Lang.t(181));
    }

    private void confirmRemoveOtp() {
        persistOtpRecovery(false);
        final OtpEntry old = existingOtp != null ? existingOtp : pendingOtp;
        if (old == null) return;
        if (existingOtp == null) { pendingOtp = null; rebuildOtpSection(); return; }
        Dialogs.sheet(this, Lang.t(129), new String[]{Lang.t(182), Lang.t(183)}, -1, idx -> {
            int i = Integer.parseInt(idx);
            existingOtp = null;
            pendingOtp = null;
            confirmedMoveOtp = false;
            confirmedReplaceOtp = false;
            pendingUnlinkOtp = true;
            if (i == 1) {
                // Mark for deletion; applied only on a successful save.
                pendingDeleteOtp = old;
            }
            rebuildOtpSection();
        });
    }

    private OtpEntry pendingDeleteOtp;
    private boolean pendingUnlinkOtp;

    private void addFieldRow(String label, String value, boolean secret) {
        LinearLayout row = Ui.column(this);
        row.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 6));

        LinearLayout top = Ui.row(this);
        EditText l = Ui.input(this, Lang.t(184));
        l.setText(label);
        l.setTextSize(13);
        l.setLayoutParams(Ui.lp(0, Ui.dp(this, 44), 1f));
        top.addView(l);
        TextView del = Ui.iconButton(this, R.drawable.ic_close);
        del.setOnClickListener(v -> fieldsContainer.removeView(row));
        top.addView(del);
        row.addView(top);

        EditText v = Ui.input(this, Lang.t(185));
        v.setText(value);
        v.setInputType(secret
                ? InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD
                : InputType.TYPE_CLASS_TEXT);
        v.setLayoutParams(Ui.match(Ui.dp(this, 44)));
        row.addView(v);

        row.setTag(new Object[]{l, v, secret});
        fieldsContainer.addView(row);
    }

    private void rebuildPhotos() {
        if (photosContainer == null) return;
        photosContainer.removeAllViews();
        LinearLayout wrap = Ui.column(this);
        for (String name : allAttachments()) {
            wrap.addView(photoThumb(name));
        }
        photosContainer.addView(wrap);
        if (allAttachments().isEmpty()) {
            TextView hint = Ui.caption(this, Lang.t(186));
            photosContainer.addView(hint);
        }
    }

    private List<String> allAttachments() {
        List<String> names = new ArrayList<>(draft.attachments);
        names.addAll(newAttachments);
        return names;
    }

    private View photoThumb(String name) {
        LinearLayout row = Ui.row(this);
        row.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 4));
        ImageView iv = new ImageView(this);
        android.graphics.Bitmap bmp = app.attachments().load(name, app.getSession().password());
        if (bmp != null) iv.setImageBitmap(bmp);
        else {
            iv.setImageResource(R.drawable.ic_shield);
            iv.setImageTintList(android.content.res.ColorStateList.valueOf(Ui.text2(this)));
        }
        iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        iv.setBackground(Ui.rounded(this, Ui.surfaceHigh(this), 10));
        iv.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(this, 68), Ui.dp(this, 68)));
        iv.setOnClickListener(v -> previewPhoto(name));
        row.addView(iv);
        TextView label = Ui.text(this, Lang.t(187) + (allAttachments().indexOf(name) + 1), 13, Ui.text2(this), false);
        label.setLayoutParams(Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        label.setPadding(Ui.dp(this, 12), 0, 0, 0);
        row.addView(label);
        TextView del = Ui.iconButton(this, R.drawable.ic_close);
        del.setOnClickListener(v -> {
            if (draft.attachments.remove(name)) {
                if (!newAttachments.remove(name)) removedAttachments.add(name);
            } else {
                newAttachments.remove(name);
            }
            rebuildPhotos();
        });
        row.addView(del);
        return row;
    }

    private void previewPhoto(String name) {
        android.graphics.Bitmap bmp = app.attachments().load(name, app.getSession().password());
        if (bmp == null) { toast(Lang.t(188)); return; }
        ImageView iv = new ImageView(this);
        iv.setImageBitmap(bmp);
        iv.setAdjustViewBounds(true);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        LinearLayout wrap = Ui.column(this);
        int p = Ui.dp(this, 12);
        wrap.setPadding(p, p, p, p);
        wrap.addView(iv, Ui.matchWrap());
        TextView close = Ui.ghostButton(this, Lang.t(189));
        close.setOnClickListener(v -> dismissPreview());
        wrap.addView(close);
        previewDialog = sheetDialog(wrap);
    }

    private android.app.AlertDialog previewDialog;

    private void dismissPreview() {
        if (previewDialog != null) { previewDialog.dismiss(); previewDialog = null; }
    }

    private android.app.AlertDialog sheetDialog(View content) {
        android.widget.FrameLayout wrap = new android.widget.FrameLayout(this);
        wrap.setBackground(Ui.roundedTop(this, 26));
        wrap.addView(content);
        android.app.AlertDialog d = new android.app.AlertDialog.Builder(this).setView(wrap).create();
        d.show();
        android.view.Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT));
            w.setGravity(Gravity.BOTTOM);
            w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            android.view.WindowManager.LayoutParams lp = w.getAttributes();
            lp.dimAmount = 0.6f;
            w.setAttributes(lp);
        }
        return d;
    }

    private void takePhoto() {
        Intent i = new Intent(this, CameraActivity.class);
        startActivityForResult(i, REQ_PHOTO);
    }

    private void pickGallery() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("image/*");
        startActivityForResult(i, REQ_GALLERY);
    }

    private void scanCapture() {
        startActivityForResult(new Intent(this, CameraActivity.class), REQ_SCAN_CAPTURE);
    }

    private void scanPick() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("image/*");
        startActivityForResult(i, REQ_SCAN_PICK);
    }

    /** QR scan for the URL / username / note fields: camera or a picture. */
    private void showQrSheet(EditText target) {
        scanTarget = target;
        Dialogs.sheet(this, Lang.t(190), new String[]{Lang.t(132), Lang.t(133)}, -1, idx -> {
            int i = Integer.parseInt(idx);
            if (i == 0) scanQrCamera();
            else scanQrImage();
        });
    }

    private void scanQrCamera() {
        Intent i = new Intent(this, CameraActivity.class);
        i.putExtra("qrOnly", true);
        startActivityForResult(i, REQ_QR_CAMERA);
    }

    private void scanQrImage() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("image/*");
        startActivityForResult(i, REQ_QR_IMAGE);
    }

    private void fillScanTarget(String text) {
        if (scanTarget == null || text == null) return;
        if (scanTarget == note) {
            String cur = note.getText().toString();
            String v = cur.isEmpty() ? text : cur + "\n" + text;
            note.setText(v);
            note.setSelection(v.length());
        } else {
            scanTarget.setText(text);
            scanTarget.setSelection(text.length());
        }
        toast(Lang.t(191));
    }

    /** Read a JPEG from a camera/scan result: temp-file path first (see JpegPass),
     * legacy "jpeg" bytes as fallback. Deletes the temp file after reading. */
    private byte[] readJpegResult(Intent data) {
        if (data == null) return null;
        String path = data.getStringExtra("jpegPath");
        if (path != null) {
            byte[] b = JpegPass.read(path);
            JpegPass.delete(path);
            if (b != null) return b;
        }
        return data.getByteArrayExtra("jpeg");
    }

    /** Forward a JPEG result to ScanActivity by temp-file path, never by bytes.
     * Returns false when the result carries no JPEG. */
    private boolean forwardToScan(Intent data, int scanReq) {
        if (data == null) return false;
        String path = data.getStringExtra("jpegPath");
        if (path == null) {
            byte[] jpeg = data.getByteArrayExtra("jpeg");
            if (jpeg == null) return false;
            path = JpegPass.save(getCacheDir(), jpeg);
            if (path == null) return false;
        }
        Intent scan = new Intent(this, ScanActivity.class);
        scan.putExtra("jpegPath", path);
        startActivityForResult(scan, scanReq);
        return true;
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (res != RESULT_OK) return;
        try {
            if (req == REQ_PHOTO) {
                byte[] jpeg = readJpegResult(data);
                if (jpeg == null) return;
                android.graphics.Bitmap bmp = android.graphics.BitmapFactory.decodeByteArray(jpeg, 0, jpeg.length);
                if (bmp == null) { toast(Lang.t(192)); return; }
                String name = app.attachments().saveBitmap(bmp, app.getSession().password(), "account");
                newAttachments.add(name);
                rebuildPhotos();
            } else if (req == REQ_GALLERY && data != null && data.getData() != null) {
                Uri uri = data.getData();
                String name = app.attachments().saveFromUri(uri, app.getSession().password(), "account");
                newAttachments.add(name);
                rebuildPhotos();
            } else if (req == REQ_SCAN_CAPTURE) {
                forwardToScan(data, REQ_SCAN_PICK);
            } else if (req == REQ_SCAN_PICK) {
                byte[] jpeg = readJpegResult(data);
                if (jpeg == null && data != null && data.getData() != null) {
                    Intent scan = new Intent(this, ScanActivity.class);
                    scan.putExtra("uri", data.getData().toString());
                    startActivityForResult(scan, REQ_SCAN_PICK);
                    return;
                }
                if (jpeg == null) return;
                android.graphics.Bitmap bmp = android.graphics.BitmapFactory.decodeByteArray(jpeg, 0, jpeg.length);
                if (bmp == null) { toast(Lang.t(193)); return; }
                String name = app.attachments().saveBitmap(bmp, app.getSession().password(), "account");
                newAttachments.add(name);
                rebuildPhotos();
                toast(Lang.t(194));
            } else if (req == REQ_QR_CAMERA) {
                String qr = data == null ? null : data.getStringExtra("qr");
                if (qr == null) { toast(Lang.t(195)); return; }
                fillScanTarget(qr);
            } else if (req == REQ_QR_IMAGE && data != null && data.getData() != null) {
                toast(Lang.t(196));
                QrImages.decodeQrAsync(this, data.getData(),
                        new android.os.Handler(android.os.Looper.getMainLooper()), text -> {
                            if (text == null) { toast(Lang.t(197)); return; }
                            fillScanTarget(text);
                        });
            } else if (req == REQ_OTP_CAMERA) {
                applyOtpUri(Totp.fromUri(data == null ? null : data.getStringExtra("qr")));
            } else if (req == REQ_OTP_IMAGE && data != null && data.getData() != null) {
                toast(Lang.t(196));
                QrImages.decodeQrAsync(this, data.getData(),
                        new android.os.Handler(android.os.Looper.getMainLooper()),
                        text -> applyOtpUri(Totp.fromUri(text)));
            } else if (req == REQ_RECOVERY_CAMERA) {
                byte[] jpeg = readJpegResult(data);
                if (jpeg == null) return;
                addRecoveryBitmap(android.graphics.BitmapFactory.decodeByteArray(jpeg, 0, jpeg.length), Lang.t(198));
            } else if (req == REQ_RECOVERY_GALLERY && data != null && data.getData() != null) {
                Uri uri = data.getData();
                OtpEntry target = liveRecoveryOtp();
                if (target == null) { toast(Lang.t(141)); return; }
                String name = app.attachments().saveFromUri(uri, app.getSession().password(), "recovery");
                if (name == null || !target.addRecoveryImage(name)) { toast(Lang.t(142)); return; }
                target.updatedAt = System.currentTimeMillis();
                recoveryDirty = true;
                persistOtpRecovery(false);
                rebuildOtpSection();
                scrollToOtp();
                toast(Lang.t(199));
            } else if (req == REQ_RECOVERY_SCAN_CAPTURE) {
                forwardToScan(data, REQ_RECOVERY_SCAN_PICK);
            } else if (req == REQ_RECOVERY_SCAN_PICK) {
                byte[] jpeg = readJpegResult(data);
                if (jpeg == null && data != null && data.getData() != null) {
                    Intent scan = new Intent(this, ScanActivity.class);
                    scan.putExtra("uri", data.getData().toString());
                    startActivityForResult(scan, REQ_RECOVERY_SCAN_PICK);
                    return;
                }
                if (jpeg == null) return;
                addRecoveryBitmap(android.graphics.BitmapFactory.decodeByteArray(jpeg, 0, jpeg.length), Lang.t(200));
            }
        } catch (Exception e) {
            toast(Lang.t(201) + e.getMessage());
        }
    }

    private void generatePassword() {
        final int[] len = {20};
        final boolean[] lower = {true}, upper = {true}, digits = {true}, symbols = {true};
        android.widget.SeekBar bar = new android.widget.SeekBar(this);
        bar.setMax(56); // 8..64
        bar.setProgress(len[0] - 8);
        LinearLayout box = Ui.column(this);
        int p = Ui.dp(this, 20);
        box.setPadding(p, Ui.dp(this, 8), p, Ui.dp(this, 8));
        final TextView lenLabel = Ui.text(this, Lang.t(202) + len[0], 14, Ui.text(this), true);
        box.addView(lenLabel);
        box.addView(bar);
        final android.widget.Switch s1 = miniSwitch(Lang.t(203), lower[0]);
        final android.widget.Switch s2 = miniSwitch(Lang.t(204), upper[0]);
        final android.widget.Switch s3 = miniSwitch(Lang.t(205), digits[0]);
        final android.widget.Switch s4 = miniSwitch(Lang.t(206), symbols[0]);
        box.addView(s1); box.addView(s2); box.addView(s3); box.addView(s4);
        final TextView preview = Ui.text(this, "", 14, Ui.primary(this), false);
        preview.setTypeface(android.graphics.Typeface.MONOSPACE);
        preview.setTextIsSelectable(true);
        preview.setPadding(0, Ui.dp(this, 10), 0, 0);
        box.addView(preview);
        bar.setOnSeekBarChangeListener(new SimpleSeekBarListener(new PwGenProgress(len, lenLabel)));
        android.app.AlertDialog d = new android.app.AlertDialog.Builder(this)
                .setTitle(Lang.t(207)).setView(box)
                .setPositiveButton(Lang.t(208), null)
                .setNegativeButton(Lang.t(164), null).create();
        d.setOnShowListener(x -> d.getButton(android.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            lower[0] = s1.isChecked(); upper[0] = s2.isChecked();
            digits[0] = s3.isChecked(); symbols[0] = s4.isChecked();
            if (!lower[0] && !upper[0] && !digits[0] && !symbols[0]) { toast(Lang.t(209)); return; }
            String g = PasswordGen.generate(len[0], lower[0], upper[0], digits[0], symbols[0]);
            preview.setText(g);
            password.setText(g);
            updateStrength();
            d.dismiss();
            toast(Lang.t(210));
        }));
        d.show();
        Dialogs.paint(d, false);
    }

    private android.widget.Switch miniSwitch(String label, boolean checked) {
        android.widget.Switch s = new android.widget.Switch(this);
        s.setText(label);
        s.setTextColor(Ui.text(this));
        s.setTextSize(13);
        s.setChecked(checked);
        s.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 4));
        return s;
    }

    void updateStrength() {
        if (strength == null) return;
        String pw = password.getText().toString();
        if (pw.isEmpty()) { strength.setText(""); return; }
        int s = PasswordGen.strength(pw);
        strength.setText(Lang.t(211) + PasswordGen.strengthLabel(s) + "（" + pw.length() + Lang.t(212));
        strength.setTextColor(s <= 1 ? Ui.danger(this) : s == 2 ? Ui.text2(this) : Ui.success(this));
    }

    private void save() {
        Ui.hideKeyboard(this);
        AccountEntry a = draft;
        if (id != null) {
            AccountEntry live = app.getSession().findAccount(id);
            if (live == null) {
                draftClosed = true;
                app.drafts().clearAll();
                toast(Lang.t(91));
                finish();
                return;
            }
            a = live;
        }
        String t = title.getText().toString().trim();
        if (t.isEmpty() && username.getText().toString().trim().isEmpty()) {
            toast(Lang.t(213));
            return;
        }
        validateAndSave(a);
    }

    /** Format warnings, not hard blocks: a vault must still accept plain
     * usernames, phone numbers and unusual links, so a suspicious value only
     * asks once before saving. */
    private void validateAndSave(final AccountEntry a) {
        String rawUrl = url.getText().toString().trim();
        String normUrl = FieldValidate.normalizeUrl(rawUrl);
        if (!normUrl.equals(rawUrl)) {
            url.setText(normUrl);
        }
        if (!normUrl.isEmpty() && !FieldValidate.isValidWebUrl(normUrl)) {
            Dialogs.confirm(this, Lang.t(214),
                    "「" + shortForDialog(normUrl) + Lang.t(215),
                    Lang.t(216), Lang.t(217), false, () -> checkUsernameAndSave(a));
            return;
        }
        checkUsernameAndSave(a);
    }

    private void checkUsernameAndSave(final AccountEntry a) {
        String u = username.getText().toString().trim();
        if (FieldValidate.looksLikeEmail(u) && !FieldValidate.isValidEmail(u)) {
            Dialogs.confirm(this, Lang.t(218),
                    "「" + shortForDialog(u) + Lang.t(219),
                    Lang.t(216), Lang.t(217), false, () -> doSave(a));
            return;
        }
        doSave(a);
    }

    private static String shortForDialog(String s) {
        if (s == null) return "";
        return s.length() > 60 ? s.substring(0, 60) + "…" : s;
    }

    private void fillFromViews(AccountEntry a) {
        String t = title.getText().toString().trim();
        a.title = com.vaultbook.app.core.Json.clean(t, 120);
        a.username = com.vaultbook.app.core.Json.clean(username.getText().toString(), 200);
        a.password = password.getText().toString();
        a.url = com.vaultbook.app.core.Json.clean(url.getText().toString(), 500);
        a.group = com.vaultbook.app.core.Json.clean(group.getText().toString(), 60);
        a.note = com.vaultbook.app.core.Json.cleanMultiline(note.getText().toString(), 4000);

        a.fields = new ArrayList<>();
        for (int i = 0; i < fieldsContainer.getChildCount(); i++) {
            View rowView = fieldsContainer.getChildAt(i);
            Object tag = rowView.getTag();
            if (!(tag instanceof Object[])) continue;
            Object[] parts = (Object[]) tag;
            EditText l = (EditText) parts[0];
            EditText v = (EditText) parts[1];
            boolean secret = parts.length > 2 && (Boolean) parts[2];
            String label = l.getText().toString().trim();
            String value = v.getText().toString();
            if (label.isEmpty() && value.isEmpty()) continue;
            if (label.isEmpty()) label = Lang.t(220) + (a.fields.size() + 1);
            a.fields.add(new ExtraField(com.vaultbook.app.core.Json.clean(label, 80),
                    value, secret, false));
        }

        a.attachments = allAttachments();

        a.updatedAt = System.currentTimeMillis();
    }

    private void doSave(AccountEntry a) {
        fillFromViews(a);
        persistOtpRecovery(false);
        if (!applyOtpChanges(a)) return;
        if (id == null) {
            a.createdAt = a.updatedAt;
            app.getSession().vaultDoc().accounts.add(a);
        }
        try {
            app.store.save(app.getSession().password(), app.getSession().vaultDoc());
        } catch (Exception e) {
            toast(Lang.t(221) + e.getMessage());
            return;
        }
        // Only now is it safe to unlink photos the user removed.
        for (String name : removedAttachments) {
            if (!a.attachments.contains(name)) app.attachments().delete(name);
        }
        for (String name : newAttachments) {
            if (!a.attachments.contains(name)) app.attachments().delete(name);
        }
        app.requestReSync(4000);
        draftClosed = true;
        app.drafts().clearAll();
        toast(Lang.t(222));
        finish();
    }

    /** A newly entered/scanned secret is written to the vault at once (as a
     * standalone authenticator) so leaving the editor without saving the
     * account can never lose it; saving the account then links it. */
    private void persistNewOtp(OtpEntry e) {
        long now = System.currentTimeMillis();
        if (e.name == null || e.name.isEmpty()) e.name = e.issuer;
        e.createdAt = now;
        e.updatedAt = now;
        com.vaultbook.app.core.VaultDoc doc = app.getSession().vaultDoc();
        OtpEntry live = doc.findOtp(e.id);
        if (live == null) { doc.otpEntries.add(e); live = e; }
        try {
            app.store.save(app.getSession().password(), doc);
            app.requestReSync(4000);
        } catch (Exception ex) {
            toast(Lang.t(223) + ex.getMessage());
        }
        String oldId = draft.otpId == null ? "" : draft.otpId;
        boolean replacing = !oldId.isEmpty() && !oldId.equals(live.id);
        existingOtp = live;
        pendingOtp = null;
        confirmedMoveOtp = false;
        confirmedReplaceOtp = replacing;
        recoveryPanelOpen = false;
        recoveryAutoOpened = false;
        if (!replacing) {
            pendingUnlinkOtp = false;
            pendingDeleteOtp = null;
        }
    }

    private boolean hasUnsavedOtpChange() {
        if (pendingOtp != null || pendingDeleteOtp != null || pendingUnlinkOtp
                || confirmedMoveOtp || confirmedReplaceOtp) return true;
        String linkedId = existingOtp == null ? "" : existingOtp.id;
        String savedId = draft.otpId == null ? "" : draft.otpId;
        return !linkedId.equals(savedId);
    }

    /** Creates the pending authenticator or links an existing one, then drops a
     * removed one. Returns false when the link conflict could not be resolved;
     * the caller must not save the account in that case. */
    private boolean applyOtpChanges(AccountEntry a) {
        long now = System.currentTimeMillis();
        com.vaultbook.app.core.VaultDoc doc = app.getSession().vaultDoc();
        if (existingOtp != null) {
            int status;
            if (confirmedMoveOtp) status = doc.moveOtp(a, existingOtp, now);
            else if (confirmedReplaceOtp) status = doc.replaceOtp(a, existingOtp, now);
            else status = doc.tryLinkOtp(a, existingOtp, now);
            if (status != com.vaultbook.app.core.VaultDoc.LINK_OK) {
                toast(linkError(status));
                return false;
            }
            if (pendingDeleteOtp != null && !pendingDeleteOtp.id.equals(existingOtp.id)) {
                OtpEntry old = doc.findOtp(pendingDeleteOtp.id);
                if (old != null) {
                    old.deletedAt = now;
                    old.updatedAt = now;
                }
            }
        } else if (pendingOtp != null) {
            OtpEntry livePending = doc.findOtp(pendingOtp.id);
            if (livePending != null && !livePending.isDeleted()) {
                int status = doc.tryLinkOtp(a, livePending, now);
                if (status != com.vaultbook.app.core.VaultDoc.LINK_OK) { toast(linkError(status)); return false; }
                return true;
            }
            OtpEntry e = pendingOtp.copy();
            if (e.name.isEmpty()) e.name = e.issuer;
            if (e.name.isEmpty()) e.name = a.displayTitle();
            e.createdAt = now;
            e.updatedAt = now;
            doc.otpEntries.add(e);
            int status = doc.tryLinkOtp(a, e, now);
            if (status != com.vaultbook.app.core.VaultDoc.LINK_OK) { toast(linkError(status)); return false; }
        } else if (pendingDeleteOtp != null || pendingUnlinkOtp) {
            a.otpId = "";
            OtpEntry live = pendingDeleteOtp == null ? null : doc.findOtp(pendingDeleteOtp.id);
            if (live != null) {
                live.deletedAt = now;
                live.updatedAt = now;
            }
        }
        return true;
    }

    private static String linkError(int status) {
        if (status == com.vaultbook.app.core.VaultDoc.LINK_ERR_OTP_OWNED) return Lang.t(224);
        if (status == com.vaultbook.app.core.VaultDoc.LINK_ERR_ACCOUNT_HAS_OTP) return Lang.t(225);
        return Lang.t(226);
    }

    @Override public void onBackPressed() {
        persistOtpRecovery(false);
        String t = title == null ? "" : title.getText().toString().trim();
        if (hasUnsavedOtpChange()) {
            Dialogs.confirm(this, Lang.t(227), Lang.t(228), Lang.t(229), true, () -> {
                draftClosed = true;
                app.drafts().clearAll();
                finish();
            });
        } else if (id == null && !t.isEmpty()) {
            Dialogs.confirm(this, Lang.t(230), Lang.t(231), Lang.t(232), true, () -> {
                draftClosed = true;
                app.drafts().clearAll();
                finish();
            });
        } else super.onBackPressed();
    }
}
