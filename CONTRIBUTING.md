<a id="english"></a>

# Contributing to Daemon TV

Thanks for helping out! Daemon TV is GPLv3 — by contributing you agree your changes ship under the same license.

[**English**](#english) · [Русский](#russian)

## Build

Requirements: **JDK 17**, the **Android SDK** (API 34), and either Android Studio (Ladybug+) or the command line. There's no `local.properties` in the repo — point Gradle at your SDK:

```
export ANDROID_HOME=~/Android/Sdk      # or set sdk.dir in local.properties
./gradlew assembleDebug                # app/build/outputs/apk/debug/
```

Install and run on a TV over the network:

```
adb connect <tv-ip>:5555
./gradlew installDebug
adb shell monkey -p com.onehappydaemon.tv -c android.intent.category.LAUNCHER 1
```

**Always test performance on a release build** — debug Compose runs several times slower. A locally-installable, debug-signed release:

```
./gradlew installRelease -PlocalSign
```

(Without `-PlocalSign` the release is **unsigned**.)

## Sign and publish an APK

1. In Android Studio, choose **Build → Generate Signed App Bundle or APK → APK**, then select the `app` module.
2. Use **Choose existing** to select the keystore and key alias used by the build already on the TV. If setting up a new signing key for a fresh installation, use **Create new** and keep the keystore and passwords outside the repository.
3. Choose **release** and an output directory. The release file is named `daemon-tv-<version>-release.apk`. From the completion notification, choose **Locate** to find it.
4. On [GitHub Releases](https://github.com/onehappydaemon/daemon-tv/releases), draft a release. Create a tag matching the APK's `versionName`, for example `v1.0.1`, and target the commit you built. Attach the signed APK and publish the release as stable and latest.

To test the updater, first install a lower version with **Settings → Check for updates** and sign both builds with the same release key. The new build must have a greater `versionCode`. For example, install `1.0.0` (code `1`) over ADB and publish `1.0.1` (code `2`). Open the updater on the TV, confirm the installation and check that the new version kept your settings and favorites.

### Redmi Home button helper

`./gradlew :home-button:assembleDebug` builds Daemon TV Home as a separate APK under `home-button/build/outputs/apk/debug/`. Keep the same key when updating an existing helper with `adb install -r`. With its accessibility service enabled, the helper handles the remote's Home key and restarts Daemon TV after Xiaomi force-stops it while the TV is active. The helper runs on the TV without a live ADB connection.

To deliver a helper update through **Check for updates**, attach its signed APK to the latest stable Daemon TV release as `daemon-tv-home-<versionName>-release.apk`, for example `daemon-tv-home-1.2.5-release.apk`. Increase the helper's own `versionCode` and `versionName`, and sign it with the key used by the helper on the TV. Carry the asset forward to new stable releases while it is the current helper build. The TV offers the update when the helper is already installed. The updater also accepts the previous filename `daemon-tv-home-<versionName>.apk`.

If Redmi clears the helper from the accessibility service list on reboot, boot recovery is optional and requires granting `android.permission.WRITE_SECURE_SETTINGS` to `com.onehappydaemon.tv.homebutton` through ADB. This permission allows changes to secure Android settings. The helper uses it to enable its own service during boot while preserving other registered services. After granting it, start `com.onehappydaemon.tv.homebutton/com.onehappydaemon.tv.input.HomeSetupActivity` once through ADB. Keep a working system Home available during testing.

For a Redmi already configured for authenticated network ADB, pass `--ez restore_adb true` to the Home setup activity to restore the Android debugging switch at boot. Pass `--ez restore_adb false` to turn this option off.

## Project layout

Everything is Kotlin + Jetpack Compose for TV (`androidx.tv:tv-material`), min SDK 21.

```
app/src/main/java/com/onehappydaemon/tv/
  MainActivity.kt          entry point, HOME intent-filter, package-change rescan
  Actions.kt               launch, uninstall and settings intents
  data/Config.kt           LauncherConfig (@Serializable) + DataStore persistence
  data/AppRepository.kt     app scan and artwork cache
  data/BuiltinAerials.kt    built-in aerial manifest loading
  data/Status.kt            network + VPN status flow
  ui/LauncherScreen.kt      launcher entry point and wallpaper playback
  ui/Dashboard.kt           Home, Apps, Inputs and favorites
  ui/SettingsSheet.kt       D-pad settings panel (animated sub-screens)
  ui/SetupWizard.kt         first-run wizard (default-home + VPN steps)
  ui/DashboardComponents.kt, Theme.kt, Icons.kt
app/src/main/res/          English and Russian strings, drawables, themes
```

## Conventions

- **Remote-first** controls must be reachable with the D-pad alone.
- Put user-facing text in `res/values/strings.xml` and reference it with `stringResource(...)`.
- **Match the surrounding style** — the codebase favors small, commented, self-explanatory composables. Comments explain *why*, not *what*.
- **State** lives in `LauncherConfig` and persists via `ConfigStore`. New config fields need a sensible default (deserialization ignores unknown keys, so old installs stay compatible).
- Keep dependencies minimal and FOSS (no Google Play Services or trackers).

## Translations

Use `values/strings.xml` for English and `values-ru/strings.xml` for Russian. Keep the `name="..."` keys in sync. English is the fallback.

Universal symbols (`0.5×`, `◄` / `►`) don't need translating.

## Pull requests

1. Keep changes focused; describe *what* and *why*.
2. Make sure `./gradlew assembleDebug` passes and the app runs on a real (or emulated) Android TV.
3. For UI changes, attach a screenshot.
4. Add new user-facing strings to both `values/strings.xml` and `values-ru/strings.xml`.

<br>

---

<a id="russian"></a>

# Разработка Daemon TV

[English](#english) · [**Русский**](#russian)

## Локальная сборка

Нужны JDK 17, Android SDK с API 34 и Android Studio. Укажите путь к SDK в `local.properties` или через `ANDROID_HOME`.

```sh
./gradlew assembleDebug
```

APK для отладки находится в `app/build/outputs/apk/debug/` и называется `daemon-tv-<версия>-debug.apk`. Для тестирования производительности используйте вариант `release`. Параметр `-PlocalSign` подписывает локальную сборку отладочным ключом. Для публикации используйте ключ релиза.

## Подпись и публикация APK

1. В Android Studio откройте **Build → Generate Signed App Bundle or APK → APK** и выберите модуль `app`.
2. Нажмите **Choose existing** и выберите то же хранилище ключей и тот же **Key alias**, которыми подписана сборка, установленная на ТВ. Для новой установки можно создать ключ через **Create new**. Храните ключ и пароли вне репозитория.
3. Выберите вариант **release** и папку назначения. После сборки нажмите **Locate** в уведомлении Android Studio. APK будет называться `daemon-tv-<версия>-release.apk`.
4. Откройте [GitHub Releases](https://github.com/onehappydaemon/daemon-tv/releases) и выберите **Draft a new release**. Создайте тег по `versionName`, например `v1.0.1`, и укажите коммит, из которого собрали APK. Прикрепите подписанный APK и опубликуйте релиз как стабильный и последний.

Для проверки сначала установите на ТВ более раннюю версию с кнопкой **Настройки → Проверить обновления**. Обе версии подпишите одним ключом. У новой версии должен быть больший `versionCode`. Например, установите через ADB `1.0.0` с кодом `1`, а в GitHub опубликуйте `1.0.1` с кодом `2`. На ТВ запустите обновление, подтвердите установку и проверьте новую версию, настройки и избранное.

### Служба Home для Redmi

Команда `./gradlew :home-button:assembleDebug` собирает отдельный APK Daemon TV Home в `home-button/build/outputs/apk/debug/`. Для обновления через `adb install -r` используйте тот же ключ, которым подписана установленная служба. Когда служба специальных возможностей включена, Home на пульте открывает Daemon TV. Если Xiaomi принудительно завершает Daemon TV при включённом телевизоре, служба запускает его заново. Постоянное подключение ADB ей не требуется.

Чтобы предложить обновление службы через **Проверить обновления**, прикрепите подписанный APK к последнему стабильному релизу Daemon TV под именем `daemon-tv-home-<versionName>-release.apk`, например `daemon-tv-home-1.2.5-release.apk`. Увеличьте собственные `versionCode` и `versionName` службы и используйте ключ, которым подписана установленная версия. При публикации нового стабильного релиза прикладывайте актуальный APK службы. Обновление появится на телевизоре, где Daemon TV Home уже установлен. Проверка обновлений также принимает прежнее имя файла `daemon-tv-home-<versionName>.apk`.

Если Redmi удаляет службу из списка специальных возможностей при перезагрузке, можно включить восстановление при старте. Для этого через ADB выдайте пакету `com.onehappydaemon.tv.homebutton` разрешение `android.permission.WRITE_SECURE_SETTINGS` и один раз запустите компонент `com.onehappydaemon.tv.homebutton/com.onehappydaemon.tv.input.HomeSetupActivity`. Разрешение даёт доступ к записи защищённых системных настроек. Служба использует его, чтобы вернуть свою запись при загрузке и сохранить остальные записи. На время проверки оставьте доступным рабочий штатный экран Home.

Если на Redmi уже настроен сетевой ADB с авторизацией, передайте `--ez restore_adb true` при запуске компонента настройки Home, чтобы восстанавливать переключатель отладки Android при загрузке. Чтобы выключить восстановление, передайте `--ez restore_adb false`.

## Работа с кодом

Лаунчер написан на Kotlin с Jetpack Compose for TV. Все элементы интерфейса должны быть доступны с пульта через D-pad. Настройки хранятся в `LauncherConfig` через `ConfigStore`. Задавайте значения по умолчанию для новых полей, чтобы старые настройки продолжали открываться.

Английские строки находятся в `app/src/main/res/values/strings.xml`, русские в `app/src/main/res/values-ru/strings.xml`. Новые ключи добавляйте в оба файла.

Перед отправкой правок проверьте сборку и управление на телевизоре или эмуляторе. Для изменений интерфейса приложите снимок экрана. Код проекта распространяется под GPL-3.0.
