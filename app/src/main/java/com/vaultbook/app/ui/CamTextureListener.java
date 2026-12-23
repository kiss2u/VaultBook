package com.vaultbook.app.ui;

import android.graphics.SurfaceTexture;
import android.view.TextureView;

/** TextureView callback: opens the camera once the preview texture exists. */
public final class CamTextureListener implements TextureView.SurfaceTextureListener {
    private final CameraActivity activity;
    public CamTextureListener(CameraActivity a) { activity = a; }

    @Override public void onSurfaceTextureAvailable(SurfaceTexture texture, int width, int height) {
        activity.surfaceReady(texture);
    }

    @Override public void onSurfaceTextureSizeChanged(SurfaceTexture texture, int width, int height) {
        activity.refreshPreviewMatrix();
    }

    @Override public boolean onSurfaceTextureDestroyed(SurfaceTexture texture) {
        // The activity releases the Surface itself (surfaceGone) so a stale
        // Surface cannot outlive the texture; returning true frees the texture.
        activity.surfaceGone();
        return true;
    }

    @Override public void onSurfaceTextureUpdated(SurfaceTexture texture) { }
}
