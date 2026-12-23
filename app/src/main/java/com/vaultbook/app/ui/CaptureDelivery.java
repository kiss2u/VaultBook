package com.vaultbook.app.ui;

/** Runnable that delivers the captured JPEG on the UI thread. */
public final class CaptureDelivery implements Runnable {
    private final CameraActivity activity;
    private final byte[] jpeg;
    public CaptureDelivery(CameraActivity a, byte[] jpeg) { activity = a; this.jpeg = jpeg; }
    public void run() { activity.handleCapture(jpeg); }
}
