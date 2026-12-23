package com.vaultbook.app.ui;

import android.app.Activity;
import android.app.Application;
import android.content.Intent;
import android.os.Bundle;

import com.vaultbook.app.App;

/** Activity lifecycle callbacks that enforce auto-lock after the app goes to the background. */
public final class AppLifecycleCallbacks implements Application.ActivityLifecycleCallbacks {
    private int active = 0;
    private long backgroundAt = 0;

    @Override public void onActivityResumed(Activity a) {
        active++;
        App app = App.get();
        if (app != null) app.drafts().activityResumed();
        if (active != 1) return;
        long since = backgroundAt;
        backgroundAt = 0;
        String simple = a.getClass().getSimpleName();
        if (simple.contains("Unlock")) return;
        if (app == null) return;
        int timeout = app.prefs.lockTimeoutSeconds();
        boolean timedOut = timeout > 0 && since > 0
                && System.currentTimeMillis() - since > timeout * 1000L;
        if (app.getSession().isLocked() || timedOut) {
            app.drafts().onLock();
            app.getSession().lock(false);
            Intent i = new Intent(a, com.vaultbook.app.ui.UnlockActivity.class);
            i.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP);
            a.startActivity(i);
            a.finish();
        } else if (a instanceof MainActivity) {
            app.drafts().dropDestroyedCandidate();
        }
    }

    @Override public void onActivityPaused(Activity a) {
        if (--active <= 0) {
            active = 0;
            App app = App.get();
            if (app != null) app.getSession().invalidateLastInteraction();
            backgroundAt = System.currentTimeMillis();
        }
        App resumedApp = App.get();
        if (resumedApp != null) resumedApp.drafts().activityPaused();
    }

    @Override public void onActivityCreated(Activity a, Bundle b) {}
    @Override public void onActivityStarted(Activity a) {}
    @Override public void onActivityStopped(Activity a) {}
    @Override public void onActivitySaveInstanceState(Activity a, Bundle b) {}
    @Override public void onActivityDestroyed(Activity a) {}
}
