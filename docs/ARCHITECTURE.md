# Navenza architecture

## Product boundary

Navenza is an Android browser shell around one shared `GeckoRuntime`. It is not a Firefox fork and does not copy Firefox UI. Gecko owns web rendering, networking, TLS, site storage, extension execution, and extension signature verification. Navenza owns product UI, tabs, local history/bookmarks/downloads, settings, extension management UI, the AMO-backed store, privacy controls, and low-memory policy.

## Modules

| Module | Responsibility |
| --- | --- |
| `app` | Compose UI, navigation, activity/intents, downloads UI, settings UI, dependency wiring |
| `common` | URL/search normalization, compatibility classification, shared models and pure logic |
| `browser-core` | Gecko runtime/session management, tab state, Room database, DataStore settings |
| `extensions` | Gecko extension controller wrapper, AMO API client, XPI/ZIP/CRX package inspection |
| `privacy` | Navenza Shield definitions, filter-list metadata, protection policy and statistics models |

This is intentionally smaller than a module per screen. Screens share state and would otherwise create circular dependencies. Feature boundaries are kept in packages inside `app`, while engine, extension, privacy, and pure logic boundaries are compile-time modules.

## Runtime ownership

- Exactly one `GeckoRuntime` is created for the process.
- Each live tab owns at most one `GeckoSession`.
- Only the selected tab is attached to the visible `GeckoView`.
- Inactive sessions are marked inactive. In Low RAM Mode, sessions beyond the live-session budget are closed after their `SessionState` is captured; selecting the tab recreates and restores it.
- Private tabs use private Gecko sessions and are never written to history or session restoration storage.
- Process death restoration stores only non-private tab metadata and URLs. Gecko session state is treated as an optimization, not as the only copy of a tab.

## Data ownership

Room stores:

- history entries;
- bookmarks;
- download records;
- site-permission decisions;
- non-private tab restoration metadata;
- Shield aggregate statistics and whitelist entries.

DataStore stores user settings. Extension state itself is owned by Gecko; Navenza does not maintain a second authoritative installed-extension database that can drift from Gecko.

Browsing history is not sent to a Navenza server. There is no Navenza account, analytics SDK, advertising SDK, or remote history sync in the initial architecture.

## Extension flow

1. The store queries AMO API v5 with `app=android`, the Gecko major version, and `type=extension`.
2. Navenza displays developer, version, summary, permissions/origins when AMO provides them, and a conservative compatibility status.
3. Installation passes the AMO XPI URL to `WebExtensionController.install`.
4. Gecko verifies the package/signature and calls Navenza's prompt delegate. The user sees the extension name, permissions, and origins and must approve.
5. Enable/disable/uninstall/update/private-browsing actions call Gecko directly and then refresh from `WebExtensionController.list`.

For a local file, Navenza first inspects the archive without extracting it to a predictable path:

- rejects path traversal, excessive entry counts, excessive uncompressed size, and missing root `manifest.json`;
- parses manifest version, name, version, permissions, host permissions, unsupported Android keys, and Gecko ID;
- rejects CRX as an installable package while explaining that a Firefox/AMO edition is required;
- accepts only XPI for permanent installation and lets Gecko perform signature verification;
- treats unsigned ZIP as unsupported for permanent installation rather than silently weakening Gecko's trust model.

## Navenza Shield flow

Shield has two real layers:

1. Gecko tracking protection/content blocking, configured by protection level.
2. A built-in WebExtension using blocking `webRequest` for network rules compiled from user-selected filter lists.

The built-in extension downloads selected lists from their publishers, parses supported network rules and exceptions, caches the compiled domain/URL rules in extension storage, applies the user's whitelist, and reports aggregate blocked counts to native code through the GeckoView message delegate. Cosmetic filtering is not claimed until it is implemented and tested separately.

Filter-list failures do not silently become fake protection: the UI shows the last successful update, rule count, and error state reported by Shield.

## Downloads

Direct HTTP(S) downloads use Navenza's resumable downloader with HTTP Range when the server supports it. Gecko external responses that arrive as a stream are saved directly; those cannot be resumed after interruption because the original response body cannot be recreated. The UI distinguishes resumable direct downloads from streamed responses.

Downloads are written through Android media/storage APIs where possible and are never executed automatically.

## Security rules

- TLS certificate errors are not bypassed by a global setting.
- Extension permissions are shown before install/update approval.
- Dangerous permissions such as native messaging, proxy, downloads, cookies, history, and broad host access are highlighted.
- Local package inspection is bounded to reduce zip-bomb risk.
- Site permissions default to prompt/deny according to type; camera/microphone/geolocation are not silently granted.
- Private tabs are excluded from history, restoration, and Shield per-site reporting.
- No secret, token, or signing key is stored in the repository. Release signing is supplied by CI secrets or a local keystore outside Git.

## Low RAM Mode

Low RAM Mode changes behavior, not just a label:

- live GeckoSession budget is reduced;
- inactive sessions are suspended sooner;
- tab thumbnails and non-essential animations are disabled;
- extension-store images are not loaded eagerly;
- history/bookmark lists remain lazy;
- `onTrimMemory` suspends inactive sessions before touching the active tab;
- the active tab is never closed merely because it is heavy.

The mode can be enabled manually and is suggested when Android reports a low-RAM device or a small memory class.
