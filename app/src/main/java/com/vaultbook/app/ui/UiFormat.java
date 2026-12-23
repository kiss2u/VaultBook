package com.vaultbook.app.ui;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public final class UiFormat {
    private UiFormat() {}

    /** "3 分钟前" / "昨天 14:02" / "2026-11-01". */
    public static String when(long millis) {
        if (millis <= 0) return "从未";
        long delta = System.currentTimeMillis() - millis;
        if (delta < 60_000) return "刚刚";
        if (delta < 3600_000) return (delta / 60_000) + " 分钟前";
        if (delta < 24 * 3600_000L) return (delta / 3600_000) + " 小时前";
        if (delta < 48 * 3600_000L) return "昨天";
        return new SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(new Date(millis));
    }

    public static String duration(int seconds) {
        if (seconds <= 0) return "立即";
        if (seconds < 60) return seconds + " 秒";
        return (seconds / 60) + " 分钟";
    }

    public static String bytes(long b) {
        if (b < 1024) return b + " B";
        if (b < 1024 * 1024) return String.format(Locale.US, "%.1f KB", b / 1024.0);
        return String.format(Locale.US, "%.1f MB", b / (1024.0 * 1024.0));
    }
}
