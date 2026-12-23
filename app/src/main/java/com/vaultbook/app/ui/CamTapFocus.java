package com.vaultbook.app.ui;

import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;

/** Tap-to-focus, pinch zoom (1x-3x) and double-tap zoom toggle. */
public final class CamTapFocus implements View.OnTouchListener {
    private final ScaleGestureDetector scaler;
    private final GestureDetector gestures;

    public CamTapFocus(CameraActivity a) {
        scaler = new ScaleGestureDetector(a, new PinchListener(a));
        gestures = new GestureDetector(a, new TapGestureListener(a));
    }

    @Override public boolean onTouch(View v, MotionEvent e) {
        scaler.onTouchEvent(e);
        if (!scaler.isInProgress()) gestures.onTouchEvent(e);
        return true;
    }
}
