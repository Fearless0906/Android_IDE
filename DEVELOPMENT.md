# Development

## Phase 2 — Code editor

Status: implemented. On-device editing was still not verified on this VM; see Known limitations.

### Done

- Monaco language detection from the file name, with highlighting from the bundled language grammars
- Multiple editor tabs: open, switch, close, dirty markers, restore after process death
- Save, Save all, and optional auto-save
- Find and replace in the current file (match case, whole word, regex, replace one / all)
- Editor settings: font size, word wrap, line numbers, tab size, insert spaces, minimap, auto-save
- Closing a dirty tab asks to save, discard, or cancel
- Phase 1 project, explorer, draft, and conflict behaviour kept

### Not in Phase 2

Terminal, runtimes, live preview, Git, search across files, command palette. No placeholder controls for those.

### Verification on 26 Dec 2026 (Asia/Manila)

Host: Linux VM without `/dev/kvm`. Nested virtualization is off, so the emulator ran under TCG (`ANDROID_I_WANT_MY_TCG=yes`). Emulator 37.3.10, API 34 Google APIs x86_64, System WebView 113.0.5672.136.

| Check | Result |
| --- | --- |
| `./gradlew testDebugUnitTest :core:security:test :domain:test` | 48 tests, 0 failures |
| `./gradlew lintDebug` | 0 errors |
| `./gradlew :app:assembleDebug` | Passed |
| APK `targetSdkVersion` | 28 |
| Debug APK install | Passed, after package manager came up |
| Launch DevForge, open a file, type, save, tabs, find/replace, editor settings | Not verified |
| `:app:connectedDebugAndroidTest` and other instrumented tests | Not run: the guest never finished booting |
| Desktop Chrome load of the bundled editor page | Passed: Python/HTML highlighting, two models, find, replace, font size |

The API 34 guest never set `sys.boot_completed`. `system_server` was killed by Watchdog while granting default permissions, then restarted, and `am start` later failed with `Too early to start activity`. `screencap` showed a black 1080×2400 frame. The debug APK did install once Package Manager was briefly available.

Desktop Chrome 157 ran the same editor assets with a stubbed bridge. That checks the Monaco page, not the Android WebView, tabs UI, or file save path.

### Known limitations

- On-device editing, saving, tabs, find/replace, and editor settings were not exercised in the Android UI on this VM.
- Instrumented tests (`WorkspaceFlowTest`, filesystem, Room) were not run here.
- No real device and no tablet hardware were available.
- `targetSdk` 28 is intentional for later runtime execution. See ARCHITECTURE.md.

### Next phase

Phase 3: xterm.js, a real local shell, sessions, command execution, and process management.

## Phase 1 — Foundation

Status: implemented. On-device editing was not verified on the emulator used for that work.

### Done

- Android Studio / Gradle project, Kotlin, version catalog, `build-logic` convention plugins
- Modules listed in [ARCHITECTURE.md](ARCHITECTURE.md)
- Material 3 dark theme (default) and light theme
- Dashboard: recent projects, new project, open folder
- Create project in app storage or inside a picked device folder; empty and static-web templates
- Import a folder through the Storage Access Framework and edit it in place
- Project explorer: create file/folder, rename, copy, cut, paste, delete (with confirmation), refresh
- File read/write with path checks, atomic app-storage writes, SAF backup on failed writes
- Monaco 0.58.0 bundled in the APK, served offline, restricted message bridge
- Unsaved drafts, save-conflict detection, recovery of the project list after restart
- Settings: Dark, Light, Follow system
