package com.vaultbook.app.core.qr;

/** Reed-Solomon block codec over GF(256) used by QR (generator roots alpha^0..alpha^(2t-1)). */
public final class ReedSolomon {
    private ReedSolomon() {}

    public static int[] generator(int degree) {
        int[] g = {1};
        for (int i = 0; i < degree; i++) {
            int root = Galois.pow(2, i);
            int[] ng = new int[g.length + 1];
            for (int j = 0; j < g.length; j++) {
                ng[j] ^= g[j];
                ng[j + 1] ^= Galois.mul(g[j], root);
            }
            g = ng;
        }
        return g;
    }

    /** Parity codewords for the given data codewords. */
    public static int[] encode(int[] data, int ecLen) {
        int[] gen = generator(ecLen);
        int[] rem = new int[ecLen];
        for (int d : data) {
            int factor = d ^ rem[0];
            System.arraycopy(rem, 1, rem, 0, ecLen - 1);
            rem[ecLen - 1] = 0;
            if (factor != 0) {
                for (int i = 0; i < ecLen; i++) rem[i] ^= Galois.mul(gen[i + 1], factor);
            }
        }
        return rem;
    }

    /**
     * Decodes a block in place (data followed by parity). Returns corrected error count,
     * or -1 when the block cannot be corrected.
     */
    public static int decode(int[] block, int ecLen) {
        if (ecLen <= 0) return 0;
        int[] synd = syndromes(block, ecLen);
        boolean clean = true;
        for (int s : synd) if (s != 0) clean = false;
        if (clean) return 0;

        int[] locator = berlekampMassey(synd);
        int degree = degree(locator);
        if (degree <= 0 || degree > ecLen / 2) return -1;

        int[] positions = chienSearch(locator, block.length, degree);
        if (positions == null) return -1;

        int[] magnitudes = solveMagnitudes(synd, positions);
        if (magnitudes == null) return -1;

        for (int i = 0; i < positions.length; i++) {
            block[block.length - 1 - positions[i]] ^= magnitudes[i];
        }
        int[] after = syndromes(block, ecLen);
        for (int s : after) if (s != 0) return -1;
        return positions.length;
    }

    static int[] syndromes(int[] r, int ecLen) {
        int[] s = new int[ecLen];
        for (int j = 0; j < ecLen; j++) {
            int root = Galois.pow(2, j);
            int v = 0;
            for (int c : r) v = Galois.mul(v, root) ^ c;
            s[j] = v;
        }
        return s;
    }

    /** Returns locator polynomial with ascending coefficients, locator[0] == 1. */
    static int[] berlekampMassey(int[] synd) {
        int n = synd.length;
        int[] lam = new int[n + 2];
        int[] prev = new int[n + 2];
        lam[0] = 1;
        prev[0] = 1;
        int L = 0, m = 1, b = 1;
        for (int k = 0; k < n; k++) {
            int d = synd[k];
            for (int i = 1; i <= L; i++) d ^= Galois.mul(lam[i], synd[k - i]);
            if (d == 0) { m++; continue; }
            int coef = Galois.div(d, b);
            int[] old = lam.clone();
            for (int i = 0; i + m < lam.length; i++) {
                if (prev[i] != 0) lam[i + m] ^= Galois.mul(coef, prev[i]);
            }
            if (2 * L <= k) {
                L = k + 1 - L;
                prev = old;
                b = d;
                m = 1;
            } else {
                m++;
            }
        }
        return lam;
    }

    static int degree(int[] p) {
        int d = p.length - 1;
        while (d > 0 && p[d] == 0) d--;
        return d;
    }

    /** Returns degrees (positions) of locator roots, or null if the count mismatches. */
    static int[] chienSearch(int[] locator, int n, int expected) {
        int deg = degree(locator);
        int[] out = new int[expected];
        int found = 0;
        for (int idx = 0; idx < n && found < expected; idx++) {
            int p = n - 1 - idx;                  // polynomial degree of codeword idx
            int x = Galois.pow(2, (255 - (p % 255)) % 255); // alpha^-p
            int v = 0;
            for (int j = deg; j >= 0; j--) v = Galois.mul(v, x) ^ locator[j];
            if (v == 0) out[found++] = p;
        }
        return found == expected ? out : null;
    }

    /** Solves the Vandermonde system S_j = sum e_k * alpha^(j*p_k) for j = 0..L-1. */
    static int[] solveMagnitudes(int[] synd, int[] positions) {
        int L = positions.length;
        int[][] a = new int[L][L + 1];
        for (int j = 0; j < L; j++) {
            for (int k = 0; k < L; k++) {
                a[j][k] = Galois.pow(2, (j * positions[k]) % 255);
            }
            a[j][L] = synd[j];
        }
        for (int col = 0; col < L; col++) {
            int pivot = -1;
            for (int row = col; row < L; row++) if (a[row][col] != 0) { pivot = row; break; }
            if (pivot < 0) return null;
            int[] tmp = a[col]; a[col] = a[pivot]; a[pivot] = tmp;
            int inv = Galois.inv(a[col][col]);
            for (int k = col; k <= L; k++) a[col][k] = Galois.mul(a[col][k], inv);
            for (int row = 0; row < L; row++) {
                if (row == col || a[row][col] == 0) continue;
                int f = a[row][col];
                for (int k = col; k <= L; k++) a[row][k] ^= Galois.mul(f, a[col][k]);
            }
        }
        int[] out = new int[L];
        for (int i = 0; i < L; i++) out[i] = a[i][L];
        return out;
    }
}
