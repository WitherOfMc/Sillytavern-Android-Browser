# SillyBrowse

A lightweight, private Android client for your self-hosted [SillyTavern](https://github.com/SillyTavern/SillyTavern) server. SillyBrowse wraps the web UI in a purpose-built WebView with server profiles, gesture navigation, background operation, file transfer support and display controls.

> **Note:** SillyBrowse is a client only. It does not run, bundle or modify a SillyTavern server.

**Version:** 1.7 · **Min SDK:** 23 (Android 6.0) · **Target SDK:** 35

---

## Features

- **Server profiles** – store up to five named HTTP(S) servers and switch between them instantly. The last server and (optionally) the last opened page are remembered.
- **Background mode** – optional setting that keeps the app running while minimized, so generation and streaming are not interrupted.
- **Gesture navigation** – open the side panel with a two-finger swipe right and close it with a swipe left. The panel can follow your finger like a carousel and settle open or closed on release (flicks are supported). Both behaviors are optional, sensitivity is adjustable, and pull-to-refresh is available.
- **Downloads and uploads** – file picker support for uploads; downloads (including `blob:` files up to 32 MiB) are saved through the system file picker.
- **Display controls** – text scaling (75–150%), screen orientation lock, keep screen awake, show or hide status and navigation bars, hide scrollbars, desktop mode.
- **Browser controls** – block media autoplay, enable or disable JavaScript dialogs, restore last opened page, clear cache.
- **Backup and restore** – export and import settings and server profiles as JSON. Login cookies are never included.
- **Error recovery** – a friendly error screen with Retry, Switch server and Open server home actions.

## Requirements

| Tool | Version |
|------|---------|
| Android Studio | Recent stable release |
| JDK | 17 |
| Android SDK | 35 |
| Gradle | 8.9 |

## Building

This is a source-only project and does not include a Gradle wrapper.

### Android Studio

1. Open the project folder in Android Studio.
2. Make sure the project uses JDK 17 and a local Gradle 8.9 installation.
3. Sync the project.
4. Choose **Build > Build APK(s)**.

### Command line

```bash
gradle wrapper --gradle-version 8.9   # once, to generate the wrapper
./gradlew assembleDebug
```

The APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

### Online build (GitHub Actions)

1. Upload the contents of this folder to a GitHub repository, including `.github/workflows/build.yml`.
2. Open the **Actions** tab and run **Build Android APK**.
3. Download the **SillyTavern-APK** artifact and extract `app-debug.apk`.

## Getting started

1. Install and launch the app.
2. Enter the URL of at least one server, for example `http://192.168.1.10:8000`.
3. Swipe right with two fingers (or press Back on the first page) to open the side panel, where you can switch servers, edit URLs, reload and change settings.

### Gesture settings

Under **Gestures** in the side panel:

| Setting | Default | Effect |
|---------|---------|--------|
| Two-finger swipe to open panel | On | The panel opens only with a two-finger swipe. When off, a single-finger swipe from the left area opens it. |
| Carousel-style panel | On | The panel tracks your finger live and snaps open or closed when you release. When off, it opens or closes instantly once the swipe threshold is reached. |
| Smart pinch detection | On | Tells a swipe from a pinch by comparing how the two fingers move. A pinch (fingers moving apart, together or in opposite directions) never opens the panel, so pinch-zoom keeps working. |
| Two-finger swipe from left area only | Off | The two-finger swipe must start in the left part of the screen, so gestures elsewhere are left to the page. The size of the area follows swipe sensitivity. |
| Swipe sensitivity | Normal (50%) | Five levels: Very very low (10%), Very low (20%), Low (35%), Normal (50%) and High (75%). The percentage is the share of the screen width where a single-finger or edge-only swipe may start; lower levels also require a longer, more deliberate swipe. |

Closing the panel works with one or two fingers, or by tapping outside it.

## Background mode

Enable **Background > Keep running in background** in the side panel. When you leave the app it will:

- Start a foreground service with a persistent, low-priority notification.
- Keep the WebView's JavaScript and timers active.
- Hold a CPU wake lock and Wi-Fi lock so connections survive with the screen off.

The service stops as soon as you return to the app or close it.

**Tips**

- On Android 13 and later, allow notifications when prompted. The service still runs without them, but the notification is hidden.
- Some manufacturers (Xiaomi, Samsung, Huawei, OnePlus and others) aggressively kill background apps. Use **Battery optimization settings** in the panel to exempt SillyBrowse.
- Background mode increases battery use. Turn it off when you do not need it.

## Required manifest entries

```xml
<uses-permission android:name="android.permission.INTERNET" />
<uses-permission android:name="android.permission.FOREGROUND_SERVICE" />
<uses-permission android:name="android.permission.FOREGROUND_SERVICE_SPECIAL_USE" />
<uses-permission android:name="android.permission.POST_NOTIFICATIONS" />
<uses-permission android:name="android.permission.WAKE_LOCK" />

<service
    android:name=".BackgroundService"
    android:exported="false"
    android:foregroundServiceType="specialUse">
    <property
        android:name="android.app.PROPERTY_SPECIAL_USE_FGS_SUBTYPE"
        android:value="Keeps the web client connected while the app is in the background" />
</service>
```

## Security and privacy

- Plain HTTP is allowed so you can reach local servers, but traffic is **unencrypted**. Use HTTPS for any remote access.
- Invalid or untrusted TLS certificates are **not** bypassed; the connection is refused.
- Mixed content is blocked and local file access is disabled.
- Only `http` and `https` links are opened inside the app.
- Blob downloads are only accepted from the selected server's origin.
- No analytics or tracking. Settings are stored locally on the device.

## Known limitations

- The source has not been compiled or tested on a physical device. Please verify WebView compatibility, file uploads, audio, gesture handling, keyboard insets and background behavior on your own device.
- Blob downloads are limited to 32 MiB.
- Background reliability depends on the device manufacturer's battery management.
- To show battery percentage, enable it in Android system settings.

## Project structure

| File | Purpose |
|------|---------|
| `MainActivity.java` | WebView, side panel, settings, gestures, downloads and backups |
| `BackgroundService.java` | Foreground service used by background mode |
| `AndroidManifest.xml` | Permissions, activity and service declarations |
| `build.gradle` | Module configuration and dependencies |
