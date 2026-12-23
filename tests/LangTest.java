import com.vaultbook.app.core.Lang;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Trilingual parity + language resolution branches (1.0.39). */
public class LangTest {
    static int checks = 0;
    static void ok(boolean cond, String msg) {
        checks++;
        if (!cond) throw new AssertionError(msg);
    }

    static Map<String, String> parseXml(String path) throws Exception {
        String xml = new String(Files.readAllBytes(Paths.get(path)), StandardCharsets.UTF_8);
        Map<String, String> map = new LinkedHashMap<>();
        Matcher m = Pattern.compile("<string name=\"([^\"]+)\">(.*?)</string>", Pattern.DOTALL).matcher(xml);
        while (m.find()) {
            String v = m.group(2).replace("&lt;", "<").replace("&gt;", ">")
                    .replace("&amp;", "&").replace("\\\"", "\"").replace("\\'", "'").replace("\\n", "\n");
            if (v.length() >= 2 && v.startsWith("\"") && v.endsWith("\"")) v = v.substring(1, v.length() - 1);
            ok(map.put(m.group(1), v) == null, "duplicate key " + m.group(1) + " in " + path);
        }
        return map;
    }

    static int placeholders(String s) {
        int n = 0;
        for (int i = 0; i + 1 < s.length(); i++) {
            if (s.charAt(i) == '%' && "sdfx".indexOf(s.charAt(i + 1)) >= 0) n++;
        }
        return n;
    }

    public static void main(String[] args) throws Exception {
        // --- resource parity across the three locales ---
        Map<String, String> en = parseXml("app/src/main/res/values/strings.xml");
        Map<String, String> zh = parseXml("app/src/main/res/values-zh-rCN/strings.xml");
        Map<String, String> ja = parseXml("app/src/main/res/values-ja/strings.xml");
        ok(en.keySet().equals(zh.keySet()), "en/zh key sets differ");
        ok(en.keySet().equals(ja.keySet()), "en/ja key sets differ");
        ok(en.size() == Lang.size() + 2, "xml keys " + en.size() + " vs Lang " + Lang.size());
        for (String k : en.keySet()) {
            ok(en.get(k).trim().length() > 0, "empty en " + k);
            ok(zh.get(k).trim().length() > 0, "empty zh " + k);
            ok(ja.get(k).trim().length() > 0 || k.equals("s0323"), "empty ja " + k);
            ok(placeholders(en.get(k)) == placeholders(zh.get(k)), "placeholder en/zh " + k);
            ok(placeholders(ja.get(k)) == placeholders(zh.get(k)), "placeholder ja/zh " + k);
        }
        ok("VaultBook".equals(en.get("app_name")), "en app_name");
        ok("VaultBook".equals(ja.get("app_name")), "ja app_name");

        // --- table parity via public API in each language ---
        for (int lang = 0; lang < 3; lang++) {
            Lang.setCurrent(lang);
            ok(Lang.current() == lang, "current " + lang);
            for (int i = 0; i < Lang.size(); i++) {
                String v = Lang.t(i);
                ok(v != null && v.length() > 0, "empty table lang=" + lang + " i=" + i);
            }
        }
        Lang.setCurrent(99);
        ok(Lang.current() == Lang.ZH, "invalid lang falls back zh");
        ok("".equals(Lang.t(-1)) && "".equals(Lang.t(Lang.size())), "out of range empty");

        // --- resolve branches: explicit pref wins over system ---
        ok(Lang.resolve("zh", "en") == Lang.ZH, "pref zh");
        ok(Lang.resolve("en", "zh") == Lang.EN, "pref en");
        ok(Lang.resolve("ja", "zh") == Lang.JA, "pref ja");
        // system pref follows device language
        ok(Lang.resolve("system", "zh") == Lang.ZH, "system zh");
        ok(Lang.resolve("system", "ja") == Lang.JA, "system ja");
        ok(Lang.resolve("system", "en") == Lang.EN, "system en");
        ok(Lang.resolve("system", "fr") == Lang.EN, "system other -> en");
        // corrupt / missing values never crash, default English for unknown system
        ok(Lang.resolve(null, null) == Lang.EN, "null/null");
        ok(Lang.resolve("garbage", "zh") == Lang.ZH, "garbage pref + zh system");
        ok(Lang.resolve("", "") == Lang.EN, "empty/empty");

        // --- init + switch persistence simulation (pref round-trip) ---
        String[] prefs = {"system", "zh", "en", "ja"};
        int[] expectZhDevice = {Lang.ZH, Lang.ZH, Lang.EN, Lang.JA};
        for (int i = 0; i < prefs.length; i++) {
            Lang.init(prefs[i], "zh");
            ok(Lang.current() == expectZhDevice[i], "init " + prefs[i]);
        }
        Lang.init("en", "zh");
        ok("Settings".equals(Lang.t(439)), "en settings label: " + Lang.t(439));
        Lang.init("ja", "zh");
        ok("設定".equals(Lang.t(439)), "ja settings label");
        Lang.init("zh", "en");
        ok("设置".equals(Lang.t(439)), "zh settings label");
        ok("语言".equals(Lang.t(601)), "zh language label");
        Lang.init("en", "zh");
        ok("Language".equals(Lang.t(601)), "en language label");
        Lang.init("ja", "zh");
        ok("言語".equals(Lang.t(601)), "ja language label");
        // native language names stay native in every UI language
        for (int lang = 0; lang < 3; lang++) {
            Lang.setCurrent(lang);
            ok("中文".equals(Lang.t(603)), "native zh name");
            ok("日本語".equals(Lang.t(604)), "native ja name");
        }
        ok(Lang.locale() != null, "locale non-null");
        Lang.setCurrent(Lang.ZH);
        System.out.println("LangTest OK (" + checks + " checks, " + Lang.size() + " strings x3)");
    }
}
