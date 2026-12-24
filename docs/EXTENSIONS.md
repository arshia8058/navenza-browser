# Extension compatibility policy

## Status meanings

- **Compatible:** AMO marks the current version Android-compatible, Navenza's manifest inspection found no unsupported Android UI/API keys, and the extension has passed a recorded Navenza device test.
- **Partially Compatible:** AMO marks it Android-compatible or the package is a valid signed XPI, but it has not yet passed a Navenza device test, or it uses features with mobile presentation limits.
- **Unsupported:** No Android-compatible AMO version, a CRX/unsigned ZIP submitted for permanent installation, an invalid package, or a manifest requiring APIs GeckoView Android does not provide.

An AMO Android badge alone is not presented as a Navenza test result.

## Initial candidates

These are candidates for device testing, not compatibility claims:

| Extension | Initial status | Reason |
| --- | --- | --- |
| uBlock Origin | Partially Compatible | AMO Android listing exists; Navenza runtime test pending |
| Dark Reader | Partially Compatible | AMO Android listing exists; Navenza runtime test pending |
| Tampermonkey | Partially Compatible | Desktop/userscript behavior needs Android-specific testing |
| Bitwarden | Partially Compatible | AMO Android listing exists; autofill/popup behavior needs testing |
| Privacy Badger | Partially Compatible | AMO Android listing exists; Navenza runtime test pending |
| Download managers | Partially Compatible | Depends on `downloads` delegate behavior and Android storage |
| Cookie managers | Partially Compatible | Depends on `cookies` API and permission presentation |

No row moves to Compatible without a dated test record naming the Navenza version, GeckoView version, extension version, Android version, and the actions tested.

## Known Android limits

Desktop-only or restricted features include sidebar actions, custom new-tab/home overrides, omnibox providers, keyboard commands, context-menu extensions, and DevTools panels. Extensions depending on those features may install but lose part of their UI, or may be unsupported if the feature is essential.

Chrome Web Store CRX files are not installed directly. Navenza explains the limitation and directs the user to the developer's Firefox/AMO edition. Repacking a CRX does not create a Mozilla signature or translate Chrome-only APIs.
