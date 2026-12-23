package com.vaultbook.app.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.MotionEvent;
import android.view.View;

import com.vaultbook.app.core.CropGeometry;
import com.vaultbook.app.core.ScanFx;

/** Draggable crop rectangle drawn over the FIT_CENTER scan preview. */
final class CropOverlay extends View {
    interface Listener { void onCropChanged(ScanFx.Rect crop); }

    private final Paint shade = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint outline = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint grip = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint gripInner = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int touchRadius, gripSize;

    private Listener listener;
    private ScanFx.Rect crop, displayed;
    private int sourceW, sourceH, minSize;
    private boolean ready;
    private int mode;
    private ScanFx.Rect dragStart;
    private int downX, downY;

    CropOverlay(Context context) {
        super(context);
        shade.setColor(0x99000000);
        outline.setStyle(Paint.Style.STROKE);
        outline.setColor(0xFF111111);
        grip.setStyle(Paint.Style.FILL);
        grip.setColor(0xFF111111);
        gripInner.setStyle(Paint.Style.FILL);
        gripInner.setColor(0xFFFFFFFF);
        setClickable(true);
        touchRadius = dp(22);
        gripSize = dp(14);
        outline.setStrokeWidth(dp(2));
    }

    private int dp(float value) {
        return Math.max(1, Math.round(value * getResources().getDisplayMetrics().density));
    }

    void setListener(Listener l) { listener = l; }

    /** displayed = source region shown in the preview; crop = editable source rectangle. */
    void configure(ScanFx.Rect crop, ScanFx.Rect displayed, int sourceW, int sourceH) {
        if (crop == null || displayed == null || sourceW <= 0 || sourceH <= 0) { ready = false; return; }
        this.crop = crop.clampInside(sourceW, sourceH);
        this.displayed = displayed;
        this.sourceW = sourceW;
        this.sourceH = sourceH;
        this.minSize = Math.max(20, Math.min(sourceW, sourceH) / 8);
        ready = true;
        invalidate();
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (!ready || getWidth() <= 0 || getHeight() <= 0) return;
        CropGeometry.Fit fit = CropGeometry.fitCenter(getWidth(), getHeight(),
                displayed.width(), displayed.height());
        float[] topLeft = CropGeometry.sourceToView(crop.left, crop.top, fit, displayed);
        float[] bottomRight = CropGeometry.sourceToView(crop.right + 1, crop.bottom + 1, fit, displayed);
        float left = topLeft[0], top = topLeft[1], right = bottomRight[0], bottom = bottomRight[1];
        canvas.drawRect(0, 0, getWidth(), Math.max(0, top), shade);
        canvas.drawRect(0, bottom, getWidth(), getHeight(), shade);
        canvas.drawRect(0, top, Math.max(0, left), bottom, shade);
        canvas.drawRect(right, top, getWidth(), bottom, shade);
        canvas.drawRect(left, top, right, bottom, outline);

        float midX = (left + right) / 2f, midY = (top + bottom) / 2f;
        float[] xs = {left, midX, right, right, right, midX, left, left};
        float[] ys = {top, top, top, midY, bottom, bottom, bottom, midY};
        for (int i = 0; i < xs.length; i++) drawGrip(canvas, xs[i], ys[i]);
    }

    private void drawGrip(Canvas canvas, float x, float y) {
        float half = gripSize / 2f;
        canvas.drawRect(x - half, y - half, x + half, y + half, grip);
        canvas.drawRect(x - half + 2, y - half + 2, x + half - 2, y + half - 2, gripInner);
    }

    private int hitTest(float viewX, float viewY, CropGeometry.Fit fit) {
        float[] topLeft = CropGeometry.sourceToView(crop.left, crop.top, fit, displayed);
        float[] bottomRight = CropGeometry.sourceToView(crop.right + 1, crop.bottom + 1, fit, displayed);
        float left = topLeft[0], top = topLeft[1], right = bottomRight[0], bottom = bottomRight[1];
        float midX = (left + right) / 2f, midY = (top + bottom) / 2f;
        float[] xs = {left, midX, right, right, right, midX, left, left};
        float[] ys = {top, top, top, midY, bottom, bottom, bottom, midY};
        int[] modes = {CropGeometry.LEFT | CropGeometry.TOP, CropGeometry.TOP,
                CropGeometry.RIGHT | CropGeometry.TOP, CropGeometry.RIGHT,
                CropGeometry.RIGHT | CropGeometry.BOTTOM, CropGeometry.BOTTOM,
                CropGeometry.LEFT | CropGeometry.BOTTOM, CropGeometry.LEFT};
        for (int i = 0; i < xs.length; i++) {
            if (Math.abs(viewX - xs[i]) <= touchRadius && Math.abs(viewY - ys[i]) <= touchRadius)
                return modes[i];
        }
        if (viewX >= left && viewX <= right && viewY >= top && viewY <= bottom)
            return CropGeometry.MOVE;
        return 0;
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        if (!ready || getWidth() <= 0) return false;
        CropGeometry.Fit fit = CropGeometry.fitCenter(getWidth(), getHeight(),
                displayed.width(), displayed.height());
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            mode = hitTest(event.getX(), event.getY(), fit);
            if (mode == 0) return false;
            dragStart = crop;
            int[] src = CropGeometry.viewToSource(event.getX(), event.getY(), fit, displayed,
                    sourceW, sourceH);
            downX = src[0]; downY = src[1];
            return true;
        }
        if (mode == 0) return false;
        if (action == MotionEvent.ACTION_MOVE) {
            int[] src = CropGeometry.viewToSource(event.getX(), event.getY(), fit, displayed,
                    sourceW, sourceH);
            crop = mode == CropGeometry.MOVE
                    ? CropGeometry.move(dragStart, src[0] - downX, src[1] - downY, sourceW, sourceH)
                    : CropGeometry.resize(dragStart, mode, src[0], src[1], minSize, sourceW, sourceH);
            invalidate();
            if (listener != null) listener.onCropChanged(crop);
            return true;
        }
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            mode = 0;
            return true;
        }
        return false;
    }
}
