# SillyTavern Android
Open this folder in Android Studio with JDK 17, Android SDK 35 and Gradle 8.9.
This source-only project does not include a Gradle wrapper. Use a local Gradle 8.9 installation in Android Studio, or run `gradle wrapper --gradle-version 8.9` first.
Sync, then Build > Build APK(s), or run `gradle assembleDebug`. The APK is at app/build/outputs/apk/debug/app-debug.apk.
On first launch configure up to three HTTP(S) URLs. Swipe down with two fingers to switch, edit or reload. The last selected server is remembered. Enable battery percentage in Android system settings.
HTTP is allowed for local servers but is unencrypted; use HTTPS for remote access. Invalid TLS certificates are not bypassed. The app does not run a SillyTavern server itself.
Source has not been compiled or device-tested. WebView compatibility, file uploads, audio, gesture handling and keyboard insets should be tested on your device.

## Online build
Upload the contents of this folder to a GitHub repository, including .github/workflows/build.yml. Open Actions and run Build Android APK. Download the SillyTavern-APK artifact and extract app-debug.apk.
