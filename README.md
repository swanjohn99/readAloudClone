# Read Aloud (Android)

Sideloadable Android app. Select text anywhere → **Share** → **Read Aloud** → device TTS reads it.

## Install (sideload)

1. Copy `ReadAloud.apk` to your phone (or build it — see below).
2. Enable **Install unknown apps** for your file manager/browser.
3. Open the APK and install.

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
