package com.vaultbook.app.core;

/** Bounded image sampling for QR decode: never decode a gallery photo at
 * full resolution. Pure logic, testable without Android. */
public final class ImageSample {
    /** 1.0.37: 4000x3000 loads at sample 2 (2000x1500), not 4 (1000x750).
     * A 220 px QR in such a photo (TEST4) is ~55 px at 1000x750, below the
     * detector floor, and ~110 px here, which every QR stage handles. Memory:
     * one 2000x1500 ARGB bitmap (12 MB) plus one int[] copy. */
    public static final int MAX_SIDE = 2400;
    private ImageSample() {}

    /** Power-of-two sample size bringing the long side towards maxSide
     * (never below maxSide/2). 4000x3000 with MAX_SIDE 2400 -> 2
     * (2000x1500); the old QrImages loop required BOTH sides over the cap,
     * so a 4000x3000 photo decoded full-size and OOM-crashed. */
    public static int sampleSize(int width, int height, int maxSide) {
        if (width <= 0 || height <= 0 || maxSide <= 0) return 1;
        int sample = 1;
        while (Math.max(width, height) / (sample * 2) >= maxSide / 2
                && Math.max(width, height) / sample > maxSide) {
            sample *= 2;
            if (sample >= 64) break;
        }
        return sample;
    }
}
