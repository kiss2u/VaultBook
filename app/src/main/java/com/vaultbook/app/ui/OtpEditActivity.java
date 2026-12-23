package com.vaultbook.app.ui;

import android.content.Intent;
import com.vaultbook.app.core.Lang;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.vaultbook.app.R;
import com.vaultbook.app.core.AccountEntry;
import com.vaultbook.app.core.Base32;
import com.vaultbook.app.core.DraftStash;
import com.vaultbook.app.core.FormDraft;
import com.vaultbook.app.core.OtpEntry;
import com.vaultbook.app.core.Totp;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class OtpEditActivity extends BaseActivity implements DraftStash.Source {
    private static final int REQ_SCAN_IMAGE = 120;
    private static final int REQ_PHOTO = 121;
    private static final int REQ_GALLERY = 122;
    private static final int REQ_RECOVERY_SCAN_CAPTURE = 123;
    private static final int REQ_RECOVERY_SCAN = 124;
    private static final int REQ_OTP_CAMERA = 125;
    private static final int REQ_SECRET_QR_CAMERA = 126;
    private static final int REQ_SECRET_QR_IMAGE = 127;
    private static final int REQ_NOTE_QR_CAMERA = 128;
    private static final int REQ_NOTE_QR_IMAGE = 129;
    private static final int REQ_CODES_QR_CAMERA = 130;
    private static final int REQ_CODES_QR_IMAGE = 131;

    private String id;
    private OtpEntry draft;
    private Map<String, String> restoredFields;
    private boolean draftClosed;
    private EditText issuer, name, secret, group, note, recoveryNote;
    private EditText recoveryCodesInput;
    private TextView preview;
    private TextView algoView, periodView, digitsView;
    private TextView codeCount;
    private LinearLayout recoveryPhotos;
    private int period = 30;
    private int digits = 6;
    private String algorithm = "SHA1";
    private final List<String> stagedImages = new ArrayList<>();
    /** Existing recovery photos removed by the user; deleted only after a successful save. */
    private final List<String> removedImages = new ArrayList<>();

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        id = getIntent().getStringExtra("id");
        if (restoreDraft()) return;
        if (id != null) {
            OtpEntry e = app.getSession().findOtp(id);
            if (e != null) draft = e.copy();
            else { draft = new OtpEntry(); id = null; }
        } else draft = new OtpEntry();
        String prefill = getIntent().getStringExtra("prefill_uri");
        if (prefill != null) {
            OtpEntry e = Totp.fromUri(prefill);
            if (e != null) draft = e;
        }
        period = draft.period;
        digits = draft.digits;
        algorithm = draft.algorithm;
        build();
        if (getIntent().getBooleanExtra("open_scan", false)) scanWithCamera();
    }

    /** Applies a draft stashed by auto-lock. Returns true when onCreate must stop. */
    private boolean restoreDraft() {
        if (!getIntent().getBooleanExtra("restore_draft", false)) return false;
        FormDraft saved = app.drafts().peek();
        if (saved == null || !saved.matches(FormDraft.FORM_OTP, id)) {
            app.drafts().clearAll();
            return false;
        }
        if (id != null && app.getSession().findOtp(id) == null) {
            app.drafts().clearAll();
            toast(Lang.t(379));
            finish();
            return true;
        }
        draft = saved.otpEntry();
        if (id != null) draft.id = id;
        draft.recoveryImages.removeAll(saved.stagedAttachments);
        restoredFields = saved.fields;
        stagedImages.clear();
        stagedImages.addAll(saved.stagedAttachments);
        removedImages.clear();
        removedImages.addAll(saved.removedAttachments);
        app.drafts().take(FormDraft.FORM_OTP, id);
        return false;
    }

    @Override public FormDraft captureDraft() {
        if (draftClosed || draft == null || issuer == null || recoveryCodesInput == null) return null;
        Map<String, String> fields = new LinkedHashMap<>();
        fields.put("issuer", issuer.getText().toString());
        fields.put("name", name.getText().toString());
        fields.put("secret", secret.getText().toString());
        fields.put("group", group.getText().toString());
        fields.put("note", note.getText().toString());
        fields.put("recoveryCodes", recoveryCodesInput.getText().toString());
        fields.put("recoveryNote", recoveryNote.getText().toString());
        return new FormDraft(FormDraft.FORM_OTP, id, collect().toJson(), fields,
                new ArrayList<Map<String, Object>>(), stagedImages, removedImages, true);
    }

    @Override public boolean isAlive() { return !isDestroyed(); }

    @Override protected void onResume() {
        super.onResume();
        if (app != null) app.drafts().setActive(this);
    }

    @Override protected void onPause() {
        if (app != null) {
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

    private void build() {
        LinearLayout page = Ui.column(this);
        LinearLayout bar = Ui.row(this);
        bar.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 16), Ui.dp(this, 6));
        TextView back = Ui.iconButton(this, R.drawable.ic_back);
        back.setOnClickListener(v -> finish());
        bar.addView(back);
        bar.addView(topTitle(id == null ? Lang.t(372) : Lang.t(380)));
        TextView save = Ui.text(this, Lang.t(94), 15, Ui.primary(this), true);
        save.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 10));
        save.setOnClickListener(v -> save());
        bar.addView(save);
        page.addView(bar);

        LinearLayout form = Ui.column(this);
        form.setPadding(Ui.dp(this, 20), 0, Ui.dp(this, 20), Ui.dp(this, 24));

        // scan / paste
        LinearLayout scanRow = Ui.row(this);
        TextView pasteBtn = Ui.ghostButton(this, Lang.t(381));
        pasteBtn.setLayoutParams(Ui.lp(0, Ui.dp(this, 46), 1f));
        pasteBtn.setOnClickListener(v -> pasteFromClipboard());
        scanRow.addView(pasteBtn);
        TextView camBtn = Ui.ghostButton(this, Lang.t(248));
        LinearLayout.LayoutParams clp = Ui.lp(0, Ui.dp(this, 46), 1f);
        clp.leftMargin = Ui.dp(this, 10);
        camBtn.setLayoutParams(clp);
        camBtn.setOnClickListener(v -> scanWithCamera());
        scanRow.addView(camBtn);
        TextView scanBtn = Ui.ghostButton(this, Lang.t(133));
        LinearLayout.LayoutParams slp = Ui.lp(0, Ui.dp(this, 46), 1f);
        slp.leftMargin = Ui.dp(this, 10);
        scanBtn.setLayoutParams(slp);
        scanBtn.setOnClickListener(v -> pickImage(REQ_SCAN_IMAGE));
        scanRow.addView(scanBtn);
        form.addView(scanRow);
        form.addView(Ui.space(this, 6));
        TextView scanHint = Ui.caption(this, Lang.t(382));
        form.addView(scanHint);

        AccountEntry otpOwner = id == null ? null : app.getSession().vaultDoc().accountForOtp(id);
        if (otpOwner != null) {
            LinearLayout linked = Ui.row(this);
            linked.setBackground(Ui.stroked(this, Ui.surface(this), Ui.divider(this), 12, 1));
            linked.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 10));
            TextView lt = Ui.text(this, Lang.t(322) + otpOwner.displayTitle(), 13, Ui.primary(this), true);
            lt.setLayoutParams(Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            linked.addView(lt);
            TextView open = Ui.text(this, Lang.t(383), 12, Ui.primary(this), false);
            open.setPadding(Ui.dp(this, 8), 0, 0, 0);
            linked.setOnClickListener(v -> {
                Intent i = new Intent(this, AccountEditActivity.class);
                i.putExtra("id", otpOwner.id);
                startActivity(i);
            });
            open.setOnClickListener(v -> {
                Intent i = new Intent(this, AccountEditActivity.class);
                i.putExtra("id", otpOwner.id);
                startActivity(i);
            });
            linked.addView(open);
            form.addView(linked);
            form.addView(Ui.space(this, 8));
        }

        form.addView(Ui.label(this, Lang.t(384)));
        issuer = Ui.input(this, Lang.t(385));
        issuer.setText(field("issuer", draft.issuer));
        form.addView(issuer);

        form.addView(Ui.label(this, Lang.t(386)));
        name = Ui.input(this, Lang.t(387));
        name.setText(field("name", draft.name));
        form.addView(name);

        form.addView(Ui.label(this, Lang.t(388)));
        LinearLayout secretRow = Ui.row(this);
        secret = Ui.input(this, Lang.t(389));
        secret.setTypeface(Typeface.MONOSPACE);
        secret.setText(field("secret", Base32.pretty(draft.secret)));
        secret.addTextChangedListener(new SimpleTextWatcher(new OtpUpdater(this, true)));
        secret.setLayoutParams(Ui.lp(0, Ui.dp(this, 50), 1f));
        secretRow.addView(secret);
        TextView secretScan = Ui.iconButton(this, R.drawable.ic_qr);
        secretScan.setOnClickListener(v -> showSecretQrSheet());
        secretRow.addView(secretScan);
        form.addView(secretRow);
        form.addView(Ui.space(this, 6));
        TextView pasteSecret = Ui.text(this, Lang.t(390), 12, Ui.primary(this), false);
        pasteSecret.setPadding(Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4));
        pasteSecret.setOnClickListener(v -> {
            android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            if (cm != null && cm.hasPrimaryClip() && cm.getPrimaryClip() != null) {
                String s = String.valueOf(cm.getPrimaryClip().getItemAt(0).coerceToText(this)).trim();
                OtpEntry e = Totp.fromUri(s);
                if (e != null) { applyParsed(e); return; }
                secret.setText(Base32.pretty(s));
            }
        });
        form.addView(pasteSecret);

        form.addView(Ui.label(this, Lang.t(101)));
        group = Ui.input(this, Lang.t(391));
        group.setText(field("group", draft.group));
        form.addView(group);

        form.addView(Ui.label(this, Lang.t(103)));
        LinearLayout noteRow = Ui.row(this);
        note = Ui.multiline(this, Lang.t(392));
        note.setText(field("note", draft.note));
        note.setLayoutParams(Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        noteRow.addView(note);
        TextView noteScan = Ui.iconButton(this, R.drawable.ic_qr);
        noteScan.setOnClickListener(v -> showNoteQrSheet());
        noteRow.addView(noteScan);
        form.addView(noteRow);

        form.addView(Ui.label(this, Lang.t(393)));
        LinearLayout advanced = Ui.row(this);
        algoView = chip(Lang.t(150) + algorithm, () -> {
            String[] opts = {"SHA1", "SHA256", "SHA512"};
            String[] labels = {Lang.t(148), "SHA256", "SHA512"};
            Dialogs.sheet(this, Lang.t(149), labels, -1, idx -> {
                algorithm = opts[Integer.parseInt(idx)];
                algoView.setText(Lang.t(150) + algorithm);
                updatePreview();
            });
        });
        advanced.addView(algoView);
        periodView = chip(Lang.t(156) + period + "s", () -> {
            String[] labels = {Lang.t(152), Lang.t(153), Lang.t(154)};
            int[] vals = {30, 60, 15};
            Dialogs.sheet(this, Lang.t(155), labels, -1, idx -> {
                period = vals[Integer.parseInt(idx)];
                periodView.setText(Lang.t(156) + period + "s");
                updatePreview();
            });
        });
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, Ui.dp(this, 36));
        plp.leftMargin = Ui.dp(this, 8);
        periodView.setLayoutParams(plp);
        advanced.addView(periodView);
        digitsView = chip(Lang.t(161) + digits, () -> {
            String[] labels = {Lang.t(158), Lang.t(159)};
            int[] vals = {6, 8};
            Dialogs.sheet(this, Lang.t(160), labels, -1, idx -> {
                digits = vals[Integer.parseInt(idx)];
                digitsView.setText(Lang.t(161) + digits);
                updatePreview();
            });
        });
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, Ui.dp(this, 36));
        dlp.leftMargin = Ui.dp(this, 8);
        digitsView.setLayoutParams(dlp);
        advanced.addView(digitsView);
        form.addView(advanced);

        form.addView(Ui.label(this, Lang.t(394)));
        preview = Ui.text(this, "------", 28, Ui.primary(this), true);
        preview.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        preview.setLetterSpacing(0.12f);
        preview.setGravity(Gravity.CENTER);
        preview.setPadding(0, Ui.dp(this, 14), 0, Ui.dp(this, 14));
        preview.setBackground(Ui.rounded(this, Ui.surfaceHigh(this), 14));
        form.addView(preview);

        // ---------- recovery key ----------
        form.addView(Ui.space(this, 12));
        TextView recoveryTitle = Ui.text(this, Lang.t(395), 16, Ui.text(this), true);
        form.addView(recoveryTitle);
        TextView recoveryHint = Ui.caption(this,
                Lang.t(396));
        recoveryHint.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 6));
        form.addView(recoveryHint);

        codeCount = Ui.caption(this, "");
        form.addView(codeCount);
        LinearLayout codesRow = Ui.row(this);
        recoveryCodesInput = Ui.multiline(this, Lang.t(397));
        recoveryCodesInput.setText(field("recoveryCodes", draft.recoveryCodesText()));
        recoveryCodesInput.setMinLines(4);
        recoveryCodesInput.setMinHeight(Ui.dp(this, 96));
        recoveryCodesInput.setGravity(Gravity.TOP | Gravity.START);
        LinearLayout.LayoutParams rcLp = Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        rcLp.topMargin = Ui.dp(this, 6);
        recoveryCodesInput.setLayoutParams(rcLp);
        codesRow.addView(recoveryCodesInput);
        TextView codesScan = Ui.iconButton(this, R.drawable.ic_qr);
        codesScan.setOnClickListener(v -> showCodesQrSheet());
        codesRow.addView(codesScan);
        form.addView(codesRow);
        recoveryCodesInput.addTextChangedListener(new SimpleTextWatcher(new OtpUpdater(this, false)));

        form.addView(Ui.label(this, Lang.t(365)));
        recoveryNote = Ui.input(this, Lang.t(398));
        recoveryNote.setText(field("recoveryNote", draft.recoveryNote));
        form.addView(recoveryNote);

        form.addView(Ui.label(this, Lang.t(399)));
        LinearLayout photoRow = Ui.row(this);
        TextView shot = Ui.ghostButton(this, Lang.t(400));
        shot.setLayoutParams(Ui.lp(0, Ui.dp(this, 44), 1f));
        shot.setOnClickListener(v -> Dialogs.sheet(this, Lang.t(401), new String[]{
                Lang.t(402), Lang.t(403), Lang.t(404), Lang.t(114)}, -1, idx -> {
            int i = Integer.parseInt(idx);
            if (i == 0) startActivityForResult(new Intent(this, CameraActivity.class), REQ_RECOVERY_SCAN_CAPTURE);
            else if (i == 1) takeRecoveryPhoto();
            else if (i == 2) pickImage(REQ_GALLERY);
            else scanFromGallery();
        }));
        photoRow.addView(shot);
        TextView gallery = Ui.ghostButton(this, Lang.t(405));
        LinearLayout.LayoutParams glp = Ui.lp(0, Ui.dp(this, 44), 1f);
        glp.leftMargin = Ui.dp(this, 10);
        gallery.setLayoutParams(glp);
        gallery.setOnClickListener(v -> pickImage(REQ_GALLERY));
        photoRow.addView(gallery);
        form.addView(photoRow);
        recoveryPhotos = Ui.column(this);
        recoveryPhotos.setPadding(0, Ui.dp(this, 6), 0, 0);
        form.addView(recoveryPhotos);
        rebuildRecoveryPhotos();

        form.addView(Ui.space(this, 20));
        TextView saveBtn = Ui.primaryButton(this, Lang.t(406));
        saveBtn.setOnClickListener(v -> save());
        form.addView(saveBtn);

        page.addView(Ui.scroll(this, form));
        setBody(page);
        updatePreview();
        updateCodeCount();
    }

    private TextView chip(String text, Runnable onClick) {
        TextView t = Ui.text(this, text, 12, Ui.text(this), false);
        t.setGravity(Gravity.CENTER);
        t.setPadding(Ui.dp(this, 12), 0, Ui.dp(this, 12), 0);
        t.setBackground(Ui.ripple(this, Ui.stroked(this, Ui.surfaceHigh(this), Ui.divider(this), 18, 1)));
        t.setOnClickListener(v -> onClick.run());
        t.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, Ui.dp(this, 36)));
        return t;
    }

    void updateCodeCount() {
        if (codeCount == null) return;
        int n = recoveryCodesInput.getText().toString().split("\\r?\\n").length;
        if (recoveryCodesInput.getText().toString().trim().isEmpty()) n = 0;
        codeCount.setText(n == 0 ? Lang.t(407) : Lang.t(126) + n + Lang.t(408));
        codeCount.setTextColor(n == 0 ? Ui.text2(this) : Ui.success(this));
    }

    private void rebuildRecoveryPhotos() {
        if (recoveryPhotos == null) return;
        recoveryPhotos.removeAllViews();
        List<String> all = new ArrayList<>(draft.recoveryImages);
        all.addAll(stagedImages);
        if (all.isEmpty()) {
            recoveryPhotos.addView(Ui.caption(this, Lang.t(409)));
            return;
        }
        for (String name : all) recoveryPhotos.addView(photoRowView(name));
    }

    private View photoRowView(String name) {
        LinearLayout row = Ui.row(this);
        row.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 4));
        ImageView iv = new ImageView(this);
        Bitmap bmp = app.attachments().load(name, app.getSession().password());
        if (bmp != null) iv.setImageBitmap(bmp);
        else iv.setImageResource(R.drawable.ic_shield);
        iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        iv.setBackground(Ui.rounded(this, Ui.surfaceHigh(this), 10));
        iv.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(this, 68), Ui.dp(this, 68)));
        iv.setOnClickListener(v -> previewPhoto(name));
        row.addView(iv);
        TextView label = Ui.text(this, Lang.t(401), 13, Ui.text2(this), false);
        label.setLayoutParams(Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        label.setPadding(Ui.dp(this, 12), 0, 0, 0);
        row.addView(label);
        TextView del = Ui.iconButton(this, R.drawable.ic_close);
        del.setOnClickListener(v -> {
            if (draft.recoveryImages.remove(name)) {
                if (!stagedImages.remove(name)) removedImages.add(name);
            } else {
                stagedImages.remove(name);
            }
            rebuildRecoveryPhotos();
        });
        row.addView(del);
        return row;
    }

    private void previewPhoto(String name) {
        Bitmap bmp = app.attachments().load(name, app.getSession().password());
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
        close.setOnClickListener(v -> { if (previewDialog != null) previewDialog.dismiss(); });
        wrap.addView(close);
        previewDialog = sheetDialog(wrap);
    }

    private android.app.AlertDialog previewDialog;

    private android.app.AlertDialog sheetDialog(View content) {
        android.widget.FrameLayout wrap = new android.widget.FrameLayout(this);
        wrap.setBackground(Ui.roundedTop(this, 26));
        wrap.addView(content);
        android.app.AlertDialog d = new android.app.AlertDialog.Builder(this).setView(wrap).create();
        d.show();
        android.view.Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
            w.setGravity(Gravity.BOTTOM);
            w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            android.view.WindowManager.LayoutParams lp = w.getAttributes();
            lp.dimAmount = 0.6f;
            w.setAttributes(lp);
        }
        return d;
    }

    private void takeRecoveryPhoto() {
        Intent i = new Intent(this, CameraActivity.class);
        startActivityForResult(i, REQ_PHOTO);
    }

    private void scanFromGallery() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("image/*");
        startActivityForResult(i, REQ_RECOVERY_SCAN);
    }

    private void saveRecoveryBitmap(android.graphics.Bitmap bmp, String why) {
        try {
            String name = app.attachments().saveBitmap(bmp, app.getSession().password(), "recovery");
            stagedImages.add(name);
            rebuildRecoveryPhotos();
            toast(why);
        } catch (Exception e) {
            toast(Lang.t(201) + e.getMessage());
        }
    }

    private void scanWithCamera() {
        Intent i = new Intent(this, CameraActivity.class);
        i.putExtra("qrOnly", true);
        startActivityForResult(i, REQ_OTP_CAMERA);
    }

    private void pickImage(int req) {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("image/*");
        startActivityForResult(i, req);
    }

    /** QR button next to the secret field: same camera / picture flow as the account form. */
    private void showSecretQrSheet() {
        Dialogs.sheet(this, Lang.t(190), new String[]{Lang.t(132), Lang.t(133)}, -1, idx -> {
            int i = Integer.parseInt(idx);
            if (i == 0) scanSecretCamera();
            else scanSecretImage();
        });
    }

    private void scanSecretCamera() {
        Intent i = new Intent(this, CameraActivity.class);
        i.putExtra("qrOnly", true);
        startActivityForResult(i, REQ_SECRET_QR_CAMERA);
    }

    private void scanSecretImage() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("image/*");
        startActivityForResult(i, REQ_SECRET_QR_IMAGE);
    }

    /** otpauth 链接填全表；不是 otpauth 就当纯密钥填入密钥栏。 */
    private void fillSecretFromQr(String text) {
        if (text == null) return;
        if (maybeImportUri(text)) return;
        secret.setText(Base32.pretty(text));
        toast(Lang.t(191));
    }

    /** QR button next to the note field: same camera / picture flow as the secret field. */
    private void showNoteQrSheet() {
        Dialogs.sheet(this, Lang.t(190), new String[]{Lang.t(132), Lang.t(133)}, -1, idx -> {
            int i = Integer.parseInt(idx);
            if (i == 0) scanNoteCamera();
            else scanNoteImage();
        });
    }

    private void scanNoteCamera() {
        Intent i = new Intent(this, CameraActivity.class);
        i.putExtra("qrOnly", true);
        startActivityForResult(i, REQ_NOTE_QR_CAMERA);
    }

    private void scanNoteImage() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("image/*");
        startActivityForResult(i, REQ_NOTE_QR_IMAGE);
    }

    /** 扫到的文本原样填入备注（非空则换行追加）；otpauth 链接不解析。 */
    private void fillNoteFromQr(String text) {
        if (text == null) return;
        String cur = note.getText().toString();
        String v = cur.isEmpty() ? text : cur + "\n" + text;
        note.setText(v);
        note.setSelection(v.length());
        toast(Lang.t(191));
    }

    /** QR button next to the backup-codes field: same camera / picture flow as the secret field. */
    private void showCodesQrSheet() {
        Dialogs.sheet(this, Lang.t(190), new String[]{Lang.t(132), Lang.t(133)}, -1, idx -> {
            int i = Integer.parseInt(idx);
            if (i == 0) scanCodesCamera();
            else scanCodesImage();
        });
    }

    private void scanCodesCamera() {
        Intent i = new Intent(this, CameraActivity.class);
        i.putExtra("qrOnly", true);
        startActivityForResult(i, REQ_CODES_QR_CAMERA);
    }

    private void scanCodesImage() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("image/*");
        startActivityForResult(i, REQ_CODES_QR_IMAGE);
    }

    /** 扫到的文本原样替换备用码（otpauth 链接不解析；多行即多个码）。 */
    private void fillCodesFromQr(String text) {
        if (text == null) return;
        recoveryCodesInput.setText(text);
        recoveryCodesInput.setSelection(text.length());
        updateCodeCount();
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
    private boolean forwardToScan(Intent data) {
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
        startActivityForResult(scan, REQ_RECOVERY_SCAN);
        return true;
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (res != RESULT_OK || data == null) return;
        try {
            if (req == REQ_PHOTO) {
                byte[] jpeg = readJpegResult(data);
                if (jpeg == null) return;
                Bitmap bmp = BitmapFactory.decodeByteArray(jpeg, 0, jpeg.length);
                if (bmp == null) { toast(Lang.t(192)); return; }
                String name = app.attachments().saveBitmap(bmp, app.getSession().password(), "recovery");
                stagedImages.add(name);
                rebuildRecoveryPhotos();
                String qr = data.getStringExtra("qr");
                if (qr != null) maybeImportUri(qr);
            } else if (req == REQ_RECOVERY_SCAN_CAPTURE) {
                forwardToScan(data);
            } else if (req == REQ_RECOVERY_SCAN) {
                if (req == REQ_RECOVERY_SCAN && data.getData() != null
                        && data.getStringExtra("jpegPath") == null && data.getByteArrayExtra("jpeg") == null) {
                    Intent scan = new Intent(this, ScanActivity.class);
                    scan.putExtra("uri", data.getData().toString());
                    startActivityForResult(scan, REQ_RECOVERY_SCAN);
                    return;
                }
                byte[] jpeg = readJpegResult(data);
                if (jpeg == null) return;
                Bitmap bmp = BitmapFactory.decodeByteArray(jpeg, 0, jpeg.length);
                if (bmp != null) saveRecoveryBitmap(bmp, Lang.t(194));
            } else if (req == REQ_GALLERY && data.getData() != null) {
                String name = app.attachments().saveFromUri(data.getData(), app.getSession().password(), "recovery");
                stagedImages.add(name);
                rebuildRecoveryPhotos();
            } else if (req == REQ_OTP_CAMERA) {
                String qr = data.getStringExtra("qr");
                if (qr == null) { toast(Lang.t(195)); return; }
                if (!maybeImportUri(qr)) toast(Lang.t(410) + qr);
            } else if (req == REQ_SCAN_IMAGE && data.getData() != null) {
                toast(Lang.t(196));
                QrImages.decodeQrAsync(this, data.getData(),
                        new android.os.Handler(android.os.Looper.getMainLooper()), text -> {
                    if (text == null) { toast(Lang.t(197)); return; }
                    if (!maybeImportUri(text)) toast(Lang.t(410) + text);
                        });
            } else if (req == REQ_SECRET_QR_CAMERA) {
                String qr = data.getStringExtra("qr");
                if (qr == null) { toast(Lang.t(195)); return; }
                fillSecretFromQr(qr);
            } else if (req == REQ_SECRET_QR_IMAGE && data.getData() != null) {
                toast(Lang.t(196));
                QrImages.decodeQrAsync(this, data.getData(),
                        new android.os.Handler(android.os.Looper.getMainLooper()), text -> {
                    if (text == null) { toast(Lang.t(197)); return; }
                    fillSecretFromQr(text);
                        });
            } else if (req == REQ_NOTE_QR_CAMERA) {
                String qr = data.getStringExtra("qr");
                if (qr == null) { toast(Lang.t(195)); return; }
                fillNoteFromQr(qr);
            } else if (req == REQ_NOTE_QR_IMAGE && data.getData() != null) {
                toast(Lang.t(196));
                QrImages.decodeQrAsync(this, data.getData(),
                        new android.os.Handler(android.os.Looper.getMainLooper()), text -> {
                    if (text == null) { toast(Lang.t(197)); return; }
                    fillNoteFromQr(text);
                        });
            } else if (req == REQ_CODES_QR_CAMERA) {
                String qr = data.getStringExtra("qr");
                if (qr == null) { toast(Lang.t(195)); return; }
                fillCodesFromQr(qr);
            } else if (req == REQ_CODES_QR_IMAGE && data.getData() != null) {
                toast(Lang.t(196));
                QrImages.decodeQrAsync(this, data.getData(),
                        new android.os.Handler(android.os.Looper.getMainLooper()), text -> {
                    if (text == null) { toast(Lang.t(197)); return; }
                    fillCodesFromQr(text);
                        });
            }
        } catch (Exception e) {
            toast(Lang.t(411) + e.getMessage());
        }
    }

    private boolean maybeImportUri(String text) {
        OtpEntry e = Totp.fromUri(text);
        if (e == null) return false;
        applyParsed(e);
        toast(Lang.t(412) + e.displayTitle());
        return true;
    }

    private void pasteFromClipboard() {
        android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        if (cm == null || !cm.hasPrimaryClip() || cm.getPrimaryClip() == null) { toast(Lang.t(413)); return; }
        String t = String.valueOf(cm.getPrimaryClip().getItemAt(0).coerceToText(this)).trim();
        OtpEntry e = Totp.fromUri(t);
        if (e == null) { toast(Lang.t(414)); return; }
        applyParsed(e);
        toast(Lang.t(415) + e.displayTitle());
    }

    private void applyParsed(OtpEntry e) {
        draft = e;
        period = e.period;
        digits = e.digits;
        algorithm = e.algorithm;
        issuer.setText(e.issuer);
        name.setText(e.name);
        secret.setText(Base32.pretty(e.secret));
        if (algoView != null) algoView.setText(Lang.t(150) + algorithm);
        if (periodView != null) periodView.setText(Lang.t(156) + period + "s");
        if (digitsView != null) digitsView.setText(Lang.t(161) + digits);
        updatePreview();
    }

    private OtpEntry collect() {
        OtpEntry e = new OtpEntry();
        e.id = draft.id;
        e.issuer = com.vaultbook.app.core.Json.clean(issuer.getText().toString(), 120);
        e.name = com.vaultbook.app.core.Json.clean(name.getText().toString(), 120);
        e.secret = secret.getText().toString().replace(" ", "").replace("-", "").toUpperCase();
        e.group = com.vaultbook.app.core.Json.clean(group.getText().toString(), 60);
        e.note = com.vaultbook.app.core.Json.cleanMultiline(note.getText().toString(), 4000);
        e.algorithm = algorithm;
        e.period = period;
        e.digits = digits;
        e.type = "totp";
        e.createdAt = draft.createdAt;
        e.favorite = draft.favorite;
        e.updatedAt = System.currentTimeMillis();
        e.setRecoveryCodesFromText(recoveryCodesInput.getText().toString());
        e.recoveryNote = com.vaultbook.app.core.Json.clean(recoveryNote.getText().toString(), 500);
        e.recoveryImages = new ArrayList<>(draft.recoveryImages);
        for (String n : stagedImages) if (!e.recoveryImages.contains(n)) e.recoveryImages.add(n);
        return e;
    }

    void updatePreview() {
        if (preview == null) return;
        String raw = secret.getText().toString().replace(" ", "").replace("-", "");
        try {
            OtpEntry e = new OtpEntry();
            e.secret = raw; e.period = period; e.digits = digits; e.algorithm = algorithm;
            String code = Totp.sampleCode(e, System.currentTimeMillis() / 1000L);
            if (code == null || code.isEmpty()) preview.setText("------");
            else {
                int half = code.length() / 2;
                preview.setText(code.substring(0, half) + " " + code.substring(half));
            }
        } catch (Exception ex) {
            preview.setText("------");
        }
    }

    private void save() {
        Ui.hideKeyboard(this);
        OtpEntry e = collect();
        if (!Base32.looksValid(e.secret)) {
            toast(Lang.t(416));
            return;
        }
        if (e.name.isEmpty() && e.issuer.isEmpty()) e.name = Lang.t(417);
        if (id == null) {
            app.getSession().vaultDoc().otpEntries.add(e);
        } else {
            OtpEntry live = app.getSession().findOtp(id);
            if (live == null) {
                draftClosed = true;
                app.drafts().clearAll();
                toast(Lang.t(379));
                finish();
                return;
            }
            e.createdAt = live.createdAt;
            e.deletedAt = 0;
            int idx = app.getSession().vaultDoc().otpEntries.indexOf(live);
            app.getSession().vaultDoc().otpEntries.set(idx, e);
        }
        try {
            app.store.save(app.getSession().password(), app.getSession().vaultDoc());
        } catch (Exception ex) {
            toast(Lang.t(221) + ex.getMessage());
            return;
        }
        // Only now is it safe to unlink photos the user removed.
        for (String name : removedImages) {
            if (!e.recoveryImages.contains(name)) app.attachments().delete(name);
        }
        for (String name : stagedImages) {
            if (!e.recoveryImages.contains(name)) app.attachments().delete(name);
        }
        app.requestReSync(4000);
        draftClosed = true;
        app.drafts().clearAll();
        toast(Lang.t(418));
        finish();
    }

    @Override public void onBackPressed() {
        if (id == null && !secret.getText().toString().trim().isEmpty()) {
            Dialogs.confirm(this, Lang.t(230), Lang.t(419), Lang.t(232), true, () -> {
                draftClosed = true;
                app.drafts().clearAll();
                finish();
            });
        } else super.onBackPressed();
    }
}
