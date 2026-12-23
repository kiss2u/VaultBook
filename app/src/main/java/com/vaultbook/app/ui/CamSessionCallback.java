package com.vaultbook.app.ui;

import android.hardware.camera2.CameraCaptureSession;
import android.view.Surface;

/** Capture-session configuration callback: hands the surfaces to the
 * activity, which owns the repeating preview request (AF/zoom/regions). */
public final class CamSessionCallback extends CameraCaptureSession.StateCallback {
    private final CameraActivity activity;
    private final Surface surface;
    private final Surface analysis;
    public CamSessionCallback(CameraActivity a, Surface surface, Surface analysis) {
        activity = a; this.surface = surface; this.analysis = analysis;
    }
    @Override public void onConfigured(CameraCaptureSession s) {
        activity.setSession(s);
        activity.startPreview(surface, analysis);
    }
    @Override public void onConfigureFailed(CameraCaptureSession s) {
        activity.onSessionConfigureFailed();
    }
}
