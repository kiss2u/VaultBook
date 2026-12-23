package com.vaultbook.app.ui;

import android.hardware.camera2.CameraCaptureSession;
import android.hardware.camera2.CaptureRequest;
import android.hardware.camera2.CaptureResult;
import android.hardware.camera2.TotalCaptureResult;

/** Watches AF state on the repeating preview; asks the activity to
 * re-trigger AF when focus stays unlocked (monitor QR hunting). */
public final class PreviewCaptureCallback extends CameraCaptureSession.CaptureCallback {
    private final CameraActivity activity;
    public PreviewCaptureCallback(CameraActivity a) { activity = a; }
    @Override public void onCaptureCompleted(CameraCaptureSession s, CaptureRequest req,
                                             TotalCaptureResult result) {
        Integer state = result.get(CaptureResult.CONTROL_AF_STATE);
        activity.onAfState(state == null ? -1 : state);
    }
}
