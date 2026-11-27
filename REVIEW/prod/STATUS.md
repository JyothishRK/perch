# Perch production readiness: status

## Phase 0 baseline (2026-11-27)

Branch `release/prod-readiness` from `main` @94f2f6f (PR #10 merged). Local only, not pushed.

`./gradlew clean assembleRelease test lint --continue`: **BUILD SUCCESSFUL** (1m 12s).

- Unit tests: **92**, 0 failures, 0 skipped. 0 instrumented, 0 UI.
- Lint: **11 warnings + 1 hint**, 0 errors.
  - app: SelectedPhotoAccess, DiscouragedApi
  - feature-media: InlinedApi ×2, UseKtx ×2
  - feature-photos: UseKtx ×3, AutoboxingStateCreation (hint)
  - feature-timer: MissingPermission, DiscouragedApi
- `app-release.apk`: **4.6 MB** (4,625,384 bytes), still signed with the debug key.
- Free disk on the Mac after the build: 3.7 GB.

## Re-verification against current code

| ID | State | Evidence |
|---|---|---|
| M1 | Still open | `app/build.gradle.kts:25` release uses `signingConfigs.getByName("debug")` |
| M2 | Still open | `ClaudeApi.kt:31` default OkHttp client (follows redirects), `:45` hand-set `Cookie` header |
| M3 | Still open | `RingService.kt:122-130` catch path retries `startForeground`, then `return`s with no auto-stop, no wakelock release, no `stopSelf()` on retry failure |
| M4 | Still open | `GooglePhotosRepository.kt:232-235` `writeIndex` / `refreshLibrary` / `prefs.edit` in `finally` are not wrapped |
| M5 | Partial | `SettingsRepository.kt:32` and `SecretStore.kt:46` have `ReplaceFileCorruptionHandler`. `ClaudeRepository.kt:39` `claude_usage_cache` has none, and its scope (`:59`) has no exception handler |
| M6 | Still open | `versionCode = 2`, `versionName = "2.0"` hardcoded; DB is v3 |
| M7 | Still open | `AlarmScheduler.kt:61`, `ClaudeRepository.kt:59` scopes without `CoroutineExceptionHandler`; `CookieManager`/`WebStorage` unguarded in `ClaudeViewModel.kt:50`, `ClaudeSettingsSection.kt:273,339-345`; prefs on main (`PhotoPrivacy.kt:15`) |
| M8 | Partial | Fires and re-arms are serialised by a `Mutex` (`AlarmScheduler.kt:64,147`), and `onSnoozeFired` isn't gated on `snoozeUntil` (`:155`), so a lost write still rings. Still open: no `nextAt` dedupe in `onAlarmFired`; active ring only in memory (no "Missed alarm" after process death mid-ring); `snooze()` arms before persisting (`:182-183`), so lost write + reboot drops the snooze |
| M9 | Partial | Fixed: SecretStore clears only on permanent failures (`SecretStore.kt:54-59`). Open: logcat in release (`PerchLog.kt:52`), log file in device-protected storage (`PerchApp.kt:12`), no AAD binding ciphertext to slot |
| M10 | Still open | `ClaudeSettingsSection.kt:355-359` suffix match on `anthropic.com` / `google.com`; photos `baseUrl` (`GooglePhotosRepository.kt:288`) gets the Bearer token with no host check; `pickerUri` opened unchecked (`:193`) |
| M11 | Still open (code part) | Settings About shows only Version (`SettingsScreen.kt:255-260`); no privacy link, no Limited Use line. Policy and consent screen are owner TODOs |
| M12 | Still open | No LICENSE, no OFL.txt (fonts in `core/src/main/res/font/`), no OSS notices, no tone provenance for `perch_alarm.wav` |
| M13 | Still open | `RingingActivity.kt:53` plain `Column`, no `verticalScroll`; `BigTime` (`ClockPage.kt:130`) renders per-character Boxes with no merged semantics |
| PL1 | Still open | `READ_MEDIA_IMAGES` in `app/src/main/AndroidManifest.xml:15` |
| PL2 | Still open | `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` at manifest `:19`; direct request in `Reliability.kt:53` |
| PL3 | Still open | `NowPlayingPage.kt:100` one-line ask, no "all notifications / never stored" disclosure, no Continue / Not now |
| PL4 | Still open | No product flavors; `:feature-claude` is a plain `implementation` in `app/build.gradle.kts:38` |
| PL5 | N/A for code | Play Console work, owner TODO |
| PL6 | N/A for code | Store listing, owner TODO |

Extra verified: `normalizeSessionKey` still accepts `xsessionKey=` (`ClaudeApi.kt:88`).

## TODO for the owner (outside the code)

- Create the upload keystore at `~/.android-keys/perch-upload.jks`, put PERCH_STORE_PASSWORD / PERCH_KEY_ALIAS / PERCH_KEY_PASSWORD in `~/.gradle/gradle.properties`, back up both.
- Register the new SHA-1s (upload key, Play app signing) on the GCP OAuth client; publish the consent screen to Production and complete verification.
- Write and host the privacy policy at the D6 URL.
- Play Console: Data safety, content rating, target audience, FSI and exact-alarm declarations, FGS video, closed test with 12+ testers for 14 days.
- Store listing: no StandBy, Apple, iPhone or Claude in title, icon or screenshots.
- Reminder: the first release-signed install forces an uninstall (wipes alarms, Claude key, imported photos).
