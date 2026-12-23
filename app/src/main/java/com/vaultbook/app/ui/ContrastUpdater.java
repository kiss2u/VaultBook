package com.vaultbook.app.ui;

/** Adapter: SimpleSeekBarListener -> ScanActivity contrast. */
final class ContrastUpdater implements SimpleSeekBarListener.OnProgress {
    private final ScanActivity activity;
    ContrastUpdater(ScanActivity a) { activity = a; }
    public void run(int progress, boolean fromUser) {
        activity.setContrast(progress / 100f);
        if (fromUser) activity.scheduleProcess();
    }
}
