package com.vaultbook.app.core;

/** Process-lifetime stash of one unsaved form, promoted to pending on auto-lock. */
public final class DraftStash {
    public interface Source {
        /** Returns the current draft, or null when the form is already saved/discarded. */
        FormDraft captureDraft();
        /** False once the form's activity has been destroyed. */
        boolean isAlive();
    }

    private FormDraft candidate;
    private FormDraft pending;
    private Source active;
    private Source candidateSource;
    private Source pendingSource;
    private Source lockedSource;
    private int foregroundActivities;

    /** Mirrors ActivityLifecycleCallbacks so onDestroy can tell a background
     * relaunch (keep the candidate) from a normal foreground leave (discard). */
    public synchronized void activityResumed() { foregroundActivities++; }

    public synchronized void activityPaused() {
        if (--foregroundActivities < 0) foregroundActivities = 0;
    }

    public synchronized boolean isForeground() { return foregroundActivities > 0; }

    public synchronized void setActive(Source source) { active = source; }

    public synchronized void clearActive(Source source) {
        if (active == source) active = null;
    }

    public synchronized void capture(Source source) {
        FormDraft draft = source.captureDraft();
        if (draft == null) return;
        candidate = draft;
        candidateSource = source;
    }

    /** Called by auto-lock before the vault is locked and the form is finished. */
    public synchronized void onLock() {
        if (active != null) capture(active);
        if (candidate == null) return;
        pending = candidate;
        pendingSource = candidateSource;
        lockedSource = candidateSource;
    }

    public synchronized FormDraft peek() { return pending; }

    /** Consumes the pending draft only when it belongs to the requested form. */
    public synchronized FormDraft take(String form, String entryId) {
        if (pending == null || !pending.matches(form, entryId)) {
            clearAll();
            return null;
        }
        FormDraft draft = pending;
        clearAll();
        return draft;
    }

    /** Drops drafts owned by a form that was saved, discarded or left normally. */
    public synchronized void discard(Source source) {
        if (source == lockedSource) return;
        if (candidateSource == source) {
            candidate = null;
            candidateSource = null;
        }
        if (pendingSource == source) {
            pending = null;
            pendingSource = null;
        }
    }

    /** A form's onDestroy discards only while the app has a resumed activity.
     * A singleTask relaunch destroys the form while the app is backgrounded, so
     * the candidate must survive until onLock on MainActivity's resume. */
    public synchronized void discardOnDestroy(Source source) {
        if (isForeground()) discard(source);
    }

    /** MainActivity resumed without a lock: the user has moved on, so a
     * candidate from a form the relaunch destroyed must never be restored. */
    public synchronized void dropDestroyedCandidate() {
        if (candidateSource != null && !candidateSource.isAlive()) {
            candidate = null;
            candidateSource = null;
        }
    }

    public synchronized void clearForEntry(String form, String entryId) {
        if ((candidate != null && candidate.matches(form, entryId))
                || (pending != null && pending.matches(form, entryId))) clearAll();
    }

    public synchronized void clearAll() {
        candidate = null;
        pending = null;
        active = null;
        candidateSource = null;
        pendingSource = null;
        lockedSource = null;
    }
}
