# Read Aloud (Android)

Sideloadable Android app. Select text anywhere → **Share** → **Read Aloud** → device TTS reads it.

## Install (sideload)

1. On your Android phone, open the [latest sideload APK release](https://github.com/swanjohn99/readAloudClone/releases/tag/sideload) in GitHub or your browser. Under **Assets**, download **ReadAloud.apk**. (The `ReadAloud.apk` file in the repository root is an older, manually added copy and is not automatically updated.)
2. Enable **Install unknown apps** for your file manager/browser.
3. Open the APK and install.

**Direct download:** [ReadAloud.apk](https://github.com/swanjohn99/readAloudClone/releases/download/sideload/ReadAloud.apk) (requires access to this private repository). If the GitHub app does not download the file, open the release page in your mobile browser and tap the APK under Assets.

The APK is a development/debug build intended only for sideloading. GitHub Actions updates the same release asset whenever `master` changes; you can also rebuild from **Actions → Build Android APK → Run workflow**. Installing a newer APK over the previous build should keep app data as long as the cached debug signing key remains available. If that key is lost, Android will require uninstalling the previous build before installing the new APK.

## Use

1. Select text in any app (browser, notes, etc.).
2. Tap **Share**.
3. Choose **Read Aloud**.
4. Playback starts automatically via Android **TextToSpeech**.
5. Use **Play** / **Pause** in the app to replay or pause.

Also works from the text-selection overflow menu (**Read aloud** / **Process text**) where supported.

## Build from source

Requirements: JDK 17+, Android SDK (API 35).

```bash
cd android
# Set sdk.dir in local.properties, e.g.:
# echo "sdk.dir=$HOME/Android/Sdk" >> local.properties
./gradlew assembleDebug
```

APK: `android/app/build/outputs/apk/debug/app-debug.apk`

On **ARM64 Linux** hosts, Android build tools are x86_64 — export before building:

```bash
export QEMU_LD_PREFIX=/usr/x86_64-linux-gnu
./gradlew assembleDebug
```

## Project layout

- `android/app/src/main/kotlin/.../ReadAloudActivity.kt` — share intent + TTS
- `android/app/src/main/AndroidManifest.xml` — `ACTION_SEND` and `ACTION_PROCESS_TEXT` for `text/plain`
