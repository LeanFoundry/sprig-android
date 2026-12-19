# Sprig for Android

A small web browser for Android built on [GeckoView](https://mozilla.github.io/geckoview/), the Firefox engine, and Mozilla's [Android Components](https://github.com/mozilla-mobile/firefox-android).

Website: <https://leanfoundry.github.io/sprig-android/>

## Features

- Tabs and private tabs, restored on start, with history, bookmarks, find in page and downloads.
- One-row toolbar at the bottom or top that hides on scroll and returns on a tap, a swipe up from the bottom edge, or a scroll up.
- Full screen in landscape or portrait, a zoom level selector, and a force zoom setting for sites that block pinch zoom.
- Firefox extensions from addons.mozilla.org, a custom AMO collection, or any `.xpi` file, with popups and up to two pinned toolbar buttons.
- Opens HTML files from file managers and from apps that share them, such as WhatsApp.
- Hands app-only links (`intent:`, `msteams:` and similar) to their app after asking.
- Strips tracking parameters (`utm_` and similar) from copied and shared links.
- No crash reporting and no analytics in the app's own code.

## Install

Sprig needs Android 8.0 or later on a 64-bit ARM (arm64-v8a) device.

1. Download `sprig-vX.Y.Z-arm64-v8a.apk` from [Releases](../../releases/latest).
2. Open the file on the phone and allow installs from that source when Android asks.

Updates install over the previous version as long as both are signed with the release key. Its SHA-256 certificate fingerprint is:

```
54:DB:AE:FA:D1:C3:4A:6C:34:25:20:AC:86:40:BF:4D:57:2F:1E:32:AA:5F:83:77:FC:23:C2:00:CE:66:F3:C1
```

To check a download: `apksigner verify --print-certs sprig-vX.Y.Z-arm64-v8a.apk`, and compare the file hash with `SHA256SUMS` from the same release.

## Build

Requirements: JDK 21, and the Android SDK with platform `android-37.2` and build-tools `37.0.0`.

```sh
./gradlew :app:assembleDebug                          # x86_64, for the emulator
./gradlew :app:assembleDebug -PdebugAbi=arm64-v8a     # for a phone
./gradlew :app:testDebugUnitTest
./gradlew :app:assembleRelease                        # arm64-v8a, unsigned without a key
```

Debug builds install next to a release as `app.sprig.browser.debug`.

### Release signing

A release build is signed when it finds a key, from either source:

- `keystore/keystore.properties` (gitignored) with `storeFile`, `storePassword`, `keyAlias` and `keyPassword`;
- environment variables `SPRIG_KEYSTORE`, `SPRIG_KEYSTORE_PASSWORD`, `SPRIG_KEY_ALIAS` and `SPRIG_KEY_PASSWORD`.

Never commit a keystore or its passwords.

### Engine updates

`scripts/update-gecko.sh` moves Android Components, and with it GeckoView, to the newest stable release, then builds and runs the unit tests. `--check` only reports the current and newest versions.

## Releases

Pushing a tag `vX.Y.Z` runs [`.github/workflows/release.yml`](.github/workflows/release.yml). It runs the unit tests, builds the signed APK with version code `X*10000 + Y*100 + Z`, and publishes it with `SHA256SUMS` as a GitHub release.

The workflow reads these repository secrets:

| Secret | Value |
| --- | --- |
| `SPRIG_KEYSTORE_BASE64` | the release keystore, base64-encoded |
| `SPRIG_KEYSTORE_PASSWORD` | keystore password |
| `SPRIG_KEY_ALIAS` | key alias |
| `SPRIG_KEY_PASSWORD` | key password |

## License

[Mozilla Public License 2.0](LICENSE). GeckoView and Android Components are also MPL-2.0.
