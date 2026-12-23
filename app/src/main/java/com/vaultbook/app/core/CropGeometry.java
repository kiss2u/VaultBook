package com.vaultbook.app.core;

/**
 * Pure-Java geometry for the manual crop overlay: FIT_CENTER placement, view ->
 * bitmap -> source mapping (including letterboxing and the region the preview
 * currently shows) and rectangle dragging. No Android classes so this is
 * unit-tested on the JVM.
 *
 * The preview ImageView is FIT_CENTER inside a FrameLayout of the same size as
 * the overlay, so its content occupies the centred rectangle computed here.
 * Crop coordinates are ALWAYS in the rotated source image: after a 90/180/270
 * rotation the source dimensions swap and the crop is reset by ScanActivity.
 */
public final class CropGeometry {
    private CropGeometry() {}

    public static final int LEFT = 1, TOP = 2, RIGHT = 4, BOTTOM = 8, MOVE = 16;

    /** FIT_CENTER transform: bitmap -> view, with offsets for the letterbox bands. */
    public static final class Fit {
        public final float scale, offsetX, offsetY;
        Fit(float scale, float offsetX, float offsetY) {
            this.scale = scale; this.offsetX = offsetX; this.offsetY = offsetY;
        }
        public float toViewX(float bitmapX) { return offsetX + bitmapX * scale; }
        public float toViewY(float bitmapY) { return offsetY + bitmapY * scale; }
        public float toBitmapX(float viewX) { return (viewX - offsetX) / scale; }
        public float toBitmapY(float viewY) { return (viewY - offsetY) / scale; }
    }

    public static Fit fitCenter(int viewW, int viewH, int bitmapW, int bitmapH) {
        if (viewW <= 0 || viewH <= 0 || bitmapW <= 0 || bitmapH <= 0)
            throw new IllegalArgumentException("invalid size");
        float scale = Math.min((float) viewW / bitmapW, (float) viewH / bitmapH);
        return new Fit(scale, (viewW - bitmapW * scale) / 2f, (viewH - bitmapH * scale) / 2f);
    }

    /** View point -> rotated-source pixel, including the preview's crop offset. */
    public static int[] viewToSource(float viewX, float viewY, Fit fit,
                                     ScanFx.Rect displayed, int sourceW, int sourceH) {
        int x = Math.round(fit.toBitmapX(viewX)) + displayed.left;
        int y = Math.round(fit.toBitmapY(viewY)) + displayed.top;
        return new int[]{clamp(x, 0, sourceW - 1), clamp(y, 0, sourceH - 1)};
    }

    /** Rotated-source pixel -> view point (inverse of viewToSource). */
    public static float[] sourceToView(float sourceX, float sourceY, Fit fit, ScanFx.Rect displayed) {
        return new float[]{fit.toViewX(sourceX - displayed.left), fit.toViewY(sourceY - displayed.top)};
    }

    /** Move the whole rectangle, preserving its size. */
    public static ScanFx.Rect move(ScanFx.Rect base, int dx, int dy, int sourceW, int sourceH) {
        int w = base.width(), h = base.height();
        int left = clamp(base.left + dx, 0, sourceW - w);
        int top = clamp(base.top + dy, 0, sourceH - h);
        return new ScanFx.Rect(left, top, left + w - 1, top + h - 1);
    }

    /** Drag one or two edges (corners are two edges combined). */
    public static ScanFx.Rect resize(ScanFx.Rect base, int edges, int srcX, int srcY,
                                     int minSize, int sourceW, int sourceH) {
        int left = base.left, top = base.top, right = base.right, bottom = base.bottom;
        if ((edges & LEFT) != 0) left = Math.min(srcX, right - minSize + 1);
        if ((edges & RIGHT) != 0) right = Math.max(srcX, left + minSize - 1);
        if ((edges & TOP) != 0) top = Math.min(srcY, bottom - minSize + 1);
        if ((edges & BOTTOM) != 0) bottom = Math.max(srcY, top + minSize - 1);
        left = clamp(left, 0, sourceW - 1);
        right = clamp(right, left, sourceW - 1);
        top = clamp(top, 0, sourceH - 1);
        bottom = clamp(bottom, top, sourceH - 1);
        return new ScanFx.Rect(left, top, right, bottom);
    }

    private static int clamp(int v, int lo, int hi) { return v < lo ? lo : v > hi ? hi : v; }
}
