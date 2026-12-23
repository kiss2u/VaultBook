package com.vaultbook.app.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

/** Four rounded corner brackets marking the scan area: no full border. */
public final class ScanGuideView extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF arc = new RectF();
    private final float stroke;
    private final float radius;
    private final float arm;

    /** @param armPx total arm length of one bracket, measured from the corner. */
    public ScanGuideView(Context c, float strokePx, float radiusPx, float armPx) {
        super(c);
        stroke = strokePx;
        radius = radiusPx;
        arm = Math.max(armPx, radiusPx * 2f);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(strokePx);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setColor(Color.WHITE);
    }

    /** Decode feedback: brackets turn green. */
    public void setDone(boolean done) {
        paint.setColor(done ? Color.parseColor("#4ED18A") : Color.WHITE);
        invalidate();
    }

    @Override protected void onDraw(Canvas canvas) {
        float i = stroke / 2f;
        float l = i, t = i, r = getWidth() - i, b = getHeight() - i;
        float rad = Math.min(radius, Math.min(getWidth(), getHeight()) / 2f - i);
        float leg = Math.max(0, arm - rad);
        // top-left
        arc.set(l, t, l + 2 * rad, t + 2 * rad);
        canvas.drawArc(arc, 180, 90, false, paint);
        canvas.drawLine(l, t + rad, l, t + rad + leg, paint);
        canvas.drawLine(l + rad, t, l + rad + leg, t, paint);
        // top-right
        arc.set(r - 2 * rad, t, r, t + 2 * rad);
        canvas.drawArc(arc, 270, 90, false, paint);
        canvas.drawLine(r, t + rad, r, t + rad + leg, paint);
        canvas.drawLine(r - rad, t, r - rad - leg, t, paint);
        // bottom-right
        arc.set(r - 2 * rad, b - 2 * rad, r, b);
        canvas.drawArc(arc, 0, 90, false, paint);
        canvas.drawLine(r, b - rad, r, b - rad - leg, paint);
        canvas.drawLine(r - rad, b, r - rad - leg, b, paint);
        // bottom-left
        arc.set(l, b - 2 * rad, l + 2 * rad, b);
        canvas.drawArc(arc, 90, 90, false, paint);
        canvas.drawLine(l, b - rad, l, b - rad - leg, paint);
        canvas.drawLine(l + rad, b, l + rad + leg, b, paint);
    }
}
