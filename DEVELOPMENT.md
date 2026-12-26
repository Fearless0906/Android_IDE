# Development

## Phase 1 — Foundation

Status: implemented. On-device editing was not verified on the emulator used for this work; see Known limitations.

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

### Not in Phase 1

Terminal, runtimes, live preview, Git, search across files, editor tabs, find/replace, command palette. No placeholder controls for those.

### Verification on 26 Dec 2026 (Asia/Manila)

Host: Linux VM without `/dev/kvm`. Emulator: API 34, software TCG, Android Emulator 36.1.9, System WebView 113.0.5672.136.

| Check | Result |
| --- | --- |
| `./gradlew testDebugUnitTest :core:security:test :domain:test` | 39 tests, 0 failures |
| `:core:filesystem:connectedDebugAndroidTest` | 8 tests, 0 failures |
| `:data:connectedDebugAndroidTest` | 7 tests, 0 failures |
| `:app:connectedDebugAndroidTest` (`WorkspaceFlowTest`) | Failed: Monaco model never appeared within 180 s |
| `./gradlew lintDebug` | 0 errors |
| Debug APK install and launch | Passed |
| Create project, explorer create/rename/delete | Passed; files matched on disk |
| SAF import of `Documents/device-site` | Passed |
| Light theme, project list after force-stop | Passed |
| Open a file in Monaco, type, undo/redo, save | Not verified: WebView renderer crashed |

The renderer crash is in the emulator, not only in DevForge. A one-line HTML page in the system WebView shell died at the same `libwebviewchromium.so` check. Guest `phaddd` with the same source and destination register returns the wrong result under this TCG emulator (`3 7 10 14` instead of `3 7 3 7`). Emulator 37.3.10 and 36.1.9 both showed that. Desktop Chromium 113 ran the same editor page correctly.

### Known limitations

- Editing, saving, undo/redo, and draft restore through the on-device editor were not exercised on this emulator. Unit tests cover the editor view-model, including draft restore and save conflicts.
- No real device and no tablet hardware were available. The two-pane layout at 600 dp was not checked on a tablet.
- Android 8–10 devices and WebView versions older than the message-listener API were not tested. An API 30 image ships WebView 83, which cannot parse Monaco 0.58.
- `targetSdk` 28 is intentional for later runtime execution. See ARCHITECTURE.md.

### Next phase

Phase 2: editor tabs, find/replace, and editor settings, on top of the existing Monaco bridge.
