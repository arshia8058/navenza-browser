# Testing record

A capability is not complete because code exists. It is complete only when the relevant build, unit test, instrumentation test, or device test has actually run and the result is recorded here.

## Current record

| Date | Check | Result |
| --- | --- | --- |
| 2026-12-24 | Brand candidate web/GitHub collision check | Completed for 15 candidates; preliminary only, not trademark clearance |
| 2026-12-24 | GeckoView/WebView research | Completed from official Mozilla/Android documentation |
| 2026-12-24 | Local Gradle run in the development VM | Blocked: Gradle daemon (8.13 and 9.6.0, JDK 17/21) starts but dies on client connection (`Could not receive a message from the daemon`), even for an empty project. Build verification therefore runs in GitHub Actions. |
| 2026-12-24 | Gradle unit tests (`:common`, `:extensions`) | Passed in GitHub Actions Build #6 |
| 2026-12-24 | Debug APK build (`:app:assembleDebug`, ABI splits + universal) | Passed in GitHub Actions Build #6; artifact `navenza-debug-apks` (663,935,413 bytes for all APKs combined) |
| Pending | APK installation and first launch | Not run yet |
| Pending | HTTPS page load | Not run yet |
| Pending | Extension install/enable/disable/uninstall | Not run yet |
| Pending | Navenza Shield network blocking | Not run yet |
| Pending | RAM measurements | Not measured yet |

## Required release checks

- Open HTTP and HTTPS sites; verify TLS errors are not silently bypassed.
- Create, switch, suspend, restore, and close normal and private tabs.
- Restore non-private tabs after process death.
- Install an AMO Android extension, approve/deny permissions, enable/disable it, restart the app, update it, and uninstall it.
- Reject CRX, unsigned ZIP, corrupt XPI, zip-bomb-like archives, and packages without a root manifest.
- Verify Shield blocks a known ad/tracker request and that whitelist/disable behavior works.
- Download a direct file, pause/resume when Range is supported, cancel, and open the completed file.
- Verify camera/microphone/geolocation prompts and stored site decisions.
- Measure RAM for cold start, one tab, multiple tabs, extensions, heavy pages, and Low RAM Mode.
- Test RTL layout, small screens, dark mode, TalkBack labels, and large font scaling.
