import com.vaultbook.app.core.ScanFx;
/** 1.0.24 before/after evidence on a realistic screen photo and a printed sheet. */
public class ScanRealisticTest {
    static int fails = 0;

    static void check(boolean ok, String name) {
        if (ok) System.out.println("  PASS  " + name);
        else { System.out.println("  FAIL  " + name); fails++; }
    }

    static double ratio(int[] out, boolean[] mask, boolean wantDark) {
        int total = 0, hits = 0;
        for (int i = 0; i < mask.length; i++) {
            if (!mask[i]) continue;
            total++;
            if ((((out[i] >> 16) & 0xFF) < 96) == wantDark) hits++;
        }
        return total == 0 ? 0 : (double) hits / total;
    }

    static double backgroundInk(int[] out, int w, int h) {
        int total = 0, dark = 0;
        for (int y = 120; y < 300; y++) for (int x = 40; x < 180; x++) {
            total++;
            if (((out[y * w + x] >> 16) & 0xFF) == 0) dark++;
        }
        return (double) dark / total;
    }

    static double worstRowInk(int[] out, int w) {
        double worst = 0;
        for (int y = 120; y < 300; y++) {
            int dark = 0;
            for (int x = 40; x < 180; x++) if (((out[y * w + x] >> 16) & 0xFF) == 0) dark++;
            worst = Math.max(worst, (double) dark / 140);
        }
        return worst;
    }

    static boolean binaryOnly(int[] out) {
        for (int p : out) {
            int v = (p >> 16) & 0xFF;
            if (v != 0 && v != 255) return false;
        }
        return true;
    }

    static int[] crop(int[] src, int w, ScanFx.Rect r) {
        int[] out = new int[r.width() * r.height()];
        for (int y = 0; y < r.height(); y++)
            System.arraycopy(src, (r.top + y) * w + r.left, out, y * r.width(), r.width());
        return out;
    }

    static double[] blankInk(int[] out, ScanFx.Rect r, int sourceX0, int sourceX1) {
        double total = 0, dark = 0, worst = 0;
        for (int y = r.top; y <= r.bottom; y++) {
            int rowDark = 0;
            for (int x = sourceX0; x <= sourceX1; x++) {
                int v = (out[(y - r.top) * r.width() + x - r.left] >> 16) & 0xFF;
                total++;
                if (v == 0) { dark++; rowDark++; }
            }
            worst = Math.max(worst, (double) rowDark / (sourceX1 - sourceX0 + 1));
        }
        return new double[]{dark / total, worst};
    }

    public static void main(String[] args) {
        int w = 1200, h = 1600;
        boolean[] ink = new boolean[w * h], label = new boolean[w * h];
        int[] screen = ScanImages.realisticScreen(w, h, ink, label);
        int[] legacy = ScanFxTest.legacy(screen, w, h, 0.18f);
        ScanFx.Result after = ScanFx.process(screen, w, h, 0.18f, true, false);
        double beforeText = ratio(legacy, ink, true), afterText = ratio(after.argb, ink, true);
        double beforeBg = backgroundInk(legacy, w, h), afterBg = backgroundInk(after.argb, w, h);
        double labelWhite = ratio(after.argb, label, false);

        System.out.println("== realistic 1200x1600 screen photo ==");
        System.out.printf("    body text recovery %.3f -> %.3f; background ink %.4f -> %.4f%n",
                beforeText, afterText, beforeBg, afterBg);
        System.out.printf("    band score %.4f, descreened=%s, worst blank row ink %.4f, button label white %.3f%n",
                after.screenScore, after.descreened, worstRowInk(after.argb, w), labelWhite);
        check(after.descreened && after.screenScore >= ScanFx.SCREEN_THRESHOLD,
                "real screen banding detected");
        check(beforeText < 0.10 && afterText > 0.95, "faint screen text recovered");
        check(afterBg < 0.001 && worstRowInk(after.argb, w) < 0.01, "no visible horizontal banding");
        check(binaryOnly(after.argb), "pure binary black/white output");
        check(labelWhite > 0.95, "white button label survives the dark blue fill");

        System.out.println("== whole-photo screen decision survives a manual crop drag ==");
        ScanFx.ScreenDecision whole = ScanFx.detectScreen(screen, w, h);
        ScanFx.Rect manual = new ScanFx.Rect(109, 492, 901, 966);
        ScanFx.ScreenDecision cropped = ScanFx.detectScreen(
                crop(screen, w, manual), manual.width(), manual.height());
        ScanFx.Result beforeCropFix = ScanFx.enhance(screen, w, h, 0.18f, true, false, manual);
        ScanFx.Result afterCropFix = ScanFx.enhance(screen, w, h, 0.18f, true, false, manual, whole);
        boolean[] cropInk = new boolean[manual.width() * manual.height()];
        for (int y = manual.top; y <= manual.bottom; y++) {
            System.arraycopy(ink, y * w + manual.left, cropInk,
                    (y - manual.top) * manual.width(), manual.width());
        }
        double beforeCropText = ratio(beforeCropFix.argb, cropInk, true);
        double afterCropText = ratio(afterCropFix.argb, cropInk, true);
        int blankX0 = manual.left + 5, blankX1 = manual.left + 140;
        double[] beforeBlank = blankInk(beforeCropFix.argb, manual, blankX0, blankX1);
        double[] afterBlank = blankInk(afterCropFix.argb, manual, blankX0, blankX1);
        System.out.printf("    full score %.4f (descreen=%s), crop score %.4f (descreen=%s)%n",
                whole.score, whole.screen, cropped.score, cropped.screen);
        System.out.printf("    re-scored crop: descreen=%s, text %.3f, background ink %.4f, worst blank row %.4f%n",
                beforeCropFix.descreened, beforeCropText, beforeBlank[0], beforeBlank[1]);
        System.out.printf("    cached decision: descreen=%s, score %.4f, text %.3f, background ink %.4f, worst blank row %.4f%n",
                afterCropFix.descreened, afterCropFix.screenScore, afterCropText, afterBlank[0], afterBlank[1]);
        check(whole.screen && cropped.score < ScanFx.SCREEN_THRESHOLD && !cropped.screen,
                "full photo detects screen, inward crop alone does not");
        check(!beforeCropFix.descreened && beforeBlank[0] > 0.1,
                "re-scoring the crop leaves visible banding");
        check(afterCropFix.descreened && afterCropFix.screenScore == whole.score,
                "cached whole-photo decision is used and reported truthfully");
        check(afterCropText > 0.999, "faint text recovery survives the crop re-process");
        check(afterBlank[0] < 0.001 && afterBlank[1] < 0.01,
                "no banding residual with the cached decision");

        boolean[] paperInk = new boolean[w * h];
        int[] paper = ScanImages.printedPaper(w, h, paperInk);
        int[] paperLegacy = ScanFxTest.legacy(paper, w, h, 0.18f);
        ScanFx.Result paperAfter = ScanFx.process(paper, w, h, 0.18f, true, false);
        double paperBeforeText = ratio(paperLegacy, paperInk, true);
        double paperAfterText = ratio(paperAfter.argb, paperInk, true);
        System.out.println("== printed sheet with uneven lighting ==");
        System.out.printf("    body text recovery %.3f -> %.3f, descreened=%s%n",
                paperBeforeText, paperAfterText, paperAfter.descreened);
        check(!paperAfter.descreened, "paper stays on paper path");
        check(paperAfterText >= paperBeforeText - 0.02, "paper text recovery does not regress");
        check(binaryOnly(paperAfter.argb), "paper output is pure binary too");

        System.out.println(fails == 0 ? "SCANREALISTIC ALL PASSED" : "SCANREALISTIC FAILURES: " + fails);
        if (fails != 0) System.exit(1);
    }
}
