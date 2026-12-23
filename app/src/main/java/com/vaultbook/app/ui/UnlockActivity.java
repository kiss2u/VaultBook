package com.vaultbook.app.ui;

import android.content.Intent;
import com.vaultbook.app.core.Lang;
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

        TextView title = Ui.text(this, setup ? Lang.t(545) : Lang.t(546), 26, Ui.text(this), true);
        title.setGravity(Gravity.CENTER);
        column.addView(title);
        column.addView(Ui.space(this, 8));
        TextView sub = Ui.text(this, setup
                ? Lang.t(547)
                : Lang.t(548), 14, Ui.text2(this), false);
        sub.setGravity(Gravity.CENTER);
        column.addView(sub);
        column.addView(Ui.space(this, 30));

        TextView label1 = Ui.text(this, Lang.t(268), 12, Ui.text2(this), true);
        label1.setLayoutParams(Ui.matchWrap());
        column.addView(label1);
        column.addView(Ui.space(this, 6));
        passwordInput = Ui.input(this, Lang.t(494));
        passwordInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        passwordInput.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_NEXT);
        column.addView(passwordInput);

        if (setup) {
            column.addView(Ui.space(this, 14));
            TextView label2 = Ui.text(this, Lang.t(549), 12, Ui.text2(this), true);
            label2.setLayoutParams(Ui.matchWrap());
            column.addView(label2);
            column.addView(Ui.space(this, 6));
            confirmInput = Ui.input(this, Lang.t(492));
            confirmInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
            column.addView(confirmInput);
            column.addView(Ui.space(this, 10));
            TextView hint = Ui.caption(this, Lang.t(550));
            hint.setGravity(Gravity.CENTER);
            column.addView(hint);
        }

        column.addView(Ui.space(this, 10));
        errorText = Ui.text(this, "", 13, Ui.danger(this), false);
        errorText.setVisibility(View.GONE);
        column.addView(errorText);
        column.addView(Ui.space(this, 18));

        TextView action = Ui.primaryButton(this, setup ? Lang.t(551) : Lang.t(552));
        action.setOnClickListener(v -> onPrimary());
        column.addView(action);

        if (!setup && app.prefs.biometricUnlock() && Bio.hasWrapped(this, app.prefs)) {
            column.addView(Ui.space(this, 12));
            biometricButton = Ui.ghostButton(this, Lang.t(553));
            biometricButton.setOnClickListener(v -> tryBiometric());
            column.addView(biometricButton);
        }

        if (setup && app.store.backupFile().exists()) {
            column.addView(Ui.space(this, 12));
            TextView restore = Ui.text(this, Lang.t(554), 13, Ui.primary(this), false);
            restore.setGravity(Gravity.CENTER);
            restore.setPadding(Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 8));
            restore.setOnClickListener(v -> restoreBackup());
            column.addView(restore);
        }

        column.addView(Ui.space(this, 24));
        TextView footer = Ui.caption(this, Lang.t(555));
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
        // Cancelling (negative button Lang.t(233)) falls back to the password field below.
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
            if (pw.length < 6) { showError(Lang.t(556)); return; }
            if (!PasswordGen.same(pw, confirm)) { showError(Lang.t(557)); return; }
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
                android.app.AlertDialog dlg = Dialogs.confirm(this, Lang.t(235),
                        Lang.t(558), Lang.t(486), Lang.t(559), false,
                        () -> Bio.enroll(this, pw, () -> toast(Lang.t(560)), msg -> toast(Lang.t(488) + msg)));
                dlg.setOnDismissListener(d -> goMain());
            } else {
                goMain();
            }
        } catch (Exception e) {
            showError(Lang.t(561) + e.getMessage());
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
            showError(Lang.t(296));
            passwordInput.selectAll();
        } catch (Exception e) {
            showError(Lang.t(562) + (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage()));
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
                toast(Lang.t(563));
            }
        });
    }

    private void restoreBackup() {
        Dialogs.askPassword(this, Lang.t(564), pw -> {
            try {
                byte[] bak = readAll(app.store.backupFile());
                VaultDoc doc = VaultDoc.fromJsonString(new String(Crypto.open(pw, bak), java.nio.charset.StandardCharsets.UTF_8));
                app.store.writeEnvelope(bak);
                app.getSession().unlock(doc, pw);
                toast(Lang.t(565));
                goMain();
            } catch (Exception e) {
                toast(Lang.t(566));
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
