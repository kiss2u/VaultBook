package com.vaultbook.app.ui;

import java.text.SimpleDateFormat;
import com.vaultbook.app.core.Lang;
import java.util.Date;
import java.util.Locale;

public final class UiFormat {
    private UiFormat() {}

    /** Lang.t(538) / Lang.t(539) / "2026-11-01". */
    public static String when(long millis) {
        if (millis <= 0) return Lang.t(540);
        long delta = System.currentTimeMillis() - millis;
        if (delta < 60_000) return Lang.t(541);
        if (delta < 3600_000) return (delta / 60_000) + Lang.t(542);
        if (delta < 24 * 3600_000L) return (delta / 3600_000) + Lang.t(543);
        if (delta < 48 * 3600_000L) return Lang.t(544);
        return new SimpleDateFormat("yyyy-MM-dd", com.vaultbook.app.core.Lang.locale()).format(new Date(millis));
    }

    public static String duration(int seconds) {
        if (seconds <= 0) return Lang.t(471);
        if (seconds < 60) return seconds + Lang.t(324);
        return (seconds / 60) + Lang.t(472);
    }

    public static String bytes(long b) {
        if (b < 1024) return b + " B";
        if (b < 1024 * 1024) return String.format(Locale.US, "%.1f KB", b / 1024.0);
        return String.format(Locale.US, "%.1f MB", b / (1024.0 * 1024.0));
    }
}
