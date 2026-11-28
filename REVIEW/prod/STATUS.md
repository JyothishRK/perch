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

## Phase 4: independent verification (static)

Done on 2026-11-28 by an agent that wrote none of this code, against `release/prod-readiness` @2a38ae4. No device,
no adb. Every item below was re-read in the final code, not taken from the notes above.

### Build, tests, lint

`./gradlew --no-build-cache --max-workers=2 clean assembleDebug assembleRelease test lint :baselineprofile:assemble --continue`:
**BUILD SUCCESSFUL** (2m 37s).

- Unit tests: **197**, 0 failures, 0 errors, 0 skipped (JUnit XML in all 7 modules, `testDebugUnitTest`).
- Lint: "no new issues (and 8 errors and 1 hint filtered by baseline lint-baseline.xml)". `warningsAsErrors`
  and `checkDependencies` are on. Compiler: 3 deprecation warnings for the old `Slider` overload only.
- `:baselineprofile:assemble` builds `benchmarkRelease` and `nonMinifiedRelease` APKs. No benchmark numbers
  (needs the phone).
- `-Pperch.requireSigning=true :app:assembleRelease` fails at `:app:preReleaseBuild` with "Release signing is
  missing: PERCH_STORE_PASSWORD, PERCH_KEY_ALIAS, PERCH_KEY_PASSWORD, a keystore at ~/.android-keys/perch-upload.jks".
  That is the clear failure we want. A dry run (`-m`) does not trip it, because the check is a `doFirst`.

### Scanners

- **gitleaks 8.30.1** `detect --source . --log-opts=--all`: 157 commits, ~2.3 MB, **no leaks found**.
- **OSV: not run.** osv-scanner isn't installed, and free disk was 0.9–1.3 GB, under the 1.5 GB bar for
  `brew install`. CI (`.github/workflows/ci.yml`) runs it. Run it there, or locally once space is freed.

### Release APK (`app-release-unsigned.apk`, 4,669,532 bytes)

- `apksigner verify --print-certs`: "DOES NOT VERIFY / Missing META-INF/MANIFEST.MF". It is unsigned as
  designed, so it carries no debug cert. It can't be installed until the upload key exists.
- `aapt2 dump badging`: `versionCode='30000' versionName='3.0.0-dev'`, targetSdk 37, no `debuggable` line
  (so false).
- `aapt2 dump permissions`: INTERNET, POST_NOTIFICATIONS, USE_EXACT_ALARM, SCHEDULE_EXACT_ALARM (max 32),
  USE_FULL_SCREEN_INTENT, RECEIVE_BOOT_COMPLETED, READ_MEDIA_IMAGES, READ_EXTERNAL_STORAGE (max 32), WAKE_LOCK,
  VIBRATE, REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, FOREGROUND_SERVICE, FOREGROUND_SERVICE_SYSTEM_EXEMPTED and the
  androidx DYNAMIC_RECEIVER_NOT_EXPORTED one. That is as expected for sideload (PL1/PL2 are N/A).
- Exported components in the merged manifest: MainActivity, SystemEventsReceiver, the notification listener
  (BIND_NOTIFICATION_LISTENER_SERVICE), the GMS revocation service (its own permission) and ProfileInstallReceiver
  (DUMP). There are no unexpected ones.
- `mapping.txt` exists (47 MB).

### Per item, against the final code

| ID | State | Evidence |
|---|---|---|
| M1 | Fixed | `app/build.gradle.kts:24-35,49-62`: signing comes only from the upload keystore; no debug fallback; a missing config fails `preReleaseBuild` |
| M2 | Fixed | `ClaudeApi.kt:73-77` turns redirects off; `:30-32,44` fix the base at `https://claude.ai` (path segments only). This is the only place the cookie is sent. The WebView reads it only for claude.ai (`ClaudeSettingsSection.kt:369,383-395`) |
| M3 | Fixed | `RingService.kt:133-137`: auto-stop is armed before `startForeground`. `:154-158`: `stopSelf()` if the retry fails. `:148`: the fallback releases the wakelock |
| M4 | Fixed | `GooglePhotosRepository.kt:283-296`: each `finally` step runs in its own `runCatching` under NonCancellable. `:353-372`: ENOSPC is mapped to STORAGE_FULL |
| M5 | Fixed | Corruption handlers on all three DataStores (`ClaudeRepository.kt:43-45`, `SettingsRepository.kt:41-43`, `SecretStore.kt:43-46`). Claude scope handler at `ClaudeRepository.kt:66-68` |
| M6 | Fixed | `app/build.gradle.kts:13-20`: 30000 / 3.0.0-dev locally, from the tag in CI |
| M7 | Partial | Fixed: RingService, Claude, ClockTicker, PerchApp and TimerViewModel (`:39`) handlers; WebView calls guarded (`ClaudeSettingsSection.kt:375-388`, `ClaudeViewModel.kt:51-53`); permission checks on IO (`TimerPage.kt:128`, `SettingsScreen.kt:430`, `Onboarding.kt:234-241`, `AlarmEditor.kt:242`). Still open: the `GooglePhotosRepository` scope has no handler (`:81`; today every launched body catches); main-thread prefs reads in constructors (`NowPlayingViewModel.kt:76,82`, `GooglePhotosRepository.kt:93,96`); `hasNotificationAccess` in a resume effect on main (`SettingsScreen.kt:260`); and see B1 below |
| M8 | Fixed | Dedupe: `AlarmScheduler.kt:159-167` with `Time.kt:90-91`. Snooze write before arm, armed even if the write fails: `AlarmScheduler.kt:34-38,196`. Saved ring in DE prefs and "Missed alarm": `RingService.kt:297-312`, `AlarmScheduler.kt:153-156`, `Receivers.kt:22` |
| M9 | Fixed | Logcat only when debuggable (`PerchApp.kt:19-20`, `PerchLog.kt:59`). URI paths are redacted in the DE file (`PerchLog.kt:79,84`). v2 blobs carry slot-name AAD (`SecretStore.kt:72-89`). The clear-on-failure rule has a residual hole, see B2 |
| M10 | Fixed | Exact WebView hosts (`ClaudeSettingsSection.kt:401-412`). Bearer token only to https `*.googleusercontent.com` (`GooglePhotosIndex.kt:107-110`, `GooglePhotosRepository.kt:346`). pickerUri only `https://photos.google.com` (`GooglePhotosIndex.kt:113-116`, `GooglePhotosRepository.kt:449`). A pasted login link may still be any claude.ai/anthropic.com subdomain (`:398,432`), which is Anthropic-owned, so acceptable |
| M11 | Partial | "About & privacy" (`SettingsScreen.kt:370`) and the Limited Use line (`PhotoSettingsSection.kt:172-175`) are in. Still open (owner): the D6 URL, the hosted policy, and the OAuth consent screen in Production |
| M12 | Fixed | `LICENSE` (MIT), `app/src/main/assets/licenses/OFL.txt` and `THIRD_PARTY_NOTICES.txt`; tone provenance at `THIRD_PARTY_NOTICES.txt:22` |
| M13 | Fixed | `RingingActivity.kt:80-121`: the column scrolls, the buttons are pinned and share the width. `ClockPage.kt:133`: `clearAndSetSemantics` gives one `spokenTime` label |
| D3 | Fixed, with a caveat | The download encrypts as it streams; no plaintext `.part` (`GooglePhotosRepository.kt:352-369`). The in-place migration is crash-safe (.part, fsync, rename; `:130-135`; stale .part removed at `:110`). The Coil fetcher decrypts as a stream (`PhotoImages.kt:38-45`). I checked Coil 3.6.3 bytecode: nothing in coil-core calls `ImageSource.file()`, so no plaintext temp file, and DISK-source results skip the disk cache. Caveat: B3 |
| D5 | Fixed | `ExitLog.kt` runs from `PerchApp.kt:21-22` on IO with a handler |
| Should, security | Mostly fixed | Fixed: `xsessionKey=` (`ClaudeApi.kt:98-108`); clipboard cleared after the key paste (`ClaudeSettingsSection.kt:150`); password keyboard with no autocorrect on the key and link fields (`:204,273`); old SAF grant released (`PhotoViewModel.kt:58`); WebView wiped on open, close and capture (`:235-242,358`). Open: S8, `SystemEventsReceiver` still doesn't check the action (`Receivers.kt:49-58`); S6, no wipe of the WebView cookie store at startup; the magic link isn't cleared from the clipboard; N9, a second ring can release the new ring's wakelock (`RingService.kt:129,164-169`); N13, `setLastPage` runs unguarded in a LaunchedEffect (`Shell.kt:176`, `SettingsRepository.kt:80-82`) |
| UX1 | Fixed (code) | `Onboarding.kt:91`, checklist `:225-250`, re-opened from `SettingsScreen.kt:134` |
| UX2 | Fixed (code) | `GestureHint` (`Onboarding.kt:95`), gated by `ShellLogic.kt:96` |
| UX3 | Fixed (code) | `EditorScaffold` hides the system bars and pads for `safeDrawing` (`AlarmEditor.kt:89-110`), used by the alarm editor (`:145`) and Custom timer (`:272`) |
| UX4 | Fixed (code) | Undo for a removed photo (`PhotoFramePage.kt:151`, `UndoWindow.kt`). Pill/gear clearance needs a look on the phone |
| UX5 | Fixed (code) | Plain error copy (`GooglePhotosRepository.kt:415-420`, LOW_SPACE / STORAGE_FULL messages). Exception class names only go to the log (`ClaudeSettingsSection.kt:388`) |
| UX6 | Fixed (code) | Test sound (`AlarmEditor.kt:233-248`, `SoundPreview.kt:20-39`); silent-alarm warning (`AlarmEditor.kt:241-252`, `SoundPreview.kt:43`) |
| UX7 | Fixed (code) | Display, Alarms & reliability, ..., About & privacy groups (`SettingsScreen.kt:126,133,370`); 12/24 h at `:209-212` |

Checked and found sound on the regression hunt:
- **Dedupe.** A real fire always has `nextAt <= now`. AlarmManager is never early, and `nextOccurrence` is
  strictly after now (`Time.kt:19`), so only an already-advanced row is skipped. The one hole: a wall-clock step
  of more than 60 s backwards between delivery and `onAlarmFired` skips the ring. The TIME_SET reschedule then
  re-arms it for the same time, so it rings at the "new" 7:00.
- **Snooze.** `onSnoozeFired` isn't gated on `snoozeUntil`. `recordThenArm` arms even when the write fails or
  the call is cancelled.
- **The fire path.** A DB failure in the receiver rings anyway (`Receivers.kt:33-37`). `reportLostRing` and
  `notifyMissed` catch everything. `takeLostRing` never reports a ring that is live in this process (`RingService.kt:310`).
- **SecretStore migration.** Legacy blobs were `android.util.Base64.NO_WRAP` (commit 2785a27), which the
  MIME decoder reads. ':' can't occur in Base64, so v1 and v2 can't be confused. `migrate` replaces only the blob it
  read, and a failed migration keeps the legacy blob.
- **The Claude cookie.** No path sends it to a non-claude.ai host.

### Bugs found

| # | Severity | Where | Problem | Fix |
|---|---|---|---|---|
| B1 | **Medium** (can kill an alarm on a near-full disk) | `core/.../log/PerchLog.kt:66-69` (also `:32-33` and `:53`) | `io.execute { target.appendText(...) }` has no try/catch. On a full disk (ENOSPC), the IOException escapes a raw executor thread. Android's default handler then kills the process, for any log line. The ring path logs (`AlarmScheduler.kt:236` on every re-arm, `Receivers.kt:35,41`), so a fire can kill Perch after the alarm was already consumed. The disk-full handling in Photos also logs (`GooglePhotosRepository.kt:293`), and that log crashes the app. This was N10 in audit/reliability.md, never fixed; it blocks the "near-full disk" device scenario. | Wrap each runnable body in `runCatching { ... }` (append and trim, init's `readLines`, clear's `delete`). Add a JVM test that points the log at a read-only or missing directory and checks that no exception escapes. |
| B2 | Low (needless sign-out) | `core/.../secret/SecretStore.kt:57-58` | `InvalidKeyException` and `UnrecoverableKeyException` count as permanent, so the Claude key is deleted. Android Keystore reports many non-permanent `cipher.init` failures as a generic `InvalidKeyException("Keystore operation failed")`. A transient Keystore error therefore still wipes a valid key (A14 is only partly closed). The AAD change itself loses no legacy secret. | Delete only on `AEADBadTagException`, `KeyPermanentlyInvalidatedException` and a malformed blob. For a generic `InvalidKeyException` or `UnrecoverableKeyException`, keep the blob, unless `KeyStore.containsAlias(ALIAS)` is false or the failure repeats in a later process. |
| B3 | Low–Medium (photo data loss, recoverable by re-import) | `feature-photos/.../PhotoCrypto.kt:160-162`, `GooglePhotosRepository.kt:139-142` | `isKeyLost` treats any `InvalidKeyException` in the cause chain as a lost key. `secureCopies` then runs `dir.deleteRecursively()` and deletes the Keystore key. One transient Keystore failure at startup wipes every downloaded photo. That includes plaintext copies from before the encryption, which would have been readable without the key. | Decide "key lost" only from the key-check file: an `AEADBadTagException` decrypting `KEY_CHECK`, or a missing alias. Treat other Keystore exceptions as transient: log them and retry next start. Never delete files that aren't encrypted yet. |
| B4 | Low | `Shell.kt:176` | `settings.setLastPage(it)` runs unguarded in a LaunchedEffect. A DataStore write failure (disk full) crashes on a page swipe (N13). | `runCatching` it and log. |

N9 (wakelock on a second ring) and S8 (unchecked receiver action) remain as known Low items.

### Left for the device pass (and the owner)

- The owner creates the upload keystore. Then: a signed `assembleRelease`, `apksigner verify --print-certs`
  (must show the upload cert), the GCP SHA-1 registration, and the reminder that the first release-signed install
  forces an uninstall (it wipes alarms, the Claude key and imported photos).
- The device matrix (audit/reliability.md §3) and the 40-step script (audit/qa.md) on the RMX3381 plus a Pixel
  with Android 15 or 16. In particular: Doze, reboot without unlock, force-stop/swipe-away mid-ring ("Missed
  alarm" notice), volume 0 / DND, FSI denied, the v2 to 3.0.0 upgrade (photo migration: count before and after),
  a near-full disk (expect B1 to crash until it is fixed), and a corrupt settings file.
- The Macrobenchmark numbers (`:baselineprofile:connectedBenchmarkReleaseAndroidTest`) against the qa.md targets.
  UX after-screenshots, 1.3x font, and the fresh-install onboarding walk.
- The OSV scan (CI or local). The privacy policy at the D6 URL, and the OAuth consent screen in Production (until
  then, Google Photos works only for listed test users, with 7-day tokens).

### Verdict: GitHub sideload

**NO-GO today, close.** The code is release-quality apart from B1. Blocking:
1. **B1** (the PerchLog crash on a full disk, on the alarm path). It is a one-line fix plus a test. B2–B4 should
   go in the same pass, but none of them blocks on its own.
2. There is no signing key, so no installable release APK exists yet (owner).
3. The device sign-off hasn't been run (alarm non-negotiables, the upgrade/migration from v2).
4. For anyone except the owner: the privacy policy plus a Production OAuth consent screen, or the Google Photos
   import doesn't work for them.

Once 1–3 are done, it is GO for the owner's own install and a small GitHub release. Item 4 gates wider
distribution of the Photos feature only.

### Fixes after the static verification (2026-11-28)

- B1 fixed (a8b6e2a): every PerchLog disk write runs in `runCatching`; `PerchLogSafetyTest` fails without the fix.
- B2 fixed (4a521e4): SecretStore clears only on AEADBadTag / KeyPermanentlyInvalidated / malformed blob.
- B3 fixed (41794ce): the photo key counts as lost only on AEADBadTag or KeyPermanentlyInvalidated.
- B4 fixed (b7e7b1b): a failed last-page write is logged, not thrown.
- M7 photos scope handler added (a209655); M7 is now Fixed apart from a few small main-thread pref reads.
- Gate `clean assembleDebug assembleRelease test lint`: BUILD SUCCESSFUL, **198 unit tests**, 0 failures.
- Still open, low: S8 receiver action check, S6 WebView cookie wipe at start, clipboard clear for the
  pasted magic link, N9 wakelock hand-off between two rings.

Remaining before GO (GitHub sideload): the owner's upload keystore, the first release-signed install
(forces an uninstall), and the device pass on it (fresh-install walk, reliability matrix, 40-step script,
benchmarks). Privacy policy + Production consent screen are needed only for other people's Google Photos.

## Phase 4: device pass on the realme RMX3381 (2026-11-28, debug key)

Owner approved wiping Perch data for a fresh install. Alarm volume was set to 1 during ring tests and
restored to 12; every test ring was stopped within about 15 s (the first) or 1 s (the rest); every test
alarm was deleted afterwards (`dumpsys alarm` shows none for Perch).

| # | Scenario | Result |
|---|---|---|
| UX | Fresh install: Welcome → gestures → permissions checklist → gesture hint | Pass. Notifications Grant opens the system prompt; Music Grant shows the disclosure with Not now / Continue |
| 12 | Timer rings while Perch is in the background | Pass: heads-up with +1 min / Stop, no FGS errors in logcat, Stop works |
| 14 | Process killed mid-ring (force-stop) | Pass: on reopen, "Missed alarm: Timer at 1:15 PM · It stopped ringing because Perch was stopped" |
| 16 | App update (`install -r`) | Pass: MY_PACKAGE_REPLACED re-armed the 7:00 AM alarm |
| 22 | Corrupt settings DataStore | Pass: opens, settings reset to defaults, alarms intact, no crash loop |
| 8 | Alarm volume 0 | N/A on this phone: the alarm stream's minimum is 1 |
| — | Battery / auto-launch after reinstall | Banner + dialog flag them correctly. Battery exemption restored over adb; **auto-launch must be re-enabled by the owner** (Settings > Apps > Perch > Battery usage) |

Not run, need the owner or more disk: reboot scenarios (#2–4, #18: the phone needs a PIN unlock), Doze with the
screen off (#1: locks the phone), two colliding rings (#20), the 40-step script, 1.3x font, and the
Macrobenchmark numbers (only 860 MB free; needs ~1 GB more).

Findings (Nice): the setup checklist doesn't list battery / auto-launch (the Timer banner does); the
checklist ticks don't refresh until you leave and come back; the gesture hint repeats the demo from step 2.

**Verdict (GitHub sideload): code GO.** Release GO once the owner creates the upload keystore and the
release-signed build passes one install + ring check (and, ideally, the reboot scenarios).

## Release-signed build (2026-11-28)

The owner created the upload key at `~/.android-keys/perch-upload.jks` (passwords in `~/.gradle/gradle.properties`,
never read by Claude). `./gradlew -Pperch.requireSigning=true :app:assembleRelease`: BUILD SUCCESSFUL.

- `apksigner`: V2 signer `CN=Perch`, certificate SHA-256 `4e0e9ae318b93f2aea15d523d395a97bb44982c87853ed51cbfea46094fc6ae9`,
  SHA-1 `29:5F:2A:E9:39:BE:BC:33:D4:61:54:3D:81:07:EB:93:03:A2:83:96`. Not the debug cert. Not debuggable.
- APK 4.68 MB, versionCode 30000 / 3.0.0-dev, SHA-256 `a7132b813bf7f37fef71c3a123ade85754b21137b730b760226b54ffebbe121b`
  (a tagged CI build will have a different version and hash).
- On the phone (debug install uninstalled first): installs, onboarding shows, no crash; cold start `am start -S -W`
  1502 / 700 / 535 ms (first run includes dex verification; target p50 < 600 ms); a timer arms in AlarmManager and
  cancels cleanly; notifications re-allowed, music listener and battery exemption restored over adb.

TODO for the owner:
- Re-enable auto-launch for Perch on the realme (the reinstall reset it again).
- Add the SHA-1 above to the Android OAuth client for `com.perch.app` in GCP project perch-515917, or Google Photos
  sign-in fails on the release build.
- Keep a backup of the keystore and its password together (e.g. ~/Documents/perch plus a password manager).
