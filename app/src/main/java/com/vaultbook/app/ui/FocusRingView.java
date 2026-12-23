package com.vaultbook.app.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.view.View;

/** Tap-to-focus indicator ring. */
public final class FocusRingView extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    public FocusRingView(Context c) {
        super(c);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(Ui.dp(c, 2));
        paint.setColor(Color.parseColor("#FFD54F"));
        setVisibility(GONE);
    }
    @Override protected void onDraw(Canvas canvas) {
        float r = Math.min(getWidth(), getHeight()) / 2f - paint.getStrokeWidth();
        canvas.drawCircle(getWidth() / 2f, getHeight() / 2f, r, paint);
    }
}
