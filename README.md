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

Fonts: Oswald and Inter (SIL Open Font License), bundled in `core/src/main/res/font`.

Google Photos: Perch keeps downloaded copies of picked photos on the phone. This is meant for personal use: a published app would need to check it against the Google Photos API caching rules.
