package com.vaultbook.app.ui;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;

public final class ClipboardX {
    private ClipboardX() {}

    public static void copy(Context c, String label, String text, boolean autoClear) {
        ClipboardManager cm = (ClipboardManager) c.getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm == null) return;
        cm.setPrimaryClip(ClipData.newPlainText(label, text));
        if (autoClear) {
            Toast.makeText(c, "已复制，" + 30 + " 秒后自动清除剪贴板", Toast.LENGTH_SHORT).show();
            new Handler(Looper.getMainLooper()).postDelayed(() -> {
                try {
                    if (!cm.hasPrimaryClip()) return;
                    ClipData clip = cm.getPrimaryClip();
                    if (clip != null && clip.getItemCount() > 0) {
                        CharSequence cur = clip.getItemAt(0).getText();
                        if (cur != null && cur.toString().equals(text)) {
                            if (Build.VERSION.SDK_INT >= 28) {
                                cm.clearPrimaryClip();
                            } else {
                                cm.setPrimaryClip(ClipData.newPlainText("", ""));
                            }
                        }
                    }
                } catch (Exception ignored) { }
            }, 30000);
        }
    }
}
