<div align="center">

**中文 | [English](README.en.md)**

# 密匣 · VaultBook

**密码与验证器，一处安放。**

账号本子 + TOTP 验证器二合一，纯本地加密，完全离线备份，无隐私风险。

[![License: MITNC-1.0](https://img.shields.io/badge/License-MITNC--1.0-red.svg)](https://github.com/the-shop/mitnc/blob/main/LICENSE)
[![Platform](https://img.shields.io/badge/Platform-Android%208.0%2B-green.svg)](#下载安装)
[![Build](https://github.com/kiss2u/VaultBook/actions/workflows/build.yml/badge.svg)](https://github.com/kiss2u/VaultBook/actions/workflows/build.yml)
[![Version](https://img.shields.io/github/v/release/kiss2u/VaultBook?label=version&color=blue)](https://github.com/kiss2u/VaultBook/releases)

</div>

---

## 演示视频

28 秒演示：解锁、账号与验证器合一、动态码实时刷新、扫码添加、跨查搜索、完全离线备份（数据不出手机、不上云）。

https://github.com/user-attachments/assets/ed620995-34b1-40ec-bb12-c2ae1848ecff

## 界面截图

<table>
  <tr>
    <td align="center"><img src="docs/screenshots/accounts.svg" width="240" alt="账号列表"><br>账号列表 · 关联验证器动态码同屏</td>
    <td align="center"><img src="docs/screenshots/authenticator.svg" width="240" alt="验证器"><br>验证器 · 动态码与倒计时</td>
    <td align="center"><img src="docs/screenshots/scanner.svg" width="240" alt="扫码添加"><br>扫码添加 · 也可从图片识别</td>
  </tr>
</table>

## 为什么用密匣

- 🔐 **账号与验证器合一**：一个账号可关联一个验证器，一份数据两处显示；也可完全分开，互不干扰
- 🔍 **跨查模糊搜索**：搜账号能找到关联验证器，搜验证器能找到关联账号；子序列模糊匹配，`gthb` 就能找到 GitHub
- 📷 **扫码即添加**：相机扫码、相册图片识别、手动输入、粘贴 `otpauth://` 链接，正常大小二维码 1 秒内识别
- 💾 **完全离线备份**：导出加密包 `.vbz`（数据 + 照片），数据不出手机、不上云，无隐私风险
- 🛡️ **纯本地加密**：PBKDF2-HMAC-SHA256（10 万次）+ AES-256-GCM，附件照片单独加密落盘
- 🌐 **三语界面**：中文 / English / 日本語，设置里切换，跟随系统或手动选择，立即生效
- 🔄 **应用内更新**：设置里检查更新，下载后校验大小、SHA-256 与签名一致才安装
- ☁️ **可选 WebDAV 同步**：Nextcloud / 坚果云 / 群晖，按更新时间合并、墓碑传播删除

## 下载安装

从 [GitHub Releases](https://github.com/kiss2u/VaultBook/releases/latest) 下载最新 APK 安装（Android 8.0 / API 26 及以上）。

> 覆盖安装即可升级，数据保留。**切勿先卸载再安装**，卸载会清空保险库。升级前建议先导出一份 `.vbz` 加密备份。

## 功能一览

### 账号

- 名称、用户名、密码、网址、分组、备注，任意数量自定义项目（手机号 / 生日 / 安全问题…，可标记隐藏）
- 随机密码生成：8–64 位，大小写 / 数字 / 符号可勾选，实时预览与强度提示
- 拍照 / 相册保存卡片与纸质资料，照片加密落盘，不进入系统相册

### 验证器（TOTP）

- RFC 6238：SHA1 / SHA256 / SHA512，6 / 8 位，15 / 30 / 60 秒
- 列表实时刷新动态码 + 剩余时间进度条，点击复制，30 秒后自动清剪贴板
- 恢复码逐行录入自动计数，可写恢复说明，可拍恢复码照片 / 扫描件
- 账号 ↔ 验证器双向互查、一对一唯一关联，移动 / 替换需确认，取消不动原数据

### 安全

- 主密码派生密钥，容器带盐 / IV 与完整性校验；附件每条随机盐 / IV 独立加密
- 生物识别解锁（Android Keystore 包裹主密码）、自动锁定、截图遮挡、剪贴板自动清除
- 禁止系统云备份与设备迁移备份；主密码无法找回，请保留离线加密备份

### 同步与导入导出

- WebDAV：打开应用自动同步、仅 Wi-Fi、强制本机覆盖云端
- 导出加密 `.vbf`（仅数据）/ `.vbz`（数据 + 照片）；导入自动与本机合并，以较新者为准

### 应用内更新

设置 → 检查更新，从 GitHub Releases 获取最新正式版；也可开启启动时静默检查（每天最多一次，只在有新版本时提醒）。下载后依次校验文件大小、SHA-256（发布信息提供时）、包名与签名证书，任一不一致立即中止，绝不安装。

### 多语言

界面支持中文、English、日本語（1.0.39 起）：设置 → 外观 → 语言，可选跟随系统 / 中文 / English / 日本語，切换立即生效，不影响保险库数据。

## 从源码构建

需要 JDK 17 + Android SDK（platform 34 / build-tools 34.0.0）：

```bash
./run-tests.sh     # 全量逻辑测试（编造数据，含失败分支）
./build-apk.sh     # → dist/VaultBook-<version>.apk
```

构建流程：`aapt2 → javac → R8 → zipalign → apksigner`，纯平台 API，无 AndroidX。GitHub Actions 在每次 push 时自动跑测试、构建 APK，并发布带签名 APK 的 Release（需仓库 Secrets `KEYSTORE_BASE64` / `KEYSTORE_PASSWORD`；未配置时只构建不发布）。

> 工具链注意：本工程 d8 处理不了匿名内部类，新增代码请用 lambda 或具名顶层类。

## 代码结构

```
app/src/main/java/com/vaultbook/app/
├── core/   纯 Java 逻辑（加密、TOTP、搜索、更新校验、QR），可在 JVM 单测
├── io/     存储、偏好、附件、WebDAV 同步
└── ui/     Activity 与 UI（全部程序化构建，无 XML 布局）
tests/      编造数据分支测试，./run-tests.sh 全量运行
```

## License

[MITNC-1.0](LICENSE)（MIT + NO Claude）：MIT 式宽松条款适用于所有人，唯独排除 Anthropic, PBC 及其 Claude 系列产品与管线。

Copyright (c) 2026 Joe (kiss2u) and Muse
