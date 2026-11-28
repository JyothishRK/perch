# Perch production readiness: status

## Decisions (owner, 2026-11-27)

- **D1 channel: GitHub sideload only.** No Google Play release, so no `play` flavor. PL1–PL6 are N/A
  (READ_MEDIA_IMAGES, the battery-exemption request and the Claude page stay).
- D2–D5, D6 and the licence were delegated to the recommendations:
  - D2 Claude page: kept (it only mattered for Play), plus a "Not affiliated with Anthropic" line.
  - D3 Google Photos copies: keep, disclose, encrypt at rest.
  - D4 exact alarms: USE_EXACT_ALARM (Play-only question; unchanged).
  - D5 crash reporting: local `ApplicationExitInfo` exit log in PerchLog (no Play vitals on sideload).
  - D6 privacy policy URL: blank for now. Still needed to publish the Google OAuth consent screen.
  - Licence: MIT.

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

## Phase 1: build and release infra (2026-11-28)

Gate `./gradlew clean assembleRelease test lint`: **BUILD SUCCESSFUL**. Tests unchanged (92, all pass);
lint clean against `app/lint-baseline.xml` (the 12 existing findings are frozen there).

- M1 **Fixed.** Release signs with the upload key from `~/.android-keys/perch-upload.jks`; without one it
  builds `app-release-unsigned.apk` (verified: `apksigner` reports no signature, so no debug cert).
  `-Pperch.requireSigning=true` fails with "Release signing is missing: PERCH_STORE_PASSWORD, ...".
- M6 **Fixed.** `aapt2 dump badging`: versionCode 30000, versionName 3.0.0-dev. Tags `vX.Y.Z` set both in CI.
- M12 **Fixed.** `LICENSE` (MIT), `assets/licenses/OFL.txt` and `THIRD_PARTY_NOTICES.txt` (both inside the
  APK; the About screen in Phase 2 D will show them). Alarm tone provenance: self-generated (531390c).
- R8: `proguard-rules.pro` keeps SourceFile/LineNumberTable; `mapping.txt` is produced (46 MB).
- Supply chain: wrapper `distributionSha256Sum`, `gradle.lockfile` per module, `gradle/verification-metadata.xml`
  (sha256; sources/javadoc trusted for Android Studio). Removed unused `androidx-webkit` and
  `hilt-android-testing`; kept `okhttp-mockwebserver` and `room-testing` for the M2 and T-20 tests.
- CI: `.github/workflows/ci.yml` runs test, lint, unsigned assembleRelease, gitleaks and OSV; on `v*` tags a
  `release` environment job builds the signed APK plus its SHA-256 as artifacts (no GitHub release is created).
- Skipped for GitHub-only (D1): product flavors, bundleRelease/AAB, Play manifest removals.

## Phase 2: fix batches (2026-11-28)

Five batches in separate local clones (A timer, B Claude, C photos, D core/shell: Opus; E media/clock:
Sonnet; C moved to Opus for the encryption work), merged into `release/prod-readiness` with no conflicts.
Gate `./gradlew clean assembleRelease test lint`: **BUILD SUCCESSFUL**, **135 unit tests** (was 92), 0 failures,
no new lint issues. Unsigned release APK 4.6 MB.

| ID | State | Where |
|---|---|---|
| M2 | Fixed | redirects off, 3xx = UNAVAILABLE; `RedirectTest` (MockWebServer) |
| M3 | Fixed | auto-stop armed before startForeground; `stopSelf()` if the retry fails |
| M4 | Fixed | each `finally` step isolated; "Phone storage is full" message; `isDiskFull` test |
| M5 | Fixed | claude cache corruption handler; handlers on Claude, ClockTicker and app scopes |
| M7 | Fixed | scope handlers; CookieManager/WebStorage guarded; prefs and permission checks on IO (timer, photos, Settings) |
| M8 | Fixed | `nextAt` dedupe (`FireDedupeTest`), snoozeUntil written before arming (`SnoozeOrderTest`), active ring persisted in DE prefs with "Missed alarm" after process death (`SavedRingTest`) |
| M9 | Fixed | logcat only when debuggable; URI paths redacted in the DE log; SecretStore v2 blobs with slot-name AAD and lossless migration of legacy blobs (`SecretStoreTest`) |
| M10 | Fixed | exact WebView hosts; Bearer token only to https `*.googleusercontent.com`; pickerUri only on `photos.google.com` |
| M11 | Partial | About & privacy section, Limited Use line before the picker. Privacy policy row hidden until D6 URL is set; policy and consent screen are owner TODOs |
| M13 | Fixed | ringing screen scrolls with Stop pinned; BigTime reads as one label (`SpokenTimeTest`) |
| D3 | Fixed | Google Photos copies AES-256-GCM (Keystore key, 256 KiB chunks), streaming Coil fetcher, in-place migration (`PhotoCryptoTest`) |
| D5 | Fixed | ApplicationExitInfo reasons logged once each (`ExitLogTest`) |
| Others | Fixed | `xsessionKey=` bug, S11 clipboard clear + password keyboard, "Not affiliated" lines, PL3-style notification disclosure, volume observer, RTL (transport, wheels), PF-01/02/03/04/12 recomposition and animation fixes, AX-05 gear in TalkBack tree |

Known leftovers: Compose has no `noPersonalizedLearning` flag (password keyboard type used instead); the
pasted magic link isn't cleared from the clipboard; N9 (second ring can release the new ring's wakelock,
low risk); `index.json` for Google Photos stays plaintext (ids, dates, filenames only).

## Phase 3, part 1: logic tests (2026-11-28)

T-01–T-03 (Robolectric: `AlarmSchedulerRescheduleTest`, `AlarmSchedulerFireTest`, `ReceiversTest`) and T-20
(`RoomMigrationTest`, v1→v3 and v2→v3 via raw SQL plus the real migrations): 33 new tests. Gate green,
**168 unit tests**, 0 failures. Still to do after Phase 2.5: T-21–T-24 Compose UI tests and the
baseline profile / Macrobenchmark (need the phone).

## Phase 2.5: usability (2026-11-28)

Audit in `REVIEW/prod/UX.md`; owner approved all Must items (UX1–UX7) and the UX9 rename on 2026-11-28.
All 17 UX items implemented in one batch and merged. Gate `clean assembleDebug assembleRelease test lint`:
**BUILD SUCCESSFUL, 188 unit tests**, 0 failures, no new lint issues. Includes onboarding + setup checklist,
gesture hint, What's new, Settings regroup with 12/24 h, Pages show/hide + idle return, editors clear of the
status bar, test sound + silent-alarm warning, photo remove with 8 s undo, plain error copy, "Claude sign-in
code", 48 dp rows, licences page, splash, monochrome icon, haptics.

Still open for the Phase 2.5 gate: after-screenshots on the phone (fresh-install walk is in Phase 4), and the
usability test with 2–3 people (owner; script at the end of UX.md).

## Phase 3, part 2: UI tests and performance setup (2026-11-28)

T-21 `RingingScreenTest`, T-22 `AlarmEditorSaveTest`, T-23/T-24 `PagerTest` run on the JVM under Robolectric.
`:baselineprofile` module (baseline profile generator + Macrobenchmark `coldStart` and `pagerSwipe`) compiles;
`androidx.profileinstaller` added to the app. Gate `clean assembleDebug assembleRelease test lint`: **BUILD
SUCCESSFUL, 197 unit tests**, 0 failures. Benchmark numbers against the qa.md targets still need a run on the
phone (`./gradlew :baselineprofile:connectedBenchmarkReleaseAndroidTest`).
