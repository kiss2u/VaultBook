package com.vaultbook.app.ui;

import android.hardware.camera2.CameraCaptureSession;
import android.hardware.camera2.CaptureRequest;
import android.hardware.camera2.TotalCaptureResult;
/** Still-capture callback: completion does not mean the JPEG is in the reader yet. */
public final class CamCaptureCallback extends CameraCaptureSession.CaptureCallback {
    @Override public void onCaptureCompleted(CameraCaptureSession s, CaptureRequest req, TotalCaptureResult result) {
        // 1.0.24: JPEG delivery is driven by the one-shot ImageReader listener
        // installed in CameraActivity.capture(), with a bounded timeout.
    }
}
