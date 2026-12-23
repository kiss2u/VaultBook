package com.vaultbook.app.ui;

import android.app.AlertDialog;
import com.vaultbook.app.core.Lang;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import com.vaultbook.app.App;
import com.vaultbook.app.R;
import com.vaultbook.app.core.AccountEntry;
import com.vaultbook.app.core.Base32;
import com.vaultbook.app.core.FormDraft;
import com.vaultbook.app.core.OtpEntry;
import com.vaultbook.app.core.Search;
import com.vaultbook.app.core.Totp;
import com.vaultbook.app.core.VaultDoc;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class MainActivity extends BaseActivity {
    private static final int TAB_ACCOUNTS = 0;
    private static final int TAB_OTP = 1;

    private int tab = TAB_ACCOUNTS;
    private String query = "";
    private LinearLayout contentList;
    private ScrollView listScroll;
    private TextView tabAccounts;
    private TextView tabOtp;
    private TextView syncBadge;
    private final Handler ticker = new Handler(Looper.getMainLooper());
    private final List<Object[]> codeViews = new ArrayList<>();
    private boolean resumed;

    private final Runnable tick = new MainTicker(this);

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        app = App.get();
        if (app.getSession().isLocked()) {
            startActivity(new Intent(this, UnlockActivity.class));
            finish();
            return;
        }
        app.getSession().vaultDoc().pruneOtpLinks(System.currentTimeMillis());
        buildShell();
        render();
        handleShareIntent(getIntent());
        UpdateManager.checkSilent(this, app.prefs);
        if (app.getSession().vaultDoc().webdav.configured()
                && app.getSession().vaultDoc().webdav.syncOnOpen) {
            autoSync();
        }
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleShareIntent(intent);
    }

    private void handleShareIntent(Intent intent) {
        if (intent == null) return;
        String text = intent.getStringExtra(Intent.EXTRA_TEXT);
        if (text == null) return;
        intent.removeExtra(Intent.EXTRA_TEXT);
        OtpEntry e = Totp.fromUri(text);
        Intent i;
        if (e != null) {
            i = new Intent(this, OtpEditActivity.class);
            i.putExtra("prefill_uri", text);
        } else {
            i = new Intent(this, AccountEditActivity.class);
            i.putExtra("prefill_note", text);
        }
        startActivity(i);
    }

    private void buildShell() {
        LinearLayout page = Ui.column(this);
        page.setBackgroundColor(Ui.bg(this));

        // header
        LinearLayout header = Ui.row(this);
        header.setPadding(Ui.dp(this, 20), Ui.dp(this, 14), Ui.dp(this, 12), Ui.dp(this, 6));
        TextView title = Ui.text(this, Lang.t(68), 24, Ui.text(this), true);
        title.setLayoutParams(Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        header.addView(title);
        syncBadge = Ui.text(this, "", 11, Ui.text2(this), false);
        syncBadge.setPadding(Ui.dp(this, 8), Ui.dp(this, 4), Ui.dp(this, 8), Ui.dp(this, 4));
        syncBadge.setBackground(Ui.rounded(this, Ui.surfaceHigh(this), 20));
        syncBadge.setVisibility(View.GONE);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.rightMargin = Ui.dp(this, 8);
        syncBadge.setLayoutParams(blp);
        syncBadge.setOnClickListener(v -> openSync());
        header.addView(syncBadge);
        TextView lock = Ui.iconButton(this, R.drawable.ic_lock);
        lock.setOnClickListener(v -> {
            app.drafts().clearAll();
            app.getSession().lock(true);
            startActivity(new Intent(this, UnlockActivity.class));
            finish();
        });
        header.addView(lock);
        TextView gear = Ui.iconButton(this, R.drawable.ic_settings);
        gear.setOnClickListener(v -> startActivity(new Intent(this, SettingsActivity.class)));
        header.addView(gear);
        page.addView(header);

        // search: the icon is a separate ImageView. A compound drawable on the
        // EditText rendered only the magnifier handle, showing as a stray dot.
        LinearLayout searchBar = Ui.row(this);
        searchBar.setBackground(Ui.stroked(this, Ui.surface(this), Ui.divider(this), 14, 1));
        LinearLayout.LayoutParams slp = Ui.match(Ui.dp(this, 48));
        slp.leftMargin = Ui.dp(this, 20);
        slp.rightMargin = Ui.dp(this, 20);
        slp.bottomMargin = Ui.dp(this, 10);
        searchBar.setLayoutParams(slp);
        ImageView searchIcon = new ImageView(this);
        searchIcon.setImageResource(R.drawable.ic_search);
        searchIcon.setImageTintList(android.content.res.ColorStateList.valueOf(Ui.text2(this)));
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(Ui.dp(this, 20), Ui.dp(this, 20));
        ilp.leftMargin = Ui.dp(this, 16);
        ilp.rightMargin = Ui.dp(this, 10);
        searchIcon.setLayoutParams(ilp);
        searchBar.addView(searchIcon);
        EditText search = Ui.input(this, Lang.t(311));
        search.setSingleLine(true);
        search.setBackground(null);
        search.setGravity(android.view.Gravity.CENTER_VERTICAL);
        search.setPadding(0, 0, Ui.dp(this, 16), 0);
        LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        search.setLayoutParams(elp);
        search.addTextChangedListener(new SimpleTextWatcher(new SearchUpdater(this)));
        searchBar.addView(search);
        searchIcon.setOnClickListener(v -> {
            search.requestFocus();
            android.view.inputmethod.InputMethodManager imm = (android.view.inputmethod.InputMethodManager) getSystemService(android.content.Context.INPUT_METHOD_SERVICE);
            if (imm != null) imm.showSoftInput(search, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT);
        });
        page.addView(searchBar);

        // tabs
        LinearLayout tabs = Ui.row(this);
        tabs.setBackground(Ui.rounded(this, Ui.surface(this), 16));
        LinearLayout.LayoutParams tlp = Ui.match(Ui.dp(this, 46));
        tlp.leftMargin = Ui.dp(this, 20);
        tlp.rightMargin = Ui.dp(this, 20);
        tlp.bottomMargin = Ui.dp(this, 8);
        tabs.setLayoutParams(tlp);
        tabs.setPadding(Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4));
        tabAccounts = Ui.text(this, "", 14, Ui.text(this), true);
        tabAccounts.setGravity(Gravity.CENTER);
        tabAccounts.setLayoutParams(Ui.lp(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        tabAccounts.setOnClickListener(v -> { tab = TAB_ACCOUNTS; render(); });
        tabOtp = Ui.text(this, "", 14, Ui.text(this), true);
        tabOtp.setGravity(Gravity.CENTER);
        tabOtp.setLayoutParams(Ui.lp(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        tabOtp.setOnClickListener(v -> { tab = TAB_OTP; render(); });
        tabs.addView(tabAccounts);
        tabs.addView(tabOtp);
        page.addView(tabs);

        FrameLayout body = new FrameLayout(this);
        body.setLayoutParams(Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        listScroll = new ScrollView(this);
        listScroll.setFillViewport(true);
        listScroll.setClipToPadding(false);
        contentList = Ui.column(this);
        contentList.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 100));
        listScroll.addView(contentList, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        body.addView(listScroll);

        TextView fab = Ui.text(this, "+", 30, Color.WHITE, true);
        fab.setGravity(Gravity.CENTER);
        fab.setBackground(Ui.ripple(this, Ui.rounded(this, Ui.primary(this), 30)));
        FrameLayout.LayoutParams flp = new FrameLayout.LayoutParams(Ui.dp(this, 58), Ui.dp(this, 58));
        flp.gravity = Gravity.BOTTOM | Gravity.END;
        flp.rightMargin = Ui.dp(this, 22);
        flp.bottomMargin = Ui.dp(this, 26);
        fab.setLayoutParams(flp);
        fab.setOnClickListener(v -> addNew());
        body.addView(fab);
        page.addView(body);

        setBody(page);
        updateTabs();
    }

    private void updateTabs() {
        int countA = app.getSession().vaultDoc().accountCount();
        int countO = app.getSession().vaultDoc().otpCount();
        tabAccounts.setText(Lang.t(312) + countA);
        tabOtp.setText(Lang.t(313) + countO);
        int sel = Ui.primary(this);
        int normal = Ui.text2(this);
        if (tab == TAB_ACCOUNTS) {
            tabAccounts.setTextColor(sel);
            tabAccounts.setBackground(Ui.rounded(this, Ui.bg(this), 12));
            tabOtp.setTextColor(normal);
            tabOtp.setBackground(null);
        } else {
            tabOtp.setTextColor(sel);
            tabOtp.setBackground(Ui.rounded(this, Ui.bg(this), 12));
            tabAccounts.setTextColor(normal);
            tabAccounts.setBackground(null);
        }
    }

    List<Object[]> codeViews() { return codeViews; }
    // Not named isResumed(): android.app.Activity.isResumed() is final on API 34+,
    // so an override with this exact signature raises a LinkageError at class load.
    boolean isUiResumed() { return resumed; }
    void scheduleTick(Runnable r, long delayMs) { ticker.postDelayed(r, delayMs); }

    void onSearchChanged(String q) { query = q; render(); }

    private void render() {
        if (contentList == null) return;
        codeViews.clear();
        updateTabs();
        contentList.removeAllViews();
        if (tab == TAB_ACCOUNTS) renderAccounts();
        else renderOtps();
        updateSyncBadge();
    }

    private void renderAccounts() {
        List<AccountEntry> items = Search.rankedAccounts(app.getSession().vaultDoc(), query);
        if (items.isEmpty()) {
            emptyState(query.isEmpty() ? Lang.t(314) : Lang.t(315),
                    query.isEmpty() ? Lang.t(316) : Lang.t(317), R.drawable.ic_key);
            return;
        }
        String lastGroup = null;
        for (AccountEntry a : items) {
            if (query.isEmpty()) {
                String g = a.group == null ? "" : a.group.trim();
                if (!g.equals(lastGroup)) {
                    lastGroup = g;
                    TextView header = Ui.text(this, g.isEmpty() ? Lang.t(318) : g, 12, Ui.text2(this), true);
                    header.setPadding(Ui.dp(this, 24), Ui.dp(this, 14), Ui.dp(this, 24), Ui.dp(this, 6));
                    contentList.addView(header);
                }
            }
            contentList.addView(accountRow(a));
        }
    }

    private View accountRow(AccountEntry a) {
        LinearLayout card = Ui.row(this);
        boolean isMerged = app.getSession().vaultDoc().otpFor(a) != null;
        LinearLayout.LayoutParams lp = Ui.match(Ui.dp(this, isMerged ? 72 : 64));
        lp.leftMargin = Ui.dp(this, 16);
        lp.rightMargin = Ui.dp(this, 16);
        lp.bottomMargin = Ui.dp(this, 6);
        card.setLayoutParams(lp);
        card.setBackground(Ui.ripple(this, Ui.rounded(this, Ui.surface(this), 16)));
        card.setPadding(Ui.dp(this, 16), Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 8));
        card.setClickable(true);

        LinearLayout mid = Ui.column(this);
        LinearLayout.LayoutParams mlp = Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        mid.setLayoutParams(mlp);
        TextView t = Ui.text(this, a.displayTitle(), 16, Ui.text(this), true);
        Ui.marquee(t);
        mid.addView(t);
        String sub = a.username.isEmpty() ? (a.url.isEmpty() ? a.group : a.url) : a.username;
        TextView st = Ui.text(this, sub, 13, Ui.text2(this), false);
        Ui.marquee(st);
        mid.addView(st);
        card.addView(mid);
        OtpEntry merged = app.getSession().vaultDoc().otpFor(a);
        if (merged != null) {
            LinearLayout totp = Ui.column(this);
            totp.setGravity(Gravity.CENTER);
            totp.setPadding(Ui.dp(this, 6), 0, Ui.dp(this, 4), 0);
            TextView code = Ui.text(this, "------", 16, Ui.primary(this), true);
            code.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
            code.setLetterSpacing(0.04f);
            code.setSingleLine(true);
            code.setGravity(Gravity.CENTER);
            totp.addView(code);
            ProgressBar bar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
            bar.setMax(merged.period);
            bar.setProgressDrawable(getDrawable(R.drawable.bg_progress_track));
            LinearLayout.LayoutParams blp2 = new LinearLayout.LayoutParams(Ui.dp(this, 74), Ui.dp(this, 3));
            blp2.topMargin = Ui.dp(this, 2);
            bar.setLayoutParams(blp2);
            totp.addView(bar);
            totp.setOnClickListener(v -> ClipboardX.copy(this, merged.displayTitle(),
                    Totp.sampleCode(merged, System.currentTimeMillis() / 1000L), app.prefs.clipboardClear()));
            codeViews.add(new Object[]{code, bar, merged});
            card.addView(totp);
        }
        ImageView star = Ui.icon(this, R.drawable.ic_star, 18);
        star.setImageTintList(android.content.res.ColorStateList.valueOf(Ui.accent(this)));
        star.setVisibility(a.favorite ? View.VISIBLE : View.GONE);
        card.addView(star);
        TextView copy = Ui.iconButton(this, R.drawable.ic_copy);
        copy.setOnClickListener(v -> {
            ClipboardX.copy(this, Lang.t(99), a.password, app.prefs.clipboardClear());
        });
        card.addView(copy);
        TextView more = Ui.iconButton(this, R.drawable.ic_more);
        more.setOnClickListener(v -> accountMenu(a));
        card.addView(more);
        card.setOnClickListener(v -> accountDetail(a));
        card.setOnLongClickListener(v -> { accountMenu(a); return true; });
        return card;
    }

    private void renderOtps() {
        List<OtpEntry> items = Search.rankedOtps(app.getSession().vaultDoc(), query);
        if (items.isEmpty()) {
            emptyState(query.isEmpty() ? Lang.t(319) : Lang.t(320),
                    query.isEmpty() ? Lang.t(321) : Lang.t(317), R.drawable.ic_shield);
            return;
        }
        for (OtpEntry e : items) contentList.addView(otpRow(e));
    }

    private View otpRow(OtpEntry e) {
        LinearLayout card = Ui.row(this);
        LinearLayout.LayoutParams lp = Ui.match(Ui.dp(this, OtpRowMetrics.ROW_DP));
        lp.leftMargin = Ui.dp(this, 16);
        lp.rightMargin = Ui.dp(this, 16);
        lp.bottomMargin = Ui.dp(this, 6);
        card.setLayoutParams(lp);
        card.setBackground(Ui.ripple(this, Ui.rounded(this, Ui.surface(this), 16)));
        card.setPadding(Ui.dp(this, 16), Ui.dp(this, 4), Ui.dp(this, 12), Ui.dp(this, 4));

        LinearLayout body = Ui.column(this);
        LinearLayout.LayoutParams blp = Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        body.setLayoutParams(blp);

        TextView code = Ui.text(this, "------", OtpRowMetrics.CODE_SP, Ui.primary(this), true);
        code.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        code.setLetterSpacing(0.04f);
        code.setLineSpacing(0, 1f);
        code.setIncludeFontPadding(false);
        code.setSingleLine(true);
        code.setEllipsize(null);
        code.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(this, OtpRowMetrics.CODE_WIDTH_DP),
                ViewGroup.LayoutParams.WRAP_CONTENT));
        body.addView(code);

        ProgressBar bar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(e.period);
        bar.setProgressDrawable(getDrawable(R.drawable.bg_progress_track));
        LinearLayout.LayoutParams barLp = new LinearLayout.LayoutParams(Ui.dp(this, OtpRowMetrics.CODE_WIDTH_DP),
                Ui.dp(this, OtpRowMetrics.PROGRESS_HEIGHT_DP));
        barLp.topMargin = Ui.dp(this, 3);
        bar.setLayoutParams(barLp);
        body.addView(bar);

        LinearLayout labels = Ui.row(this);
        labels.setLayoutParams(Ui.matchWrap());
        TextView t = Ui.text(this, e.displayTitle(), OtpRowMetrics.TITLE_SP, Ui.text2(this), true);
        Ui.marquee(t);
        t.setLayoutParams(Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        labels.addView(t);
        AccountEntry owner = app.getSession().vaultDoc().accountForOtp(e.id);
        String subText;
        if (owner != null) {
            subText = Lang.t(322) + owner.displayTitle();
        } else {
            subText = e.displaySubtitle().isEmpty() ? (Lang.t(323) + e.period + Lang.t(324)).trim() : e.displaySubtitle();
        }
        TextView sub = Ui.text(this, subText, OtpRowMetrics.SUBTITLE_SP, Ui.text2(this), false);
        sub.setLineSpacing(0, 1f);
        sub.setMaxWidth(Ui.dp(this, 110));
        Ui.marquee(sub);
        sub.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        labels.addView(sub);
        LinearLayout.LayoutParams labelsLp = (LinearLayout.LayoutParams) labels.getLayoutParams();
        labelsLp.topMargin = Ui.dp(this, 4);
        body.addView(labels);
        card.addView(body);

        codeViews.add(new Object[]{code, bar, e});
        card.setOnClickListener(v -> {
            String c = Totp.sampleCode(e, System.currentTimeMillis() / 1000L);
            ClipboardX.copy(this, e.displayTitle(), c, app.prefs.clipboardClear());
        });
        card.setOnLongClickListener(v -> { otpMenu(e); return true; });
        return card;
    }

    private void emptyState(String title, String sub, int iconRes) {
        LinearLayout box = Ui.column(this);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setPadding(Ui.dp(this, 24), Ui.dp(this, 80), Ui.dp(this, 24), Ui.dp(this, 40));
        ImageView iv = new ImageView(this);
        iv.setImageResource(iconRes);
        iv.setImageTintList(android.content.res.ColorStateList.valueOf(Ui.text2(this)));
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(Ui.dp(this, 56), Ui.dp(this, 56));
        ilp.gravity = Gravity.CENTER_HORIZONTAL;
        iv.setLayoutParams(ilp);
        iv.setAlpha(0.6f);
        box.addView(iv);
        TextView t = Ui.text(this, title, 17, Ui.text(this), true);
        t.setGravity(Gravity.CENTER);
        t.setPadding(0, Ui.dp(this, 16), 0, Ui.dp(this, 6));
        box.addView(t);
        TextView s = Ui.text(this, sub, 13, Ui.text2(this), false);
        s.setGravity(Gravity.CENTER);
        box.addView(s);
        contentList.addView(box);
    }

    private void accountMenu(AccountEntry a) {
        final OtpEntry merged = app.getSession().vaultDoc().otpFor(a);
        String[] items = merged == null
                ? new String[]{Lang.t(325), Lang.t(326), Lang.t(327), Lang.t(328), a.favorite ? Lang.t(329) : Lang.t(330), Lang.t(331)}
                : new String[]{Lang.t(325), Lang.t(326), Lang.t(327), Lang.t(328), a.favorite ? Lang.t(329) : Lang.t(330), Lang.t(332), Lang.t(331)};
        Dialogs.sheet(this, a.displayTitle(), items, items.length - 1, idx -> {
            int i = Integer.parseInt(idx);
            if (i == 0) accountDetail(a);
            else if (i == 1) editAccount(a);
            else if (i == 2) ClipboardX.copy(this, Lang.t(333), a.username, false);
            else if (i == 3) ClipboardX.copy(this, Lang.t(99), a.password, app.prefs.clipboardClear());
            else if (i == 4) { a.favorite = !a.favorite; a.updatedAt = System.currentTimeMillis(); persist(); }
            else if (i == 5 && merged != null) editOtp(merged);
            else if (i == 5) deleteAccount(a);
            else if (i == 6) deleteAccount(a);
        });
    }

    /** A merged account asks what to do with its authenticator; a pure account
     * keeps the original single confirm. */
    private void deleteAccount(final AccountEntry a) {
        final OtpEntry merged = app.getSession().vaultDoc().otpFor(a);
        if (merged == null) {
            Dialogs.confirm(this, Lang.t(334), Lang.t(335) + a.displayTitle() + Lang.t(336), Lang.t(331), true, () -> {
                a.deletedAt = System.currentTimeMillis();
                a.updatedAt = a.deletedAt;
                app.drafts().clearForEntry(FormDraft.FORM_ACCOUNT, a.id);
                persist();
            });
            return;
        }
        Dialogs.sheet(this, Lang.t(335) + a.displayTitle() + "」", new String[]{
                Lang.t(337), Lang.t(338)}, 0, idx -> {
            int i = Integer.parseInt(idx);
            Dialogs.confirm(this, Lang.t(339), i == 0
                            ? Lang.t(340)
                            : Lang.t(341),
                    Lang.t(331), true, () -> {
                        long now = System.currentTimeMillis();
                        a.deletedAt = now;
                        a.updatedAt = now;
                        a.otpId = "";
                        if (i == 0) {
                            merged.deletedAt = now;
                            merged.updatedAt = now;
                        }
                        app.drafts().clearForEntry(FormDraft.FORM_ACCOUNT, a.id);
                        persist();
                    });
        });
    }

    private void otpMenu(OtpEntry e) {
        final AccountEntry owner = app.getSession().vaultDoc().accountForOtp(e.id);
        String[] items = owner == null
                ? new String[]{Lang.t(325), Lang.t(326), Lang.t(342), Lang.t(343), e.favorite ? Lang.t(329) : Lang.t(330), Lang.t(344), Lang.t(331)}
                : new String[]{Lang.t(325), Lang.t(326), Lang.t(342), Lang.t(343), e.favorite ? Lang.t(329) : Lang.t(330), Lang.t(345), Lang.t(331)};
        Dialogs.sheet(this, e.displayTitle(), items, items.length - 1, idx -> {
            int i = Integer.parseInt(idx);
            if (i == 0) otpDetail(e);
            else if (i == 1) editOtp(e);
            else if (i == 2) ClipboardX.copy(this, e.displayTitle(), Totp.sampleCode(e, System.currentTimeMillis() / 1000L), app.prefs.clipboardClear());
            else if (i == 3) Dialogs.info(this, "otpauth URI", Totp.toUri(e));
            else if (i == 4) { e.favorite = !e.favorite; e.updatedAt = System.currentTimeMillis(); persist(); }
            else if (i == 5) {
                if (owner != null) startActivity(new Intent(this, AccountEditActivity.class).putExtra("id", owner.id));
                else mergeIntoAccount(e);
            } else if (i == 6) deleteOtp(e, owner);
        });
    }

    /** Attaches a standalone authenticator to an account without retyping the
     * secret (shown from the authenticator item menu). */
    private void mergeIntoAccount(final OtpEntry e) {
        final List<AccountEntry> items = app.getSession().vaultDoc().visibleAccounts();
        if (items.isEmpty()) { toast(Lang.t(346)); return; }
        String[] labels = new String[items.size()];
        for (int i = 0; i < items.size(); i++) {
            AccountEntry a = items.get(i);
            OtpEntry own = app.getSession().vaultDoc().otpFor(a);
            labels[i] = a.displayTitle() + (own == null ? "" : Lang.t(347) + own.displayTitle() + "）");
        }
        Dialogs.sheet(this, Lang.t(344), labels, -1, idx ->
                confirmLinkOtp(items.get(Integer.parseInt(idx)), e));
    }

    /** Explicit move/replace confirmation shared by the account and OTP menus.
     * Cancel leaves both sides untouched. */
    private void confirmLinkOtp(final AccountEntry a, final OtpEntry e) {
        final VaultDoc doc = app.getSession().vaultDoc();
        final AccountEntry otpOwner = doc.accountForOtp(e.id);
        final OtpEntry accountOtp = doc.otpFor(a);
        boolean move = otpOwner != null && !otpOwner.id.equals(a.id);
        boolean replace = accountOtp != null && !accountOtp.id.equals(e.id);
        if (!move && !replace) {
            if (otpOwner != null) {
                toast("「" + e.displayTitle() + Lang.t(348));
                return;
            }
            int status = doc.tryLinkOtp(a, e, System.currentTimeMillis());
            if (status != VaultDoc.LINK_OK) { toast(linkErrorText(status)); return; }
            persist();
            toast(Lang.t(349) + a.displayTitle() + "」");
            return;
        }
        StringBuilder msg = new StringBuilder();
        if (move) {
            msg.append(Lang.t(169)).append(otpOwner.displayTitle()).append(Lang.t(170));
        }
        if (replace) {
            if (msg.length() > 0) msg.append("\n");
            msg.append(Lang.t(171)).append(accountOtp.displayTitle())
                    .append(Lang.t(350));
        }
        Dialogs.confirm(this, move ? Lang.t(174) : Lang.t(175), msg.toString(),
                move ? Lang.t(176) : Lang.t(177), true, () -> {
            long now = System.currentTimeMillis();
            int status;
            if (move) status = doc.moveOtp(a, e, now);
            else status = doc.replaceOtp(a, e, now);
            if (status != VaultDoc.LINK_OK) {
                toast(linkErrorText(status));
                return;
            }
            persist();
            toast(Lang.t(351) + a.displayTitle() + "」");
        });
    }

    private static String linkErrorText(int status) {
        if (status == VaultDoc.LINK_ERR_OTP_OWNED) return Lang.t(352);
        if (status == VaultDoc.LINK_ERR_ACCOUNT_HAS_OTP) return Lang.t(353);
        return Lang.t(354);
    }

    private void deleteOtp(final OtpEntry e, final AccountEntry owner) {
        if (owner == null) {
            Dialogs.confirm(this, Lang.t(355), Lang.t(335) + e.displayTitle() + Lang.t(336), Lang.t(331), true, () -> {
                e.deletedAt = System.currentTimeMillis();
                e.updatedAt = e.deletedAt;
                app.drafts().clearForEntry(FormDraft.FORM_OTP, e.id);
                persist();
            });
            return;
        }
        Dialogs.sheet(this, Lang.t(335) + e.displayTitle() + "」", new String[]{
                Lang.t(356), Lang.t(357)}, 1, idx -> {
            long now = System.currentTimeMillis();
            app.getSession().vaultDoc().unlinkAll(e.id, now);
            if (Integer.parseInt(idx) != 0) {
                e.deletedAt = now;
                e.updatedAt = now;
                app.drafts().clearForEntry(FormDraft.FORM_OTP, e.id);
            }
            persist();
        });
    }

    private void otpDetail(OtpEntry e) {
        LinearLayout col = Ui.column(this);
        int p = Ui.dp(this, 22);
        col.setPadding(p, Ui.dp(this, 10), p, Ui.dp(this, 8));
        TextView title = Ui.text(this, e.displayTitle(), 20, Ui.text(this), true);
        col.addView(title);
        AccountEntry owner = app.getSession().vaultDoc().accountForOtp(e.id);
        if (owner != null) {
            TextView g = Ui.text(this, Lang.t(322) + owner.displayTitle() + "  ›", 12, Ui.primary(this), true);
            g.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 4));
            g.setOnClickListener(v -> {
                dismissDialog();
                startActivity(new Intent(this, AccountEditActivity.class).putExtra("id", owner.id));
            });
            col.addView(g);
        } else if (!e.displaySubtitle().isEmpty()) {
            TextView g = Ui.text(this, e.displaySubtitle(), 12, Ui.primary(this), true);
            g.setPadding(0, Ui.dp(this, 4), 0, 0);
            col.addView(g);
        }
        col.addView(Ui.space(this, 10));
        TextView code = Ui.text(this, Totp.sampleCode(e, System.currentTimeMillis() / 1000L), 30, Ui.primary(this), true);
        code.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        code.setLetterSpacing(0.1f);
        code.setGravity(Gravity.CENTER);
        code.setPadding(0, Ui.dp(this, 12), 0, Ui.dp(this, 12));
        code.setBackground(Ui.rounded(this, Ui.surfaceHigh(this), 14));
        col.addView(code);
        TextView copy = Ui.ghostButton(this, Lang.t(358));
        LinearLayout.LayoutParams clp = Ui.match(Ui.dp(this, 46));
        clp.topMargin = Ui.dp(this, 10);
        copy.setLayoutParams(clp);
        copy.setOnClickListener(v -> ClipboardX.copy(this, e.displayTitle(),
                Totp.sampleCode(e, System.currentTimeMillis() / 1000L), app.prefs.clipboardClear()));
        col.addView(copy);
        addDetailField(col, Lang.t(359), Base32.pretty(e.secret), false, () -> { });
        addDetailField(col, Lang.t(360), e.algorithm + " · " + e.period + Lang.t(118) + e.digits + Lang.t(119), false, () -> { });
        if (!e.group.isEmpty()) addDetailField(col, Lang.t(101), e.group, false, () -> { });
        if (!e.note.isEmpty()) addDetailField(col, Lang.t(103), e.note, true, () -> { });
        if (!e.recoveryCodes.isEmpty()) {
            TextView l = Ui.text(this, Lang.t(361) + (e.recoveryCodes.size() > 0 ? "（" + e.recoveryCodes.size() + Lang.t(362) : ""),
                    11, Ui.text2(this), true);
            l.setPadding(0, Ui.dp(this, 10), 0, Ui.dp(this, 4));
            col.addView(l);
            TextView codes = Ui.text(this, e.recoveryCodesText(), 13, Ui.text(this), false);
            codes.setTextIsSelectable(true);
            codes.setTypeface(Typeface.MONOSPACE);
            codes.setPadding(0, 0, 0, Ui.dp(this, 4));
            col.addView(codes);
            TextView copyAll = Ui.text(this, Lang.t(363), 12, Ui.primary(this), false);
            copyAll.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 8));
            copyAll.setOnClickListener(v -> ClipboardX.copy(this, Lang.t(364), e.recoveryCodesText(), true));
            col.addView(copyAll);
        }
        if (!e.recoveryNote.isEmpty()) addDetailField(col, Lang.t(365), e.recoveryNote, true, () -> { });
        if (!e.recoveryImages.isEmpty()) {
            TextView l = Ui.text(this, Lang.t(366), 11, Ui.text2(this), true);
            l.setPadding(0, Ui.dp(this, 10), 0, Ui.dp(this, 2));
            col.addView(l);
            LinearLayout strip = Ui.row(this);
            for (String name : e.recoveryImages) strip.addView(detailThumb(name));
            col.addView(strip);
        }
        col.addView(Ui.space(this, 14));
        LinearLayout actions = Ui.row(this);
        TextView edit = Ui.ghostButton(this, Lang.t(326));
        edit.setLayoutParams(Ui.lp(0, Ui.dp(this, 48), 1f));
        edit.setOnClickListener(v -> { dismissDialog(); editOtp(e); });
        actions.addView(edit);
        TextView del = Ui.dangerButton(this, Lang.t(331));
        LinearLayout.LayoutParams dlp = Ui.lp(0, Ui.dp(this, 48), 1f);
        dlp.leftMargin = Ui.dp(this, 10);
        del.setLayoutParams(dlp);
        del.setOnClickListener(v -> {
            dismissDialog();
            deleteOtp(e, app.getSession().vaultDoc().accountForOtp(e.id));
        });
        actions.addView(del);
        col.addView(actions);
        currentDialog = sheetDialog(col);
    }

    private void accountDetail(AccountEntry a) {
        LinearLayout col = Ui.column(this);
        int p = Ui.dp(this, 22);
        col.setPadding(p, Ui.dp(this, 10), p, Ui.dp(this, 8));

        TextView title = Ui.text(this, a.displayTitle(), 20, Ui.text(this), true);
        col.addView(title);
        if (!a.group.isEmpty()) {
            TextView g = Ui.text(this, a.group, 12, Ui.primary(this), true);
            g.setPadding(0, Ui.dp(this, 4), 0, 0);
            col.addView(g);
        }
        col.addView(Ui.space(this, 10));

        final OtpEntry linkedOtp = app.getSession().vaultDoc().otpFor(a);
        if (linkedOtp != null) {
            LinearLayout box = Ui.row(this);
            box.setBackground(Ui.stroked(this, Ui.surface(this), Ui.divider(this), 14, 1));
            box.setPadding(Ui.dp(this, 12), Ui.dp(this, 8), Ui.dp(this, 12), Ui.dp(this, 8));
            LinearLayout labels = Ui.column(this);
            labels.setLayoutParams(Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            TextView lt = Ui.text(this, Lang.t(367) + linkedOtp.displayTitle(), 13, Ui.text(this), true);
            labels.addView(lt);
            String sub = linkedOtp.displaySubtitle();
            if (!sub.isEmpty()) labels.addView(Ui.caption(this, sub));
            box.addView(labels);
            TextView code = Ui.text(this, Totp.sampleCode(linkedOtp, System.currentTimeMillis() / 1000L),
                    17, Ui.primary(this), true);
            code.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
            box.addView(code);
            box.setOnClickListener(v -> { dismissDialog(); editOtp(linkedOtp); });
            col.addView(box);
            col.addView(Ui.space(this, 6));
        }

        addDetailField(col, Lang.t(333), a.username, false, () -> {
            a.username = lastFieldValue;
            a.updatedAt = System.currentTimeMillis();
            persist();
        });
        addPasswordField(col, a);
        addDetailField(col, Lang.t(100), a.url, false, () -> {
            a.url = lastFieldValue;
            a.updatedAt = System.currentTimeMillis();
            persist();
        });
        for (AccountEntry.ExtraField f : a.fields) {
            addExtraField(col, a, f);
        }
        addDetailField(col, Lang.t(103), a.note, true, () -> {
            a.note = lastFieldValue;
            a.updatedAt = System.currentTimeMillis();
            persist();
        });
        if (!a.attachments.isEmpty()) {
            col.addView(Ui.space(this, 8));
            TextView l = Ui.text(this, Lang.t(368), 11, Ui.text2(this), true);
            col.addView(l);
            LinearLayout strip = Ui.row(this);
            strip.setPadding(0, Ui.dp(this, 6), 0, 0);
            for (String name : a.attachments) strip.addView(detailThumb(name));
            col.addView(strip);
        }

        col.addView(Ui.space(this, 14));
        LinearLayout actions = Ui.row(this);
        TextView edit = Ui.ghostButton(this, Lang.t(326));
        edit.setLayoutParams(Ui.lp(0, Ui.dp(this, 48), 1f));
        edit.setOnClickListener(v -> { dismissDialog(); editAccount(a); });
        actions.addView(edit);
        TextView del = Ui.dangerButton(this, Lang.t(331));
        LinearLayout.LayoutParams dlp = Ui.lp(0, Ui.dp(this, 48), 1f);
        dlp.leftMargin = Ui.dp(this, 10);
        del.setLayoutParams(dlp);
        del.setOnClickListener(v -> {
            dismissDialog();
            Dialogs.confirm(this, Lang.t(334), Lang.t(335) + a.displayTitle() + "」？", Lang.t(331), true, () -> {
                a.deletedAt = System.currentTimeMillis();
                a.updatedAt = a.deletedAt;
                app.drafts().clearForEntry(FormDraft.FORM_ACCOUNT, a.id);
                persist();
            });
        });
        actions.addView(del);
        col.addView(actions);

        AlertDialog d = sheetDialog(col);
        currentDialog = d;
    }

    private AlertDialog currentDialog;
    private String lastFieldValue;

    private void dismissDialog() {
        if (currentDialog != null) { currentDialog.dismiss(); currentDialog = null; }
    }

    private AlertDialog sheetDialog(View content) {
        FrameLayout wrap = new FrameLayout(this);
        wrap.setBackground(Ui.roundedTop(this, 26));
        wrap.addView(content);
        AlertDialog d = new AlertDialog.Builder(this).setView(wrap).create();
        d.show();
        android.view.Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
            w.setGravity(Gravity.BOTTOM);
            w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            android.view.WindowManager.LayoutParams lp = w.getAttributes();
            lp.dimAmount = 0.55f;
            w.setAttributes(lp);
            w.addFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        }
        return d;
    }

    private interface ValueSaver { void save(); }

    private void addDetailField(LinearLayout col, String label, String value, boolean multiline, ValueSaver saver) {
        if (value != null && !value.isEmpty()) {
            TextView l = Ui.text(this, label, 11, Ui.text2(this), true);
            l.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 2));
            col.addView(l);
            TextView v = Ui.text(this, value, 14, Ui.text(this), false);
            v.setPadding(0, Ui.dp(this, 2), 0, Ui.dp(this, 6));
            v.setTextIsSelectable(true);
            if (!multiline) v.setSingleLine(true);
            col.addView(v);
        } else if (multiline) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.topMargin = Ui.dp(this, 6);
            TextView add = Ui.text(this, Lang.t(369) + label, 13, Ui.primary(this), false);
            add.setLayoutParams(lp);
            add.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 6));
            add.setOnClickListener(v -> Dialogs.prompt(this, Lang.t(163) + label, label, "", false, text -> {
                lastFieldValue = text;
                saver.save();
            }));
            col.addView(add);
        }
    }

    private void addPasswordField(LinearLayout col, AccountEntry a) {
        TextView l = Ui.text(this, Lang.t(99), 11, Ui.text2(this), true);
        l.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 2));
        col.addView(l);
        LinearLayout row = Ui.row(this);
        TextView v = Ui.text(this, a.password.isEmpty() ? Lang.t(370) : "••••••••••", 14, Ui.text(this), false);
        v.setTypeface(Typeface.MONOSPACE);
        v.setLayoutParams(Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(v);
        final boolean[] shown = {false};
        TextView eye = Ui.iconButton(this, R.drawable.ic_eye);
        eye.setOnClickListener(x -> {
            shown[0] = !shown[0];
            v.setText(a.password.isEmpty() ? Lang.t(370) : (shown[0] ? a.password : "••••••••••"));
            eye.setCompoundDrawablesWithIntrinsicBounds(shown[0] ? R.drawable.ic_eye_off : R.drawable.ic_eye, 0, 0, 0);
            eye.setCompoundDrawableTintList(android.content.res.ColorStateList.valueOf(Ui.text(this)));
            eye.setCompoundDrawablePadding(Ui.dp(this, 10));
        });
        row.addView(eye);
        TextView copy = Ui.iconButton(this, R.drawable.ic_copy);
        copy.setOnClickListener(x -> ClipboardX.copy(this, Lang.t(99), a.password, app.prefs.clipboardClear()));
        row.addView(copy);
        col.addView(row);
    }

    private void addExtraField(LinearLayout col, AccountEntry a, AccountEntry.ExtraField f) {
        TextView l = Ui.text(this, f.label == null || f.label.isEmpty() ? Lang.t(371) : f.label,
                11, Ui.text2(this), true);
        l.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 2));
        col.addView(l);
        String shown = f.secret && !f.value.isEmpty() ? "••••••••" : f.value;
        LinearLayout row = Ui.row(this);
        TextView v = Ui.text(this, shown.isEmpty() ? Lang.t(370) : shown, 14, Ui.text(this), false);
        v.setTextIsSelectable(true);
        v.setLayoutParams(Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(v);
        if (!f.value.isEmpty()) {
            TextView copy = Ui.iconButton(this, R.drawable.ic_copy);
            copy.setOnClickListener(x -> ClipboardX.copy(this, f.label, f.value, f.secret && app.prefs.clipboardClear()));
            row.addView(copy);
        }
        col.addView(row);
    }

    private View detailThumb(String name) {
        ImageView iv = new ImageView(this);
        android.graphics.Bitmap bmp = app.attachments().load(name, app.getSession().password());
        if (bmp != null) iv.setImageBitmap(bmp);
        else iv.setImageResource(R.drawable.ic_shield);
        iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        iv.setBackground(Ui.rounded(this, Ui.surfaceHigh(this), 8));
        int s = Ui.dp(this, 62);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(s, s);
        lp.rightMargin = Ui.dp(this, 8);
        iv.setLayoutParams(lp);
        iv.setOnClickListener(v -> showPhoto(name));
        return iv;
    }

    private void showPhoto(String name) {
        android.graphics.Bitmap bmp = app.attachments().load(name, app.getSession().password());
        if (bmp == null) { toast(Lang.t(188)); return; }
        ImageView iv = new ImageView(this);
        iv.setImageBitmap(bmp);
        iv.setAdjustViewBounds(true);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        LinearLayout wrap = Ui.column(this);
        int p = Ui.dp(this, 12);
        wrap.setPadding(p, p, p, p);
        wrap.addView(iv, Ui.matchWrap());
        AlertDialog d = sheetDialog(wrap);
        iv.setOnClickListener(v -> d.dismiss());
    }

    private void addNew() {
        if (tab == TAB_ACCOUNTS) {
            String[] items = {Lang.t(92), Lang.t(372), Lang.t(373)};
            Dialogs.sheet(this, Lang.t(163), items, -1, idx -> {
                int i = Integer.parseInt(idx);
                if (i == 0) startActivity(new Intent(this, AccountEditActivity.class));
                else if (i == 1) startActivity(new Intent(this, OtpEditActivity.class));
                else startActivity(new Intent(this, OtpEditActivity.class).putExtra("open_scan", true));
            });
        } else {
            startActivity(new Intent(this, OtpEditActivity.class));
        }
    }

    private void editAccount(AccountEntry a) {
        Intent i = new Intent(this, AccountEditActivity.class);
        i.putExtra("id", a.id);
        startActivity(i);
    }

    private void editOtp(OtpEntry e) {
        Intent i = new Intent(this, OtpEditActivity.class);
        i.putExtra("id", e.id);
        startActivity(i);
    }

    private void persist() {
        try {
            app.store.save(app.getSession().password(), app.getSession().vaultDoc());
        } catch (Exception e) {
            toast(Lang.t(221) + e.getMessage());
        }
        render();
        app.requestReSync(4000);
    }

    private void updateSyncBadge() {
        long last = app.getSession().vaultDoc().webdav.lastSyncAt;
        if (!app.getSession().vaultDoc().webdav.configured() || last == 0) {
            syncBadge.setVisibility(View.GONE);
            return;
        }
        syncBadge.setVisibility(View.VISIBLE);
        syncBadge.setText(Lang.t(374));
    }

    private void openSync() {
        if (!app.getSession().vaultDoc().webdav.configured()) {
            Dialogs.confirm(this, Lang.t(375), Lang.t(376), Lang.t(377), false,
                    () -> startActivity(new Intent(this, SyncActivity.class)));
            return;
        }
        startActivity(new Intent(this, SyncActivity.class));
    }

    private void autoSync() {
        if (autoSyncRunning) return;
        autoSyncRunning = true;
        syncBadge.setVisibility(View.VISIBLE);
        syncBadge.setText(Lang.t(378));
        new Thread(() -> {
            com.vaultbook.app.io.SyncService.SyncResult r = app.sync.runOnce(app.getSession(), false);
            runOnUiThread(() -> {
                autoSyncRunning = false;
                render();
                if (!r.ok && !isFinishing()) toast(r.message);
            });
        }, "auto-sync").start();
    }
    private boolean autoSyncRunning;

    @Override protected void onResume() {
        super.onResume();
        if (app != null && app.getSession().isLocked()) { finish(); return; }
        resumed = true;
        if (contentList != null) render();
        ticker.removeCallbacks(tick);
        ticker.post(tick);
    }

    @Override protected void onPause() {
        resumed = false;
        ticker.removeCallbacks(tick);
        super.onPause();
        if (app != null) app.getSession().invalidateLastInteraction();
    }

    @Override protected void onDestroy() {
        ticker.removeCallbacks(tick);
        super.onDestroy();
    }

    @Override public void onBackPressed() {
        if (tab == TAB_OTP && query.isEmpty()) { tab = TAB_ACCOUNTS; render(); return; }
        moveTaskToBack(true);
    }
}
