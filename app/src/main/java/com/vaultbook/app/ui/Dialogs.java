package com.vaultbook.app.ui;

import android.app.Activity;
import com.vaultbook.app.core.Lang;
import android.app.AlertDialog;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import com.vaultbook.app.R;

public final class Dialogs {
    private Dialogs() {}

    public static AlertDialog.Builder builder(Activity a) {
        AlertDialog.Builder b = new AlertDialog.Builder(a);
        return b;
    }

    public static AlertDialog confirm(Activity a, String title, String msg, String yes, boolean danger, Runnable onYes) {
        AlertDialog.Builder b = builder(a)
                .setTitle(title)
                .setMessage(msg)
                .setCancelable(true)
                .setPositiveButton(yes, (d, w) -> onYes.run())
                .setNegativeButton(Lang.t(164), null);
        AlertDialog d = b.show();
        paint(d, danger);
        return d;
    }

    public static AlertDialog confirm(Activity a, String title, String msg, String yes, String no, boolean danger, Runnable onYes) {
        AlertDialog.Builder b = builder(a)
                .setTitle(title)
                .setMessage(msg)
                .setCancelable(true)
                .setPositiveButton(yes, (d, w) -> onYes.run())
                .setNegativeButton(no, null);
        AlertDialog d = b.show();
        paint(d, danger);
        return d;
    }

    public static void info(Activity a, String title, String msg) {
        AlertDialog d = builder(a).setTitle(title).setMessage(msg).setPositiveButton(Lang.t(266), null).show();
        paint(d, false);
    }

    public interface OnText { void run(String text); }

    public static void prompt(Activity a, String title, String hint, String initial, boolean password, OnText cb) {
        EditText e = Ui.input(a, hint);
        e.setText(initial == null ? "" : initial);
        if (password) e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        LinearLayout wrap = Ui.column(a);
        int p = Ui.dp(a, 20);
        wrap.setPadding(p, Ui.dp(a, 8), p, 0);
        wrap.addView(e);
        AlertDialog d = builder(a).setTitle(title).setView(wrap)
                .setPositiveButton(Lang.t(267), (x, w) -> cb.run(e.getText().toString()))
                .setNegativeButton(Lang.t(164), null).show();
        d.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
        paint(d, false);
    }

    public interface OnPassword { void run(char[] pw); }

    public static void askPassword(Activity a, String title, OnPassword cb) {
        EditText e = Ui.input(a, Lang.t(268));
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        LinearLayout wrap = Ui.column(a);
        int p = Ui.dp(a, 20);
        wrap.setPadding(p, Ui.dp(a, 8), p, 0);
        wrap.addView(e);
        AlertDialog d = builder(a).setTitle(title).setView(wrap)
                .setPositiveButton(Lang.t(267), (x, w) -> cb.run(textOf(e)))
                .setNegativeButton(Lang.t(164), null).show();
        d.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
        paint(d, false);
    }

    static char[] textOf(EditText e) { return e.getText().toString().toCharArray(); }

    /** Bottom sheet with a list of actions. */
    public static void sheet(Activity a, String title, String[] items, int dangerIndex, OnText cb) {
        int pad = Ui.dp(a, 20);
        LinearLayout root = Ui.column(a);
        root.setBackground(Ui.roundedTop(a, 26));
        if (title != null) {
            TextView t = Ui.text(a, title, 16, Ui.text(a), true);
            t.setPadding(pad, Ui.dp(a, 8), pad, Ui.dp(a, 8));
            root.addView(t);
        }
        LinearLayout list = Ui.column(a);
        list.setPadding(pad, title == null ? Ui.dp(a, 8) : 0, pad, Ui.dp(a, 18));
        final AlertDialog[] holder = new AlertDialog[1];
        for (int i = 0; i < items.length; i++) {
            TextView row = Ui.text(a, items[i], 16, i == dangerIndex ? Ui.danger(a) : Ui.text(a), false);
            row.setPadding(Ui.dp(a, 8), Ui.dp(a, 14), Ui.dp(a, 8), Ui.dp(a, 14));
            row.setBackground(Ui.ripple(a, Ui.rounded(a, Color.TRANSPARENT, 12)));
            final int idx = i;
            row.setOnClickListener(v -> { if (holder[0] != null) holder[0].dismiss(); cb.run(String.valueOf(idx)); });
            list.addView(row);
        }
        int maxHeight = a.getResources().getDisplayMetrics().heightPixels * 7 / 10;
        MaxHeightScrollView scroll = new MaxHeightScrollView(a, maxHeight);
        scroll.setFillViewport(false);
        scroll.addView(list);
        root.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        FrameLayout container = new FrameLayout(a);
        container.addView(root);
        AlertDialog d = builder(a).setView(container).create();
        holder[0] = d;
        d.show();
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setGravity(Gravity.BOTTOM);
            w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            WindowManager.LayoutParams lp = w.getAttributes();
            lp.dimAmount = 0.6f;
            w.setAttributes(lp);
        }
    }

    /** Non-cancelable progress dialog; caller dismisses. */
    public static AlertDialog progress(Activity a, String msg) {
        LinearLayout box = Ui.row(a);
        box.setPadding(Ui.dp(a, 24), Ui.dp(a, 24), Ui.dp(a, 24), Ui.dp(a, 24));
        ProgressBar p = new ProgressBar(a);
        p.setIndeterminate(true);
        box.addView(p);
        TextView t = Ui.text(a, msg, 15, Ui.text(a), false);
        LinearLayout.LayoutParams lp = Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.leftMargin = Ui.dp(a, 18);
        t.setLayoutParams(lp);
        box.addView(t);
        AlertDialog d = builder(a).setView(box).setCancelable(false).create();
        d.show();
        Window w = d.getWindow();
        if (w != null) w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        return d;
    }

    /** ScrollView that wraps short content but never exceeds the sheet cap. */
    private static final class MaxHeightScrollView extends ScrollView {
        private final int maxHeight;

        MaxHeightScrollView(Activity a, int maxHeight) {
            super(a);
            this.maxHeight = maxHeight;
        }

        @Override
        protected void onMeasure(int widthSpec, int heightSpec) {
            super.onMeasure(widthSpec,
                    MeasureSpec.makeMeasureSpec(maxHeight, MeasureSpec.AT_MOST));
        }
    }

    static void paint(AlertDialog d, boolean danger) {
        Window w = d.getWindow();
        if (w == null) return;
        w.setBackgroundDrawable(Ui.roundedTop(d.getContext(), 20));
        try {
            android.content.res.ColorStateList list = android.content.res.ColorStateList.valueOf(
                    danger ? Ui.danger(d.getContext()) : Ui.primary(d.getContext()));
            if (d.getButton(AlertDialog.BUTTON_POSITIVE) != null)
                d.getButton(AlertDialog.BUTTON_POSITIVE).setTextColor(danger ? Ui.danger(d.getContext()) : Ui.primary(d.getContext()));
            if (d.getButton(AlertDialog.BUTTON_NEGATIVE) != null)
                d.getButton(AlertDialog.BUTTON_NEGATIVE).setTextColor(Ui.text2(d.getContext()));
        } catch (Exception ignored) { }
    }
}
