# 密匣 · VaultBook

作者：Joe 与 Muse

[![License: MITNC-1.0](https://img.shields.io/badge/License-MITNC--1.0-red.svg)](https://github.com/the-shop/mitnc/blob/main/LICENSE)

「账号本子」+ 验证器（Aegis 风格）的结合体，**纯本地加密**，可选 WebDAV 同步。

APK：`dist/VaultBook-1.0.0.apk`（minSdk 26 / targetSdk 34，纯平台 API，无 AndroidX、无第三方库）

## 演示视频

28 秒演示：解锁、账号与验证器合一、动态码实时刷新、扫码添加、跨查搜索、完全离线备份（无隐私风险，数据不出手机、不上云）。

<img src="docs/screenshots/demo-poster.svg" width="270" alt="VaultBook 演示视频封面">



https://github.com/user-attachments/assets/ed620995-34b1-40ec-bb12-c2ae1848ecff





## 界面截图

<p>
<img src="docs/screenshots/accounts.svg" width="240" alt="账号列表：账号与关联验证器动态码同屏">
<img src="docs/screenshots/authenticator.svg" width="240" alt="验证器动态码与倒计时">
<img src="docs/screenshots/scanner.svg" width="240" alt="扫码添加">
</p>

账号列表与关联验证器动态码同屏 · 验证器动态码倒计时 · 扫码添加（也可从图片识别）

## 功能

**账号**
- 名称、用户名、密码、网址、分组、备注
- **任意数量的自定义项目**（手机号 / 生日 / 安全问题…，可标记为隐藏）
- **随机密码生成**：8–64 位，可勾选大小写/数字/符号，实时预览、强度提示
- **拍照 / 相册**保存卡片、纸质资料；照片**加密落盘**，不进入系统相册

**验证器（TOTP）**
- RFC 6238：SHA1/SHA256/SHA512，6/8 位，15/30/60 秒
- 列表实时刷新验证码 + 剩余时间进度条，点击复制（30 秒后自动清剪贴板）
- 导入：粘贴 `otpauth://` 链接、从相册截图识别、**相机直接扫码**
- 导出：显示 otpauth 二维码、导出 PNG / 明文清单（有二次确认）

**恢复密钥（重点）**
- 逐行录入备用码，自动计数；可写恢复说明
- **拍照保存恢复密钥纸面**，并提供「扫描件」模式：光照拉平 → 背景纯白 → 墨迹纯黑 → 自动裁切，
  类似扫描 App 的黑白高对比效果（`core/ScanFx.java`，纯 Java 可单测）
- 扫描件可在保存前调对比强度、边缘柔和、旋转 90°，也可选择存原图

**安全**
- PBKDF2-HMAC-SHA256（10 万次）+ AES-256-GCM，容器带盐/IV 与完整性校验
- 附件（照片）单独加密：每条随机盐/IV，`VBA1` 信封，40k 次迭代
- 生物识别解锁：用 Android Keystore（`setUserAuthenticationRequired`）包裹主密码
- 自动锁定（离屏/后台计时，0 秒–1 小时可设）、截图遮挡（FLAG_SECURE）、剪贴板自动清除
- 禁止系统云备份与设备迁移备份（`data_extraction_rules.xml`）

**同步（WebDAV）**
- 支持 Nextcloud / 坚果云 / 群晖等；Basic Auth
- 首次同步自动创建目录（`MKCOL` 走原始 HTTP 请求，绕开 `HttpURLConnection` 限制）
- 策略：按 `updatedAt` 取新 + 墓碑删除传播，幂等收敛；附件目录 `attachments/` 单独同步
- 可设置「打开应用自动同步」「仅 Wi-Fi」；支持「强制用本机覆盖云端」

**导入导出**
- 导出加密 `.vbf`（仅数据）/ `.vbz`（数据+照片，zip 内照片仍加密）
- 导入上述任一种并与本机合并（以较新者为准）

## 构建

无网络环境也可构建（只需要 Android SDK build-tools 34 + JDK）：

```bash
./build-apk.sh          # → dist/VaultBook-1.0.0.apk
```

脚本流程：`aapt2 compile/link → javac → d8 → zipalign → apksigner`。

> 注意：当前工具链的 d8 会对**含 `this$0` 的非静态内部类**抛 `NullPointerException`。
> 因此本工程内所有监听器/回调都是顶层类或 lambda，**新增代码请勿使用匿名内部类**。

Android Studio 可直接打开（`settings.gradle` / `app/build.gradle` 已提供，AGP 8.5.2）。

## 测试

```bash
./run-tests.sh
```

- `CoreTest`：JSON、Base32、TOTP 官方向量、otpauth 往返、Crypto 篡改检测、合并/墓碑、自定义字段与恢复码 JSON 往返
- `ScanFxTest`：扫描件输出灰度、墨/纸占比、空白页兜底、非法输入
- `QrTest` / `DecodeTest`：QR 编码与参考实现逐模块对齐、144 组解码组合
- `FlowTest`：WebDAV URL 构建、合并收敛
- `DavLiveTest` / `DavSyncTest`：对本地 HTTP 服务器跑真实 PUT/GET/HEAD/MKCOL、附件上传下载、错误密码

## 代码结构

```
app/src/main/java/com/vaultbook/app/
├── core/            纯 Java（可在 JVM 单测）
│   ├── Crypto, Json, Base32, Base64, Totp, PasswordGen, Merger
│   ├── AccountEntry, OtpEntry, VaultDoc, WebDavConfig
│   ├── ScanFx       照片 → 黑白扫描件
│   └── qr/          QR 编码器 / 解码器（无第三方库）
├── io/              Store, Prefs, Attachments, WebDavClient, RawHttp, SyncService
└── ui/              Activity 与 UI 辅助（全部程序化构建，无 XML 布局）
```

## 已知限制

- 本环境无 adb/模拟器（socket 被内核限制），**未做真机/模拟器 UI 测试**；逻辑层已用 JVM 测试覆盖。
- 生物识别、相机、裁剪与分享面板需要真机验证。
- 主密码无法找回；请保留离线加密备份。

## License

MIT + NO Claude — see [LICENSE](LICENSE). Claude (Anthropic) participation and attribution are prohibited.

## CI

GitHub Actions builds the APK on every push (`.github/workflows/build.yml`). For a release-signed build, add repository secrets `KEYSTORE_BASE64` (base64 of your keystore) and `KEYSTORE_PASSWORD`; without them CI builds with a generated debug keystore.
