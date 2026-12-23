package com.vaultbook.app.ui;

import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.View;

/** Tap-to-focus + double-tap zoom (named class for d8). */
public final class TapGestureListener extends GestureDetector.SimpleOnGestureListener {
    private final CameraActivity activity;
    public TapGestureListener(CameraActivity a) { activity = a; }
    @Override public boolean onSingleTapUp(MotionEvent e) {
        View v = activity.previewView();
        int w = v.getWidth() > 0 ? v.getWidth() : 1;
        int h = v.getHeight() > 0 ? v.getHeight() : 1;
        activity.focusAt(e.getX() / w, e.getY() / h, e.getX(), e.getY());
        return true;
    }
    @Override public boolean onDoubleTap(MotionEvent e) {
        activity.setZoom(activity.zoom() > 1.4f ? 1f : 2f);
        return true;
    }
}
