import com.vaultbook.app.core.*;

public class FieldValidateTest {
    static int fails = 0;
    static void check(boolean c, String name) {
        if (c) System.out.println("  PASS  " + name);
        else { System.out.println("  FAIL  " + name); fails++; }
    }
    public static void main(String[] a) {
        System.out.println("== normalizeUrl ==");
        check(FieldValidate.normalizeUrl("").equals(""), "empty");
        check(FieldValidate.normalizeUrl(null).equals(""), "null");
        check(FieldValidate.normalizeUrl("https://").equals(""), "bare scheme");
        check(FieldValidate.normalizeUrl("taobao.com").equals("https://taobao.com"), "bare domain");
        check(FieldValidate.normalizeUrl("www.taobao.com/a?b=c").equals("https://www.taobao.com/a?b=c"), "bare domain+path");
        check(FieldValidate.normalizeUrl("https://taobao.com").equals("https://taobao.com"), "https unchanged");
        check(FieldValidate.normalizeUrl("HTTP://Example.COM").equals("HTTP://Example.COM"), "scheme case kept");
        check(FieldValidate.normalizeUrl("192.168.1.1:8080").equals("https://192.168.1.1:8080"), "bare ip+port");
        check(FieldValidate.normalizeUrl("localhost:8080").equals("https://localhost:8080"), "bare localhost");
        check(FieldValidate.normalizeUrl("not a url").equals("not a url"), "spaces kept for flagging");
        check(FieldValidate.normalizeUrl("taobao").equals("taobao"), "single label kept for flagging");

        System.out.println("== isValidWebUrl ==");
        check(FieldValidate.isValidWebUrl("https://taobao.com"), "https domain");
        check(FieldValidate.isValidWebUrl("http://example.com:8080/a?b=c"), "http port+path");
        check(FieldValidate.isValidWebUrl("https://192.168.1.1:8080"), "ipv4");
        check(FieldValidate.isValidWebUrl("https://localhost:8080"), "localhost");
        check(!FieldValidate.isValidWebUrl("taobao.com"), "no scheme");
        check(!FieldValidate.isValidWebUrl("https://"), "no host");
        check(!FieldValidate.isValidWebUrl("https://taobao"), "no dot");
        check(!FieldValidate.isValidWebUrl("htp://taobao.com"), "bad scheme");
        check(!FieldValidate.isValidWebUrl("https://taobao .com"), "space in host");
        check(!FieldValidate.isValidWebUrl("ftp://example.com"), "ftp scheme");
        check(!FieldValidate.isValidWebUrl(""), "empty");
        check(!FieldValidate.isValidWebUrl(null), "null");
        check(!FieldValidate.isValidWebUrl("https://example..com"), "double dot host");

        System.out.println("== email ==");
        check(FieldValidate.isValidEmail("user@example.com"), "simple email");
        check(FieldValidate.isValidEmail("a.b+c@d.co"), "plus/dot email");
        check(!FieldValidate.looksLikeEmail("plainuser"), "plain username not email");
        check(!FieldValidate.looksLikeEmail("13812345678"), "phone not email");
        check(FieldValidate.looksLikeEmail("user@"), "looks like email");
        check(!FieldValidate.isValidEmail("user@"), "missing domain");
        check(!FieldValidate.isValidEmail("@example.com"), "missing local");
        check(!FieldValidate.isValidEmail("user@example"), "no tld dot");
        check(!FieldValidate.isValidEmail("user name@example.com"), "space in email");
        check(!FieldValidate.isValidEmail("user@example..com"), "double dot domain");
        check(!FieldValidate.isValidEmail("user@.example.com"), "leading dot domain");
        check(!FieldValidate.isValidEmail(".user@example.com"), "leading dot local");

        System.out.println(fails == 0 ? "\nALL TESTS PASSED" : "\n" + fails + " TEST(S) FAILED");
        if (fails > 0) System.exit(1);
    }
}
