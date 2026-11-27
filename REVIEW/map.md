# Perch: app map (Phase 0)

The review template was written for Flutter. Perch is native Android, so the mapping is:
- Flutter → Kotlin + Jetpack Compose
- `flutter analyze` → Android lint
- `flutter test` → JVM unit tests
- Spotify SDK → system media sessions read through notification access (works with any player)
- Library API → Google Photos Picker API

## Stack
- **Language and UI:** Kotlin, Jetpack Compose, Material 3 (dark scheme, StandBy palette).
- **Architecture:** single activity, Hilt DI, MVVM with StateFlow.
- **Modules:** `:app`, `:core`, and five `:feature-*` modules.
- **Fonts:** Oswald (numerals) and Inter (text), both bundled under the OFL licence. There are no Apple fonts or assets.
- **SDKs:** minSdk 29, compile/target 37.2/37. Release builds use R8 and are signed with the debug key for personal sideloading.
- **Run:**
  - Build and test: `./gradlew assembleRelease test lint`
  - Install: `adb install -r app/build/outputs/apk/release/app-release.apk`
- **Test device:** realme RMX3381, Android 13, 2400x1080 at 408 dpi (about 941x423 dp landscape), over wireless adb.

## Baseline (main @ 98319a7)
- **Unit tests:** 58 pass, 0 fail.
- **Lint:** 0 errors and 14 warnings: app 4, feature-media 3, feature-photos 3, feature-timer 4.

## Shell (`:app`, `:core`)
- **Code:**
  - `MainActivity.kt` handles immersive mode, keep-screen-on while plugged in, night dimming (brightness and red palette, re-checked each minute), and rescheduling alarms on a user launch.
  - `Shell.kt` holds the `HorizontalPager` over `Page.entries`, the page dots, a long-press anywhere to open Settings, the faint corner gear (hidden on the Clock page), the burn-in walk of ±4 px per minute, and `SettingsScreen`, which replaces the pager when open.
  - `PerchApp.kt` sets up `PerchLog` in device-protected storage.
- **Core:**
  - `Theme.kt` holds the StandBy palette and its red night variant.
  - `PageScaffold` draws the corner clock and sets the default text colour.
  - `ClockTicker` emits once a minute.
  - `SettingsRepository` stores settings in DataStore.
  - `SecretStore` encrypts with AES-GCM using a Keystore key.
  - `PerchLog` is a ring buffer plus a file and logcat, with redaction.
  - `AlarmSound.kt` holds the shared ringtone picker.
- **Manifest:** `sensorLandscape`, `allowBackup` false, and data-extraction rules excluding all domains.
- **State:** `PageVisibility` (current page) and `lastPage`, which is saved and restored.

## 1. Clock (`:feature-clock`)
- `ClockPage` shows huge HH:mm (24 h), auto-sized to the available width with fixed digit slots.
- On the right: the day (blue) and date, the settings gear, and the next alarm with time left (from `AlarmsReader`).
- `ClockViewModel` combines `ClockTicker.now` with `nextAlarm`.
- There is a single clock face; the template's "styles/faces" doesn't apply.

## 2+3. Timer & alarms (`:feature-timer`, one page)
- **UI:**
  - `TimerPage` has the ring and circle buttons with presets, and the alarm list (row tap edits, long-press offers delete).
  - `AlarmEditor.kt` holds the full-screen Dialog editors (wheels, repeat, sound, snooze).
  - `Wheel.kt` is the looping picker.
- **Data:**
  - `Data.kt`: Room v2 (alarms, timer row) in device-protected storage, with migration 1→2 adding `snooze`.
  - `Time.kt`: next occurrence, repeat masks, 12/24 h helpers.
- **Scheduling:** `AlarmScheduler` uses `setAlarmClock()` for alarms, the timer and snooze.
- **Receivers:**
  - `AlarmReceiver` handles fires.
  - `SystemEventsReceiver` reschedules on BOOT/LOCKED_BOOT, TIME_SET, TZ, package update and the exact-alarm permission change. It is direct-boot aware.
- **Ringing:**
  - `RingService` is a `systemExempted` foreground service. It plays a looping `USAGE_ALARM` player with vibration and a wakelock, auto-stops after 10 minutes, and falls back to an insistent notification.
  - `RingingActivity` is full screen, shows over the lock screen, and has Stop and Snooze.
- **Permissions:** POST_NOTIFICATIONS (at runtime), USE_EXACT_ALARM, USE_FULL_SCREEN_INTENT (granted by the user on 14+), and FOREGROUND_SERVICE_SYSTEM_EXEMPTED.
- **On the phone:** an alarm fired on time (11:37 PM) with sound and the ringing screen.

## 4. Now playing (`:feature-media`)
- `PerchNotificationListener` is empty; its only job is to grant access to `MediaSessionManager.getActiveSessions`.
- `NowPlayingViewModel` picks the session that is playing, or else the most recent one. It handles metadata and playback callbacks, transport controls, and STREAM_MUSIC volume, and remembers the last app.
- `NowPlayingPage` shows the art, title (dominant), artist, album, source app, progress, controls and volume.
- Empty states: notification access needed (with restricted-settings help on 13+), and "Nothing playing".
- The manifest's `<queries>` entry gives visibility of launcher apps.
- No Spotify SDK is used; anything that publishes a media session works.

## 5. Claude usage (`:feature-claude`)
- **Data source:** claude.ai's undocumented `/api/organizations` and `/api/organizations/{id}/usage`, called with the user's `sessionKey` cookie.
- **Connect paths:**
  - Paste the session key. This is first and is the path for Google accounts.
  - Email-link login in a WebView, or pasting the link from the email.
  - The Google sign-in page shows a banner pointing to the paste path.
- **Storage:** the key is kept only in `SecretStore`, and cookies, storage and cache are wiped on every exit from the login dialog.
- **Polling:** only while page 4 is visible and the app is started; every 5 minutes, with backoff and a 1-minute floor.
- **States:** connect, reconnect (401/403), unavailable, and stale after more than 15 minutes. "Updated X ago" is shown.
- **Kill switch:** the `claudeEnabled` setting.

## 6. Photo frame (`:feature-photos`)
- **Sources:**
  - Google Photos through the Picker API, using the `photospicker.mediaitems.readonly` scope via the Identity Services `AuthorizationClient`.
  - Fallback: a local folder (MediaStore `Pictures/Perch`, or a folder picked through SAF).
- **Import:** each picked photo is downloaded at up to 2048 px into `filesDir/gphotos` with a JSON index. The import can be stopped, and a partial import is kept.
- **Frame:** rotates every 10 s to 10 min with shuffle and a cross-fade. Swipe vertically for next/previous; tap toggles the caption ("date · N years ago"). The clock pill is always shown.
- **Google Cloud:** project perch-515917 in Testing mode, with the owner as test user and an Android client (package and SHA-1).

## Platform behaviour
- **Background:** only alarms and the timer run in the background (AlarmManager plus receivers). Polling and the clock run only in the foreground.
- **Battery:** the Settings screen offers the battery-optimisation exemption. realme/ColorOS may still restrict the app.
- **Screen:** stays on only while plugged in. Night brightness is set to 0.05.
