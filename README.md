# Perch

Android desk-stand display for a phone: landscape, dark, readable from 1 m. Five full-screen
pages in a horizontal pager (Clock, Timer & alarms, Now playing, Claude usage, Photo frame);
settings open with a long-press.

## Modules

| Module | Contents |
|---|---|
| `:app` | `MainActivity`, `PerchApp`, pager, settings route, manifest permissions |
| `:core` | Theme, `PageScaffold`, `ClockTicker`, `SettingsRepository`, `SecretStore`, `AlarmsReader`, `PageVisibility`, `PerchLog` |
| `:feature-clock` | `ClockPage()` |
| `:feature-timer` | `TimerPage()` |
| `:feature-media` | `NowPlayingPage()` |
| `:feature-claude` | `ClaudeUsagePage()` |
| `:feature-photos` | `PhotoFramePage()` |

Feature modules depend only on `:core`. Dependency versions live in `gradle/libs.versions.toml`.

## Build

Requires JDK 21 and the Android SDK (platform `android-37.2`, build-tools 37.0.0). Point Gradle at the SDK
in `local.properties` (gitignored):

```
sdk.dir=/Users/<you>/Library/Android/sdk
```

Then:

```
./gradlew assembleDebug
./gradlew test
```

Fonts: Oswald and Inter (SIL Open Font License), bundled in `core/src/main/res/font`. Licence texts and
third-party notices ship in `app/src/main/assets/licenses/`. Perch itself is MIT (see `LICENSE`).

### Release signing

Release builds are never signed with the debug key. Put the upload keystore at
`~/.android-keys/perch-upload.jks` (or set `PERCH_STORE_FILE`) and add to `~/.gradle/gradle.properties`:

```
PERCH_STORE_PASSWORD=...
PERCH_KEY_ALIAS=...
PERCH_KEY_PASSWORD=...
```

Without a keystore, `assembleRelease` builds `app-release-unsigned.apk`. With a keystore but a missing
password, or with `-Pperch.requireSigning=true` (tag builds in CI), a release build fails and names
what is missing. Switching an installed phone from the debug key to the upload key needs an uninstall,
which wipes alarms, the Claude key and imported photos.

### Version

`PERCH_VERSION_NAME` (env or Gradle property) sets the version, default `3.0.0-dev`. versionCode is
`MAJOR*10000 + MINOR*100 + PATCH` unless `PERCH_VERSION_CODE` is set. CI takes it from the `vX.Y.Z` tag.

### Dependencies

Versions are pinned by `gradle.lockfile` in each module and checked against
`gradle/verification-metadata.xml`. After changing a dependency, run:

```
./gradlew assembleDebug assembleRelease test lint --write-locks --write-verification-metadata sha256
```

Lint warnings are errors; the existing ones are frozen in `app/lint-baseline.xml`.

Google Photos: Perch keeps downloaded copies of picked photos on the phone. This is meant for personal use: a published app would need to check it against the Google Photos API caching rules.
