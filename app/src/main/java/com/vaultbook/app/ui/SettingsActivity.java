package com.vaultbook.app.ui;

import android.content.Intent;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.vaultbook.app.R;
import com.vaultbook.app.io.Prefs;

/** App-level settings; the vault itself (WebDAV etc.) lives in SyncActivity / ImportExportActivity. */
public class SettingsActivity extends BaseActivity {

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        build();
    }

    private void build() {
        LinearLayout page = Ui.column(this);
        page.setBackgroundColor(Ui.bg(this));
        LinearLayout bar = Ui.row(this);
        bar.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 16), Ui.dp(this, 6));
        TextView back = Ui.iconButton(this, R.drawable.ic_back);
        back.setOnClickListener(v -> finish());
        bar.addView(back);
        bar.addView(topTitle("设置"));
        page.addView(bar);

        LinearLayout body = Ui.column(this);
        body.setPadding(Ui.dp(this, 20), 0, Ui.dp(this, 20), Ui.dp(this, 40));

        body.addView(section("外观"));
        body.addView(rowCard("主题", themeLabel(), v -> chooseTheme()));
        body.addView(rowCard("遮挡截图/最近任务预览", app.prefs.secureScreen() ? "已开启" : "关闭",
                v -> {
                    app.prefs.setSecureScreen(!app.prefs.secureScreen());
                    // 1.0.15: takes effect immediately (BaseActivity applies
                    // the flag in onResume and here); no re-entry needed.
                    applySecureScreen();
                    toast(app.prefs.secureScreen() ? "已开启，截图与最近任务预览已遮挡" : "已关闭，可以截屏了");
                    build();
                }));

        body.addView(section("安全"));
        body.addView(rowCard("生物识别解锁", app.prefs.biometricUnlock() && Bio.hasWrapped(this, app.prefs) ? "已开启" : "关闭",
                v -> biometrics()));
        body.addView(rowCard("复制后自动清除剪贴板", app.prefs.clipboardClear() ? "30 秒" : "关闭",
                v -> {
                    app.prefs.setClipboardClear(!app.prefs.clipboardClear());
                    build();
                }));
        body.addView(rowCard("离开后自动锁定", timeoutLabel(), v -> chooseTimeout()));
        body.addView(rowCard("修改主密码", "重新加密整个保险库", v -> changePassword()));
        body.addView(Ui.caption(this, "自动锁定计时从离开应用或熄屏开始算起。"));

        body.addView(section("数据"));
        body.addView(rowCard("WebDAV 同步", webdavLabel(), v -> {
            startActivity(new Intent(this, SyncActivity.class));
        }));
        body.addView(rowCard("导入 / 导出 / 二维码", "加密备份、otpauth、二维码", v -> {
            startActivity(new Intent(this, ImportExportActivity.class));
        }));
        body.addView(Ui.caption(this, "附件照片单独加密存放，导出数据文件不含照片；如需完整迁移请使用“导出加密包”。"));

        body.addView(section("更新"));
        body.addView(rowCard("检查更新", "当前 " + versionName(), v -> UpdateManager.checkManual(this)));
        body.addView(rowCard("启动时静默检查更新", app.prefs.silentUpdateCheck() ? "已开启" : "关闭",
                v -> {
                    app.prefs.setSilentUpdateCheck(!app.prefs.silentUpdateCheck());
                    build();
                }));
        body.addView(Ui.caption(this, "更新来自 GitHub 正式发布，下载后校验签名一致才安装；静默检查每天最多一次，只在有新版本时提醒。"));

        body.addView(section("关于"));
        body.addView(rowCard("关于密匣", "版本 " + versionName() + " · 安全设计说明", v -> {
            startActivity(new Intent(this, AboutActivity.class));
        }));
        body.addView(rowCard("清空本机保险库", "删除全部数据与照片", v -> wipe()));

        page.addView(Ui.scroll(this, body));
        setBody(page);
    }

    /** Runtime version from the package, so the About row can never go stale (see AboutActivity). */
    private String versionName() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (Exception e) {
            return "1.0.7";
        }
    }

    private String themeLabel() {
        String t = app.prefs.theme();
        if (Prefs.THEME_LIGHT.equals(t)) return "浅色";
        if (Prefs.THEME_DARK.equals(t)) return "深色";
        return "跟随系统";
    }

    private String timeoutLabel() {
        int s = app.prefs.lockTimeoutSeconds();
        if (s <= 0) return "立即";
        if (s < 60) return s + " 秒";
        return (s / 60) + " 分钟";
    }

    private String webdavLabel() {
        if (!app.getSession().vaultDoc().webdav.configured()) return "未配置";
        long at = app.getSession().vaultDoc().webdav.lastSyncAt;
        if (at == 0) return "已配置 · 尚未同步";
        return "已配置 · " + com.vaultbook.app.ui.UiFormat.when(at);
    }

    private TextView section(String title) {
        TextView t = Ui.text(this, title, 12, Ui.text2(this), true);
        t.setPadding(Ui.dp(this, 4), Ui.dp(this, 22), 0, Ui.dp(this, 8));
        return t;
    }

    private View rowCard(String title, String value, View.OnClickListener onClick) {
        LinearLayout card = Ui.row(this);
        card.setBackground(Ui.ripple(this, Ui.rounded(this, Ui.surface(this), 14)));
        LinearLayout.LayoutParams lp = Ui.match(Ui.dp(this, 58));
        lp.bottomMargin = Ui.dp(this, 6);
        card.setLayoutParams(lp);
        card.setPadding(Ui.dp(this, 16), 0, Ui.dp(this, 12), 0);
        TextView t = Ui.text(this, title, 15, Ui.text(this), false);
        t.setLayoutParams(Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        card.addView(t);
        TextView v = Ui.text(this, value, 13, Ui.text2(this), false);
        v.setGravity(Gravity.CENTER_VERTICAL);
        card.addView(v);
        android.widget.ImageView arrow = Ui.icon(this, R.drawable.ic_arrow_forward, 16);
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(Ui.dp(this, 16), Ui.dp(this, 16));
        alp.leftMargin = Ui.dp(this, 6);
        arrow.setLayoutParams(alp);
        card.addView(arrow);
        card.setOnClickListener(onClick);
        return card;
    }

    private void chooseTheme() {
        String[] labels = {"跟随系统", "浅色", "深色"};
        Dialogs.sheet(this, "主题", labels, -1, idx -> {
            int i = Integer.parseInt(idx);
            app.prefs.setTheme(i == 0 ? Prefs.THEME_SYSTEM : i == 1 ? Prefs.THEME_LIGHT : Prefs.THEME_DARK);
            recreate();
        });
    }

    private void chooseTimeout() {
        String[] labels = {"立即锁定", "30 秒", "1 分钟", "5 分钟", "15 分钟", "1 小时"};
        int[] vals = {0, 30, 60, 300, 900, 3600};
        Dialogs.sheet(this, "自动锁定", labels, -1, idx -> {
            int i = Integer.parseInt(idx);
            app.prefs.setLockTimeoutSeconds(vals[i]);
            build();
            toast("自动锁定：" + labels[i]);
        });
    }

    private void biometrics() {
        if (app.prefs.biometricUnlock() && Bio.hasWrapped(this, app.prefs)) {
            Dialogs.confirm(this, "关闭生物识别解锁", "之后只能用主密码解锁。", "关闭", true, () -> {
                Bio.forget(app.prefs);
                app.prefs.setBiometricUnlock(false);
                build();
            });
        } else if (Bio.supported(this)) {
            Dialogs.confirm(this, "启用生物识别解锁", "使用指纹/面容快速解锁。设备需要先设置锁屏。", "启用", false,
                    () -> Bio.enroll(this, app.getSession().password().clone(),
                            () -> { toast("已启用"); build(); },
                            msg -> toast("启用失败: " + msg)));
        } else {
            Dialogs.info(this, "不可用", "此设备没有可用的生物识别，或尚未设置锁屏。");
        }
    }

    private void changePassword() {
        android.widget.EditText p1 = Ui.input(this, "新的主密码（至少 6 位）");
        p1.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        android.widget.EditText p2 = Ui.input(this, "再输入一次");
        p2.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        LinearLayout box = Ui.column(this);
        int pad = Ui.dp(this, 20);
        box.setPadding(pad, Ui.dp(this, 8), pad, 0);
        box.addView(Ui.caption(this, "新的主密码会同时用于本机与 WebDAV 云端文件。修改后建议立即同步一次。"));
        box.addView(Ui.space(this, 8));
        box.addView(p1);
        box.addView(Ui.space(this, 8));
        box.addView(p2);
        android.app.AlertDialog d = new android.app.AlertDialog.Builder(this)
                .setTitle("修改主密码").setView(box)
                .setPositiveButton("确定", null).setNegativeButton("取消", null).create();
        d.setOnShowListener(x -> d.getButton(android.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String a = p1.getText().toString(), b = p2.getText().toString();
            if (a.length() < 6) { toast("至少 6 位"); return; }
            if (!a.equals(b)) { toast("两次输入不一致"); return; }
            char[] np = a.toCharArray();
            try {
                app.store.save(np, app.getSession().vaultDoc());
                app.getSession().unlock(app.getSession().vaultDoc(), np);
                if (app.prefs.biometricUnlock() && Bio.hasWrapped(this, app.prefs)) {
                    // The stored wrap holds the OLD password; drop it before
                    // re-enrolling so a failure can never leave a stale blob
                    // that decrypts to a password the vault no longer opens.
                    Bio.forget(app.prefs);
                    Bio.enroll(this, np,
                            () -> toast("主密码已修改，生物识别已更新"),
                            msg -> toast("主密码已修改，生物识别需重新启用: " + msg));
                }
                d.dismiss();
                toast("主密码已修改");
                app.requestReSync(3000);
            } catch (Exception e) {
                toast("保存失败: " + e.getMessage());
            }
        }));
        d.show();
        Dialogs.paint(d, false);
    }

    private void wipe() {
        Dialogs.confirm(this, "清空本机保险库", "这会删除本机全部账号、验证器与加密照片。云端 WebDAV 上的数据不会被删除。此操作不可恢复。",
                "清空并退出", true, () -> {
                    try {
                        app.attachments().deleteAll();
                        app.store.wipe();
                        Bio.forget(app.prefs);
                        app.drafts().clearAll();
                        app.getSession().lock(true);
                        startActivity(new Intent(this, UnlockActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP));
                        finish();
                    } catch (Exception e) {
                        toast("清空失败: " + e.getMessage());
                    }
                });
    }
}
