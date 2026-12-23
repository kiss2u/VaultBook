package com.vaultbook.app.ui;

/** Runnable that shows a toast on the UI thread. */
public final class ToastTask implements Runnable {
    private final BaseActivity activity;
    private final String message;
    public ToastTask(BaseActivity a, String msg) { activity = a; message = msg; }
    public void run() { activity.toast(message); }
}
