package com.vaultbook.app.ui;

import android.hardware.camera2.CameraDevice;
import com.vaultbook.app.core.Lang;

/** CameraDevice state callback. */
public final class CamDeviceCallback extends CameraDevice.StateCallback {
    private final CameraActivity activity;
    public CamDeviceCallback(CameraActivity a) { activity = a; }

    @Override public void onOpened(CameraDevice camera) { activity.onDeviceOpened(camera); activity.createSession(); }

    @Override public void onDisconnected(CameraDevice camera) {
        camera.close();
        activity.deviceClosed();
        activity.toastOnUi(Lang.t(246));
    }

    @Override public void onError(CameraDevice camera, int error) {
        camera.close();
        activity.deviceClosed();
        activity.toastOnUi(Lang.t(247) + error);
    }
}
