package com.vaultbook.app.ui;

import android.content.res.ColorStateList;
import android.view.View;
import android.widget.EditText;
import android.widget.TextView;

import com.vaultbook.app.R;

/** Toggles password visibility on the eye button. */
public final class EyeToggleListener implements View.OnClickListener {
    private final AccountEditActivity activity;
    private final EditText password;
    private final TextView eye;

    public EyeToggleListener(AccountEditActivity activity, EditText password, TextView eye) {
        this.activity = activity;
        this.password = password;
        this.eye = eye;
    }

    @Override public void onClick(View v) {
        activity.passwordVisible = !activity.passwordVisible;
        password.setInputType(android.text.InputType.TYPE_CLASS_TEXT | (activity.passwordVisible
                ? android.text.InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
                : android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD));
        eye.setCompoundDrawablesWithIntrinsicBounds(activity.passwordVisible
                ? R.drawable.ic_eye : R.drawable.ic_eye_off, 0, 0, 0);
        eye.setCompoundDrawableTintList(ColorStateList.valueOf(Ui.text(activity)));
        eye.setCompoundDrawablePadding(Ui.dp(activity, 10));
    }
}
