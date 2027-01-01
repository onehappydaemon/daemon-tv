<a id="english"></a>

<div align="center">

<img src="art/daemon-tv.svg" width="120" alt="Daemon TV logo" />

# Daemon TV

**A fast, private, one-screen home launcher for Android TV & Google TV.**

![License](https://img.shields.io/badge/license-GPL--3.0-blue)
![Platform](https://img.shields.io/badge/Android%20TV%20·%20Google%20TV-3DDC84?logo=android&logoColor=white)
![Languages](https://img.shields.io/badge/languages-2-orange)

[**English**](#english) · [Русский](#russian) — [Contributing](CONTRIBUTING.md) · [Licensing](LICENSING.md)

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
adb install -r app/build/outputs/apk/debug/daemon-tv-<version>-debug.apk
```

Replace `<version>` with the app version. For build requirements and signing instructions, see [CONTRIBUTING.md](CONTRIBUTING.md).

---

## In-app updates

Open **Settings → Check for updates** on the TV. Daemon TV downloads a newer stable release from [Daemon TV Releases](https://github.com/onehappydaemon/daemon-tv/releases), verifies the APK, and offers to open the Android installer. Android may ask you to allow installations from Daemon TV the first time. Confirm the replacement in the system installer to keep your settings and favorites.

Publish updates as public GitHub Releases in `onehappydaemon/daemon-tv`. Use a tag such as `v1.0.1` matching the APK's `versionName`. Attach the signed standalone APK, for example `daemon-tv-1.0.1-release.apk` (up to 64 MiB). Keep the application ID `com.onehappydaemon.tv` and the signing key of the installed build, and increase `versionCode` for each update.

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

Daemon TV uses the network to download app backgrounds and to check for updates when requested. It streams aerial videos only when that option is enabled. Favorites, hidden apps and wallpaper settings stay on the device.

## License

**GPL-3.0** — free, open source, copyleft. See [LICENSING.md](LICENSING.md) for the app, artwork and bundled libraries.

## Contributing & translations

See [CONTRIBUTING.md](CONTRIBUTING.md). English strings are in `values/strings.xml` and Russian strings are in `values-ru/strings.xml`.

<br>

---

<a id="russian"></a>

# Daemon TV

**Лаунчер для Android TV и Google TV с управлением с пульта.**

[English](#english) · [**Русский**](#russian) · [Разработка и сборка](CONTRIBUTING.md) · [Лицензии](LICENSING.md)

## Возможности

- **Главная, Приложения и Входы**. Добавляйте приложения в избранное и меняйте их порядок.
- **Обои**. Градиент, фото, зацикленное видео и опциональные встроенные аэросъёмки. Доступны настройка яркости и масштаба интерфейса.
- **Фоны приложений** на главной с выбором изображения и кешем для работы без сети.
- **Строка состояния** с часами, состоянием сети и кнопкой быстрого запуска VPN.
- **Экспорт и импорт** избранного и настроек через JSON.
- **Русский и английский**. Язык меняется в настройках лаунчера.

## Фоны приложений

Фоны хранятся в [daemon-tv-backgrounds](https://github.com/onehappydaemon/daemon-tv-backgrounds). Когда у приложения есть несколько изображений, главная старается не показывать одно и то же два раза подряд. Если сеть временно недоступна, используется кеш. При отсутствии фона остаются обычные обои и значок приложения.

Чтобы добавить фон, загрузите JPG, PNG или WebP размером до 12 МиБ в `backgrounds/<имя-пакета>/` и укажите его путь в `backgrounds.json`. В имени файла используйте UUID. Чтобы убрать фон, удалите файл и его запись в одном коммите. Пока на главной выбран баннер и телевизор онлайн, лаунчер проверяет каталог примерно каждые 30 секунд и удаляет из кеша исключённые изображения при следующем успешном обновлении.

## Требования и установка

Нужен Android TV или Google TV с Android 5.0 или новее. Используйте один APK для ARM и x86. Сервисы Google Play для работы лаунчера не требуются.

Подписанный APK можно скачать в [GitHub Releases](https://github.com/onehappydaemon/daemon-tv/releases) и установить через ADB. Сначала включите отладку в настройках разработчика телевизора, затем выполните команды, подставив адрес телевизора и имя скачанного файла.

```sh
adb connect <адрес-телевизора>:5555
adb install -r daemon-tv-1.0.1-release.apk
```

Чтобы назначить Daemon TV экраном Home, выберите его при нажатии кнопки **Home** или выполните команду ниже. В английском разделе описано, что проверить, если системный лаунчер перехватывает кнопку.

```sh
adb shell cmd package set-home-activity com.onehappydaemon.tv/.MainActivity
```

## Обновления

Откройте **Настройки → Проверить обновления**. Daemon TV загрузит более свежий релиз из [GitHub Releases](https://github.com/onehappydaemon/daemon-tv/releases) и предложит системную установку. При первом обновлении Android может запросить разрешение на установку приложений из Daemon TV. При установке поверх текущей версии настройки и избранное сохраняются.

Как подписать, проверить и опубликовать APK, описано в [CONTRIBUTING.md](CONTRIBUTING.md#russian).

## Конфиденциальность и лицензия

Настройки хранятся на телевизоре. Сеть используется для фонов приложений и ручной проверки обновлений на GitHub. Встроенные аэросъёмки выключены по умолчанию и загружают видео со сторонних серверов при включении.

Daemon TV распространяется под [GPL-3.0](LICENSE). Сведения о графике и библиотеках приведены в [LICENSING.md](LICENSING.md).
