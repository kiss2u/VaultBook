package com.vaultbook.app.core.qr;

/** GF(256) arithmetic for QR Reed-Solomon (primitive polynomial 0x11D). */
public final class Galois {
    public static final int[] EXP = new int[512];
    public static final int[] LOG = new int[256];

    static {
        int x = 1;
        for (int i = 0; i < 255; i++) {
            EXP[i] = x;
            LOG[x] = i;
            x <<= 1;
            if (x >= 256) x ^= 0x11D;
        }
        for (int i = 255; i < 512; i++) EXP[i] = EXP[i - 255];
        LOG[0] = -1;
    }

    private Galois() {}

    public static int mul(int a, int b) {
        if (a == 0 || b == 0) return 0;
        return EXP[LOG[a] + LOG[b]];
    }

    public static int div(int a, int b) {
        if (b == 0) throw new ArithmeticException("divide by zero");
        if (a == 0) return 0;
        return EXP[LOG[a] + 255 - LOG[b]];
    }

    public static int pow(int a, int n) {
        if (a == 0) return 0;
        int l = (LOG[a] * n) % 255;
        return EXP[l];
    }

    public static int inv(int a) {
        if (a == 0) throw new ArithmeticException("inverse of zero");
        return EXP[255 - LOG[a]];
    }
}
