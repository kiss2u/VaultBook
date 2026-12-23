package com.vaultbook.app.ui;

import android.widget.ProgressBar;
import com.vaultbook.app.core.Lang;
import android.widget.TextView;

import com.vaultbook.app.core.OtpEntry;
import com.vaultbook.app.core.Totp;

import java.util.List;

/** Drives live TOTP refresh on the main list; top-level so d8 can compile it. */
public final class MainTicker implements Runnable {
    private final MainActivity activity;

    public MainTicker(MainActivity activity) { this.activity = activity; }

    @Override public void run() {
        long now = System.currentTimeMillis() / 1000L;
        List<Object[]> views = activity.codeViews();
        for (Object[] pair : views) {
            try {
                TextView code = (TextView) pair[0];
                ProgressBar bar = (ProgressBar) pair[1];
                OtpEntry e = (OtpEntry) pair[2];
                code.setText(Totp.sampleCode(e, now));
                int remain = (int) Totp.remainingSeconds(now, e.period);
                bar.setProgress(remain);
                bar.setContentDescription(remain + Lang.t(324));
            } catch (Exception ignored) { }
        }
        if (activity.isUiResumed()) activity.scheduleTick(this, 500);
    }
}
