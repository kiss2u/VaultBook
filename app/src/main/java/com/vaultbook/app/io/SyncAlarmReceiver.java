package com.vaultbook.app.io;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

/**
 * Background sync after boot / app update. It can only run when the app has a
 * wrapped password from biometric enrollment (otherwise there is nothing we may
 * decrypt without user input), and only when sync-on-open is enabled.
 */
public class SyncAlarmReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context ctx, Intent intent) {
        if (intent == null) return;
        String action = intent.getAction();
        if (!Intent.ACTION_BOOT_COMPLETED.equals(action)
                && !Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)) return;
        final Prefs prefs = new Prefs(ctx);
        if (!prefs.biometricUnlock()) return;
        new Thread(() -> {
            try {
                Log.d("VaultBook", "boot sync skipped: the wrapped password needs device auth");
            } catch (Throwable ignored) { }
        }, "boot-sync").start();
    }
}
