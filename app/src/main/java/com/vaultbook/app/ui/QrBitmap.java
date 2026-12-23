package com.vaultbook.app.ui;

import android.graphics.Bitmap;
import android.graphics.Color;

import com.vaultbook.app.core.qr.QrEncoder;

/** Renders a QR symbol into a Bitmap with a quiet zone. */
public final class QrBitmap {
    private QrBitmap() {}

    public static Bitmap render(String text, int targetPx) {
        QrEncoder.Symbol s = QrEncoder.encode(text, QrEncoder.M);
        int quiet = 4;
        int modules = s.size + quiet * 2;
        int scale = Math.max(1, targetPx / modules);
        int px = modules * scale;
        int[] argb = new int[px * px];
        for (int y = 0; y < px; y++) {
            for (int x = 0; x < px; x++) {
                int mx = x / scale - quiet, my = y / scale - quiet;
                boolean dark = mx >= 0 && my >= 0 && mx < s.size && my < s.size && s.get(mx, my);
                argb[y * px + x] = dark ? Color.BLACK : Color.WHITE;
            }
        }
        return Bitmap.createBitmap(argb, px, px, Bitmap.Config.ARGB_8888);
    }
}
