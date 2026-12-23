<div align="center">

**[中文](README.md) | English**

# VaultBook · 密匣

**Your passwords and authenticator, in one place.**

An account book + TOTP authenticator in one, encrypted locally, with fully offline backup and no privacy risk.

[![License: MITNC-1.0](https://img.shields.io/badge/License-MITNC--1.0-red.svg)](https://github.com/the-shop/mitnc/blob/main/LICENSE)
[![Platform](https://img.shields.io/badge/Platform-Android%208.0%2B-green.svg)](#download--install)
[![Build](https://github.com/kiss2u/VaultBook/actions/workflows/build.yml/badge.svg)](https://github.com/kiss2u/VaultBook/actions/workflows/build.yml)
[![Version](https://img.shields.io/github/v/release/kiss2u/VaultBook?label=version&color=blue)](https://github.com/kiss2u/VaultBook/releases)

</div>

---

## Demo Video

A 28-second demo: unlock, accounts and authenticator combined, live-refreshing codes, scan to add, cross-search, and fully offline backup (data never leaves your phone, never goes to the cloud).

https://github.com/user-attachments/assets/ed620995-34b1-40ec-bb12-c2ae1848ecff

## Screenshots

<table>
  <tr>
    <td align="center"><img src="docs/screenshots/accounts.svg" width="240" alt="Account list"><br>Accounts · linked authenticator code on the same screen</td>
    <td align="center"><img src="docs/screenshots/authenticator.svg" width="240" alt="Authenticator"><br>Authenticator · live codes with countdown</td>
    <td align="center"><img src="docs/screenshots/scanner.svg" width="240" alt="Scan to add"><br>Scan to add · or recognize from an image</td>
  </tr>
</table>

## Why VaultBook

- 🔐 **Accounts + authenticator in one**: link one authenticator to an account — one record, shown in two places — or keep them completely separate
- 🔍 **Cross fuzzy search**: search accounts to find the linked authenticator, search authenticators to find the linked account; subsequence fuzzy matching, `gthb` finds GitHub
- 📷 **Scan to add**: camera scan, image recognition, manual entry, or paste an `otpauth://` link; normal-size QR codes recognized within 1 second
- 💾 **Fully offline backup**: export an encrypted `.vbz` package (data + photos); data never leaves your phone, never goes to the cloud, no privacy risk
- 🛡️ **Local encryption only**: PBKDF2-HMAC-SHA256 (100,000 iterations) + AES-256-GCM, photo attachments encrypted separately on disk
- 🌐 **Trilingual UI**: 中文 / English / 日本語, switch in Settings, follow the system or choose manually, takes effect immediately
- 🔄 **In-app updates**: check for updates in Settings; size, SHA-256 and signing certificate are verified after download before installing
- ☁️ **Optional WebDAV sync**: Nextcloud / Jianguoyun / Synology, merge by update time with tombstone deletion propagation

## Download & Install

Download the latest APK from [GitHub Releases](https://github.com/kiss2u/VaultBook/releases/latest) (Android 8.0 / API 26 and above).

> Install over the existing app to upgrade; your data is kept. **Never uninstall first** — uninstalling wipes the vault. Export a `.vbz` encrypted backup before upgrading.

## Features

### Accounts

- Name, username, password, URL, group, notes, plus any number of custom fields (phone / birthday / security questions…, can be marked hidden)
- Random password generator: 8–64 characters, upper/lowercase / digits / symbols selectable, live preview and strength hint
- Photograph or pick cards and paper documents; photos are encrypted on disk and never enter the system gallery

### Authenticator (TOTP)

- RFC 6238: SHA1 / SHA256 / SHA512, 6 / 8 digits, 15 / 30 / 60 seconds
- Live codes + remaining-time progress bar in the list, tap to copy, clipboard auto-cleared after 30 seconds
- Recovery codes entered line by line with automatic counting, recovery notes, photos/scans of recovery codes
- Account ↔ authenticator two-way lookup, strictly one-to-one linking; moving/replacing requires confirmation, cancelling changes nothing

### Security

- Master-password-derived key, salted container with IV and integrity check; each attachment encrypted with its own random salt/IV
- Biometric unlock (master password wrapped by Android Keystore), auto-lock, screenshot blocking, clipboard auto-clear
- System cloud backup and device-transfer backup disabled; the master password cannot be recovered, keep an offline encrypted backup

### Sync & Import/Export

- WebDAV: auto-sync on open, Wi-Fi only, force local to overwrite cloud
- Export encrypted `.vbf` (data only) / `.vbz` (data + photos); import merges with local data, newer wins

### In-App Updates

Settings → Check for updates fetches the latest stable release from GitHub Releases; optional silent check on launch (at most once a day, only prompts when a new version exists). After download it verifies file size, SHA-256 (when provided by the release), package name and signing certificate in order; any mismatch aborts immediately and nothing is installed.

### Languages

The UI supports 中文, English and 日本語 (since 1.0.39): Settings → Appearance → Language — follow system / 中文 / English / 日本語, switches immediately without affecting vault data.

## Build from Source

Requires JDK 17 + Android SDK (platform 34 / build-tools 34.0.0):

```bash
./run-tests.sh     # full logic tests (fabricated data, incl. failure branches)
./build-apk.sh     # → dist/VaultBook-<version>.apk
```

Pipeline: `aapt2 → javac → R8 → zipalign → apksigner`, pure platform APIs, no AndroidX. GitHub Actions runs tests and builds the APK on every push, and publishes a Release with the signed APK (requires repository Secrets `KEYSTORE_BASE64` / `KEYSTORE_PASSWORD`; without them it only builds).

> Toolchain note: this project's d8 cannot handle anonymous inner classes; use lambdas or named top-level classes in new code.

## Code Layout

```
app/src/main/java/com/vaultbook/app/
├── core/   pure Java logic (crypto, TOTP, search, update verification, QR), JVM-testable
├── io/     storage, preferences, attachments, WebDAV sync
└── ui/     Activities and UI (fully programmatic, no XML layouts)
tests/      fabricated-data branch tests, run all via ./run-tests.sh
```

## License

[MITNC-1.0](LICENSE) (MIT + NO Claude): MIT-style permissive terms for everyone, except Anthropic, PBC and its Claude products and pipelines.

Copyright (c) 2026 Joe (kiss2u) and Muse
