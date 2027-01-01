<a id="english"></a>

<div align="center">

<img src="art/daemon-tv.svg" width="120" alt="Daemon TV logo" />

# Daemon TV

**A fast, private, one-screen home launcher for Android TV & Google TV.**

![License](https://img.shields.io/badge/license-GPL--3.0-blue)
![Platform](https://img.shields.io/badge/Android%20TV%20·%20Google%20TV-3DDC84?logo=android&logoColor=white)
![Languages](https://img.shields.io/badge/languages-2-orange)

[**English**](#english) · [中文](#chinese) — [Contributing](CONTRIBUTING.md) · [Licensing](LICENSING.md)

</div>

Daemon TV is a remote-controlled launcher for 1080p and 4K TVs. Settings are stored on the device, and Home can load backgrounds for selected apps from GitHub.

---

## Features

- **Home, Apps and Inputs** with a favorites row you can edit and reorder.
- **Wallpapers** — gradients, your own photo, a looping video, or optional built-in aerial videos (Apple / Amazon / community, streamed only when enabled), with speed control and cross-fades.
- **Per-app backgrounds** on Home, with offline caching and a choice of images for each app.
- **Save & load** favorites, wallpaper and other settings as a JSON file.
- **English and Russian** with a language picker in Launcher settings.
- **Adjustable** interface scale and wallpaper dimming.
- **Status row** — clock, network state, optional VPN button.
- **D-pad navigation** across the launcher and its settings.

---

## App backgrounds from GitHub

Home reads the catalog from the public [daemon-tv-backgrounds repository](https://github.com/onehappydaemon/daemon-tv-backgrounds). When you select an app, Daemon TV chooses one of its backgrounds and skips the last one shown if another is available. A temporary network failure keeps the cached background available. If the app has no usable image, Home shows its usual wallpaper and app icon.

To add a background, upload a JPG, PNG or WebP of up to 12 MiB under `backgrounds/<android-package-id>/`. Use a UUID as the filename, then add its relative path under the same package ID in `backgrounds.json` on the `main` branch.

```json
{
  "com.google.android.youtube.tv": [
    "backgrounds/com.google.android.youtube.tv/550e8400-e29b-41d4-a716-446655440000.webp"
  ]
}
```

To remove a background, delete the image and its catalog entry in the same commit. While a Home banner is selected and the TV is online, Daemon TV checks the catalog about every 30 seconds. After it reads the updated catalog, it removes unlisted backgrounds from disk and memory.

---

## ⚠️ Aerial wallpaper notice

The built-in aerial video wallpapers are **opt-in and off by default**. When enabled, they stream public video files from **Apple** and **Amazon** CDNs — these are non-free, third-party services. No credentials or private data are sent, but the network traffic goes to proprietary infrastructure. If you want a fully libre setup, use the gradient, photo, or local video wallpaper options instead.

---

## Requirements

- **Android TV or Google TV** (requires the `leanback` feature — it won't install on phones/tablets).
- **Android 5.0 (Lollipop) or newer** — the whole Android TV lineage.
- **ARM (32- or 64-bit) or x86** — one universal APK covers every box, old and new.
- **No dependencies** — no companion app and **no Google Play Services** required; runs on AOSP boxes too.
- Driven entirely by the **remote / D-pad**; no touchscreen needed.

---

## Install

**1. Enable ADB debugging on the TV**

- `Settings → System → About →` click **Android TV OS build** 7 times
- `Settings → System → Developer options →` enable **USB / Wireless debugging**

**2. Build and install from your computer** (TV IP is under `Settings → Network`):

```sh
./gradlew assembleDebug
adb connect <tv-ip>:5555
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

For build requirements, see [CONTRIBUTING.md](CONTRIBUTING.md).

---

## In-app updates

Open **Settings → Check for updates** on the TV. Daemon TV downloads a newer stable release from [daemon-tv-releases](https://github.com/onehappydaemon/daemon-tv-releases), verifies the APK, and offers to open the Android installer. Android may ask you to allow installations from Daemon TV the first time. Confirm the replacement in the system installer to keep your settings and favorites.

Publish updates as public GitHub Releases in `onehappydaemon/daemon-tv-releases`. Use a tag such as `v1.0.1` matching the APK's `versionName`. Attach a single standalone APK up to 64 MiB. If publishing multiple APKs, name the standalone TV build `daemon-tv.apk`. Keep the application ID `com.onehappydaemon.tv` and the signing key of the installed build, and increase `versionCode` for each update.

---

## Set as default launcher

**Generic Android TV / AOSP boxes** — press **Home**, pick **Daemon TV**, choose **Always**.

**Certified Google TV** — Google blocks the on-screen home picker, so set it once over ADB:

```sh
adb shell cmd package set-home-activity com.onehappydaemon.tv/.MainActivity
```

<details>
<summary><b>Stock launcher still taking over?</b></summary>

<br>

Check which launcher grabs **Home**:

```sh
adb shell cmd package resolve-activity -a android.intent.action.MAIN -c android.intent.category.HOME
```

Disable whichever package it reports (reversible with `adb shell pm enable <package>`) — the usual suspects:

```sh
adb shell pm disable-user --user 0 com.google.android.apps.tv.launcherx      # Google TV
adb shell pm disable-user --user 0 com.google.android.tvlauncher             # Android TV
adb shell pm disable-user --user 0 com.google.android.tungsten.setupwraith   # setup/recovery
```

Re-check; if another launcher takes over, disable that one too, until **Home** lands on Daemon TV.

</details>

The built-in setup wizard walks through this with your TV's IP pre-filled. No computer? It also offers a button-remap method (map **Home** to Daemon TV with an app like Button Mapper).

---

## Privacy

Daemon TV uses the network to read the public GitHub catalog and download app backgrounds. It streams aerial videos only when that option is enabled. Favorites, hidden apps and wallpaper settings stay on the device.

## License

**GPL-3.0** — free, open source, copyleft. See [LICENSING.md](LICENSING.md) for the app, artwork and bundled libraries.

## Contributing & translations

See [CONTRIBUTING.md](CONTRIBUTING.md). English strings are in `values/strings.xml` and Russian strings are in `values-ru/strings.xml`.

<br>

---

<a id="chinese"></a>

<div align="center">

<img src="art/daemon-tv.svg" width="120" alt="Daemon TV logo" />

# Daemon TV

**为 Android TV 与 Google TV 打造的快速、私密、单屏主页启动器。**

![License](https://img.shields.io/badge/license-GPL--3.0-blue)
![Platform](https://img.shields.io/badge/Android%20TV%20·%20Google%20TV-3DDC84?logo=android&logoColor=white)
![Languages](https://img.shields.io/badge/languages-2-orange)

[English](#english) · [**中文**](#chinese) — [参与贡献](CONTRIBUTING.md) · [许可证](LICENSING.md)

</div>

Daemon TV 是一款适用于 1080p 和 4K 电视的遥控启动器。设置保存在设备上，主页可以从 GitHub 加载所选应用的背景。

---

## 功能

- **主页、应用与输入源**。可编辑主页收藏并调整顺序。
- **壁纸**——渐变、你自己的照片、循环视频，或可选的内置航拍视频（Apple / Amazon / 社区，仅在开启时才联网），带速度控制与淡入淡出。
- **应用背景**。主页可为每个应用选择不同的背景，并支持离线缓存。
- **可调**界面缩放与壁纸亮度。
- **保存与加载**收藏、壁纸和其他设置，支持 JSON 文件。
- **英语和俄语**，可在启动器设置中切换。
  العربية · Deutsch · Español · Français · हिन्दी · Bahasa Indonesia · Italiano · 日本語 · 한국어 · Nederlands · Polski · Português · Русский · ไทย · Türkçe · Tiếng Việt · 中文。

---

## GitHub 应用背景

主页从公开的 [daemon-tv-backgrounds 仓库](https://github.com/onehappydaemon/daemon-tv-backgrounds) 读取背景目录。选中应用时，如果有其他可用背景，就会跳过上一次显示的图片。暂时断网时可以使用缓存。如果没有可用图片，主页会显示常规壁纸和应用图标。

添加背景时，将不超过 12 MiB 的 JPG、PNG 或 WebP 图片上传到 `backgrounds/<Android 应用包名>/`，用 UUID 命名文件，并在 `main` 分支的 `backgrounds.json` 中为相同包名添加对应的相对路径。

删除背景时，在同一次提交中删除图片和目录条目。电视在线且主页选中应用卡片时，启动器约每 30 秒检查一次目录。读取更新后的目录后，它会从磁盘和内存中清除已移除的背景。

---

## ⚠️ 航拍壁纸说明

内置航拍视频壁纸是**可选功能，默认关闭**。启用后，会从 **Apple** 和 **Amazon** CDN 串流公共视频文件——这些是非自由的第三方服务。不会发送任何凭据或隐私数据，但网络流量会经过专有基础设施。如需完全自由的配置，请使用渐变、照片或本地视频壁纸。

---

## 系统要求

- **Android TV 或 Google TV**（需要 `leanback` 特性——手机 / 平板无法安装）。
- **Android 5.0（Lollipop）及以上**——覆盖整个 Android TV 世代。
- **ARM（32/64 位）或 x86**——单个通用 APK 适配新旧所有盒子。
- **无依赖**——无需伴侣应用，**无需 Google Play 服务**；AOSP 盒子也能运行。
- 完全用**遥控器 / 方向键**操作，无需触摸屏。

---

## 安装

**1. 在电视上开启 ADB 调试**

- `设置 → 系统 → 关于 →` 连续点击 **Android TV OS 版本** 7 次
- `设置 → 系统 → 开发者选项 →` 开启 **USB / 无线调试**

**2. 在电脑上构建并安装**（电视 IP 见 `设置 → 网络`）：

```sh
./gradlew assembleDebug
adb connect <电视IP>:5555
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

构建要求见 [CONTRIBUTING.md](CONTRIBUTING.md)。

---

## 应用内更新

在电视上打开 **设置 → 检查更新**。Daemon TV 会从 [daemon-tv-releases](https://github.com/onehappydaemon/daemon-tv-releases) 下载更新的稳定版，验证 APK，并提供 Android 安装入口。首次安装时，系统可能会要求允许 Daemon TV 安装应用。在系统安装器中确认覆盖安装可保留设置和收藏。

请在 `onehappydaemon/daemon-tv-releases` 的公开 GitHub Releases 中发布更新。使用与 APK 的 `versionName` 一致的标签，例如 `v1.0.1`，并上传一个不超过 64 MiB 的独立 APK。如果上传多个 APK，请将电视版命名为 `daemon-tv.apk`。保持应用 ID 为 `com.onehappydaemon.tv`，使用与已安装版本相同的签名密钥，并在每次更新时提高 `versionCode`。

---

## 设为默认启动器

**通用 Android TV / AOSP 盒子**——按 **Home**，选择 **Daemon TV**，点「始终」。

**认证版 Google TV**——Google 禁止屏幕内更改主页应用，用一次 ADB：

```sh
adb shell cmd package set-home-activity com.onehappydaemon.tv/.MainActivity
```

<details>
<summary><b>原厂启动器仍抢占主页？</b></summary>

<br>

查看是哪个启动器抢占 **Home**：

```sh
adb shell cmd package resolve-activity -a android.intent.action.MAIN -c android.intent.category.HOME
```

停用它报告的那个包（可用 `adb shell pm enable <包名>` 恢复）——常见的几个：

```sh
adb shell pm disable-user --user 0 com.google.android.apps.tv.launcherx      # Google TV
adb shell pm disable-user --user 0 com.google.android.tvlauncher             # Android TV
adb shell pm disable-user --user 0 com.google.android.tungsten.setupwraith   # 设置/恢复
```

再次检查；如又有别的启动器接管，就把它也停用，直到 **Home** 落到 Daemon TV 上。

</details>

内置设置向导会带你完成整个过程，并预填电视 IP。没有电脑？它还提供按键重映射方案（用 Button Mapper 之类的应用把 **Home** 映射到 Daemon TV）。

---

## 隐私

Daemon TV 会联网读取公开的 GitHub 目录并下载应用背景。只有开启航拍壁纸时才会在线播放航拍视频。收藏、隐藏应用和壁纸设置均保存在设备上。

## 许可证

**GPL-3.0**——自由、开源、Copyleft。应用、图标与内置库详情见 [LICENSING.md](LICENSING.md)。

## 参与贡献与翻译

见 [CONTRIBUTING.md](CONTRIBUTING.md)。英文文本位于 `values/strings.xml`，俄文文本位于 `values-ru/strings.xml`。
