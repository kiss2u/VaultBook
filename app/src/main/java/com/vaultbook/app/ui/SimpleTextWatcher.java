package com.vaultbook.app.ui;

import android.text.Editable;
import android.text.TextWatcher;

/** Top-level TextWatcher (d8 mis-compiles anonymous inner classes that hold an outer reference). */
public final class SimpleTextWatcher implements TextWatcher {
    public interface OnChange { void run(CharSequence text); }

    private final OnChange onChange;

    public SimpleTextWatcher(OnChange onChange) { this.onChange = onChange; }

    @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }

    @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
        if (onChange != null) onChange.run(s);
    }

    @Override public void afterTextChanged(Editable s) { }
}
