import com.vaultbook.app.ui.OtpRowMetrics;

public class OtpRowLayoutTest {
    static int failures = 0;

    static void check(boolean condition, String name) {
        if (condition) System.out.println("  PASS  " + name);
        else { System.out.println("  FAIL  " + name); failures++; }
    }

    public static void main(String[] args) {
        check(OtpRowMetrics.CODE_SP >= 28f && OtpRowMetrics.CODE_SP <= 32f,
                "code is 28-32sp");
        check(OtpRowMetrics.CODE_SP > OtpRowMetrics.TITLE_SP
                && OtpRowMetrics.TITLE_SP > OtpRowMetrics.SUBTITLE_SP,
                "code > title > subtitle");
        check(OtpRowMetrics.CODE_WIDTH_DP >= OtpRowMetrics.CODE_SP * 0.63f * 6
                + OtpRowMetrics.CODE_SP * 0.04f * 6,
                "code width holds six monospace digits plus letter spacing");
        check(OtpRowMetrics.PROGRESS_HEIGHT_DP <= 4 && OtpRowMetrics.AVATAR_DP <= 40
                && OtpRowMetrics.ROW_DP >= 88 && OtpRowMetrics.ROW_DP <= 96,
                "taller row with subdued avatar and thin progress bar");

        System.out.println(failures == 0 ? "OtpRowLayoutTest: OK" : "OtpRowLayoutTest: " + failures + " failed");
        if (failures > 0) System.exit(1);
    }
}
