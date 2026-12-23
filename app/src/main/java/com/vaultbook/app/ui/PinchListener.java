package com.vaultbook.app.ui;

import android.view.ScaleGestureDetector;

/** Pinch zoom listener (named class: d8 8.2.2 cannot handle anonymous). */
public final class PinchListener extends ScaleGestureDetector.SimpleOnScaleGestureListener {
    private final CameraActivity activity;
    private float base = 1f;
    public PinchListener(CameraActivity a) { activity = a; }
    @Override public boolean onScaleBegin(ScaleGestureDetector d) {
        base = activity.zoom();
        return true;
    }
    @Override public boolean onScale(ScaleGestureDetector d) {
        activity.setZoom(base * d.getScaleFactor());
        return true;
    }
}
