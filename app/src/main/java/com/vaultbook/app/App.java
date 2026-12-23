package com.vaultbook.app;

import android.app.Activity;
import android.app.Application;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Build;
import android.os.Bundle;
import android.util.Log;

import com.vaultbook.app.io.Attachments;
import com.vaultbook.app.io.Prefs;
import com.vaultbook.app.io.Store;
import com.vaultbook.app.io.SyncService;
import com.vaultbook.app.core.DraftStash;
import com.vaultbook.app.core.Lang;
import com.vaultbook.app.ui.AppLifecycleCallbacks;
import com.vaultbook.app.ui.Session;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ThreadFactory;

/** Application host: owns the vault session, store, sync client and background worker. */
public class App extends Application {
    private static App instance;
    public static App get() { return instance; }

    // NOTE: field initializers run before Application.attachBaseContext(), so creating
    // anything that needs a Context here (Prefs/Store/SyncService) throws an NPE at
    // class-init time. Everything Context-bound is created lazily in onCreate().
    public Prefs prefs;
    public Store store;
    public SyncService sync;
    private Attachments attachments;

    private final Session session = new Session();
    private final DraftStash drafts = new DraftStash();
    private final ThreadFactory threadFactory = new DaemonThreadFactory();
    private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor(threadFactory);
    private final ScreenOffReceiver screenOffReceiver = new ScreenOffReceiver();
    private boolean receiverRegistered = false;

    @Override public void onCreate() {
        super.onCreate();
        instance = this;
        prefs = new Prefs(this);
        Lang.init(prefs.language(), java.util.Locale.getDefault().getLanguage());
        store = new Store(this);
        sync = new SyncService(this);
        session.attach(this);
        registerLifecycle();
    }

    public void registerScreenOffReceiver() {
        if (!receiverRegistered) {
            IntentFilter f = new IntentFilter(Intent.ACTION_SCREEN_OFF);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                registerReceiver(screenOffReceiver, f, Context.RECEIVER_NOT_EXPORTED);
            } else {
                registerReceiver(screenOffReceiver, f);
            }
            receiverRegistered = true;
        }
    }

    public void unregisterScreenOffReceiver() {
        if (receiverRegistered) {
            try { unregisterReceiver(screenOffReceiver); } catch (Exception e) { /* ignore */ }
            receiverRegistered = false;
        }
    }

    /** Called when the screen turns off so returning later applies the auto-lock timeout. */
    public void markBackgrounded() { lastBackgroundAt = System.currentTimeMillis(); }
    private volatile long lastBackgroundAt = 0;
    public long lastBackgroundAt() { return lastBackgroundAt; }

    public void requestReSync(int delayMs) {
        scheduler.schedule(new ResyncTask(delayMs), delayMs, java.util.concurrent.TimeUnit.MILLISECONDS);
    }

    public synchronized Attachments attachments() {
        if (attachments == null) attachments = new Attachments(this);
        return attachments;
    }

    public Prefs prefs() { return prefs; }
    public Store store() { return store; }
    public SyncService sync() { return sync; }

    public Session getSession() { return session; }
    public DraftStash drafts() { return drafts; }
    public ScheduledExecutorService scheduler() { return scheduler; }

    private final Application.ActivityLifecycleCallbacks lcb = new AppLifecycleCallbacks();

    private void registerLifecycle() {
        registerActivityLifecycleCallbacks(lcb);
    }

    /** Thread factory that creates daemon threads. Top-level to avoid anonymous inner classes. */
    public static final class DaemonThreadFactory implements ThreadFactory {
        public Thread newThread(Runnable r) {
            Thread t = new Thread(r, "vaultbook-worker");
            t.setDaemon(true);
            return t;
        }
    }

    /** Screen-off receiver that notifies the current App instance. */
    public static final class ScreenOffReceiver extends BroadcastReceiver {
        public void onReceive(Context ctx, Intent intent) {
            App app = App.get();
            if (app == null || intent == null) return;
            if (Intent.ACTION_SCREEN_OFF.equals(intent.getAction())) {
                app.getSession().invalidateLastInteraction();
                app.markBackgrounded();
            }
        }
    }

    /** Resync task run by the background scheduler. */
    public static final class ResyncTask implements java.lang.Runnable {
        private final int delayMs;
        public ResyncTask(int delayMs) { this.delayMs = delayMs; }
        public void run() {
            App app = App.get();
            if (app == null) return;
            Session session = app.getSession();
            if (session.isLocked()) return;
            if (!session.vaultDoc().webdav.configured()) return;
            Log.d("VaultBook", "auto sync in " + delayMs + "ms");
            try { app.sync.runOnce(session, false); } catch (Exception e) {
                Log.w("VaultBook", "auto sync failed", e);
            }
        }
    }
}
