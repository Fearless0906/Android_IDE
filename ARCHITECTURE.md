# Architecture

DevForge IDE is a multi-module Android app. UI, domain rules, and storage stay separate so later phases (terminal, runtimes, preview, Git) can add modules without rewriting Phase 1.

## Modules

| Module | Role |
| --- | --- |
| `app` | Application, `MainActivity`, navigation, Hilt entry |
| `core:common` | Dispatcher qualifiers, file-operation errors |
| `core:security` | File-name rules and `RelativePath` (no `..`, no absolute paths) |
| `core:filesystem` | `ProjectStorage` for app-private files and SAF trees |
| `core:database` | Room metadata: projects and open editor tabs |
| `core:preferences` | DataStore theme and editor settings |
| `core:designsystem` | Material 3 theme, name and confirm dialogs |
| `domain` | Models, repository interfaces, use cases (pure JVM) |
| `data` | Repository implementations |
| `feature:dashboard` | Project list, import folder, delete / remove |
| `feature:projects` | Create project (template and location) |
| `feature:explorer` | File tree and file operations |
| `feature:editor` | Workspace, tabs, Monaco WebView, find/replace, Kotlin–JS bridge |
| `feature:settings` | Theme, editor settings, and about |

`core:permissions`, `runtime/*`, and `services/*` are not in this phase. Phase 1 requests no runtime permissions: device folders come from the Storage Access Framework, and the editor is bundled.

Convention plugins live in `build-logic`. SDK levels live in one place, `gradle/libs.versions.toml`:

- `compileSdk` 37 (minor 2)
- `minSdk` 26
- `targetSdk` 28

Change `targetSdk` there; `app/build.gradle.kts` reads it from the catalog.

## UI

One activity hosts Compose navigation: Dashboard, Create project, Workspace, Settings. ViewModels hold screen state. The workspace shows the explorer beside the editor at 600 dp and wider, and in a drawer on narrower screens. The editor WebView is moved between those layouts so rotation does not recreate it. `MainActivity` handles configuration changes for the same reason.

The default theme is dark. Colors follow the product palette (`#111318`, `#191D24`, `#202630`, `#4F8CFF`, `#35C98B`, `#F4B942`, `#F06464`, `#F4F6FA`, `#9BA5B4`). Light mode darkens the accent so text contrast stays readable.

## Projects and files

A project is either:

- **App storage** — a folder under `filesDir/projects`. Deleted only after the user confirms.
- **Device folder** — a SAF tree the user picked, or a subfolder DevForge created inside a picked tree. Removing an imported folder drops it from the list and leaves the files. Deleting a folder DevForge created asks first. An imported folder itself is never deleted.

`ProjectStorage` is the only file API the rest of the app uses:

- `LocalProjectStorage` writes through a temp file and an atomic rename, refuses symlink escapes, and deletes without following links.
- `SafProjectStorage` uses `DocumentsContract`. A failed write restores the previous content from a backup under `filesDir/backups`.

Paths are `RelativePath` values. Create, copy, and move refuse to overwrite. Names are validated before they touch storage.

The database stores project metadata and the open editor tabs, including which tab is active. File contents stay on disk. Unsaved edits are drafted under `filesDir/drafts` so they survive process death. Saving checks a SHA-256 of the bytes that were opened; if the file changed on disk, the editor asks before overwriting. On resume it rechecks every open tab. Only UTF-8 text up to 2 MB can be opened. A UTF-8 BOM is preserved.

Cloud backup is off. Device-to-device transfer is left at the platform default so projects and the project list move together.

## Editor

Monaco 0.58.0 is downloaded at build time, verified by SHA-512, and packed into the APK under `assets/editor/monaco`. The page is served by `WebViewAssetLoader` at `https://appassets.androidplatform.net`. Every other request is refused. File and content access are off. A Content-Security-Policy limits the page to its own scripts, styles, fonts, and blob workers.

The only bridge is `WebViewCompat.addWebMessageListener`, restricted to that origin. Messages are a closed set: ready, opened, change, save, flushed, findResult, findShortcut, error from the page; sync, theme, options, undo, redo, save, flush, find, replace from the app. The page has no filesystem or process API.

Each open tab is a Monaco model. `sync` creates missing models, drops closed ones, and activates the current tab without resetting text the user is editing. Language comes from the file name through Monaco's language map, so highlighting follows the grammar for that language. Find and replace run against the active model only.

Editor settings live in DataStore and are applied with `options`: font size, word wrap, line numbers, tab size, insert spaces, and minimap (`auto` turns the minimap on at 900 px and wider). Auto-save writes dirty tabs after a short pause.

If the WebView renderer dies, the workspace offers Restart editor. If the installed WebView is too old for the message listener, the workspace says so instead of opening a blank editor.

## Security (Phase 1)

- Paths cannot leave the project root.
- App-private files are not exposed through the WebView.
- The JS bridge carries editor operations only.
- Destructive actions (delete file, delete folder, delete app project) ask first.
- Imported folders are never deleted by the app.
- The app requests no storage permission; SAF grants are persisted and released when unused.

Process execution, shell quoting, credential storage, and the warning before running an untrusted project belong to later phases. PRoot is not a security sandbox; that will be stated in the UI when execution exists.

## targetSdk 28 and direct APK distribution

Distribution is a direct APK only. There is no Google Play listing.

Android 10 and later refuse `execve()` of files in the app home directory when the app targets API 29 or higher ([behavior change](https://developer.android.com/about/versions/10/behavior-changes-10#execute-permission)). Phases 3 and 4 need to run downloaded runtimes (a shell, Python, Node.js) from app storage, the same constraint Termux documents for its `targetSdk` 28 builds. `compileSdk` stays current so the app can use current APIs; `targetSdk` selects the compatibility behavior.

`targetSdk` 28 is still installable: Android 14 requires target 23+, Android 15 and later require 24+. The API 34 emulator used for this work reports `ro.build.version.min_supported_target_sdk=28`. That floor can rise.

### Trade-offs of staying on 28

- **Scoped storage.** Target 28 keeps legacy external-storage behavior, so a later phase can use a real filesystem path as a process working directory. SAF URIs cannot be a shell `cwd`. The app still uses SAF for folders the user picks, and requests no broad storage permission in Phase 1.
- **Play.** Google Play's target-API rule does not apply. Lint check `ExpiredTargetSdkVersion` is disabled in `app/build.gradle.kts` with that reason.
- **OEM installs.** Some vendor builds have blocked low `targetSdk` installs. A Samsung One UI 9 beta (Android 17) compatibility change blocked Termux at target 28 until it was turned off in developer options ([termux-app#5297](https://github.com/termux/termux-app/issues/5297)).
- **What targetSdk does not change.** The Android 12+ phantom process killer can still kill child processes. Downloaded native binaries must be 16 KB-page aligned on 16 KB devices. Those apply in Phases 3 and 4 either way.

### If targetSdk later moves to 29+

Downloaded executables in app storage would stop running. Options, none of which Phase 1 implements:

1. Ship runtime binaries as `jniLibs` so they are extracted to `nativeLibraryDir`, which remains executable. Updates then require an app update, and optional runtime downloads no longer work as plain files.
2. Run downloaded binaries through the system linker (`/system/bin/linker64`), the approach the Play build of Termux uses. This depends on undocumented loader behavior and can break across OS releases.
3. Keep execution inside a separately installed, higher-privilege helper. That is a different product shape.

Raising `targetSdk` without one of those would block Phase 3 (terminal) and Phase 4 (Python, Node.js) on Android 10+.

### Developer verification

Android developer verification is live for participating stores in Brazil, Indonesia, Singapore, and Thailand since 30 September 2026, and expands globally from January 2027 to certified Android 8+ devices, including sideloaded APKs ([announcement](https://developer.android.google.cn/blog/posts/android-developer-verification-2027), [user help](https://support.google.com/android/answer/17065026)). The Philippines is in that global expansion. Unregistered apps can still be installed through an advanced flow in settings, or over ADB. A limited-distribution developer account covers up to 50 authorized devices; full distribution uses a one-time registration. Direct APK users will hit this independently of `targetSdk`.

## Why these modules are absent

Phase 2 still does not execute code, so there is no process service, foreground service, or `INTERNET` permission. Adding empty modules or disabled toolbar buttons would violate the rule against placeholder features.
