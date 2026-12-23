import com.vaultbook.app.core.ScanFx;
import java.util.Arrays;
import java.util.Random;

public class ScanFxTest {
    static int fails = 0;
    static void check(boolean c, String n) {
        if (c) System.out.println("  PASS  " + n); else { System.out.println("  FAIL  " + n); fails++; }
    }

    /** The 1.0.22 paper pipeline, kept here as the "before" reference for screen photos. */
    static int[] legacy(int[] argb, int w, int h, float contrast) {
        int[] gray = new int[w * h];
        for (int i = 0; i < gray.length; i++) {
            int p = argb[i];
            int r = (p >> 16) & 0xFF, g = (p >> 8) & 0xFF, b = p & 0xFF;
            gray[i] = (int) Math.sqrt(((r * 77 + g * 150 + b * 29) >> 8) * 255f);
        }
        int radius = Math.max(8, Math.min(w, h) / 12);
        int[] blurred = legacyBlur(gray, w, h, radius);
        int[] flat = new int[w * h];
        for (int i = 0; i < flat.length; i++)
            flat[i] = Math.min(255, (int) (gray[i] * 255f / Math.max(8, blurred[i])));
        int win = Math.max(9, Math.min(w, h) / 24);
        if (win % 2 == 0) win++;
        int[] local = legacyBlur(flat, w, h, win / 2);
        int[] out = new int[w * h];
        float k = 0.12f + 0.30f * contrast;
        for (int i = 0; i < out.length; i++) {
            int d = flat[i] - (int) (local[i] * (1f - k));
            int v = d > 26 ? 255 : d < -26 ? 0 : Math.min(255, Math.max(0, 128 + (int) (d * (255f / 52f))));
            out[i] = 0xFF000000 | (v << 16) | (v << 8) | v;
        }
        return out;
    }

    static int[] legacyBlur(int[] src, int w, int h, int r) {
        long[] sum = new long[(w + 1) * (h + 1)];
        for (int y = 0; y < h; y++)
            for (int x = 0; x < w; x++)
                sum[(y + 1) * (w + 1) + x + 1] = src[y * w + x] + sum[y * (w + 1) + x + 1]
                        + sum[(y + 1) * (w + 1) + x] - sum[y * (w + 1) + x];
        int[] out = new int[w * h];
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            int y0 = Math.max(0, y - r), y1 = Math.min(h - 1, y + r);
            int x0 = Math.max(0, x - r), x1 = Math.min(w - 1, x + r);
            long total = sum[(y1 + 1) * (w + 1) + x1 + 1] - sum[y0 * (w + 1) + x1 + 1]
                    - sum[(y1 + 1) * (w + 1) + x0] + sum[y0 * (w + 1) + x0];
            out[y * w + x] = (int) (total / ((y1 - y0 + 1) * (x1 - x0 + 1)));
        }
        return out;
    }

    static boolean isText(int x, int y) {
        return y >= 160 && y < 470 && x >= 90 && x < 390 && y % 26 < 12 && x % 40 < 28;
    }

    /** Rephotographed panel: LCD subpixel grid + horizontal moire over faint dark text. */
    static int[] screenPhoto(int w, int h, double bandAmp, double period, int ink) {
        int[] p = new int[w * h];
        Random rnd = new Random(11);
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            double band = bandAmp * Math.sin(2 * Math.PI * (y + 2 * Math.sin(x / 140.0)) / period);
            double grid = 7 * Math.sin(2 * Math.PI * x / 3.0);
            int v = (int) Math.max(0, Math.min(255, 228 + band + grid + rnd.nextGaussian() * 4));
            p[y * w + x] = 0xFF000000 | (v << 16) | (v << 8) | v;
        }
        for (int y = 160; y < 470; y++) for (int x = 90; x < 390; x++) if (isText(x, y)) {
            int v = (int) Math.max(0, Math.min(255, ink + rnd.nextGaussian() * 7));
            p[y * w + x] = 0xFF000000 | (v << 16) | (v << 8) | v;
        }
        return p;
    }

    static double darkRatio(int[] out, int w, int h, boolean text) {
        int total = 0, dark = 0;
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            if (isText(x, y) != text) continue;
            total++;
            if (((out[y * w + x] >> 16) & 0xFF) < 96) dark++;
        }
        return total == 0 ? 0 : (double) dark / total;
    }

    static boolean binaryOnly(int[] out) {
        for (int p : out) {
            int v = (p >> 16) & 0xFF;
            if (v != 0 && v != 255) return false;
            if (((p >> 8) & 0xFF) != v || (p & 0xFF) != v) return false;
        }
        return true;
    }

    static double blackRatio(int[] out, boolean[] mask) {
        int total = 0, dark = 0;
        for (int i = 0; i < mask.length; i++) {
            if (!mask[i]) continue;
            total++;
            if (((out[i] >> 16) & 0xFF) == 0) dark++;
        }
        return total == 0 ? 0 : (double) dark / total;
    }

    static double whiteRatioOutside(int[] out, boolean[] mask) {
        int total = 0, white = 0;
        for (int i = 0; i < mask.length; i++) {
            if (mask[i]) continue;
            total++;
            if (((out[i] >> 16) & 0xFF) == 255) white++;
        }
        return total == 0 ? 0 : (double) white / total;
    }

    static double halfRecovery(int[] out, boolean[] mask, int w, int h, boolean left) {
        int total = 0, dark = 0;
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            if ((x < w / 2) != left || !mask[y * w + x]) continue;
            total++;
            if (((out[y * w + x] >> 16) & 0xFF) == 0) dark++;
        }
        return total == 0 ? 0 : (double) dark / total;
    }

    static int[] paperPhoto(int w, int h) {
        int[] img = new int[w * h];
        Random rnd = new Random(7);
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            int v = Math.max(0, Math.min(255, 235 - (int) (70.0 * x / w) + rnd.nextInt(17) - 8));
            img[y * w + x] = 0xFF000000 | (v << 16) | (v << 8) | v;
        }
        for (int y = 160; y < 470; y++) for (int x = 90; x < 390; x++) if (isText(x, y)) {
            int v = 30 + rnd.nextInt(12);
            img[y * w + x] = 0xFF000000 | (v << 16) | (v << 8) | v;
        }
        return img;
    }

    public static void main(String[] a) {
        int w = 480, h = 640;
        int[] img = paperPhoto(w, h);
        ScanFx.Result r = ScanFx.process(img, w, h);
        check(r.width > 0 && r.height > 0, "process returns image " + r.width + "x" + r.height + " cropped=" + r.cropped);
        int pure = 0, mid = 0, colored = 0;
        for (int p : r.argb) {
            int rr = (p>>16)&255, gg = (p>>8)&255, bb = p&255;
            if (rr != gg || gg != bb) colored++;
            if (rr == 0 || rr == 255) pure++; else mid++;
        }
        check(colored == 0, "output is greyscale");
        check(pure > mid, "most pixels are ink or paper (" + pure + "/" + (pure+mid) + ")");
        int dark = 0;
        for (int p : r.argb) if (((p>>16)&255) < 96) dark++;
        double ratio = (double) dark / r.argb.length;
        check(ratio > 0.10 && ratio < 0.55, "ink ratio plausible " + String.format("%.3f", ratio));
        int[] blank = new int[w*h];
        Arrays.fill(blank, 0xFFF8F8F8);
        ScanFx.Result b = ScanFx.process(blank, w, h);
        check(b.width == w && b.height == h, "blank page keeps frame");
        try { ScanFx.process(null, 0, 0); check(false, "reject invalid"); }
        catch (IllegalArgumentException e) { check(true, "reject invalid"); }

        System.out.println("== paper path: text recovery vs 1.0.22 ==");
        int[] legacyPaper = legacy(img, w, h, 0.18f);
        ScanFx.Result paper = ScanFx.process(img, w, h, 0.18f, true, false);
        check(!paper.descreened && paper.screenScore < ScanFx.SCREEN_THRESHOLD,
                "printed sheet stays on paper path (score " + String.format("%.4f", paper.screenScore) + ")");
        double paperBefore = darkRatio(legacyPaper, w, h, true), paperAfter = darkRatio(paper.argb, w, h, true);
        double bgBefore = darkRatio(legacyPaper, w, h, false), bgAfter = darkRatio(paper.argb, w, h, false);
        System.out.printf("    paper ink recall %.3f -> %.3f, background ink %.4f -> %.4f%n",
                paperBefore, paperAfter, bgBefore, bgAfter);
        check(paperAfter >= paperBefore - 0.02 && bgAfter < 0.02,
                "paper text recovery does not regress");

        System.out.println("== screen photo: before vs after ==");
        int[] screen = screenPhoto(w, h, 28, 5, 108);
        int[] before = legacy(screen, w, h, 0.18f);
        ScanFx.Result after = ScanFx.process(screen, w, h, 0.18f, true, false);
        double oldInk = darkRatio(before, w, h, true), newInk = darkRatio(after.argb, w, h, true);
        double oldBg = darkRatio(before, w, h, false), newBg = darkRatio(after.argb, w, h, false);
        System.out.printf("    screen5  ink recall %.3f -> %.3f, background ink %.4f -> %.4f%n",
                oldInk, newInk, oldBg, newBg);
        check(after.descreened && after.screenScore >= ScanFx.SCREEN_THRESHOLD,
                "moire detected (" + String.format("%.4f", after.screenScore) + ")");
        check(oldInk < 0.15, "legacy pipeline loses the faint screen text");
        check(newInk > 0.85, "descreen recovers the text");
        check(newInk > oldInk + 0.5 && newBg < 0.02, "clean white background, no banding ink");

        System.out.println("== slow backlight bands ==");
        int[] slow = screenPhoto(w, h, 35, 30, 110);
        ScanFx.Result slowAfter = ScanFx.process(slow, w, h, 0.18f, true, false);
        double slowOld = darkRatio(legacy(slow, w, h, 0.18f), w, h, true);
        double slowNew = darkRatio(slowAfter.argb, w, h, true);
        System.out.printf("    screen30 ink recall %.3f -> %.3f%n", slowOld, slowNew);
        check(slowAfter.descreened && slowOld < 0.10 && slowNew > 0.80,
                "long-period banding handled too");

        System.out.println("== detector does not fire on printed sheets ==");
        int[] dense = new int[w * h];
        Random denseRnd = new Random(5);
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            int v = Math.max(0, Math.min(255, (int) (245 + denseRnd.nextGaussian() * 8)));
            dense[y * w + x] = 0xFF000000 | (v << 16) | (v << 8) | v;
        }
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) if (y % 30 < 16 && x % 45 < 35) {
            int v = Math.max(0, Math.min(255, (int) (30 + denseRnd.nextGaussian() * 5)));
            dense[y * w + x] = 0xFF000000 | (v << 16) | (v << 8) | v;
        }
        check(!ScanFx.process(dense, w, h, 0.18f, true, false).descreened,
                "dense printed text stays on paper path");

        System.out.println("== detector does not fire on plain text ==");
        int[] plain = new int[w * h];
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            int v = isText(x, y) ? 25 : 248;
            plain[y * w + x] = 0xFF000000 | (v << 16) | (v << 8) | v;
        }
        check(!ScanFx.process(plain, w, h, 0.18f, true, false).descreened,
                "clean digital image stays on paper path");

        System.out.println("== detected box feeds manual crop ==");
        ScanFx.Result boxed = ScanFx.process(screen, w, h);
        check(boxed.contentBox != null && boxed.appliedCrop != null && boxed.cropped,
                "auto crop reports detected and applied boxes");
        check(boxed.contentBox.left >= 85 && boxed.contentBox.left <= 95
                && boxed.contentBox.top >= 155 && boxed.contentBox.top <= 165
                && boxed.contentBox.right >= 380 && boxed.contentBox.right <= 395,
                "detected box " + boxed.contentBox + " frames the text area");

        System.out.println("== manual crop applies BEFORE enhancement ==");
        ScanFx.Rect manual = new ScanFx.Rect(200, 240, 360, 400);
        ScanFx.Result cropped = ScanFx.enhance(screen, w, h, 0.18f, true, true, manual);
        int cw = manual.width(), ch = manual.height();
        check(cropped.width == cw && cropped.height == ch && !cropped.cropped,
                "manual crop wins over auto crop (" + cropped.width + "x" + cropped.height + ")");
        check(cropped.appliedCrop.left == manual.left && cropped.appliedCrop.top == manual.top
                && cropped.appliedCrop.right == manual.right && cropped.appliedCrop.bottom == manual.bottom,
                "appliedCrop is the manual box");
        int[] pixels = new int[cw * ch];
        for (int y = 0; y < ch; y++)
            System.arraycopy(screen, (manual.top + y) * w + manual.left, pixels, y * cw, cw);
        int[] standalone = ScanFx.enhance(pixels, cw, ch, 0.18f, true, false, null).argb;
        check(Arrays.equals(standalone, cropped.argb), "crop-then-enhance == enhance of cropped pixels");
        check(cropped.contentBox != null && cropped.contentBox.left >= manual.left
                && cropped.contentBox.left <= manual.right + 1,
                "detected box stays in source coordinates");

        System.out.println("== OpenScan-style B&W threshold ==");
        int sw = 240, sh = 240;
        boolean[] strokes = new boolean[sw * sh];
        Random strokeRnd = new Random(33);
        for (int i = 0; i < 700; i++) {
            int x = 4 + strokeRnd.nextInt(sw - 8), y = 4 + strokeRnd.nextInt(sh - 8);
            int len = 2 + strokeRnd.nextInt(4);
            for (int k = 0; k < len; k++) strokes[y * sw + x + k] = true;
            if (i % 3 == 0) for (int k = 0; k < len; k++) strokes[(y + k) * sw + x] = true;
        }
        int[] thin = new int[sw * sh];
        for (int y = 0; y < sh; y++) for (int x = 0; x < sw; x++) {
            int bg = 190 + (x * 60 / sw);
            int v = Math.max(0, bg - (strokes[y * sw + x] ? 60 : 0));
            thin[y * sw + x] = 0xFF000000 | (v << 16) | (v << 8) | v;
        }
        ScanFx.Result thinOut = ScanFx.process(thin, sw, sh, 0.18f, true, false);
        check(binaryOnly(thinOut.argb), "output is pure black/white, no grey");
        check(blackRatio(thinOut.argb, strokes) > 0.95,
                "thin 1px strokes survive (" + String.format("%.3f", blackRatio(thinOut.argb, strokes)) + ")");
        check(whiteRatioOutside(thinOut.argb, strokes) > 0.98, "paper between strokes stays white");

        int[] blankPage = new int[sw * sh];
        Arrays.fill(blankPage, 0xFFF5F5F5);
        ScanFx.Result blankOut = ScanFx.process(blankPage, sw, sh, 0.18f, true, false);
        check(binaryOnly(blankOut.argb) && whiteRatioOutside(blankOut.argb, new boolean[sw * sh]) == 1.0,
                "blank paper stays white");

        boolean[] slopeInk = new boolean[sw * sh];
        int[] slope = new int[sw * sh];
        for (int y = 0; y < sh; y++) for (int x = 0; x < sw; x++) {
            int bg = 120 + (x * 130 / sw);
            boolean ink = y % 24 < 4 && x % 20 < 12;
            int v = bg - (ink ? 48 : 0);
            slope[y * sw + x] = 0xFF000000 | (v << 16) | (v << 8) | v;
            if (ink) slopeInk[y * sw + x] = true;
        }
        ScanFx.Result slopeOut = ScanFx.process(slope, sw, sh, 0.18f, true, false);
        double leftInk = halfRecovery(slopeOut.argb, slopeInk, sw, sh, true);
        double rightInk = halfRecovery(slopeOut.argb, slopeInk, sw, sh, false);
        System.out.printf("    uneven lighting ink recall dark/bright half %.3f / %.3f%n", leftInk, rightInk);
        check(leftInk > 0.90 && rightInk > 0.90, "uneven lighting handled");

        int[] specked = new int[4096];
        Arrays.fill(specked, 240);
        specked[0] = 0;
        int[] levelled = ScanFx.autoLevels(specked);
        int white = 0;
        for (int v : levelled) if (v == 255) white++;
        check(white >= levelled.length - 1, "one dark speck clipped by 0.5% auto-levels");

        System.out.println(fails == 0 ? "SCANFX ALL PASSED" : "SCANFX FAILURES: " + fails);
        if (fails != 0) System.exit(1);
    }
}
