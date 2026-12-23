package com.vaultbook.app.ui;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.media.ExifInterface;
import android.net.Uri;
import android.os.Handler;

import com.vaultbook.app.core.ImageSample;
import com.vaultbook.app.core.qr.QrDecoder;
import com.vaultbook.app.core.qr.QrFastDecode;


import java.io.InputStream;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/** Loads images from a content URI for QR decoding. Bounded decode only:
 * a 4000px gallery photo must never be decoded full-size (OOM crash,
 * 1.0.29). Every path catches Throwable and returns null instead. */
public final class QrImages {
    private QrImages() {}

    /** Hard image-pick budget (Joe, 2026-12-22): the whole decode, including
     * image loading, locate, crop, binarize and fallback variants, fits in
     * 1 second. Camera frames use YuvFrameDecoder instead. */
    private static final long DECODE_BUDGET_MS = 1000;


    public static Bitmap decode(Context ctx, Uri uri) {
        if (ctx == null || uri == null) return null;
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            try (InputStream in = ctx.getContentResolver().openInputStream(uri)) {
                if (in == null) return null;
                BitmapFactory.decodeStream(in, null, bounds);
            }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null;
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = ImageSample.sampleSize(
                    bounds.outWidth, bounds.outHeight, ImageSample.MAX_SIDE);
            opts.inPreferredConfig = Bitmap.Config.ARGB_8888;
            Bitmap bmp;
            try (InputStream in = ctx.getContentResolver().openInputStream(uri)) {
                if (in == null) return null;
                bmp = BitmapFactory.decodeStream(in, null, opts);
            }
            if (bmp == null) return null;
            return applyExif(ctx, uri, bmp);
        } catch (Throwable t) {
            return null;
        }
    }

    private static Bitmap applyExif(Context ctx, Uri uri, Bitmap bmp) {
        try (InputStream in = ctx.getContentResolver().openInputStream(uri)) {
            if (in == null) return bmp;
            int orientation = new ExifInterface(in).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
            int degrees = orientation == ExifInterface.ORIENTATION_ROTATE_90 ? 90
                    : orientation == ExifInterface.ORIENTATION_ROTATE_180 ? 180
                    : orientation == ExifInterface.ORIENTATION_ROTATE_270 ? 270 : 0;
            if (degrees == 0) return bmp;
            Matrix m = new Matrix();
            m.postRotate(degrees);
            Bitmap rotated = Bitmap.createBitmap(bmp, 0, 0, bmp.getWidth(), bmp.getHeight(), m, true);
            if (rotated != bmp) bmp.recycle();
            return rotated;
        } catch (Throwable t) {
            return bmp;
        }
    }

    public static int[] pixels(Bitmap bmp) {
        int w = bmp.getWidth(), h = bmp.getHeight();
        int[] px = new int[w * h];
        bmp.getPixels(px, 0, w, 0, 0, w, h);
        return px;
    }

    /** Full image-pick decode with scale/crop retries. Never throws. */
    public static String decodeQr(Context ctx, Uri uri) {
        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(DECODE_BUDGET_MS);
        Bitmap bmp = null;
        try {
            bmp = decode(ctx, uri);
            if (bmp == null) return null;
            // Fast path (downscale+Otsu) first, locate-crop fallback, then
            // remaining variants; all inside the same deadline (1.0.33).
            String qr = QrFastDecode.decode(new QrDecoder.Image(
                    bmp.getWidth(), bmp.getHeight(), pixels(bmp)), deadline);
            if (qr != null) return qr;
            // Centre-crop retry: QR small inside a big photo. Only with a
            // useful slice left: the bitmap copy itself is unbounded work,
            // and starting it at ~990 ms would break the 1 s total even
            // though the decode inside would return null immediately.
            int side = Math.min(bmp.getWidth(), bmp.getHeight());
            for (float frac : new float[]{0.8f, 0.6f}) {
                if (System.nanoTime() + 150_000_000L >= deadline) return null;
                int cw = Math.round(side * frac);
                Bitmap crop = Bitmap.createBitmap(bmp,
                        (bmp.getWidth() - cw) / 2, (bmp.getHeight() - cw) / 2, cw, cw);
                try {
                    qr = QrFastDecode.decode(new QrDecoder.Image(cw, cw, pixels(crop)), deadline);
                } finally {
                    if (crop != bmp) crop.recycle();
                }
                if (qr != null) return qr;
            }
            // Downscale retry: blur/noise averages out.
            int max = Math.max(bmp.getWidth(), bmp.getHeight());
            for (int target : new int[]{1200, 900, 640}) {
                if (max <= target) continue;
                if (System.nanoTime() + 150_000_000L >= deadline) return null;
                float f = (float) target / max;
                Bitmap small = Bitmap.createScaledBitmap(bmp,
                        Math.round(bmp.getWidth() * f), Math.round(bmp.getHeight() * f), true);
                try {
                    qr = QrFastDecode.decode(new QrDecoder.Image(
                            small.getWidth(), small.getHeight(), pixels(small)), deadline);
                } finally {
                    if (small != bmp) small.recycle();
                }
                if (qr != null) return qr;
            }
            return qr;
        } catch (Throwable t) {
            return null;
        } finally {
            if (bmp != null) bmp.recycle();
        }
    }

    /** Background decode, result posted to handler. Never crashes the caller. */
    public static void decodeQrAsync(final Context ctx, final Uri uri,
                                     final Handler handler, final Consumer<String> done) {
        new Thread(() -> {
            String qr = null;
            try {
                qr = decodeQr(ctx, uri);
            } catch (Throwable ignored) {
            }
            final String result = qr;
            handler.post(() -> {
                try {
                    done.accept(result);
                } catch (Throwable ignored) {
                }
            });
        }, "qr-image").start();
    }
}
