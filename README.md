# Lite Launcher

An ultra-lightweight (**~460 KB** R8-minified release APK), **100% offline**, Apple TV–inspired Android 13+ home-screen launcher designed for the **AYN Thor** dual-screen handheld's compact **3.92-inch bottom AMOLED display** (`1080×1240`), with responsive compatibility for standard Android displays.

---

## Highlights

- **Lightweight & Offline First**: Pure Kotlin + Native Android Views (`androidx.core` + `RecyclerView` only). Zero Jetpack Compose, zero third-party GIF/JSON libraries, zero network access, and zero Accessibility Services.
- **Secondary-Screen Native Layout**:
  - Slim single-row top header with clock, battery, and up to 7 customizable quick buttons (**Notifications** with unread dot, **Quick Settings**, **Wi-Fi**, **Bluetooth**, **Android Settings**, **App Drawer**, and **Launcher Settings**).
  - Pinned frosted-glass **Favorites** band (`Top` or `Bottom`, 1-tap direct apps) plus `0..N` scrollable custom rows (`Top-Down` or `Bottom-Up` alignment).
  - Fixed 5-column uniform 1:1 squircle icon grid with true squircle `AdaptiveIconDrawable` rendering and smooth 60fps focus elevation.
  - Blank-slate first launch with inline trailing `+` squircle tiles and `+ Add Row` pill (togglable in Settings).
- **Row Folders (Custom Rows)**:
  - Create folders from any custom row's `+` context menu (`X` / Long-press → **Add Folder**).
  - **2×2 frosted squircle preview** tile on Home and a centered **3×3 frosted Folder Popup** holding up to **9 apps**.
  - **Multi-select App Picker** with live `X/9` counter, numbered slot badges (`1..9`), greyed-out locked already-placed apps (strict global uniqueness across Favorites, rows, and folders), and an unsaved-selection confirmation on Back/Cancel.
  - Inline 3×3 **`Move`** reordering (controls the top-4 Home preview icons), **`Move to Row…`**, `Rename`, and non-empty delete confirmation.
- **Local Bottom-Screen Panels**:
  - **Quick Settings Dialog**: Stays strictly on the bottom screen so top-screen gameplay is never disrupted (Brightness, Auto-Brightness, Volume, Mute, Wi-Fi, Bluetooth, DND, Device Settings).
  - **Notifications Dialog**: Powered by `LiteNotificationListener` (active only while resumed) with same-display open, single dismiss, and Clear All.
- **Dual-Screen App Launching**: Launch apps on the current screen or route them directly to the alternate/top screen from Home, Folder, or App Drawer options.
- **Built-in Animated Wallpaper & Configurable Ambient Glow**:
  - Native Android `ImageDecoder` + `AnimatedImageDrawable` support for static images and animated GIFs (auto-paused in background) with adjustable readability scrim (`0%–85%`).
  - Configurable **Ambient Glow**: `Off` (default), `Fixed Color` (9 curated AMOLED swatches), or `Dynamic (App Icon)` with an intensity slider (`10%–100%`).
- **Full Controller + Touch Parity**: Every screen, row, folder, and dialog works seamlessly with both handheld gamepad controls and touch.

---

## Installation

**Requirements**: Android 13+ (API 33+).

1. Download the latest `lite-launcher.YYYY.MM.<build>.apk` from **Releases**.
2. Sideload on your handheld (or via `adb install -r lite-launcher.YYYY.MM.<build>.apk`).
3. *(Optional)* Grant **Notification Access** and **Modify System Settings** when prompted if you want live notifications and brightness control in the local bottom-screen panels.

---

## Permissions & Privacy

Lite Launcher is **100% offline** — no analytics, no telemetry, no `INTERNET` permission, no `REQUEST_DELETE_PACKAGES`, and no Accessibility Service.

| Permission | Required? | Purpose |
| --- | --- | --- |
| `QUERY_ALL_PACKAGES` | Yes | List and launch installed apps |
| `WRITE_SETTINGS` | Optional | Brightness slider & Auto-Brightness in local Quick Settings |
| `Notification Access` | Optional | Display & dismiss notifications in the local Notifications panel |

---

## Controls

| Action | Gamepad | Touch |
| --- | --- | --- |
| Navigate grid, folders & header | D-pad / Left Stick | Tap / Scroll |
| Launch app / Open folder / Activate | Short press `A` | Tap |
| Context options (Top Screen, Move, Remove, App Info, Add Folder) | `X`, `Menu`, or Long-press `A` | Long-press |
| Multi-select folder picker | `A` Toggle · `X` Done · `B` Back | Tap · `Add (N)` · `Cancel` |
| Back / Close dialog | `B` | Back / Close |

---

## Building from Source

### Prerequisites
- **JDK 17**
- **Gradle 8.4+**
- **Android SDK (API 33 / 34)** with `ANDROID_HOME` (or `sdk.dir` in `local.properties`)

### Build & Test
```bash
gradle testDebugUnitTest assembleRelease --no-daemon
```
- **Release APK**: `app/build/outputs/apk/release/lite-launcher.<YYYY.MM.build>.apk`
- **Debug APK** (`gradle assembleDebug`): `app/build/outputs/apk/debug/lite-launcher.<YYYY.MM.build>-debug.apk`
- Runs all 6 JVM unit test suites (`ConfigStoreTest`, `DisplayRouterTest`, `FocusNavigatorTest`, `HomeGridModelTest`, `QuickSettingsMathTest`, `NotificationMapperTest`).

### Deploy via ADB
```bash
adb connect <DEVICE_IP>:<PORT>
adb install -r app/build/outputs/apk/release/lite-launcher.2026.12.1.apk
```

---

## Project Structure

```text
lite-launcher/
├── app/
│   └── src/
│       ├── main/java/com/litelauncher/
│       │   ├── model/     # AppEntry, HomeRow (RowItem.App/Folder), LauncherConfig, FocusState, NotificationItem, QuickSettingsState
│       │   ├── core/      # HomeGridModel, FocusNavigator, DisplayRouter, QuickSettingsMath, NotificationMapper
│       │   ├── data/      # ConfigStore (atomic JSON), AppRepository, IconCache (<= 16 MB LRU)
│       │   ├── system/    # WallpaperLoader, QuickSettingsController, LiteNotificationListener
│       │   └── ui/        # MainActivity, TopBarView, HomeRowsView, ButtonHintBar, FolderDialog, AppDrawerDialog, SettingsDialog, QuickSettingsDialog, NotificationsDialog, AppOptionsDialog
│       └── test/java/com/litelauncher/
│                          # 6 JVM unit test suites
└── version.properties     # CalVer version source (YYYY.MM.<build>)
```

---

## License

Licensed under the [MIT License](LICENSE).
