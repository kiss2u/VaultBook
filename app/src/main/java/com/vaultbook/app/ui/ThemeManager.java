package com.vaultbook.app.ui;

import android.app.Activity;
import android.content.Context;

import com.vaultbook.app.R;
import com.vaultbook.app.io.Prefs;

public final class ThemeManager {
    private ThemeManager() {}

    private static String mode(Context c) {
        return new Prefs(c).theme();
    }

    public static boolean isDarkEffective(Context c) {
        String mode = mode(c);
        if (mode.equals(Prefs.THEME_DARK)) return true;
        if (mode.equals(Prefs.THEME_LIGHT)) return false;
        int night = c.getResources().getConfiguration().uiMode
                & android.content.res.Configuration.UI_MODE_NIGHT_MASK;
        return night == android.content.res.Configuration.UI_MODE_NIGHT_YES;
    }

    public static void apply(Activity a) {
        a.setTheme(isDarkEffective(a) ? R.style.Theme_VaultBook_Dark : R.style.Theme_VaultBook_Light);
        a.getWindow().setBackgroundDrawableResource(isDarkEffective(a) ? R.color.dark_bg : R.color.light_bg);
    }
}
