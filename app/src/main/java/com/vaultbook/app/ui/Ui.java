package com.vaultbook.app.ui;

import android.app.Activity;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.text.InputType;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.vaultbook.app.R;

public final class Ui {
    private Ui() {}

    public static int dp(Context c, float v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }

    public static int color(Context c, int attr) {
        TypedValue tv = new TypedValue();
        c.getTheme().resolveAttribute(attr, tv, true);
        if (tv.type >= TypedValue.TYPE_FIRST_COLOR_INT && tv.type <= TypedValue.TYPE_LAST_COLOR_INT) return tv.data;
        if (tv.resourceId != 0) return c.getResources().getColor(tv.resourceId, c.getTheme());
        return Color.GRAY;
    }

    public static int bg(Context c) { return color(c, R.attr.vbBackground); }
    public static int surface(Context c) { return color(c, R.attr.vbSurface); }
    public static int surfaceHigh(Context c) { return color(c, R.attr.vbSurfaceHigh); }
    public static int text(Context c) { return color(c, R.attr.vbTextPrimary); }
    public static int text2(Context c) { return color(c, R.attr.vbTextSecondary); }
    public static int primary(Context c) { return color(c, R.attr.vbPrimary); }
    public static int accent(Context c) { return color(c, R.attr.vbAccent); }
    public static int danger(Context c) { return color(c, R.attr.vbDanger); }
    public static int success(Context c) { return color(c, R.attr.vbSuccess); }
    public static int divider(Context c) { return color(c, R.attr.vbDivider); }

    public static TextView text(Context c, String s, float size, int color, boolean bold) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(size);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setLineSpacing(dp(c, 2), 1f);
        return t;
    }

    /** Platform TextView marquee: scrolls only when the text overflows its width. */
    public static void marquee(TextView t) {
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.MARQUEE);
        t.setMarqueeRepeatLimit(-1);
        t.setHorizontallyScrolling(true);
        t.setSelected(true);
        // Selection set before attach can be dropped; re-assert once attached.
        t.post(() -> t.setSelected(true));
    }

    public static TextView title(Context c, String s) { return text(c, s, 22, text(c), true); }
    public static TextView body(Context c, String s) { return text(c, s, 15, text(c), false); }
    public static TextView secondary(Context c, String s) { return text(c, s, 13, text2(c), false); }
    public static TextView caption(Context c, String s) { return text(c, s, 12, text2(c), false); }

    public static GradientDrawable rounded(Context c, int color, float radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(c, radius));
        return g;
    }

    public static GradientDrawable stroked(Context c, int fill, int strokeColor, float radius, float strokeDp) {
        GradientDrawable g = rounded(c, fill, radius);
        g.setStroke(dp(c, strokeDp), strokeColor);
        return g;
    }

    public static GradientDrawable roundedTop(Context c, float radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(surface(c));
        g.setCornerRadii(new float[]{dp(c, radius), dp(c, radius), dp(c, radius), dp(c, radius), 0, 0, 0, 0});
        return g;
    }

    public static GradientDrawable strokedTop(Context c, int fill, int strokeColor, float radius, float strokeDp) {
        GradientDrawable g = roundedTop(c, radius);
        g.setColor(fill);
        g.setStroke(dp(c, strokeDp), strokeColor);
        return g;
    }

    public static RippleDrawable ripple(Context c, GradientDrawable content) {
        int r = isDark(c) ? Color.parseColor("#40FFFFFF") : Color.parseColor("#33000000");
        return new RippleDrawable(ColorStateList.valueOf(r), content, null);
    }

    public static boolean isDark(Context c) {
        int bg = bg(c);
        return (Color.red(bg) + Color.green(bg) + Color.blue(bg)) < 3 * 128;
    }

    public static LinearLayout column(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    public static LinearLayout row(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    public static LinearLayout.LayoutParams lp(int w, int h) { return new LinearLayout.LayoutParams(w, h); }

    public static LinearLayout.LayoutParams lp(int w, int h, float weight) {
        return new LinearLayout.LayoutParams(w, h, weight);
    }

    public static LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    public static LinearLayout.LayoutParams match(int h) {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, h);
    }

    public static void margins(View v, int l, int t, int r, int b) {
        ViewGroup.LayoutParams p = v.getLayoutParams();
        if (p instanceof ViewGroup.MarginLayoutParams) {
            ((ViewGroup.MarginLayoutParams) p).setMargins(l, t, r, b);
            v.setLayoutParams(p);
        }
    }

    public static TextView iconButton(Context c, int resId) {
        TextView t = new TextView(c);
        t.setBackground(ripple(c, rounded(c, Color.TRANSPARENT, 50)));
        t.setGravity(Gravity.CENTER);
        t.setTextSize(20);
        t.setText("");
        t.setCompoundDrawablesWithIntrinsicBounds(resId, 0, 0, 0);
        t.setCompoundDrawableTintList(ColorStateList.valueOf(text(c)));
        t.setPadding(dp(c, 12), dp(c, 12), dp(c, 12), dp(c, 12));
        t.setClickable(true);
        t.setFocusable(true);
        return t;
    }

    public static ImageView icon(Context c, int resId, int sizeDp) {
        ImageView iv = new ImageView(c);
        iv.setImageResource(resId);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        iv.setImageTintList(ColorStateList.valueOf(text(c)));
        int s = dp(c, sizeDp);
        iv.setLayoutParams(new LinearLayout.LayoutParams(s, s));
        return iv;
    }

    public static TextView primaryButton(Context c, String label) {
        TextView b = new TextView(c);
        b.setText(label);
        b.setTextSize(16);
        b.setTextColor(Color.WHITE);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setGravity(Gravity.CENTER);
        b.setBackground(ripple(c, rounded(c, primary(c), 14)));
        b.setLayoutParams(match(dp(c, 52)));
        b.setClickable(true);
        b.setFocusable(true);
        return b;
    }

    public static TextView ghostButton(Context c, String label) {
        TextView b = new TextView(c);
        b.setText(label);
        b.setTextSize(15);
        b.setTextColor(text(c));
        b.setGravity(Gravity.CENTER);
        b.setBackground(ripple(c, stroked(c, Color.TRANSPARENT, divider(c), 14, 1)));
        b.setLayoutParams(match(dp(c, 52)));
        b.setClickable(true);
        b.setFocusable(true);
        return b;
    }

    public static TextView dangerButton(Context c, String label) {
        TextView b = primaryButton(c, label);
        b.setBackground(ripple(c, rounded(c, danger(c), 14)));
        return b;
    }

    public static EditText input(Context c, String hint) {
        EditText e = new EditText(c);
        e.setHint(hint);
        e.setTextSize(15);
        e.setTextColor(text(c));
        e.setHintTextColor(text2(c));
        e.setBackground(stroked(c, color(c, R.attr.vbInput), divider(c), 12, 1));
        e.setPadding(dp(c, 16), dp(c, 12), dp(c, 16), dp(c, 12));
        e.setSingleLine(true);
        e.setLayoutParams(match(dp(c, 50)));
        e.setInputType(InputType.TYPE_CLASS_TEXT);
        return e;
    }

    public static EditText multiline(Context c, String hint) {
        EditText e = input(c, hint);
        e.setSingleLine(false);
        e.setMinLines(3);
        e.setGravity(Gravity.TOP | Gravity.START);
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        LinearLayout.LayoutParams p = match(dp(c, 56));
        p.height = ViewGroup.LayoutParams.WRAP_CONTENT;
        e.setLayoutParams(p);
        return e;
    }

    public static TextView label(Context c, String s) {
        TextView t = text(c, s, 12, text2(c), true);
        t.setLayoutParams(matchWrap());
        t.setPadding(0, dp(c, 14), 0, dp(c, 6));
        return t;
    }

    public static FrameLayout card(Context c, int paddingDp) {
        FrameLayout f = new FrameLayout(c);
        f.setBackground(rounded(c, surface(c), 16));
        int p = dp(c, paddingDp);
        f.setPadding(p, p, p, p);
        f.setLayoutParams(matchWrap());
        return f;
    }

    /** Thin horizontal separator view (not to be confused with the divider colour accessor). */
    public static View rule(Context c) {
        View v = new View(c);
        v.setBackgroundColor(divider(c));
        v.setLayoutParams(match(dp(c, 1)));
        return v;
    }

    public static View space(Context c, int dp) {
        View v = new View(c);
        v.setLayoutParams(match(dp(c, dp)));
        return v;
    }

    public static void hideKeyboard(Activity a) {
        InputMethodManager im = (InputMethodManager) a.getSystemService(Context.INPUT_METHOD_SERVICE);
        View f = a.getCurrentFocus();
        if (im != null && f != null) im.hideSoftInputFromWindow(f.getWindowToken(), 0);
    }

    public static void safeMarginTop(View v, int extraDp) {
        ViewGroup.LayoutParams p = v.getLayoutParams();
        if (p instanceof ViewGroup.MarginLayoutParams) ((ViewGroup.MarginLayoutParams) p).topMargin = dp(v.getContext(), extraDp);
        v.setLayoutParams(p);
    }

    public static int avatarColor(Context c, String key) {
        int[] colors = {
                c.getColor(R.color.avatar_blue), c.getColor(R.color.avatar_purple), c.getColor(R.color.avatar_green),
                c.getColor(R.color.avatar_orange), c.getColor(R.color.avatar_red), c.getColor(R.color.avatar_teal),
                c.getColor(R.color.avatar_pink), c.getColor(R.color.avatar_indigo)
        };
        int h = key == null ? 0 : Math.abs(key.hashCode());
        return colors[h % colors.length];
    }

    public static TextView avatar(Context c, String initial, int color, int sizeDp) {
        TextView t = new TextView(c);
        t.setText(initial);
        t.setTextColor(Color.WHITE);
        t.setTextSize(sizeDp >= 44 ? 18 : 15);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setGravity(Gravity.CENTER);
        t.setBackground(rounded(c, color, 50));
        int s = dp(c, sizeDp);
        t.setLayoutParams(new LinearLayout.LayoutParams(s, s));
        return t;
    }

    public static void applyStatusBar(Activity a) {
        if (Build.VERSION.SDK_INT >= 23) {
            a.getWindow().setStatusBarColor(bg(a));
            a.getWindow().getDecorView().setSystemUiVisibility(
                    isDark(a) ? 0 : View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);
        }
    }

    public static ScrollView scroll(Context c, View content) {
        ScrollView s = new ScrollView(c);
        s.setFillViewport(true);
        s.addView(content);
        s.setClipToPadding(false);
        return s;
    }
}
