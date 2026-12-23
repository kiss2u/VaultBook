package com.vaultbook.app.ui;

/** Adapter: SimpleTextWatcher -> OtpEditActivity preview / code counter. */
final class OtpUpdater implements SimpleTextWatcher.OnChange {
    private final OtpEditActivity activity;
    private final boolean preview;
    OtpUpdater(OtpEditActivity a, boolean preview) { activity = a; this.preview = preview; }
    public void run(CharSequence text) {
        if (preview) activity.updatePreview();
        else activity.updateCodeCount();
    }
}
