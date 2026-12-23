package com.vaultbook.app.ui;

import android.content.Intent;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.vaultbook.app.R;
import com.vaultbook.app.core.Lang;
import com.vaultbook.app.io.Prefs;

/** App-level settings; the vault itself (WebDAV etc.) lives in SyncActivity / ImportExportActivity. */
public class SettingsActivity extends BaseActivity {

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        build();
    }

    private void build() {
        LinearLayout page = Ui.column(this);
        page.setBackgroundColor(Ui.bg(this));
        LinearLayout bar = Ui.row(this);
        bar.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 16), Ui.dp(this, 6));
        TextView back = Ui.iconButton(this, R.drawable.ic_back);
        back.setOnClickListener(v -> finish());
        bar.addView(back);
        bar.addView(topTitle(Lang.t(439)));
        page.addView(bar);

        LinearLayout body = Ui.column(this);
        body.setPadding(Ui.dp(this, 20), 0, Ui.dp(this, 20), Ui.dp(this, 40));

        body.addView(section(Lang.t(440)));
        body.addView(rowCard(Lang.t(441), themeLabel(), v -> chooseTheme()));
        body.addView(rowCard(Lang.t(601), languageLabel(), v -> chooseLanguage()));
        body.addView(Ui.caption(this, Lang.t(602)));
        body.addView(rowCard(Lang.t(442), app.prefs.secureScreen() ? Lang.t(443) : Lang.t(189),
                v -> {
                    app.prefs.setSecureScreen(!app.prefs.secureScreen());
                    // 1.0.15: takes effect immediately (BaseActivity applies
                    // the flag in onResume and here); no re-entry needed.
                    applySecureScreen();
                    toast(app.prefs.secureScreen() ? Lang.t(444) : Lang.t(445));
                    build();
                }));

        body.addView(section(Lang.t(446)));
        body.addView(rowCard(Lang.t(447), app.prefs.biometricUnlock() && Bio.hasWrapped(this, app.prefs) ? Lang.t(443) : Lang.t(189),
                v -> biometrics()));
        body.addView(rowCard(Lang.t(448), app.prefs.clipboardClear() ? Lang.t(449) : Lang.t(189),
                v -> {
                    app.prefs.setClipboardClear(!app.prefs.clipboardClear());
                    build();
                }));
        body.addView(rowCard(Lang.t(450), timeoutLabel(), v -> chooseTimeout()));
        body.addView(rowCard(Lang.t(451), Lang.t(452), v -> changePassword()));
        body.addView(Ui.caption(this, Lang.t(453)));

        body.addView(section(Lang.t(454)));
        body.addView(rowCard(Lang.t(375), webdavLabel(), v -> {
            startActivity(new Intent(this, SyncActivity.class));
        }));
        body.addView(rowCard(Lang.t(455), Lang.t(456), v -> {
            startActivity(new Intent(this, ImportExportActivity.class));
        }));
        body.addView(Ui.caption(this, Lang.t(457)));

        body.addView(section(Lang.t(458)));
        body.addView(rowCard(Lang.t(459), Lang.t(460) + versionName(), v -> UpdateManager.checkManual(this)));
        body.addView(rowCard(Lang.t(461), app.prefs.silentUpdateCheck() ? Lang.t(443) : Lang.t(189),
                v -> {
                    app.prefs.setSilentUpdateCheck(!app.prefs.silentUpdateCheck());
                    build();
                }));
        body.addView(Ui.caption(this, Lang.t(462)));

        body.addView(section(Lang.t(463)));
        body.addView(rowCard(Lang.t(67), Lang.t(464) + versionName() + Lang.t(465), v -> {
            startActivity(new Intent(this, AboutActivity.class));
        }));
        body.addView(rowCard(Lang.t(466), Lang.t(467), v -> wipe()));

        page.addView(Ui.scroll(this, body));
        setBody(page);
    }

    /** Runtime version from the package, so the About row can never go stale (see AboutActivity). */
    private String versionName() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (Exception e) {
            return "1.0.7";
        }
    }

    private String themeLabel() {
        String t = app.prefs.theme();
        if (Prefs.THEME_LIGHT.equals(t)) return Lang.t(468);
        if (Prefs.THEME_DARK.equals(t)) return Lang.t(469);
        return Lang.t(470);
    }

    private String timeoutLabel() {
        int s = app.prefs.lockTimeoutSeconds();
        if (s <= 0) return Lang.t(471);
        if (s < 60) return s + Lang.t(324);
        return (s / 60) + Lang.t(472);
    }

    private String webdavLabel() {
        if (!app.getSession().vaultDoc().webdav.configured()) return Lang.t(473);
        long at = app.getSession().vaultDoc().webdav.lastSyncAt;
        if (at == 0) return Lang.t(474);
        return Lang.t(475) + com.vaultbook.app.ui.UiFormat.when(at);
    }

    private TextView section(String title) {
        TextView t = Ui.text(this, title, 12, Ui.text2(this), true);
        t.setPadding(Ui.dp(this, 4), Ui.dp(this, 22), 0, Ui.dp(this, 8));
        return t;
    }

    private View rowCard(String title, String value, View.OnClickListener onClick) {
        LinearLayout card = Ui.row(this);
        card.setBackground(Ui.ripple(this, Ui.rounded(this, Ui.surface(this), 14)));
        LinearLayout.LayoutParams lp = Ui.match(Ui.dp(this, 58));
        lp.bottomMargin = Ui.dp(this, 6);
        card.setLayoutParams(lp);
        card.setPadding(Ui.dp(this, 16), 0, Ui.dp(this, 12), 0);
        TextView t = Ui.text(this, title, 15, Ui.text(this), false);
        t.setLayoutParams(Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        card.addView(t);
        TextView v = Ui.text(this, value, 13, Ui.text2(this), false);
        v.setGravity(Gravity.CENTER_VERTICAL);
        card.addView(v);
        android.widget.ImageView arrow = Ui.icon(this, R.drawable.ic_arrow_forward, 16);
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(Ui.dp(this, 16), Ui.dp(this, 16));
        alp.leftMargin = Ui.dp(this, 6);
        arrow.setLayoutParams(alp);
        card.addView(arrow);
        card.setOnClickListener(onClick);
        return card;
    }

    private String languageLabel() {
        String l = app.prefs.language();
        if (Prefs.LANG_ZH.equals(l)) return Lang.t(603);
        if (Prefs.LANG_EN.equals(l)) return "English";
        if (Prefs.LANG_JA.equals(l)) return Lang.t(604);
        return Lang.t(470);
    }

    private void chooseLanguage() {
        String[] labels = {Lang.t(470), Lang.t(603), "English", Lang.t(604)};
        String[] vals = {Prefs.LANG_SYSTEM, Prefs.LANG_ZH, Prefs.LANG_EN, Prefs.LANG_JA};
        Dialogs.sheet(this, Lang.t(601), labels, -1, idx -> {
            int i = Integer.parseInt(idx);
            app.prefs.setLanguage(vals[i]);
            Lang.init(vals[i], java.util.Locale.getDefault().getLanguage());
            recreate();
        });
    }

    private void chooseTheme() {
        String[] labels = {Lang.t(470), Lang.t(468), Lang.t(469)};
        Dialogs.sheet(this, Lang.t(441), labels, -1, idx -> {
            int i = Integer.parseInt(idx);
            app.prefs.setTheme(i == 0 ? Prefs.THEME_SYSTEM : i == 1 ? Prefs.THEME_LIGHT : Prefs.THEME_DARK);
            recreate();
        });
    }

    private void chooseTimeout() {
        String[] labels = {Lang.t(476), Lang.t(449), Lang.t(477), Lang.t(478), Lang.t(479), Lang.t(480)};
        int[] vals = {0, 30, 60, 300, 900, 3600};
        Dialogs.sheet(this, Lang.t(481), labels, -1, idx -> {
            int i = Integer.parseInt(idx);
            app.prefs.setLockTimeoutSeconds(vals[i]);
            build();
            toast(Lang.t(482) + labels[i]);
        });
    }

    private void biometrics() {
        if (app.prefs.biometricUnlock() && Bio.hasWrapped(this, app.prefs)) {
            Dialogs.confirm(this, Lang.t(483), Lang.t(484), Lang.t(189), true, () -> {
                Bio.forget(app.prefs);
                app.prefs.setBiometricUnlock(false);
                build();
            });
        } else if (Bio.supported(this)) {
            Dialogs.confirm(this, Lang.t(235), Lang.t(485), Lang.t(486), false,
                    () -> Bio.enroll(this, app.getSession().password().clone(),
                            () -> { toast(Lang.t(487)); build(); },
                            msg -> toast(Lang.t(488) + msg)));
        } else {
            Dialogs.info(this, Lang.t(489), Lang.t(490));
        }
    }

    private void changePassword() {
        android.widget.EditText p1 = Ui.input(this, Lang.t(491));
        p1.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        android.widget.EditText p2 = Ui.input(this, Lang.t(492));
        p2.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        LinearLayout box = Ui.column(this);
        int pad = Ui.dp(this, 20);
        box.setPadding(pad, Ui.dp(this, 8), pad, 0);
        box.addView(Ui.caption(this, Lang.t(493)));
        box.addView(Ui.space(this, 8));
        box.addView(p1);
        box.addView(Ui.space(this, 8));
        box.addView(p2);
        android.app.AlertDialog d = new android.app.AlertDialog.Builder(this)
                .setTitle(Lang.t(451)).setView(box)
                .setPositiveButton(Lang.t(267), null).setNegativeButton(Lang.t(164), null).create();
        d.setOnShowListener(x -> d.getButton(android.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String a = p1.getText().toString(), b = p2.getText().toString();
            if (a.length() < 6) { toast(Lang.t(494)); return; }
            if (!a.equals(b)) { toast(Lang.t(495)); return; }
            char[] np = a.toCharArray();
            try {
                app.store.save(np, app.getSession().vaultDoc());
                app.getSession().unlock(app.getSession().vaultDoc(), np);
                if (app.prefs.biometricUnlock() && Bio.hasWrapped(this, app.prefs)) {
                    // The stored wrap holds the OLD password; drop it before
                    // re-enrolling so a failure can never leave a stale blob
                    // that decrypts to a password the vault no longer opens.
                    Bio.forget(app.prefs);
                    Bio.enroll(this, np,
                            () -> toast(Lang.t(496)),
                            msg -> toast(Lang.t(497) + msg));
                }
                d.dismiss();
                toast(Lang.t(498));
                app.requestReSync(3000);
            } catch (Exception e) {
                toast(Lang.t(221) + e.getMessage());
            }
        }));
        d.show();
        Dialogs.paint(d, false);
    }

    private void wipe() {
        Dialogs.confirm(this, Lang.t(466), Lang.t(499),
                Lang.t(500), true, () -> {
                    try {
                        app.attachments().deleteAll();
                        app.store.wipe();
                        Bio.forget(app.prefs);
                        app.drafts().clearAll();
                        app.getSession().lock(true);
                        startActivity(new Intent(this, UnlockActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP));
                        finish();
                    } catch (Exception e) {
                        toast(Lang.t(501) + e.getMessage());
                    }
                });
    }
}
