package com.vaultbook.app.ui;

import android.widget.TextView;
import com.vaultbook.app.core.Lang;

/** Adapter: SimpleSeekBarListener -> password length label. */
final class PwGenProgress implements SimpleSeekBarListener.OnProgress {
    private final int[] len;
    private final TextView label;
    PwGenProgress(int[] len, TextView label) { this.len = len; this.label = label; }
    public void run(int progress, boolean fromUser) {
        len[0] = progress + 8;
        label.setText(Lang.t(202) + len[0]);
    }
}
