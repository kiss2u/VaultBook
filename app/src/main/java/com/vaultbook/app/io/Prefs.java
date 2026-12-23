package com.vaultbook.app.io;

import android.content.Context;
import android.content.SharedPreferences;

/** Non-secret app preferences (theme, lock timeout, biometric enrollment flags, etc.). */
public final class Prefs {
    public static final String THEME_SYSTEM = "system";
    public static final String THEME_LIGHT = "light";
    public static final String THEME_DARK = "dark";

    private final SharedPreferences p;

    public Prefs(Context ctx) {
        p = ctx.getSharedPreferences("vaultbook_prefs", Context.MODE_PRIVATE);
    }

    public static final String LANG_SYSTEM = "system";
    public static final String LANG_ZH = "zh";
    public static final String LANG_EN = "en";
    public static final String LANG_JA = "ja";

    public String language() { return p.getString("language", LANG_SYSTEM); }
    public void setLanguage(String v) { p.edit().putString("language", v).apply(); }

    public String theme() { return p.getString("theme", THEME_SYSTEM); }
    public void setTheme(String t) { p.edit().putString("theme", t).apply(); }

    public boolean biometricUnlock() { return p.getBoolean("biometric_unlock", false); }
    public void setBiometricUnlock(boolean v) { p.edit().putBoolean("biometric_unlock", v).apply(); }

    public boolean clipboardClear() { return p.getBoolean("clipboard_clear", true); }
    public void setClipboardClear(boolean v) { p.edit().putBoolean("clipboard_clear", v).apply(); }

    public int lockTimeoutSeconds() { return p.getInt("lock_timeout", 60); }
    public void setLockTimeoutSeconds(int v) { p.edit().putInt("lock_timeout", v).apply(); }

    public boolean confirmDownloads() { return p.getBoolean("confirm_downloads", true); }
    public void setConfirmDownloads(boolean v) { p.edit().putBoolean("confirm_downloads", v).apply(); }

    public boolean secureScreen() { return p.getBoolean("secure_screen", false); }
    public void setSecureScreen(boolean v) { p.edit().putBoolean("secure_screen", v).apply(); }

    public boolean useKeychainWrap() { return p.getBoolean("keychain_wrap", false); }
    public void setKeychainWrap(boolean v) { p.edit().putBoolean("keychain_wrap", v).apply(); }

    public boolean silentUpdateCheck() { return p.getBoolean("silent_update_check", true); }
    public void setSilentUpdateCheck(boolean v) { p.edit().putBoolean("silent_update_check", v).apply(); }

    public long lastUpdateCheckAt() { return p.getLong("last_update_check_at", 0); }
    public void setLastUpdateCheckAt(long v) { p.edit().putLong("last_update_check_at", v).apply(); }

    public String lastNotifiedUpdate() { return p.getString("last_notified_update", ""); }
    public void setLastNotifiedUpdate(String v) { p.edit().putString("last_notified_update", v).apply(); }

    public String getString(String k, String def) { return p.getString(k, def); }
    public void putString(String k, String v) { p.edit().putString(k, v).apply(); }
    public boolean getBool(String k, boolean def) { return p.getBoolean(k, def); }
    public void putBool(String k, boolean v) { p.edit().putBoolean(k, v).apply(); }
    public int getInt(String k, int def) { return p.getInt(k, def); }
    public void putInt(String k, int v) { p.edit().putInt(k, v).apply(); }
    public long getLong(String k, long def) { return p.getLong(k, def); }
    public void putLong(String k, long v) { p.edit().putLong(k, v).apply(); }
}
