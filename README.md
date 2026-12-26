# DevForge IDE

DevForge IDE is a standalone Android code editor. Phase 2 (version 0.1.0) covers project management, a file explorer, and an offline Monaco editor with syntax highlighting, tabs, save, find/replace, and editor settings. Later phases add a terminal, local runtimes, live preview, and Git.

- Package: `com.devforge.ide`
- Minimum Android: 8.0 (API 26)
- Target SDK: 28 (direct APK; see [ARCHITECTURE.md](ARCHITECTURE.md))
- Distribution: direct APK (not Google Play)

## Requirements

- JDK 17 or newer
- Android SDK with platform `android-37.2` and build-tools `37.0.0`
- An Android 8.0+ device or emulator with a current Android System WebView (the editor uses `WebViewCompat.addWebMessageListener`)

Set `sdk.dir` in `local.properties`, or set `ANDROID_HOME`.

## Build

```bash
./gradlew :app:assembleDebug
```

The debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

The first build downloads the Monaco editor tarball from the npm registry, checks its SHA-512 integrity, and packs it into the APK. After that the editor works offline.

## Install

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

## Tests

Unit tests (JVM):

```bash
./gradlew testDebugUnitTest :core:security:test :domain:test
```

Instrumented tests need a connected device or emulator:

```bash
./gradlew connectedDebugAndroidTest
```

`connectedDebugAndroidTest` uninstalls the app when it finishes.

## Lint

```bash
./gradlew lintDebug
```

## Project layout

See [ARCHITECTURE.md](ARCHITECTURE.md) for the module map, storage model, editor bridge, and the `targetSdk` decision. See [DEVELOPMENT.md](DEVELOPMENT.md) for progress.
