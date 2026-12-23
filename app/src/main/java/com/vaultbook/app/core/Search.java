package com.vaultbook.app.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Cross fuzzy search over accounts and authenticators.
 *
 * Tokens are split on whitespace and every token must match. A token matches
 * a field by substring or by character subsequence ("gthb" -> "GitHub").
 * No regular expressions are applied to user input.
 */
public final class Search {
    private Search() {}

    public static List<AccountEntry> rankedAccounts(VaultDoc doc, String query) {
        List<AccountEntry> out = new ArrayList<>();
        if (doc == null) return out;
        String q = query == null ? "" : query.trim();
        if (q.isEmpty()) {
            for (AccountEntry a : doc.visibleAccounts()) out.add(a);
            out.sort((x, y) -> {
                if (x.favorite != y.favorite) return x.favorite ? -1 : 1;
                return x.displayTitle().compareToIgnoreCase(y.displayTitle());
            });
            return out;
        }
        String[] tokens = q.toLowerCase(Locale.ROOT).split("\\s+");
        for (AccountEntry a : doc.visibleAccounts()) {
            if (accountScore(doc, a, tokens) > 0) out.add(a);
        }
        sortAccounts(out, doc, tokens);
        return out;
    }

    public static List<OtpEntry> rankedOtps(VaultDoc doc, String query) {
        List<OtpEntry> out = new ArrayList<>();
        if (doc == null) return out;
        String q = query == null ? "" : query.trim();
        if (q.isEmpty()) {
            for (OtpEntry e : doc.visibleOtps()) out.add(e);
            out.sort((x, y) -> {
                if (x.favorite != y.favorite) return x.favorite ? -1 : 1;
                return x.displayTitle().compareToIgnoreCase(y.displayTitle());
            });
            return out;
        }
        String[] tokens = q.toLowerCase(Locale.ROOT).split("\\s+");
        for (OtpEntry e : doc.visibleOtps()) {
            if (otpScore(doc, e, tokens) > 0) out.add(e);
        }
        sortOtps(out, doc, tokens);
        return out;
    }

    /** Highest score for a single field; higher is a better hit. */
    static int fieldScore(String field, String token) {
        if (field == null || field.isEmpty() || token.isEmpty()) return 0;
        String f = field.toLowerCase(Locale.ROOT);
        if (f.equals(token)) return 5;
        if (f.startsWith(token)) return 4;
        if (f.contains(token)) return 3;
        return subsequence(f, token) ? 1 : 0;
    }

    static boolean subsequence(String field, String token) {
        if (token.isEmpty()) return true;
        int fi = 0;
        int ti = 0;
        final int fl = field.length();
        final int tl = token.length();
        while (fi < fl && ti < tl) {
            int fc = field.codePointAt(fi);
            int tc = token.codePointAt(ti);
            if (fc == tc) ti += Character.charCount(tc);
            fi += Character.charCount(fc);
        }
        return ti >= tl;
    }

    private static int best(List<String> fields, String token) {
        int best = 0;
        for (String f : fields) {
            int s = fieldScore(f, token);
            if (s > best) best = s;
            if (best == 5) break;
        }
        return best;
    }

    private static int accountScore(VaultDoc doc, AccountEntry a, String[] tokens) {
        List<String> fields = new ArrayList<>();
        fields.add(a.displayTitle());
        fields.add(a.username);
        fields.add(a.url);
        fields.add(a.note);
        fields.add(a.group);
        for (AccountEntry.ExtraField f : a.fields) {
            fields.add(f.label);
            fields.add(f.value);
        }
        OtpEntry linked = doc.otpFor(a);
        if (linked != null) {
            fields.add(linked.name);
            fields.add(linked.issuer);
            fields.add(linked.displayTitle());
        }
        return total(fields, tokens);
    }

    private static int otpScore(VaultDoc doc, OtpEntry e, String[] tokens) {
        List<String> fields = new ArrayList<>();
        fields.add(e.displayTitle());
        fields.add(e.name);
        fields.add(e.issuer);
        fields.add(e.group);
        fields.add(e.note);
        fields.add(e.recoveryNote);
        if (e.recoveryCodes != null) fields.addAll(e.recoveryCodes);
        AccountEntry owner = doc.accountForOtp(e.id);
        if (owner != null) {
            fields.add(owner.title);
            fields.add(owner.username);
            fields.add(owner.displayTitle());
        }
        return total(fields, tokens);
    }

    private static int total(List<String> fields, String[] tokens) {
        int total = 0;
        for (String token : tokens) {
            int s = best(fields, token);
            if (s == 0) return 0;
            total += s;
        }
        return total;
    }

    private static int scoreAccount(VaultDoc doc, AccountEntry a, String[] tokens) {
        return accountScore(doc, a, tokens);
    }

    private static int scoreOtp(VaultDoc doc, OtpEntry e, String[] tokens) {
        return otpScore(doc, e, tokens);
    }

    private static void sortAccounts(List<AccountEntry> items, final VaultDoc doc, final String[] tokens) {
        items.sort((x, y) -> {
            int sx = scoreAccount(doc, x, tokens);
            int sy = scoreAccount(doc, y, tokens);
            if (sx != sy) return sy - sx;
            if (x.favorite != y.favorite) return x.favorite ? -1 : 1;
            return x.displayTitle().compareToIgnoreCase(y.displayTitle());
        });
    }

    private static void sortOtps(List<OtpEntry> items, final VaultDoc doc, final String[] tokens) {
        items.sort((x, y) -> {
            int sx = scoreOtp(doc, x, tokens);
            int sy = scoreOtp(doc, y, tokens);
            if (sx != sy) return sy - sx;
            if (x.favorite != y.favorite) return x.favorite ? -1 : 1;
            return x.displayTitle().compareToIgnoreCase(y.displayTitle());
        });
    }
}
