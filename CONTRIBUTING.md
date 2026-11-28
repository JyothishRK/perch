# Contributing to Perch

Thanks for helping. Bug reports, ideas and pull requests are all welcome.

## Reporting a bug or asking for a feature

Open an [issue](https://github.com/JyothishRK/perch/issues/new/choose) and pick the bug or feature template.
For bugs, the phone model, Android version and Perch version matter most, since alarms and background behaviour
differ a lot between manufacturers. Settings > Logs in Perch lets you share a diagnostic log (it holds no secrets).

Please report security problems privately, as described in [SECURITY.md](SECURITY.md), not in a public issue.

## Sending a change

1. Fork the repo and create a branch from `main`.
2. Keep the change focused. If it's large or changes how Perch looks, open an issue first so we can agree on it.
3. Run `./gradlew test lint` and make sure both pass. Add a test for new logic.
4. Open a pull request and fill in the template. CI runs the tests, lint and a release build.

Perch's look is fixed on purpose: black background, blue Oswald numerals (`#7FADF2`), white Inter text and one orange
accent (`#FF9F0A`). New UI should use the tokens in `core/src/main/java/com/perch/core/ui/Theme.kt`.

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
| `:baselineprofile` | Baseline-profile generator and Macrobenchmarks (need a device) |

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

### Performance: baseline profile and benchmarks

The UI tests (`RingingScreenTest`, `AlarmEditorSaveTest`, `PagerTest`) run on the JVM under Robolectric as part
of `./gradlew test`. The profile and the benchmarks need a phone (USB debugging or wireless adb) and are not
part of `test`. `./gradlew :baselineprofile:assemble` only checks that they compile.

```
./gradlew :app:generateBaselineProfile                          # writes app/src/release/generated/baselineProfiles
./gradlew :baselineprofile:connectedBenchmarkReleaseAndroidTest # cold start + pager swipe (StartupTimingMetric, FrameTimingMetric)
```

The profile is generated on the `nonMinifiedRelease` variant and the benchmarks run on `benchmarkRelease`: both are
created by the baselineprofile plugin, both are signed with the debug key and never with the release key, and
neither touches `assembleRelease` (which still builds unsigned when no keystore exists). Commit the generated
profile; `androidx.profileinstaller` in `:app` installs it on first run. Compare the benchmark output with the
targets in `REVIEW/prod/audit/qa.md`.

### Release signing

Release builds are never signed with the debug key. Put the upload keystore at
`~/.android-keys/perch-upload.jks` (or set `PERCH_STORE_FILE`) and add to `~/.gradle/gradle.properties`:

```
PERCH_STORE_PASSWORD=...
PERCH_KEY_ALIAS=...
PERCH_KEY_PASSWORD=...
```

Without a keystore, `assembleRelease` builds unsigned APKs (`app-full-release-unsigned.apk` and `app-lite-release-unsigned.apk`; Lite has no notification listener, see README > Install). With a keystore but a missing
password, or with `-Pperch.requireSigning=true` (tag builds in CI), a release build fails and names
what is missing. Switching an installed phone from the debug key to the upload key needs an uninstall,
which wipes alarms, the Claude key and imported photos.

### Version

`PERCH_VERSION_NAME` (env or Gradle property) sets the version, default `3.0.1-dev`. versionCode is
`MAJOR*10000 + MINOR*100 + PATCH` unless `PERCH_VERSION_CODE` is set. CI takes it from the `vX.Y.Z` tag.

### Dependencies

Versions are pinned by `gradle.lockfile` in each module and checked against
`gradle/verification-metadata.xml`. After changing a dependency, run:

```
./gradlew assembleDebug assembleRelease test lint --write-locks --write-verification-metadata sha256
```

Lint warnings are errors; the existing ones are frozen in `app/lint-baseline.xml`.

Google Photos: Perch keeps downloaded copies of picked photos on the phone. This is meant for personal use: a published app would need to check it against the Google Photos API caching rules.
