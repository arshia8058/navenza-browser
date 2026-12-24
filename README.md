# Navenza Browser

**Desktop power. Mobile calm.**

Navenza is an independent Android browser built with Kotlin, Jetpack Compose, and Mozilla GeckoView. Its purpose is to bring real WebExtension support, strong built-in tracking/ad protection, and a calm premium interface to Android phones, including low-RAM devices.

> Status: early development. Features are only described as complete after they build and pass the relevant test. See `docs/TESTING.md` for the current verification record.

## Why GeckoView?

Android WebView does not provide a public WebExtensions runtime. GeckoView does: it exposes extension installation, listing, enable/disable, uninstall, update, permission prompts, and private-browsing controls. The trade-off is a larger APK because the browser engine is bundled with the app. Navenza therefore ships ABI-specific APKs for direct downloads and an AAB for store distribution.

## Planned and in-progress capabilities

- Real WebExtension installation and management through GeckoView
- AMO-backed extension store filtered for Android compatibility
- Navenza Shield: Gecko tracking protection plus a built-in blocking WebExtension
- Multiple tabs, private tabs, session restoration, and Low RAM tab suspension
- History, bookmarks, downloads, site permissions, desktop mode, and search-engine choice
- Persian/RTL-aware interface design with an independent visual identity
- No account, no advertising SDK, and no remote browsing-history collection

## Build

Requirements:

- JDK 17
- Android SDK platform 36 and build-tools 36
- Internet access for Gradle/Maven dependencies

```bash
./gradlew testDebugUnitTest assembleDebug
```

Release builds require a signing keystore outside the repository:

```bash
NAVENZA_KEYSTORE=/path/to/release.keystore \
NAVENZA_KEYSTORE_PASSWORD=... \
NAVENZA_KEY_ALIAS=... \
NAVENZA_KEY_PASSWORD=... \
./gradlew assembleRelease bundleRelease
```

Never commit a keystore or signing password.

## Documentation

- Brand decision: `docs/BRAND.md`
- Engine research: `docs/RESEARCH.md`
- Architecture: `docs/ARCHITECTURE.md`
- Extension compatibility policy: `docs/EXTENSIONS.md`
- Testing record: `docs/TESTING.md`

## License

Navenza's original code is licensed under the MIT License. GeckoView and other third-party components remain under their own licenses. Filter lists downloaded at runtime remain under their publishers' licenses and are attributed in the app and documentation.

Navenza is not affiliated with or endorsed by Mozilla, Firefox, Google, or Chrome.
