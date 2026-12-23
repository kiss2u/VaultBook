package com.vaultbook.app.ui;

import android.media.Image;
import android.media.ImageReader;

/** Camera2 live-frame callback: keeps only the newest YUV frame and hands it to the activity. */
public final class CamFrameListener implements ImageReader.OnImageAvailableListener {
    private final CameraActivity activity;

    public CamFrameListener(CameraActivity a) { activity = a; }

    @Override public void onImageAvailable(ImageReader reader) {
        Image image = null;
        try {
            image = reader.acquireLatestImage();
            if (image != null) activity.onYuvFrame(image);
        } catch (Exception e) {
            activity.onFrameError();
        } finally {
            if (image != null) image.close();
        }
    }
}
