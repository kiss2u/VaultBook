package com.vaultbook.app.ui;

/** Adapter: SimpleTextWatcher -> MainActivity search query update. */
final class SearchUpdater implements SimpleTextWatcher.OnChange {
    private final MainActivity activity;
    SearchUpdater(MainActivity a) { activity = a; }
    public void run(CharSequence text) { activity.onSearchChanged(text.toString().trim()); }
}
