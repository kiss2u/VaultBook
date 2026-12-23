package com.vaultbook.app.ui;

import android.content.Intent;
import com.vaultbook.app.core.Lang;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.vaultbook.app.R;
import com.vaultbook.app.core.WebDavConfig;
import com.vaultbook.app.io.SyncService;
import com.vaultbook.app.io.WebDavClient;

/** WebDAV configuration plus manual sync controls. */
public class SyncActivity extends BaseActivity {
    private EditText url, user, pass, path;
    private TextView state;
    private android.widget.Switch syncOnOpen, wifiOnly, enabled;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        build();
    }

    @Override public void onBackPressed() {
        saveConfig();
        super.onBackPressed();
    }

    private void build() {
        WebDavConfig c = app.getSession().vaultDoc().webdav;
        LinearLayout page = Ui.column(this);
        page.setBackgroundColor(Ui.bg(this));
        LinearLayout bar = Ui.row(this);
        bar.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 16), Ui.dp(this, 6));
        TextView back = Ui.iconButton(this, R.drawable.ic_back);
        back.setOnClickListener(v -> { saveConfig(); finish(); });
        bar.addView(back);
        bar.addView(topTitle(Lang.t(375)));
        TextView save = Ui.text(this, Lang.t(94), 15, Ui.primary(this), true);
        save.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 10));
        save.setOnClickListener(v -> { saveConfig(); toast(Lang.t(222)); });
        bar.addView(save);
        page.addView(bar);

        LinearLayout form = Ui.column(this);
        form.setPadding(Ui.dp(this, 20), 0, Ui.dp(this, 20), Ui.dp(this, 32));

        state = Ui.text(this, statusText(), 13, Ui.text2(this), false);
        state.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 10));
        form.addView(state);

        form.addView(Ui.label(this, Lang.t(502)));
        url = Ui.input(this, "https://dav.example.com/remote.php/dav/files/me");
        url.setText(c.url);
        url.setSingleLine(true);
        form.addView(url);
        form.addView(Ui.caption(this, Lang.t(503)));

        form.addView(Ui.label(this, Lang.t(333)));
        user = Ui.input(this, Lang.t(504));
        user.setText(c.username);
        form.addView(user);

        form.addView(Ui.label(this, Lang.t(505)));
        pass = Ui.input(this, Lang.t(506));
        pass.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        pass.setText(c.password);
        form.addView(pass);

        form.addView(Ui.label(this, Lang.t(507)));
        path = Ui.input(this, "vaultbook/vault.vbf");
        path.setText(c.remotePath);
        form.addView(path);
        form.addView(Ui.caption(this, Lang.t(508)));

        form.addView(Ui.space(this, 14));
        syncOnOpen = toggle(Lang.t(509), c.syncOnOpen);
        form.addView(syncOnOpen);
        wifiOnly = toggle(Lang.t(510), c.wifiOnly);
        form.addView(wifiOnly);

        form.addView(Ui.space(this, 14));
        LinearLayout actions = Ui.row(this);
        TextView test = Ui.ghostButton(this, Lang.t(511));
        test.setLayoutParams(Ui.lp(0, Ui.dp(this, 50), 1f));
        test.setOnClickListener(v -> testConnection());
        actions.addView(test);
        TextView now = Ui.primaryButton(this, Lang.t(512));
        LinearLayout.LayoutParams lp = Ui.lp(0, Ui.dp(this, 50), 1f);
        lp.leftMargin = Ui.dp(this, 10);
        now.setLayoutParams(lp);
        now.setOnClickListener(v -> syncNow(false));
        actions.addView(now);
        form.addView(actions);

        form.addView(Ui.space(this, 8));
        TextView force = Ui.text(this, Lang.t(513), 13, Ui.danger(this), false);
        force.setGravity(android.view.Gravity.CENTER);
        force.setPadding(0, Ui.dp(this, 12), 0, Ui.dp(this, 12));
        force.setOnClickListener(v -> Dialogs.confirm(this, Lang.t(514),
                Lang.t(515), Lang.t(516), true,
                () -> syncNow(true)));
        form.addView(force);

        form.addView(Ui.space(this, 20));
        form.addView(Ui.caption(this, Lang.t(517)));

        page.addView(Ui.scroll(this, form));
        setBody(page);
    }

    private android.widget.Switch toggle(String label, boolean checked) {
        android.widget.Switch s = new android.widget.Switch(this);
        s.setText(label);
        s.setTextColor(Ui.text(this));
        s.setTextSize(14);
        s.setChecked(checked);
        s.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 8));
        return s;
    }

    private String statusText() {
        WebDavConfig c = app.getSession().vaultDoc().webdav;
        if (!c.configured()) return Lang.t(518);
        String when = c.lastSyncAt == 0 ? Lang.t(519) : Lang.t(520) + UiFormat.when(c.lastSyncAt);
        return when + Lang.t(521);
    }

    private boolean collect() {
        WebDavConfig c = app.getSession().vaultDoc().webdav;
        String u = url.getText().toString().trim();
        if (!u.isEmpty() && !(u.startsWith("http://") || u.startsWith("https://"))) {
            toast(Lang.t(62));
            return false;
        }
        c.url = u;
        c.username = user.getText().toString().trim();
        c.password = pass.getText().toString();
        c.remotePath = path.getText().toString().trim();
        c.syncOnOpen = syncOnOpen.isChecked();
        c.wifiOnly = wifiOnly.isChecked();
        c.enabled = c.configured();
        return true;
    }

    private void saveConfig() {
        if (!persistConfig()) return;
        if (state != null) state.setText(statusText());
    }

    /** Writes the current form values into the vault. Returns false when the address is invalid. */
    private boolean persistConfig() {
        if (url == null) return false;
        if (!collect()) return false;
        try {
            app.store.save(app.getSession().password(), app.getSession().vaultDoc());
            return true;
        } catch (Exception e) {
            toast(Lang.t(221) + e.getMessage());
            return false;
        }
    }

    private void testConnection() {
        if (!persistConfig()) return;
        final WebDavConfig cfg = app.getSession().vaultDoc().webdav;
        if (!cfg.configured()) { toast(Lang.t(522)); return; }
        android.app.AlertDialog d = Dialogs.progress(this, Lang.t(523));
        new Thread(() -> {
            String msg;
            boolean ok = false;
            try {
                WebDavClient client = new WebDavClient(cfg, 15000);
                WebDavClient.Response r = client.headFile();
                if (r.ok()) { ok = true; msg = Lang.t(524); }
                else if (r.missing()) { ok = true; msg = Lang.t(525); }
                else if (r.status == 401) msg = Lang.t(526);
                else if (r.status == 403) msg = Lang.t(527);
                else msg = Lang.t(528) + r.statusLine + SyncService.hint(r.status);
            } catch (javax.net.ssl.SSLException e) {
                msg = Lang.t(46) + e.getMessage();
            } catch (java.net.UnknownHostException e) {
                msg = Lang.t(529);
            } catch (java.net.ConnectException e) {
                msg = Lang.t(530);
            } catch (Exception e) {
                msg = Lang.t(531) + (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage());
            }
            final String m = msg;
            final boolean good = ok;
            runOnUiThread(() -> {
                d.dismiss();
                Dialogs.info(this, good ? Lang.t(532) : Lang.t(533), m);
            });
        }, "dav-test").start();
    }

    private void syncNow(boolean force) {
        if (!persistConfig()) return;
        android.app.AlertDialog d = Dialogs.progress(this, force ? Lang.t(534) : Lang.t(535));
        new Thread(() -> {
            SyncService.SyncResult r = app.sync.runOnce(app.getSession(), force);
            runOnUiThread(() -> {
                d.dismiss();
                state.setText(statusText());
                if (r.ok) {
                    Dialogs.info(this, Lang.t(536), r.message);
                    renderIfMain();
                } else {
                    Dialogs.info(this, Lang.t(537), r.message);
                }
            });
        }, "dav-sync").start();
    }

    /** Tells MainActivity to redraw after a state-changing sync (it re-renders in onResume anyway). */
    private void renderIfMain() {
        setResult(RESULT_OK, new Intent());
    }
}
