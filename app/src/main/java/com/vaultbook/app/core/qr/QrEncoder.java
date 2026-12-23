package com.vaultbook.app.core.qr;

import com.vaultbook.app.core.Lang;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/** QR Code encoder (byte mode), versions 1..40, EC levels L/M/Q/H. */
public final class QrEncoder {
    public static final int L = 0, M = 1, Q = 2, H = 3;

    private QrEncoder() {}

    public static final class Symbol {
        public final int size;
        public final boolean[][] modules; // modules[y][x]
        public final int version;
        public final int mask;

        Symbol(int size, boolean[][] modules, int version, int mask) {
            this.size = size; this.modules = modules; this.version = version; this.mask = mask;
        }

        public boolean get(int x, int y) { return modules[y][x]; }
    }

    public static Symbol encode(String text, int ecl) {
        return encode(text.getBytes(StandardCharsets.UTF_8), ecl);
    }

    public static Symbol encode(byte[] data, int ecl) {
        int version = chooseVersion(data.length, ecl);
        int[] interleaved = makeCodewords(data, version, ecl);
        return build(version, ecl, interleaved, -1);
    }

    /** Test helper: force a specific mask (0..7). */
    public static Symbol encodeWithMask(String text, int ecl, int mask) {
        byte[] data = text.getBytes(StandardCharsets.UTF_8);
        int version = chooseVersion(data.length, ecl);
        int[] interleaved = makeCodewords(data, version, ecl);
        return build(version, ecl, interleaved, mask);
    }

    /** Test helper: force version and mask. */
    public static Symbol encodeWithVersionMask(String text, int ecl, int version, int mask) {
        byte[] data = text.getBytes(StandardCharsets.UTF_8);
        int[] interleaved = makeCodewords(data, version, ecl);
        return build(version, ecl, interleaved, mask);
    }

    static int chooseVersion(int bytes, int ecl) {
        for (int v = 1; v <= 40; v++) {
            int dataCw = QrTables.totalDataCodewords(v, ecl);
            int needBits = 4 + (v <= 9 ? 8 : 16) + bytes * 8;
            if (needBits <= dataCw * 8) return v;
        }
        throw new IllegalArgumentException(Lang.t(25));
    }

    static int[] makeCodewords(byte[] data, int version, int ecl) {
        int totalData = QrTables.totalDataCodewords(version, ecl);
        BitBuffer bb = new BitBuffer(totalData * 8);
        bb.put(0x4, 4);
        bb.put(data.length, version <= 9 ? 8 : 16);
        for (byte b : data) bb.put(b & 0xff, 8);
        int capacityBits = totalData * 8;
        bb.put(0, Math.min(4, capacityBits - bb.length));
        while (bb.length % 8 != 0) bb.put(0, 1);
        int padCount = (capacityBits - bb.length) / 8;
        for (int i = 0; i < padCount; i++) bb.put(i % 2 == 0 ? 0xEC : 0x11, 8);

        int[] dataCodewords = bb.toBytes();
        int ecPerBlock = QrTables.EC_PER_BLOCK[ecl][version];
        int numBlocks = QrTables.NUM_BLOCKS[ecl][version];
        int totalCw = QrTables.TOTAL_CODEWORDS[version];
        int shortBlockTotal = totalCw / numBlocks;
        int numShortBlocks = numBlocks - totalCw % numBlocks;
        int shortDataLen = shortBlockTotal - ecPerBlock;

        int[][] blocks = new int[numBlocks][];
        int[][] ecBlocks = new int[numBlocks][];
        int offset = 0;
        for (int i = 0; i < numBlocks; i++) {
            int len = shortDataLen + (i >= numShortBlocks ? 1 : 0);
            int[] d = Arrays.copyOfRange(dataCodewords, offset, offset + len);
            offset += len;
            blocks[i] = d;
            ecBlocks[i] = ReedSolomon.encode(d, ecPerBlock);
        }

        int[] out = new int[totalCw];
        int idx = 0;
        for (int i = 0; i < shortDataLen + 1; i++) {
            for (int b = 0; b < numBlocks; b++) {
                if (i < blocks[b].length) out[idx++] = blocks[b][i];
            }
        }
        for (int i = 0; i < ecPerBlock; i++) {
            for (int b = 0; b < numBlocks; b++) out[idx++] = ecBlocks[b][i];
        }
        return out;
    }

    private static Symbol build(int version, int ecl, int[] codewords, int forcedMask) {
        int size = QrTables.size(version);
        boolean[][] modules = new boolean[size][size];
        boolean[][] function = new boolean[size][size];
        drawFunctionPatterns(modules, function, version, ecl);

        boolean[][] data = new boolean[size][size];
        drawCodewords(data, function, codewords);

        Symbol best = null;
        int bestPenalty = Integer.MAX_VALUE;
        for (int mask = 0; mask < 8; mask++) {
            if (forcedMask >= 0 && mask != forcedMask) continue;
            boolean[][] m = new boolean[size][size];
            boolean[][] fn = new boolean[size][size];
            for (int y = 0; y < size; y++) {
                for (int x = 0; x < size; x++) {
                    m[y][x] = function[y][x] ? modules[y][x] : (data[y][x] ^ maskBit(mask, x, y));
                    fn[y][x] = function[y][x];
                }
            }
            int bits = formatBits(ecl, mask);
            drawFormat(m, bits, size);
            int p = penalty(m);
            if (p < bestPenalty) { bestPenalty = p; best = new Symbol(size, m, version, mask); }
        }
        return best;
    }

    static void drawFunctionPatterns(boolean[][] m, boolean[][] fn, int version, int ecl) {
        int size = m.length;
        // finder patterns + separators
        for (int cy = 0; cy < 2; cy++) {
            for (int cx = 0; cx < 2; cx++) {
                if (cx == 1 && cy == 1) continue;
                drawFinder(m, fn, size, cx * (size - 7), cy * (size - 7));
            }
        }
        // timing (between the finder patterns only)
        for (int i = 8; i < size - 8; i++) {
            setFn(m, fn, 6, i, i % 2 == 0);
            setFn(m, fn, i, 6, i % 2 == 0);
        }
        // alignment
        int[] pos = QrTables.alignmentPositions(version);
        for (int i = 0; i < pos.length; i++) {
            for (int j = 0; j < pos.length; j++) {
                if ((i == 0 && j == 0) || (i == 0 && j == pos.length - 1) || (i == pos.length - 1 && j == 0)) continue;
                drawAlignment(m, fn, pos[i], pos[j]);
            }
        }
        // format info areas (reserved; real bits drawn later)
        for (int i = 0; i <= 5; i++) setFn(m, fn, 8, i, false);
        setFn(m, fn, 8, 7, false);
        setFn(m, fn, 8, 8, false);
        setFn(m, fn, 7, 8, false);
        for (int i = 9; i < 15; i++) setFn(m, fn, 14 - i, 8, false);
        for (int i = 0; i < 8; i++) setFn(m, fn, size - 1 - i, 8, false);
        for (int i = 8; i < 15; i++) setFn(m, fn, 8, size - 15 + i, false);
        setFn(m, fn, 8, size - 8, true); // dark module
        // version info
        if (version >= 7) {
            int rem = version;
            for (int i = 0; i < 12; i++) rem = (rem << 1) ^ ((rem >>> 11) & 1) * 0x1F25;
            int bits = (version << 12) | rem;
            for (int i = 0; i < 18; i++) {
                boolean bit = ((bits >>> i) & 1) != 0;
                int a = size - 11 + i % 3;
                int b = i / 3;
                setFn(m, fn, a, b, bit);
                setFn(m, fn, b, a, bit);
            }
        }
    }

    private static void setFn(boolean[][] m, boolean[][] fn, int x, int y, boolean v) {
        m[y][x] = v;
        fn[y][x] = true;
    }

    private static void drawFinder(boolean[][] m, boolean[][] fn, int size, int cx, int cy) {
        for (int dy = -1; dy <= 7; dy++) {
            for (int dx = -1; dx <= 7; dx++) {
                int x = cx + dx, y = cy + dy;
                if (x < 0 || y < 0 || x >= size || y >= size) continue;
                if (dx < 0 || dx > 6 || dy < 0 || dy > 6) {
                    setFn(m, fn, x, y, false); // separator
                    continue;
                }
                boolean v = dx == 0 || dx == 6 || dy == 0 || dy == 6 || (dx >= 2 && dx <= 4 && dy >= 2 && dy <= 4);
                setFn(m, fn, x, y, v);
            }
        }
    }

    private static void drawAlignment(boolean[][] m, boolean[][] fn, int cx, int cy) {
        for (int dy = -2; dy <= 2; dy++) {
            for (int dx = -2; dx <= 2; dx++) {
                boolean v = Math.max(Math.abs(dx), Math.abs(dy)) != 1;
                setFn(m, fn, cx + dx, cy + dy, v);
            }
        }
    }

    static int formatBits(int ecl, int mask) {
        int data = (formatEcBits(ecl) << 3) | mask;
        int rem = data;
        for (int i = 0; i < 10; i++) rem = (rem << 1) ^ ((rem >>> 9) & 1) * 0x537;
        return ((data << 10) | rem) ^ 0x5412;
    }

    static int formatEcBits(int ecl) {
        switch (ecl) { case L: return 1; case M: return 0; case Q: return 3; case H: return 2; default: return 0; }
    }

    static void drawFormat(boolean[][] m, int bits, int size) {
        for (int i = 0; i <= 5; i++) m[i][8] = ((bits >>> i) & 1) != 0;
        m[7][8] = ((bits >>> 6) & 1) != 0;
        m[8][8] = ((bits >>> 7) & 1) != 0;
        m[8][7] = ((bits >>> 8) & 1) != 0;
        for (int i = 9; i < 15; i++) m[8][14 - i] = ((bits >>> i) & 1) != 0;
        for (int i = 0; i < 8; i++) m[8][size - 1 - i] = ((bits >>> i) & 1) != 0;
        for (int i = 8; i < 15; i++) m[size - 15 + i][8] = ((bits >>> i) & 1) != 0;
        m[size - 8][8] = true;
    }

    static void drawCodewords(boolean[][] data, boolean[][] fn, int[] codewords) {
        int size = data.length;
        int i = 0;
        for (int right = size - 1; right >= 1; right -= 2) {
            if (right == 6) right = 5;
            for (int vert = 0; vert < size; vert++) {
                for (int j = 0; j < 2; j++) {
                    int x = right - j;
                    boolean upward = ((right + 1) & 2) == 0;
                    int y = upward ? size - 1 - vert : vert;
                    if (!fn[y][x] && i < codewords.length * 8) {
                        data[y][x] = ((codewords[i >>> 3] >>> (7 - (i & 7))) & 1) != 0;
                        i++;
                    }
                }
            }
        }
    }

    static boolean maskBit(int mask, int x, int y) {
        switch (mask) {
            case 0: return (x + y) % 2 == 0;
            case 1: return y % 2 == 0;
            case 2: return x % 3 == 0;
            case 3: return (x + y) % 3 == 0;
            case 4: return (x / 3 + y / 2) % 2 == 0;
            case 5: return (x * y) % 2 + (x * y) % 3 == 0;
            case 6: return ((x * y) % 2 + (x * y) % 3) % 2 == 0;
            case 7: return ((x + y) % 2 + (x * y) % 3) % 2 == 0;
            default: return false;
        }
    }

    static int penalty(boolean[][] m) {
        int size = m.length;
        int score = 0;
        for (int y = 0; y < size; y++) {
            int run = 1;
            for (int x = 1; x < size; x++) {
                if (m[y][x] == m[y][x - 1]) run++;
                else { if (run >= 5) score += run - 2; run = 1; }
            }
            if (run >= 5) score += run - 2;
        }
        for (int x = 0; x < size; x++) {
            int run = 1;
            for (int y = 1; y < size; y++) {
                if (m[y][x] == m[y - 1][x]) run++;
                else { if (run >= 5) score += run - 2; run = 1; }
            }
            if (run >= 5) score += run - 2;
        }
        for (int y = 0; y < size - 1; y++)
            for (int x = 0; x < size - 1; x++) {
                boolean v = m[y][x];
                if (m[y][x + 1] == v && m[y + 1][x] == v && m[y + 1][x + 1] == v) score += 3;
            }
        String p1 = "10111010000", p2 = "00001011101";
        for (int y = 0; y < size; y++)
            for (int x = 0; x <= size - 11; x++) {
                boolean a = true, b = true;
                for (int k = 0; k < 11; k++) {
                    boolean bit = m[y][x + k];
                    if ((p1.charAt(k) == '1') != bit) a = false;
                    if ((p2.charAt(k) == '1') != bit) b = false;
                }
                if (a) score += 40;
                if (b) score += 40;
            }
        for (int x = 0; x < size; x++)
            for (int y = 0; y <= size - 11; y++) {
                boolean a = true, b = true;
                for (int k = 0; k < 11; k++) {
                    boolean bit = m[y + k][x];
                    if ((p1.charAt(k) == '1') != bit) a = false;
                    if ((p2.charAt(k) == '1') != bit) b = false;
                }
                if (a) score += 40;
                if (b) score += 40;
            }
        int dark = 0;
        for (boolean[] row : m) for (boolean b : row) if (b) dark++;
        int total = size * size;
        score += ((Math.abs(dark * 100 / total - 50) + 4) / 5) * 10;
        return score;
    }

    public static final class BitBuffer {
        final int[] bits;
        public int length = 0;

        public BitBuffer(int capacity) { bits = new int[Math.max(64, capacity)]; }

        public void put(int value, int count) {
            for (int i = count - 1; i >= 0; i--) {
                if (length < bits.length) bits[length++] = (value >>> i) & 1;
            }
        }

        public int[] toBytes() {
            int[] out = new int[(length + 7) / 8];
            for (int i = 0; i < length; i++) if (bits[i] != 0) out[i / 8] |= 1 << (7 - i % 8);
            return out;
        }
    }
}
