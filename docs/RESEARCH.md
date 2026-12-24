# Engine and platform research

Research date: 2026-12-24 (Asia/Tehran)

## Decision

Navenza uses **Mozilla GeckoView stable 162.0.20261218144139**, Kotlin, Jetpack Compose, Room, and DataStore. The minimum Android version is **API 26 (Android 8.0)**, matching GeckoView's documented minimum.

GeckoView is selected because real WebExtension execution is the product's first priority. Android WebView is lighter because the engine is supplied by the device, but it does not provide a public WebExtensions runtime or extension installation/management APIs. Building a safe, compatible extension engine on top of WebView would require recreating large parts of a browser engine, including isolated extension contexts, content scripts, `webRequest`, permissions, storage, update/signature handling, and process isolation. That is not a credible shortcut.

Chromium was also considered. A full Chromium fork can support extensions in some configurations, but it is not a small embeddable Android library comparable to GeckoView; it would turn Navenza into a maintained browser-engine fork with a much larger build, patch, and security-update burden. It is therefore not the right first architecture for this project.

## Verified platform facts

- GeckoView exposes `WebExtensionController` with install, list, enable, disable, uninstall, update, built-in extension, private-browsing allowance, and install/update prompt APIs.
- GeckoView is self-contained and bundled with the app, so the tested engine is the shipped engine. The trade-off is a substantially larger APK than a WebView shell.
- Mozilla documents Android 8.0/API 26 as the minimum for GeckoView/Fenix/Focus and 2 GB RAM as the minimum device class. Navenza's Low RAM Mode therefore optimizes session and UI behavior; it does not pretend Gecko itself has WebView-sized memory use.
- Firefox for Android supports a subset of desktop WebExtension APIs. Unsupported or restricted areas include `chrome_url_overrides`, `chrome_settings_overrides`, `commands`, `omnibox`, `menus`, `sidebarAction`, and DevTools extension APIs. Browser/page action popups have mobile presentation constraints.
- AMO marks Android compatibility through `browser_specific_settings.gecko_android`. The public AMO API v5 can filter by `app=android`, application version, type, category, and search query.
- A signed XPI is the installable Firefox package. A Chrome CRX is not an XPI with a different extension: its signing identity and trust chain are different, and Chrome-specific APIs/manifest keys do not become Firefox-compatible by repacking.
- EasyList/EasyPrivacy are dual-licensed GPL-3.0/CC BY-SA 3.0; uBlock and AdGuard filter lists are GPL-3.0. Navenza does not bundle those lists in the APK. Navenza Shield downloads selected lists from their publishers at runtime, keeps attribution in the app/docs, and compiles only the network-rule subset it can enforce honestly.

## Pinned toolchain

| Component | Pinned version | Reason |
| --- | --- | --- |
| GeckoView | `162.0.20261218144139` | Latest stable found in Mozilla Maven on research date |
| Android Gradle Plugin | `9.5.3` | Current stable line found on research date |
| Gradle | `9.6.0` | Minimum/default line for AGP 9.5 |
| Kotlin / Compose compiler | `2.5.0` | Current stable on research date |
| Compose BOM | `2026.12.00` | Current stable BOM on research date |
| Room | `2.8.5` | Current stable Room 2 line; avoids adopting Room3 RC |
| DataStore | `1.3.0` | Current stable on research date |
| compileSdk / targetSdk | `37` | Required by current Compose/GeckoView generation |
| minSdk | `26` | Android 8.0 and GeckoView minimum |
| JDK | `17` | AGP requirement |

Dependency versions are pinned in `gradle/libs.versions.toml`. A version is not described as compatible until the project builds and the relevant runtime behavior is tested.

## Size and memory expectations

No APK size or RAM number is claimed in this document before a build/device measurement exists. GeckoView includes native libraries for each ABI. Release packaging therefore uses ABI splits for direct APK distribution and an AAB for store distribution. A universal APK is a convenience artifact, not the recommended download for low-storage phones.

RAM will be measured on a real device or emulator for: cold start, one tab, multiple tabs, one extension, multiple extensions, a heavy page, and Low RAM Mode. Emulator numbers will be labeled as emulator numbers and will not be presented as physical-device results.

## Sources

- GeckoView overview: https://mozilla.github.io/geckoview/
- GeckoView WebExtensionController API: https://mozilla.github.io/geckoview/javadoc/mozilla-central/org/mozilla/geckoview/WebExtensionController.html
- Mozilla GeckoView requirements: https://wiki.mozilla.org/Mobile/GeckoView
- Firefox Android extension differences: https://www.extensionworkshop.com/documentation/develop/differences-between-desktop-and-android-extensions/
- Firefox Android compatibility: https://www.extensionworkshop.com/documentation/publish/version-compatibility/
- AMO API: https://mozilla.github.io/addons-server/topics/api/addons
- Android Gradle Plugin compatibility: https://developer.android.com/build/releases/about-agp
- Compose setup: https://developer.android.com/develop/ui/compose/setup-compose-dependencies-and-compiler
- Filter-list licenses: https://github.com/gorhill/uBlock/wiki/Filter-list-licenses
