package com.vaultbook.app.ui;

import android.widget.SeekBar;

/** Top-level SeekBar listener that forwards the progress value. */
public final class SimpleSeekBarListener implements SeekBar.OnSeekBarChangeListener {
    public interface OnProgress { void run(int progress, boolean fromUser); }

    private final OnProgress onProgress;

    public SimpleSeekBarListener(OnProgress onProgress) { this.onProgress = onProgress; }

    @Override public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
        if (onProgress != null) onProgress.run(progress, fromUser);
    }

    @Override public void onStartTrackingTouch(SeekBar seekBar) { }

    @Override public void onStopTrackingTouch(SeekBar seekBar) { }
}
