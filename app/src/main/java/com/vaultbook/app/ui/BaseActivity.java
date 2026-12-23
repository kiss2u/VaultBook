package com.vaultbook.app.ui;

import android.app.Activity;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;

import com.vaultbook.app.App;

/** Applies the theme, installs a root frame, and manages interaction timestamps. */
public class BaseActivity extends Activity {
    protected FrameLayout root;
    protected App app;

    public boolean skipAutoLock() { return false; }

    @Override protected void onCreate(Bundle b) {
        ThemeManager.apply(this);
        super.onCreate(b);
        app = App.get();
        applySecureScreen();
        root = new FrameLayout(this);
        root.setBackgroundColor(Ui.bg(this));
        setContentView(root);
        Ui.applyStatusBar(this);
    }

    protected void setBody(View v) {
        root.removeAllViews();
        root.addView(v, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    /** Applies the screenshot-block setting to this window right now.
     * Called from onCreate and onResume, so toggling it in Settings takes
     * effect immediately in every activity, without re-entering the app
     * (1.0.15: Joe needs screenshots for debugging). When the setting is
     * off the flag is cleared, so a window opened while it was on becomes
     * screenshottable again as soon as it resumes. */
    protected void applySecureScreen() {
        if (app == null) return;
        if (app.prefs.secureScreen()) {
            getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);
        } else {
            getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);
        }
    }

    @Override protected void onResume() {
        super.onResume();
        applySecureScreen();
        if (app != null && app.getSession() != null && !skipAutoLock()) {
            if (app.getSession().isLocked()) {
                finish();
                return;
            }
            app.getSession().touch();
        }
        if (app != null) app.registerScreenOffReceiver();
    }

    @Override public void onUserInteraction() {
        super.onUserInteraction();
        if (app != null && app.getSession() != null) app.getSession().touch();
    }

    public void toast(String s) {
        android.widget.Toast.makeText(this, s, android.widget.Toast.LENGTH_SHORT).show();
    }

    protected LinearLayout topBar(String title) {
        LinearLayout bar = Ui.row(this);
        bar.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 10));
        bar.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        bar.setGravity(android.view.Gravity.CENTER_VERTICAL);
        return bar;
    }

    protected android.widget.TextView topTitle(String s) {
        android.widget.TextView t = Ui.text(this, s, 20, Ui.text(this), true);
        t.setLayoutParams(Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        return t;
    }
}
