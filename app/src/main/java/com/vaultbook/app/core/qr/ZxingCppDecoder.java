package com.vaultbook.app.core.qr;

import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.util.Collections;
import java.util.List;
import java.util.Set;

import zxingcpp.BarcodeReader;
import zxingcpp.BarcodeReader.Format;
import zxingcpp.BarcodeReader.Options;
import zxingcpp.BarcodeReader.Result;

/**
 * zxing-cpp native QR engine (1.0.34). The arm64 library is loaded once;
 * every failure (missing ABI, missing JNI symbol, native throw) permanently
 * disables this engine and callers fall back to the pure-Java decoder.
 *
 * Pixels are fed as an 8-bit gray plane through BarcodeReader's private
 * readYBuffer (the same path its ImageProxy overload uses), so no Bitmap or
 * CameraX class is ever needed and no ARGB frame is allocated for the camera.
 */
public final class ZxingCppDecoder {
    private static final Object LOCK = new Object();
    private static final int UNKNOWN = 0, READY = 1, OFF = 2;

    private static int state = UNKNOWN;
    private static BarcodeReader reader;
    private static Method readYBuffer;
    private static ByteBuffer grayBuffer;

    private ZxingCppDecoder() {}

    /** True once the native library and reader are usable. Caches the answer. */
    public static boolean available() {
        synchronized (LOCK) {
            return ensure() == READY;
        }
    }

    private static int ensure() {
        if (state != UNKNOWN) return state;
        try {
            System.loadLibrary("zxingcpp_android");
            BarcodeReader r = new BarcodeReader();
            Options o = r.getOptions();
            Set<Format> formats = Collections.singleton(Format.QR_CODE);
            o.setFormats(formats);
            o.setTryHarder(true);
            o.setTryRotate(true);
            o.setTryInvert(true);
            o.setTryDownscale(true);
            o.setMaxNumberOfSymbols(1);
            Method m = BarcodeReader.class.getDeclaredMethod("readYBuffer",
                    ByteBuffer.class, int.class, int.class, int.class,
                    int.class, int.class, int.class, Options.class);
            m.setAccessible(true);
            reader = r;
            readYBuffer = m;
            state = READY;
        } catch (Throwable t) {
            disable();
        }
        return state;
    }

    private static void disable() {
        state = OFF;
        reader = null;
        readYBuffer = null;
        grayBuffer = null;
    }

    /** Decodes a 0..255 luminance plane. Returns null when unavailable/failed. */
    public static String decodeGray(byte[] gray, int width, int height) {
        if (gray == null || width <= 0 || height <= 0
                || gray.length < (long) width * height) return null;
        synchronized (LOCK) {
            if (ensure() != READY) return null;
            try {
                int n = width * height;
                if (grayBuffer == null || grayBuffer.capacity() < n) {
                    grayBuffer = ByteBuffer.allocateDirect(n);
                }
                grayBuffer.clear();
                grayBuffer.put(gray, 0, n);
                grayBuffer.position(0);
                grayBuffer.limit(n);
                @SuppressWarnings("unchecked")
                List<Result> results = (List<Result>) readYBuffer.invoke(reader,
                        grayBuffer, width, 0, 0, width, height, 0, reader.getOptions());
                if (results == null) return null;
                for (Result r : results) {
                    String text = r == null ? null : r.getText();
                    if (text != null && !text.isEmpty()) return text;
                }
                return null;
            } catch (Throwable t) {
                disable();
                return null;
            }
        }
    }

    /** Converts ARGB to luminance and decodes; unused alpha is ignored. */
    public static String decodeArgb(int[] argb, int width, int height) {
        if (argb == null || width <= 0 || height <= 0
                || argb.length < (long) width * height) return null;
        if (!available()) return null;
        int n = width * height;
        byte[] gray = new byte[n];
        for (int i = 0; i < n; i++) {
            int p = argb[i];
            gray[i] = (byte) ((((p >> 16) & 0xff) * 30
                    + ((p >> 8) & 0xff) * 59 + (p & 0xff) * 11) / 100);
        }
        return decodeGray(gray, width, height);
    }

    /** Decodes an existing luminance array without a round-trip through ARGB. */
    public static String decodeLuminance(int[] lum, int width, int height) {
        if (lum == null || width <= 0 || height <= 0
                || lum.length < (long) width * height) return null;
        if (!available()) return null;
        int n = width * height;
        byte[] gray = new byte[n];
        for (int i = 0; i < n; i++) {
            int v = lum[i];
            gray[i] = (byte) (v < 0 ? 0 : (v > 255 ? 255 : v));
        }
        return decodeGray(gray, width, height);
    }
}
