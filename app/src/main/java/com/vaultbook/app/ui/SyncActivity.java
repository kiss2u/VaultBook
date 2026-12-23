package com.vaultbook.app.ui;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.vaultbook.app.R;
import com.vaultbook.app.core.WebDavConfig;
import com.vaultbook.app.io.SyncService;
import com.vaultbook.app.io.WebDavClient;

/** WebDAV configuration plus manual sync controls. */
public class SyncActivity extends BaseActivity {
    private EditText url, user, pass, path;
    private TextView state;
    private android.widget.Switch syncOnOpen, wifiOnly, enabled;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        build();
    }

    @Override public void onBackPressed() {
        saveConfig();
        super.onBackPressed();
    }

    private void build() {
        WebDavConfig c = app.getSession().vaultDoc().webdav;
        LinearLayout page = Ui.column(this);
        page.setBackgroundColor(Ui.bg(this));
        LinearLayout bar = Ui.row(this);
        bar.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 16), Ui.dp(this, 6));
        TextView back = Ui.iconButton(this, R.drawable.ic_back);
        back.setOnClickListener(v -> { saveConfig(); finish(); });
        bar.addView(back);
        bar.addView(topTitle("WebDAV 同步"));
        TextView save = Ui.text(this, "保存", 15, Ui.primary(this), true);
        save.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 10));
        save.setOnClickListener(v -> { saveConfig(); toast("已保存"); });
        bar.addView(save);
        page.addView(bar);

        LinearLayout form = Ui.column(this);
        form.setPadding(Ui.dp(this, 20), 0, Ui.dp(this, 20), Ui.dp(this, 32));

        state = Ui.text(this, statusText(), 13, Ui.text2(this), false);
        state.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 10));
        form.addView(state);

        form.addView(Ui.label(this, "服务器地址"));
        url = Ui.input(this, "https://dav.example.com/remote.php/dav/files/me");
        url.setText(c.url);
        url.setSingleLine(true);
        form.addView(url);
        form.addView(Ui.caption(this, "支持 Nextcloud、Synology、坚果云、WebDAV 网盘等。地址一般是目录，不含文件名。"));

        form.addView(Ui.label(this, "用户名"));
        user = Ui.input(this, "WebDAV 用户名");
        user.setText(c.username);
        form.addView(user);

        form.addView(Ui.label(this, "密码 / 应用专用密码"));
        pass = Ui.input(this, "WebDAV 密码");
        pass.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        pass.setText(c.password);
        form.addView(pass);

        form.addView(Ui.label(this, "远程路径"));
        path = Ui.input(this, "vaultbook/vault.vbf");
        path.setText(c.remotePath);
        form.addView(path);
        form.addView(Ui.caption(this, "相对上面的地址。目录不存在会自动创建。文件始终是加密的（.vbf）。"));

        form.addView(Ui.space(this, 14));
        syncOnOpen = toggle("打开应用时自动同步", c.syncOnOpen);
        form.addView(syncOnOpen);
        wifiOnly = toggle("仅 Wi-Fi 下同步", c.wifiOnly);
        form.addView(wifiOnly);

        form.addView(Ui.space(this, 14));
        LinearLayout actions = Ui.row(this);
        TextView test = Ui.ghostButton(this, "测试连接");
        test.setLayoutParams(Ui.lp(0, Ui.dp(this, 50), 1f));
        test.setOnClickListener(v -> testConnection());
        actions.addView(test);
        TextView now = Ui.primaryButton(this, "立即同步");
        LinearLayout.LayoutParams lp = Ui.lp(0, Ui.dp(this, 50), 1f);
        lp.leftMargin = Ui.dp(this, 10);
        now.setLayoutParams(lp);
        now.setOnClickListener(v -> syncNow(false));
        actions.addView(now);
        form.addView(actions);

        form.addView(Ui.space(this, 8));
        TextView force = Ui.text(this, "强制把本机覆盖到云端", 13, Ui.danger(this), false);
        force.setGravity(android.view.Gravity.CENTER);
        force.setPadding(0, Ui.dp(this, 12), 0, Ui.dp(this, 12));
        force.setOnClickListener(v -> Dialogs.confirm(this, "覆盖云端",
                "会用本机数据完全覆盖云端文件。通常只在云端数据损坏时使用。", "覆盖上传", true,
                () -> syncNow(true)));
        form.addView(force);

        form.addView(Ui.space(this, 20));
        form.addView(Ui.caption(this, "同步采用“按更新时间合并 + 删除墓碑”策略：两端新增的内容都会保留，同一项冲突时以最近修改的为准。"));

        page.addView(Ui.scroll(this, form));
        setBody(page);
    }

    private android.widget.Switch toggle(String label, boolean checked) {
        android.widget.Switch s = new android.widget.Switch(this);
        s.setText(label);
        s.setTextColor(Ui.text(this));
        s.setTextSize(14);
        s.setChecked(checked);
        s.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 8));
        return s;
    }

    private String statusText() {
        WebDavConfig c = app.getSession().vaultDoc().webdav;
        if (!c.configured()) return "尚未配置 WebDAV。填写下面的信息后即可同步。";
        String when = c.lastSyncAt == 0 ? "尚未同步" : "上次同步：" + UiFormat.when(c.lastSyncAt);
        return when + " · 附件照片不会同步到云端";
    }

    private boolean collect() {
        WebDavConfig c = app.getSession().vaultDoc().webdav;
        String u = url.getText().toString().trim();
        if (!u.isEmpty() && !(u.startsWith("http://") || u.startsWith("https://"))) {
            toast("地址需要以 http:// 或 https:// 开头");
            return false;
        }
        c.url = u;
        c.username = user.getText().toString().trim();
        c.password = pass.getText().toString();
        c.remotePath = path.getText().toString().trim();
        c.syncOnOpen = syncOnOpen.isChecked();
        c.wifiOnly = wifiOnly.isChecked();
        c.enabled = c.configured();
        return true;
    }

    private void saveConfig() {
        if (!persistConfig()) return;
        if (state != null) state.setText(statusText());
    }

    /** Writes the current form values into the vault. Returns false when the address is invalid. */
    private boolean persistConfig() {
        if (url == null) return false;
        if (!collect()) return false;
        try {
            app.store.save(app.getSession().password(), app.getSession().vaultDoc());
            return true;
        } catch (Exception e) {
            toast("保存失败: " + e.getMessage());
            return false;
        }
    }

    private void testConnection() {
        if (!persistConfig()) return;
        final WebDavConfig cfg = app.getSession().vaultDoc().webdav;
        if (!cfg.configured()) { toast("请先填写地址"); return; }
        android.app.AlertDialog d = Dialogs.progress(this, "正在连接…");
        new Thread(() -> {
            String msg;
            boolean ok = false;
            try {
                WebDavClient client = new WebDavClient(cfg, 15000);
                WebDavClient.Response r = client.headFile();
                if (r.ok()) { ok = true; msg = "连接成功，云端已有保险库文件"; }
                else if (r.missing()) { ok = true; msg = "连接成功，云端还没有文件（首次同步会创建）"; }
                else if (r.status == 401) msg = "认证失败：用户名或密码错误";
                else if (r.status == 403) msg = "无权限：请检查账号或目录权限";
                else msg = "服务器返回 " + r.statusLine + SyncService.hint(r.status);
            } catch (javax.net.ssl.SSLException e) {
                msg = "TLS 证书校验失败：" + e.getMessage();
            } catch (java.net.UnknownHostException e) {
                msg = "无法解析服务器地址";
            } catch (java.net.ConnectException e) {
                msg = "连接被拒绝：检查地址与端口";
            } catch (Exception e) {
                msg = "连接失败：" + (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage());
            }
            final String m = msg;
            final boolean good = ok;
            runOnUiThread(() -> {
                d.dismiss();
                Dialogs.info(this, good ? "连接成功" : "连接失败", m);
            });
        }, "dav-test").start();
    }

    private void syncNow(boolean force) {
        if (!persistConfig()) return;
        android.app.AlertDialog d = Dialogs.progress(this, force ? "正在覆盖云端…" : "正在同步…");
        new Thread(() -> {
            SyncService.SyncResult r = app.sync.runOnce(app.getSession(), force);
            runOnUiThread(() -> {
                d.dismiss();
                state.setText(statusText());
                if (r.ok) {
                    Dialogs.info(this, "同步完成", r.message);
                    renderIfMain();
                } else {
                    Dialogs.info(this, "同步未完成", r.message);
                }
            });
        }, "dav-sync").start();
    }

    /** Tells MainActivity to redraw after a state-changing sync (it re-renders in onResume anyway). */
    private void renderIfMain() {
        setResult(RESULT_OK, new Intent());
    }
}
