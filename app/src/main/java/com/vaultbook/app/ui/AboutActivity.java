package com.vaultbook.app.ui;

import android.os.Bundle;
import com.vaultbook.app.core.Lang;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.vaultbook.app.R;

/** Security-model explainer + version info. */
public class AboutActivity extends BaseActivity {

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        build();
    }

    private void build() {
        LinearLayout page = Ui.column(this);
        page.setBackgroundColor(Ui.bg(this));
        LinearLayout bar = Ui.row(this);
        bar.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 16), Ui.dp(this, 6));
        TextView back = Ui.iconButton(this, R.drawable.ic_back);
        back.setOnClickListener(v -> finish());
        bar.addView(back);
        bar.addView(topTitle(Lang.t(67)));
        page.addView(bar);

        LinearLayout body = Ui.column(this);
        body.setPadding(Ui.dp(this, 22), Ui.dp(this, 4), Ui.dp(this, 22), Ui.dp(this, 40));

        TextView logo = Ui.text(this, Lang.t(68), 30, Ui.primary(this), true);
        body.addView(logo);
        TextView ver = Ui.caption(this, "VaultBook " + versionName() + Lang.t(69));
        body.addView(ver);
        body.addView(Ui.space(this, 18));

        body.addView(card(Lang.t(70),
                Lang.t(71)
                + Lang.t(72)
                + Lang.t(73)));
        body.addView(card(Lang.t(74),
                Lang.t(75)
                + Lang.t(76)
                + Lang.t(77)
                + Lang.t(78)));
        body.addView(card(Lang.t(79),
                Lang.t(80)
                + Lang.t(81)
                + Lang.t(82)));
        body.addView(card(Lang.t(83),
                Lang.t(84)
                + Lang.t(85)
                + Lang.t(86)));
        body.addView(card(Lang.t(87),
                Lang.t(88)
                + Lang.t(89)));

        body.addView(Ui.space(this, 18));
        TextView footer = Ui.caption(this, Lang.t(90));
        footer.setGravity(android.view.Gravity.CENTER);
        body.addView(footer);

        page.addView(Ui.scroll(this, body));
        setBody(page);
    }

    /** Reads the real version from the manifest so About can never go stale. */
    private String versionName() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (Exception e) {
            return "1.0.7";
        }
    }

    private View card(String title, String text) {
        LinearLayout c = Ui.column(this);
        c.setBackground(Ui.rounded(this, Ui.surface(this), 16));
        LinearLayout.LayoutParams lp = Ui.matchWrap();
        lp.bottomMargin = Ui.dp(this, 10);
        c.setLayoutParams(lp);
        c.setPadding(Ui.dp(this, 16), Ui.dp(this, 14), Ui.dp(this, 16), Ui.dp(this, 14));
        TextView t = Ui.text(this, title, 16, Ui.text(this), true);
        c.addView(t);
        TextView b = Ui.text(this, text, 13, Ui.text2(this), false);
        b.setPadding(0, Ui.dp(this, 8), 0, 0);
        c.addView(b);
        return c;
    }
}
