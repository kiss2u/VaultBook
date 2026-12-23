package com.vaultbook.app.ui;

/** Adapter: SimpleTextWatcher -> AccountEditActivity#updateStrength (avoids inner classes). */
final class StrengthUpdater implements SimpleTextWatcher.OnChange {
    private final AccountEditActivity activity;
    StrengthUpdater(AccountEditActivity a) { activity = a; }
    public void run(CharSequence text) { activity.updateStrength(); }
}
