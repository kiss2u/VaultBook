package com.vaultbook.app.core;

/**
 * One-shot gate for a still capture whose JPEG arrives asynchronously.
 * The image listener and the timeout race to settle it; whichever wins runs
 * exactly once. Pure Java so the race and the timeout are unit-testable.
 */
public final class CaptureWait {
    /** Platform scheduling hook (a camera Handler in the app, a fake in tests). */
    public interface Scheduler {
        void schedule(long delayMs, Runnable task);
        void cancel(Runnable task);
    }

    /** What to do when the JPEG arrives or the bounded wait expires. */
    public interface Actions {
        void onImage();
        void onTimeout();
    }

    private final Scheduler scheduler;
    private final Actions actions;
    private final Runnable timeoutTask = this::expire;
    private boolean settled;

    public CaptureWait(Scheduler scheduler, Actions actions) {
        this.scheduler = scheduler;
        this.actions = actions;
    }

    public synchronized void start(long timeoutMs) {
        settled = false;
        scheduler.schedule(timeoutMs, timeoutTask);
    }

    /** Called by the ImageReader listener; false means the timeout already won. */
    public synchronized boolean imageArrived() {
        if (settled) return false;
        settled = true;
        scheduler.cancel(timeoutTask);
        actions.onImage();
        return true;
    }

    private synchronized void expire() {
        if (settled) return;
        settled = true;
        actions.onTimeout();
    }

    public synchronized void cancel() {
        if (settled) return;
        settled = true;
        scheduler.cancel(timeoutTask);
    }

    public synchronized boolean settled() { return settled; }
}
