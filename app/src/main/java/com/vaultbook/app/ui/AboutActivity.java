package com.vaultbook.app.ui;

import android.os.Bundle;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.vaultbook.app.R;

/** Security-model explainer + version info. */
public class AboutActivity extends BaseActivity {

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
        bar.addView(topTitle("关于密匣"));
        page.addView(bar);

        LinearLayout body = Ui.column(this);
        body.setPadding(Ui.dp(this, 22), Ui.dp(this, 4), Ui.dp(this, 22), Ui.dp(this, 40));

        TextView logo = Ui.text(this, "密匣", 30, Ui.primary(this), true);
        body.addView(logo);
        TextView ver = Ui.caption(this, "VaultBook " + versionName() + " · 账号本子 + 验证器");
        body.addView(ver);
        body.addView(Ui.space(this, 18));

        body.addView(card("它是什么",
                "一个离线的密码与二次验证保险库：像「账号本子」一样记录账号，可为每条记录添加任意数量的自定义项目、"
                + "拍照保存卡片或纸面资料、一键生成强随机密码；同时像 Aegis 一样生成 TOTP 验证码，"
                + "并保存服务的恢复密钥与备用码。"));
        body.addView(card("加密怎么做",
                "主密码经 PBKDF2-HMAC-SHA256（10 万次迭代）派生 256 位密钥，数据用 AES-256-GCM 加密并带完整性校验。"
                + "加密容器带随机盐与 IV，篡改任意字节都会导致解密失败。\n\n"
                + "照片在写入磁盘前单独加密（每条独立盐/IV），以 .vba 存放在应用私有目录，不会进入系统相册；"
                + "文件名与内容都不含明文。"));
        body.addView(card("二次验证",
                "TOTP 完全本地计算，符合 RFC 6238，支持 SHA1/SHA256/SHA512、6/8 位、15/30/60 秒周期，"
                + "可扫描标准 otpauth 二维码或从截图识别。恢复密钥/备用码支持逐行录入与拍照存档，"
                + "照片可转换为黑白高对比“扫描件”，便于长期保存与打印核对。"));
        body.addView(card("同步与隐私",
                "默认只在本机保存。你可以选择配置任意 WebDAV（Nextcloud、坚果云、群晖等）：上传的始终是同一个加密容器，"
                + "服务器管理员也无法读取内容。同步按更新时间合并，冲突以较新者为准，删除使用墓碑传播。\n\n"
                + "没有账号系统、没有统计、没有第三方 SDK。可开启截图遮挡、生物识别解锁与剪贴板 30 秒自动清除。"));
        body.addView(card("注意事项",
                "主密码无法找回：忘记它等于丢失数据。请务必保留一份离线的加密备份（.vbf/.vbz）与恢复密钥照片。\n\n"
                + "生物识别只是用 Android Keystore 包裹主密码的便捷入口，设备被重置后需要重新输入主密码。"));

        body.addView(Ui.space(this, 18));
        TextView footer = Ui.caption(this, "无网络权限之外的任何跟踪 · 不使用分析或广告 SDK");
        footer.setGravity(android.view.Gravity.CENTER);
        body.addView(footer);

        page.addView(Ui.scroll(this, body));
        setBody(page);
    }

    /** Reads the real version from the manifest so About can never go stale. */
    private String versionName() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (Exception e) {
            return "1.0.7";
        }
    }

    private View card(String title, String text) {
        LinearLayout c = Ui.column(this);
        c.setBackground(Ui.rounded(this, Ui.surface(this), 16));
        LinearLayout.LayoutParams lp = Ui.matchWrap();
        lp.bottomMargin = Ui.dp(this, 10);
        c.setLayoutParams(lp);
        c.setPadding(Ui.dp(this, 16), Ui.dp(this, 14), Ui.dp(this, 16), Ui.dp(this, 14));
        TextView t = Ui.text(this, title, 16, Ui.text(this), true);
        c.addView(t);
        TextView b = Ui.text(this, text, 13, Ui.text2(this), false);
        b.setPadding(0, Ui.dp(this, 8), 0, 0);
        c.addView(b);
        return c;
    }
}
