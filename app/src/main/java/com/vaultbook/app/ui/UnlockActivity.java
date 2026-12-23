package com.vaultbook.app.ui;

import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.vaultbook.app.App;
import com.vaultbook.app.R;
import com.vaultbook.app.core.Crypto;
import com.vaultbook.app.core.FormDraft;
import com.vaultbook.app.core.PasswordGen;
import com.vaultbook.app.core.VaultDoc;

public class UnlockActivity extends BaseActivity {
    private EditText passwordInput;
    private EditText confirmInput;
    private TextView errorText;
    private boolean setup;
    private View biometricButton;
    private boolean autoBio;
    private boolean bioAutoTried;

    @Override public boolean skipAutoLock() { return true; }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        setup = !app.store.vaultExists();
        build();
    }

    private void build() {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        LinearLayout column = Ui.column(this);
        column.setPadding(Ui.dp(this, 28), Ui.dp(this, 40), Ui.dp(this, 28), Ui.dp(this, 32));
        column.setGravity(Gravity.CENTER_HORIZONTAL);

        FrameLayout badge = new FrameLayout(this);
        badge.setBackground(Ui.rounded(this, Ui.primary(this), 30));
        int s = Ui.dp(this, 84);
        badge.setLayoutParams(new LinearLayout.LayoutParams(s, s));
        ImageView icon = new ImageView(this);
        icon.setImageResource(R.drawable.ic_shield);
        icon.setImageTintList(android.content.res.ColorStateList.valueOf(Color.WHITE));
        FrameLayout.LayoutParams ilp = new FrameLayout.LayoutParams(Ui.dp(this, 42), Ui.dp(this, 42));
        ilp.gravity = Gravity.CENTER;
        icon.setLayoutParams(ilp);
        badge.addView(icon);
        column.addView(badge);
        column.addView(Ui.space(this, 22));

        TextView title = Ui.text(this, setup ? "创建你的保险库" : "密匣已锁定", 26, Ui.text(this), true);
        title.setGravity(Gravity.CENTER);
        column.addView(title);
        column.addView(Ui.space(this, 8));
        TextView sub = Ui.text(this, setup
                ? "所有账号与验证器都用这把主密码加密，只保存在本机。请妥善保管，忘记后无法恢复。"
                : "输入主密码解锁", 14, Ui.text2(this), false);
        sub.setGravity(Gravity.CENTER);
        column.addView(sub);
        column.addView(Ui.space(this, 30));

        TextView label1 = Ui.text(this, "主密码", 12, Ui.text2(this), true);
        label1.setLayoutParams(Ui.matchWrap());
        column.addView(label1);
        column.addView(Ui.space(this, 6));
        passwordInput = Ui.input(this, "至少 6 位");
        passwordInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        passwordInput.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_NEXT);
        column.addView(passwordInput);

        if (setup) {
            column.addView(Ui.space(this, 14));
            TextView label2 = Ui.text(this, "确认主密码", 12, Ui.text2(this), true);
            label2.setLayoutParams(Ui.matchWrap());
            column.addView(label2);
            column.addView(Ui.space(this, 6));
            confirmInput = Ui.input(this, "再输入一次");
            confirmInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
            column.addView(confirmInput);
            column.addView(Ui.space(this, 10));
            TextView hint = Ui.caption(this, "加密方式：PBKDF2-HMAC-SHA256 + AES-256-GCM，10 万次迭代");
            hint.setGravity(Gravity.CENTER);
            column.addView(hint);
        }

        column.addView(Ui.space(this, 10));
        errorText = Ui.text(this, "", 13, Ui.danger(this), false);
        errorText.setVisibility(View.GONE);
        column.addView(errorText);
        column.addView(Ui.space(this, 18));

        TextView action = Ui.primaryButton(this, setup ? "创建保险库" : "解锁");
        action.setOnClickListener(v -> onPrimary());
        column.addView(action);

        if (!setup && app.prefs.biometricUnlock() && Bio.hasWrapped(this, app.prefs)) {
            column.addView(Ui.space(this, 12));
            biometricButton = Ui.ghostButton(this, "使用生物识别解锁");
            biometricButton.setOnClickListener(v -> tryBiometric());
            column.addView(biometricButton);
        }

        if (setup && app.store.backupFile().exists()) {
            column.addView(Ui.space(this, 12));
            TextView restore = Ui.text(this, "检测到上次的备份文件，可尝试恢复", 13, Ui.primary(this), false);
            restore.setGravity(Gravity.CENTER);
            restore.setPadding(Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 8));
            restore.setOnClickListener(v -> restoreBackup());
            column.addView(restore);
        }

        column.addView(Ui.space(this, 24));
        TextView footer = Ui.caption(this, "无账号 · 无追踪 · 数据仅在本机与你的 WebDAV");
        footer.setGravity(Gravity.CENTER);
        column.addView(footer);

        scroll.addView(column, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        setBody(scroll);
        autoBio = canAutoBiometric();
        if (!setup && !autoBio) {
            passwordInput.requestFocus();
            getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
        }
    }

    @Override protected void onResume() {
        super.onResume();
        // Default to fingerprint/face on open: prompt once, no extra tap.
        // Cancelling (negative button "使用主密码") falls back to the password field below.
        if (autoBio && !bioAutoTried) {
            bioAutoTried = true;
            tryBiometric();
        }
    }

    /** True when the vault can be opened with biometrics right now. */
    private boolean canAutoBiometric() {
        return !setup && Bio.supported(this) && app.prefs.biometricUnlock() && Bio.hasWrapped(this, app.prefs);
    }

    private void showError(String msg) {
        errorText.setText(msg);
        errorText.setVisibility(View.VISIBLE);
    }

    private void onPrimary() {
        Ui.hideKeyboard(this);
        char[] pw = passwordInput.getText().toString().toCharArray();
        if (setup) {
            char[] confirm = confirmInput.getText().toString().toCharArray();
            if (pw.length < 6) { showError("主密码至少 6 位"); return; }
            if (!PasswordGen.same(pw, confirm)) { showError("两次输入的主密码不一致"); return; }
            createVault(pw);
        } else {
            unlock(pw);
        }
    }

    private void createVault(char[] pw) {
        try {
            VaultDoc doc = VaultDoc.empty();
            app.store.save(pw, doc);
            app.getSession().unlock(doc, pw);
            if (Bio.supported(this)) {
                android.app.AlertDialog dlg = Dialogs.confirm(this, "启用生物识别解锁",
                        "下次打开时可用指纹/面容快速解锁，主密码仍可随时使用。", "启用", "暂不", false,
                        () -> Bio.enroll(this, pw, () -> toast("已启用生物识别解锁"), msg -> toast("启用失败: " + msg)));
                dlg.setOnDismissListener(d -> goMain());
            } else {
                goMain();
            }
        } catch (Exception e) {
            showError("创建失败: " + e.getMessage());
        }
    }

    private void unlock(char[] pw) {
        try {
            VaultDoc doc = app.store.open(pw);
            app.getSession().unlock(doc, pw);
            if (app.prefs.biometricUnlock() && !Bio.hasWrapped(this, app.prefs) && Bio.supported(this)) {
                // re-enroll silently after successful password entry
                Bio.enroll(this, pw, () -> { }, msg -> { });
            }
            goMain();
        } catch (Crypto.WrongPasswordException e) {
            showError("主密码错误");
            passwordInput.selectAll();
        } catch (Exception e) {
            showError("无法打开保险库: " + (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage()));
        }
    }

    private void tryBiometric() {
        Bio.decrypt(this, (pw, err) -> {
            if (pw == null) {
                if (err != null) toast(err);
                return;
            }
            try {
                VaultDoc doc = app.store.open(pw);
                app.getSession().unlock(doc, pw);
                goMain();
            } catch (Exception e) {
                toast("生物识别解锁失败，请输入主密码");
            }
        });
    }

    private void restoreBackup() {
        Dialogs.askPassword(this, "输入创建备份时的主密码", pw -> {
            try {
                byte[] bak = readAll(app.store.backupFile());
                VaultDoc doc = VaultDoc.fromJsonString(new String(Crypto.open(pw, bak), java.nio.charset.StandardCharsets.UTF_8));
                app.store.writeEnvelope(bak);
                app.getSession().unlock(doc, pw);
                toast("已从备份恢复");
                goMain();
            } catch (Exception e) {
                toast("恢复失败：密码错误或备份损坏");
            }
        });
    }

    private static byte[] readAll(java.io.File f) throws Exception {
        byte[] b = new byte[(int) f.length()];
        try (java.io.FileInputStream in = new java.io.FileInputStream(f)) {
            int off = 0;
            while (off < b.length) {
                int n = in.read(b, off, b.length - off);
                if (n < 0) break;
                off += n;
            }
        }
        return b;
    }

    private void goMain() {
        FormDraft draft = app.drafts().peek();
        if (draft != null) {
            Intent main = new Intent(this, MainActivity.class);
            main.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP);
            Intent edit = new Intent(this, draft.form.equals(FormDraft.FORM_OTP)
                    ? OtpEditActivity.class : AccountEditActivity.class);
            edit.putExtra("restore_draft", true);
            if (draft.entryId != null && !draft.entryId.isEmpty()) edit.putExtra("id", draft.entryId);
            startActivities(new Intent[]{main, edit});
            finish();
            return;
        }
        Intent i = new Intent(this, MainActivity.class);
        i.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP);
        startActivity(i);
        finish();
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == 4001) Bio.completeFallback(res);
    }

    @Override public void onBackPressed() {
        moveTaskToBack(true);
    }
}
