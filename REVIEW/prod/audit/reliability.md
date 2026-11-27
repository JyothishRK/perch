> Note (added in consolidation): this audit read a snapshot whose `core/` came from `main` @98319a7, and the snapshot left out `perch_alarm.wav` and the gradlew exec bit. Findings about `R.raw.perch_alarm` missing, gradlew mode or missing core symbols are snapshot artifacts. See ../PRODUCTION_READINESS.md.

# Perch: pre-launch reliability and crash-risk audit

**Scope.** I read every Kotlin source, all three manifests, the Gradle files and the Room schemas in `/home/claude/work`. No build or device was available, so nothing here was compiled or run.

**Caveat.** `core/` (ClockTicker, SettingsRepository, SecretStore, PerchLog, Theme, PageScaffold) and `app/.../settings/SettingsViewModel.kt` are the older `main` copies. The current code calls APIs that these copies don't have: `ClockTicker.refresh()` and `is24Hour`, `SettingsRepository.keepScreenOn` and `nightBrightness`, `core.time.formatTime` and `rememberTimeFormatter`. So anything that depends on `core/` is marked "Unverifiable here".

Line numbers refer to the files as they are on disk.

---

## 1. Verification of the review's claims

| ID | Claimed | Verified | Evidence |
|---|---|---|---|
| A1/B1 | Fixed | **Unverifiable here** | `MainActivity.kt:107` calls `ticker.refresh()` in onStart. The `ClockTicker.kt` here has no `refresh()` and no SCREEN_ON/USER_PRESENT receiver (`core/.../ClockTicker.kt:31-41`), but it is the old copy. |
| A8 | Fixed | **Partially (core part unverifiable)** | `MainActivity.kt:72`: the first read is still `runBlocking` on main, now bounded by `withTimeoutOrNull(500)` and wrapped in `runCatching`, falling back to page 0. That half is confirmed. The `ReplaceFileCorruptionHandler` would live in `SettingsRepository.kt`; this copy (line 21) has none. **N3 below shows the same gap is still live in `:feature-claude`.** |
| A14/E3 | Fixed | **Unverifiable here** | This copy of `SecretStore.kt:47-48` still clears on any exception. `ClaudeRepository.kt:106-108` was hardened: a null `get()` is no longer treated as a disconnect. |
| B2 | Fixed | **Partially** | `ClockPage.kt:65-72`, `TimerPage.kt:157-158` and `RingingActivity.kt:46` use `rememberTimeFormatter`/`rememberIs24Hour`. The helper itself (core) is unverifiable, and this copy of `PageScaffold.kt:56` still has an unkeyed `remember` for 12/24 h. |
| C1 | Partial | **Partially (as claimed)** | QUICKBOOT actions are in `feature-timer/AndroidManifest.xml:43-44`. `MainActivity.kt:56-58` self-heals with `rescheduleAll()` on a user launch. OEM handling is in `SettingsScreen.kt:299-314` (ColorOS is special-cased) and the Timer banner in `TimerPage.kt:182-192`. Still needs a device test. |
| C2 | Fixed | **Confirmed fixed** | `Reliability.kt:26,69` (STREAM_ALARM == 0 gives `ALARM_VOLUME`); the "Turn up" action is at `Reliability.kt:44-50` (70 % of max, falling back to Sound settings). |
| C3 | Fixed | **Confirmed fixed** | `AlarmScheduler.kt:109-133`: `nextAt` plus `lateness()` (`Time.kt:58-62`). A missed one-shot is disabled and `notifyMissed()` is posted (`AlarmScheduler.kt:224-250`). |
| C4 | Fixed | **Confirmed fixed** | The snooze PendingIntent carries the alarm id (`AlarmScheduler.kt:200`). It is cancelled on edit (`:68`) and delete (`:79`), persisted in `snoozeUntil` (`:174`), re-armed or reported as missed on reboot (`:112-118`), and shown with Cancel (`TimerPage.kt:170-174`). A stale snooze is ignored (`AlarmScheduler.kt:152-156`). |
| C5 | Fixed | **Confirmed fixed** (with a nit, N9) | The receiver acquires a 60 s non-refcounted partial wakelock (`Receivers.kt:17,77-93`). It is released after `MediaPlayer.start()` (`RingService.kt:135-140`) or when the fire is stale (`Receivers.kt:41`). |
| C6 | Fixed | **Confirmed fixed** | Back is swallowed (`RingingActivity.kt:41`). Dismissing the service notification re-posts it without the FSI (`RingService.kt:193-202,324`). |
| C7 | Fixed | **Confirmed fixed** | `Reliability.kt:24`: "Exact alarms are off: alarms and timers won't ring." |
| C8 | Fixed | **Partially: the asset is missing from this tree** | The candidate chain ends in `bundledToneUri()` (`RingService.kt:155-157,265`), which references `R.raw.perch_alarm`. **There is no `feature-timer/src/main/res/` directory in this snapshot** (no `res/raw` anywhere in the repo), and no Gradle task generates it. Either this copy is incomplete, or `:feature-timer` doesn't compile. The pick-time check works (`AlarmEditor.kt:199-208,319-320`). |
| D1 | Fixed | **Confirmed fixed** | `NowPlayingPage.kt:148-171`: BoxWithConstraints with height corrected for fontScale; compact mode drops album/volume, tiny mode drops progress. |
| D2 | Fixed | **Confirmed fixed** | `NowPlayingPage.kt:154` (art: Role.Button plus a label), `:208-223` (Previous/Play/Pause/Next with contentDescription and Role), `:239` (Volume). |
| F1 | Fixed | **Confirmed fixed** | A download 403 becomes `LinkExpired` (`GooglePhotosRepository.kt:289`); the session is re-listed and the photo retried once (`:206-209`). The Cloud-setup 403 text is only used for session calls (`:314,351`). |
| F2 | Fixed (no FGS) | **Confirmed fixed (as stated)** | The session id is persisted (`:191`) and resumed on the next start (`:93-99`). Stale `.part`/`index.json.tmp` files are cleaned (`:103-110`). There is no foreground service, so an import still dies with the process and only resumes when the singleton is next created (that is, when the UI opens). |
| F6 | Fixed (Google only) | **Confirmed fixed (as stated)** | A persistent "Hide photos" (`PhotoPrivacy.kt`, `PhotoFramePage.kt:72,129`). "Remove" is only offered for files Perch downloaded (`PhotoFramePage.kt:131`, `GooglePhotosRepository.kt:156-169`). |
| A2 | Fixed | Confirmed fixed | `Shell.kt:80-82` |
| A3 | Fixed | Confirmed fixed | `ShellLogic.kt:23-26` (deterministic sine, ±12 dp); chrome fade at `Shell.kt:96-103` |
| A5/A15 | Fixed | Confirmed fixed | `Shell.kt:126-135` (48 dp IconButton, "Settings") and `:164` (page semantics) |
| A6 | Fixed | Confirmed fixed | `app/AndroidManifest.xml:35` |
| A7 | Fixed | Confirmed fixed | `MainActivity.kt:62,84-87` |
| B3 | Fixed | Confirmed fixed | `ClockPage.kt:131` (LTR is forced on BigTime) |
| C14 | Partial | **Confirmed (partial)** | `exportSchema = true` (`Data.kt:90`). `schemas/` holds 2.json and 3.json only, with **no 1.json**, so a 1→2 migration test can't be written. MIGRATION_2_3 (`TimerModule.kt:50-56`) matches 3.json column for column. There is no destructive fallback. |
| C17 | Fixed | Confirmed fixed | `RingService.kt:166-169` (`setDataSource` and `prepare` run on IO) |
| D8 | Fixed | Confirmed fixed | `NowPlayingViewModel.kt:157-160,174-179` (per-package cache, write only on change) |
| D12 | Fixed | Confirmed fixed | `PerchNotificationListener.kt:9-11` |
| E9 | Fixed | **Unverifiable here** | `ClaudeViewModel.connect` (Main) leads to `ClaudeRepository.connect` and then `secrets.put` (`ClaudeRepository.kt:194`) with no dispatcher switch, so this is only fixed if the current SecretStore switches threads itself. |
| F7 | Fixed | Confirmed fixed | `GooglePhotosRepository.kt:286` (StatFs, 500 MB floor); `MAX_PX = 1920` (`:415`) |

---

## 2. New findings

| ID | Severity | Where | Scenario | Fix |
|---|---|---|---|---|
| N1 | **Crash** (build) | `RingService.kt:265`; no `feature-timer/src/main/res/raw/` | `R.raw.perch_alarm` is referenced, but this tree has no res directory for `:feature-timer`. If that is also true on `review/e2e-fixes`, the module doesn't compile. If the file exists there, ignore this. | Commit `res/raw/perch_alarm.ogg` and check `git ls-files feature-timer/src/main/res`. Add a unit test that `R.raw.perch_alarm` resolves. |
| N2 | **Major** (alarms dead after a sideload) | `app/build.gradle.kts:15-16` (`versionCode = 2`); `Data.kt:90` (DB v3); `TimerModule.kt:66` | The DB went from v2 to v3, but versionCode is still 2. Re-installing the previous v2 APK (same versionCode, so no `-d` is needed) leaves a v3 DB that v2 code can't open. Room throws `IllegalStateException` (no 3→2 migration) on the first DAO call: every alarm fire, the reschedule on boot and the Timer page all fail, and the receiver only logs it. | Bump versionCode (3) and versionName with every schema change. Optionally add `fallbackToDestructiveMigrationOnDowngrade()` only if losing alarms on a downgrade is acceptable; otherwise leave it out and rely on the version bump. |
| N3 | **Crash** (crash loop) | `ClaudeRepository.kt:39,80-86,234-239,241-246` | `claude_usage_cache` is a DataStore with **no corruption handler**. The repository's init coroutine (`scope` = SupervisorJob + Default, no `CoroutineExceptionHandler`) calls `cache.data.first()` and `secrets.get()` unguarded. A corrupt or unreadable file throws `CorruptionException`/`IOException`, which goes to the thread's uncaught handler and kills the process. It recurs on every launch where page 4 or Settings is composed (`beyondViewportPageCount = 1`, `Shell.kt:148`), which is every launch if `lastPage` is 3 or 4. `saveCache` on a full disk crashes the same way from `refresh()`, run either by `scope.launch` (`:187,207,225`) or by the page's LaunchedEffect. | `ReplaceFileCorruptionHandler { emptyPreferences() }` on `claudeCache`. Wrap init, `loadCache` and `saveCache` in try/catch (rethrowing CancellationException). Give `scope` a `CoroutineExceptionHandler` that logs. |
| N4 | **Crash** (disk full) | `GooglePhotosRepository.kt:230-236`, `GooglePhotosIndex.kt:116-121` | When the disk fills mid-import, `download()` throws `ImportError(STORAGE_FULL)` and `fail()` runs. Then the `finally` block calls `writeIndex(dir, have)` (because `added > 0`), and `tmp.writeText` throws `IOException` (ENOSPC). It is thrown from `finally`, outside every catch, so it escapes `scope.launch` (no handler) and the app crashes, exactly in the case the code meant to handle. `removePhoto` (`:165`) and the periodic `writeIndex` (`:214`) are also unguarded; inside the try, that one is mis-reported as "Network problem". | Wrap `writeIndex` in `runCatching` and log it. Add a `CoroutineExceptionHandler` to `scope`. Map `IOException` from `writeIndex` to STORAGE_FULL. |
| N5 | **Crash** (rare path) | `RingService.kt:121-130` | If `startForeground` throws (for example the systemExempted type is refused on 14+, or `ForegroundServiceStartNotAllowedException`), the retry without a type also uses the manifest's systemExempted type, so it most likely fails the same way. The method then returns with no `stopSelf()`. Because the service was started with `startForegroundService`, the system raises `ForegroundServiceDidNotStartInTimeException` (12+), a crash. The insistent fallback notification survives, but Perch dies, `_current` is lost (the Snooze action becomes a no-op), and `autoStop` is never armed, so if the retry did succeed the FGS stays up indefinitely. | After a failed retry, call `stopSelf()` (the fallback notification keeps ringing). On success, arm `autoStop`. Log the exception class so the device run shows which path was taken. |
| N6 | **Crash** (minor likelihood) | `AlarmScheduler.kt:61,174,179`; `TimerViewModel.kt:64-65` | `appScope` (SupervisorJob + IO) and `viewModelScope.launch { block() }` have no handler. A Room failure (`SQLiteFullException`, `SQLiteDiskIOException`, or N2's `IllegalStateException`) while snoozing, adding "+1 min", saving, toggling or deleting crashes the app. During Snooze the AlarmManager snooze is already armed, so only the UI state is lost, but the user sees a crash at 6 am. | Use a `CoroutineExceptionHandler` that logs (and, for UI, shows a "Couldn't save" toast) in both places. |
| N7 | **Major** (double ring) | `AlarmScheduler.kt:109-149`; `Receivers.kt:52` | Take a repeating alarm due 0-10 min before a reboot (RING_NOW). LOCKED_BOOT_COMPLETED re-arms it in the past, so it fires at once. If BOOT_COMPLETED (or a user launch, `MainActivity.kt:56-58`) takes the mutex before that fire runs `onAlarmFired`, `nextAt` is still in the past and it is re-armed in the past again, giving a second delivery. `onAlarmFired` never checks that the fire matches `nextAt`, so a repeating alarm rings twice (the second restarts the sound and doubles the label). | In `onAlarmFired`, ignore the fire if `a.nextAt == null` or `a.nextAt > now + 60 s` (it was already advanced). Or record `firedAt`. |
| N8 | **Data loss** | `RingService.kt:106,226-227,245-262` | A ring lives only in memory (`_current`), with START_NOT_STICKY. If the process is killed mid-ring (OEM killer, LMK under the camera, or a force-stop from the notification shade on ColorOS), the sound stops and nothing re-rings. The alarm was already consumed: a one-shot is disabled (`AlarmScheduler.kt:147`), a repeating one is moved to tomorrow, and the RingingActivity finishes on `ring == null`. It is a silent missed alarm with no "Missed" notice, and a fallback notification's Snooze has nothing left to snooze. | Persist the active ring (DE SharedPreferences or a Room row) when it starts; clear it on stop or snooze. In `onCreate`/`rescheduleAll`, re-ring or post "Missed alarm" for a ring left open. Consider START_REDELIVER_INTENT for ACTION_START. |
| N9 | Minor | `RingService.kt:111,135-140,204-210` | When a second ring starts while one is playing, `releasePlayback()` cancels the old `playJob`, and that job's `finally` releases the shared non-refcounted `RingWakeLock` the receiver has just acquired for the new ring, while the new `MediaPlayer.prepare()` is still on IO. The screen is usually on at that moment, so the risk is low. | Only release in `finally` if this job is still `playJob`, or hand each ring its own token. |
| N10 | Minor (on old core, re-check) | `core/.../PerchLog.kt:59-62` | `io.execute { target.appendText(...) }` has no try/catch. An `IOException` (disk full) in a raw `Executor` thread goes to the uncaught handler and crashes the process. Every `PerchLog` call can then take Perch down, including in the alarm receiver. This is the old copy, so re-check on the branch. | Use `runCatching` inside the runnable. |
| N11 | Minor | `ClaudeViewModel.kt:50-53`; `ClaudeSettingsSection.kt:208-210,338-342` | `CookieManager.getInstance()` and `WebStorage.getInstance()` are called unguarded. While the WebView package is updating or missing, they throw `AndroidRuntimeException` (MissingWebViewPackageException), so Disconnect, or opening the login dialog, crashes. `ClaudeApi.kt:40` already guards `getDefaultUserAgent`. | Wrap them in `runCatching`; disable "Sign in with email" when WebView is unavailable. |
| N12 | Minor (ANR/jank) | `GooglePhotosRepository.kt:91,94`; `PhotoPrivacy.kt:15-16`; `NowPlayingViewModel.kt:77,82`; `TimerPage.kt:114-116` (`Reliability.kt:105`) | SharedPreferences are first loaded on the main thread during ViewModel or singleton construction and in composition. This is a disk read under StrictMode and a jank or ANR risk on slow flash. `missingPermissions()` (several binder calls) also runs in composition on every resume. | Load prefs on IO (or move them to DataStore); compute `missing` in a `LaunchedEffect` on Default. |
| N13 | Minor | `Shell.kt:84-89` | `settings.setLastPage(it)` runs in a composition `LaunchedEffect` with no catch. A DataStore write failure (disk full, or corruption if A8's handler is absent) crashes. | `runCatching` it and log. |
| N14 | Minor | `GooglePhotosRepository.kt:177-186,103-110` | Resume with an expired session returns early. Orphan `.jpg` files kept for the resume (`keepOrphans = true`) stay on disk, unindexed and uncounted in `Library.bytes`, until the next process start. | Call `cleanStale(keepOrphans = false)` on that path. |
| N15 | Minor | `AlarmScheduler.kt:208-217` | If `setAlarmClock` throws `SecurityException` (exact alarms revoked on API 31-32), `saveAlarm` still stores `nextAt` and the UI toasts "Alarm in 7 h". The banner (C7) covers it, but the save path gives no feedback. | Return a Boolean from `set()`; when it fails, keep `nextAt = null` and show the banner or a toast. |
| N16 | Info | `PhotoFramePage.kt:94,109` (`photoRequest`), `PhotoImages.kt:19-22` | The request size is taken from `displayMetrics` when it is built and memoised per photo. After a density or display-size change (both in `configChanges`), the cached requests keep the old size until the next photo. This is cosmetic. Decoding is screen-sized, so I found no OOM path; downloads are 1920 px. | Key `remember` on `LocalConfiguration.current`. |

**Checked and found fine**
- No `GlobalScope` and no unbounded `runBlocking` other than A8's bounded read.
- The receivers use `goAsync` plus IO with `finish()` in `finally` (`Receivers.kt:63-74`). Room I/O is fast, well under the 10 s limit.
- Flows in the UI are collected with `collectAsStateWithLifecycle`/`repeatOnLifecycle` (`ClaudeUsagePage.kt:65`). The exception is `MainActivity.kt:91-115`, which uses `collectAsState` on DataStore flows; the activity owns them, so they are harmless.
- The JSON parsers (`UsageParsing.kt`, `GooglePhotosIndex.kt`) are lenient. Unexpected shapes give null or empty results, and `parseSession` errors are caught as generic `Exception` (`GooglePhotosRepository.kt:227`).
- Direct boot: Room is in DE storage (`TimerModule.kt:64-66`), PerchLog is in DE (`PerchApp.kt:12`), and the CE settings read is gated on `isUserUnlocked` (`RingService.kt:152-153`).
- The FGS type `systemExempted` matches the manifest (`feature-timer/AndroidManifest.xml:28-29`) and `FOREGROUND_SERVICE_SYSTEM_EXEMPTED` is declared.
- Notification channels are created right before every use (`RingService.kt:115,275`; `AlarmScheduler.kt:231`). With POST_NOTIFICATIONS denied, the missed-alarm notice is skipped and the banner shows (`Reliability.kt:70`).
- `MainActivity` registers its power receiver in onStart, unregisters in onStop, and listens only to system broadcasts (no export flag needed).
- The WebView is destroyed and its cookies wiped in `onRelease`/`onDispose`. No ViewModel holds an Activity; they hold only `@ApplicationContext`.
- `RingingActivity` doesn't declare uiMode, fontScale or locale in `configChanges`, so it is recreated on those changes. That is safe, because its state is the static `RingService.current`.

---

## 3. Device test matrix (things only a phone can prove)

Devices: **R** = realme RMX3381 (ColorOS/realme UI, Android 13). **P15/P16** = Pixel on Android 15 / 16. Use adb with `logcat -s Perch/*` and the in-app log viewer.

| # | Scenario | How | Pass when | R | P15 | P16 |
|---|---|---|---|---|---|---|
| 1 | Alarm while Dozing | Screen off and unplugged, `adb shell dumpsys deviceidle force-idle`, alarm in 3 min | Rings on the minute; FSI over the keyguard; sound on STREAM_ALARM | ☐ | ☐ | ☐ |
| 2 | After reboot, before first unlock | Alarm in 5 min, reboot, don't unlock | LOCKED_BOOT re-arms; rings with the default or bundled tone (C8/N1); RingingActivity shows over the lock screen | ☐ | ☐ | ☐ |
| 3 | Reboot over the alarm time (within the 10 min grace) | Alarm at T, power off at T-1, on at T+3 | Rings **once** right after boot (N7) | ☐ | ☐ | ☐ |
| 4 | Phone off for more than 10 min over the alarm (C3) | One-shot and repeating alarms | "Missed alarm" notice; the one-shot is turned off; the repeating one is armed for the next day | ☐ | ☐ | ☐ |
| 5 | After force-stop | Settings › Force stop, alarm in 3 min | Doesn't ring (expected); opening Perch re-arms (`MainActivity.kt:56`); with a past due time, "Missed" | ☐ | ☐ | ☐ |
| 6 | ColorOS swipe-away from Recents | Swipe Perch away, alarm in 3 min, with and without auto-launch | Note whether it rings (C1); confirm the banner and Settings card reflect it | ☐ | n/a | n/a |
| 7 | ColorOS reboot without auto-launch | Same as #2 with auto-launch off | Expected unarmed; verify the C1 guidance; re-check after enabling auto-launch | ☐ | n/a | n/a |
| 8 | Alarm volume 0 | Alarm stream at 0 | `ALARM_VOLUME` banner; "Turn up" sets about 70 %; ringing at 0 vibrates only (Q6) | ☐ | ☐ | ☐ |
| 9 | Do Not Disturb (alarms allowed / not allowed) | DND on | Alarm-usage audio plays when allowed; "Turn up" falls back to Sound settings | ☐ | ☐ | ☐ |
| 10 | POST_NOTIFICATIONS denied | Deny on 13+ | Sound plays; note whether the FSI/RingingActivity appears at all; Stop is still reachable (open Perch → Timer banner Stop) | ☐ | ☐ | ☐ |
| 11 | Full-screen intent revoked (14+) | Settings › Special access › Full-screen intents off | Heads-up notification with Stop/Snooze; `FULL_SCREEN` banner | n/a | ☐ | ☐ |
| 12 | FGS start path | Alarm while Perch is in the background and cached | No `ForegroundServiceStartNotAllowedException` or type-mismatch error in logcat; if the fallback path is hit, no crash after 10 s (N5) | ☐ | ☐ | ☐ |
| 13 | Swipe away the ringing notification (14+) | Swipe it | Re-posted without the FSI (C6); no loop | n/a | ☐ | ☐ |
| 14 | Process death mid-ring | `adb shell am kill com.perch.app` is refused for an FGS; use `kill -9 <pid>` with root, or force-stop from Settings | Document the current behaviour (expected silent, N8); re-test after the fix | ☐ | ☐ | ☐ |
| 15 | Time and time-zone change | Change the zone with alarms set; move the clock 1 h forward or back with a timer running | Alarms move to the new local time; the timer keeps its duration (C13); missed handling is correct | ☐ | ☐ | ☐ |
| 16 | App update | `adb install -r` with a higher versionCode | MY_PACKAGE_REPLACED re-arms (`dumpsys alarm` shows the entries) | ☐ | ☐ | ☐ |
| 17 | Downgrade or same-version reinstall (N2) | Install the v2 APK over the v3 DB | Currently expected to fail the DB open; confirm, then confirm the fix | ☐ | ☐ | ☐ |
| 18 | Snooze survives a reboot (C4) | Snooze, reboot | Snooze rings, or is reported missed after more than 10 min | ☐ | ☐ | ☐ |
| 19 | Custom tone on shared storage | Pick a user-added tone, revoke access or delete the file, reboot locked | Falls back down the chain; editor warning shown | ☐ | ☐ | ☐ |
| 20 | Two rings collide (timer plus alarm) | Overlap them | Both labels shown; one Stop ends both; sound continues (N9) | ☐ | ☐ | ☐ |
| 21 | Disk nearly full | Fill to under 500 MB, then under 10 MB; run a Photos import and use Claude | Clean messages, **no crash** (N4, N3, N10) | ☐ | ☐ | ☐ |
| 22 | Corrupt DataStore | Write junk to `files/datastore/settings.preferences_pb` and `claude_usage_cache.preferences_pb` (debug build, `run-as`) | App opens; no crash loop (A8, N3) | ☐ | ☐ | ☐ |
| 23 | Photos import across about 60 min, and process death | Pick about 1,500 photos; kill mid-download | Links refreshed (F1); resume on the next open (F2); no `.part` left | ☐ | ☐ | ☐ |
| 24 | Config changes on MainActivity | Change font scale to 1.3x, display size, locale (incl. an RTL locale) and dark/light without restarting | UI updates in place; clock digits stay LTR; no clipped Now Playing (D1) | ☐ | ☐ | ☐ |
| 25 | 12/24 h toggle while running | Toggle the system setting | Every screen follows it (B2; the core helper can't be checked here) | ☐ | ☐ | ☐ |
| 26 | Screen-on staleness (A1) | Unplugged sleep for more than 2 min, then wake | Correct minute at once | ☐ | ☐ | ☐ |
| 27 | Notification-listener rebind (D12) | Force-stop, reopen | Now Playing reconnects without re-granting | ☐ | ☐ | ☐ |
| 28 | WebView updating | Update Android System WebView while on Settings › Claude | No crash on Disconnect or login (N11) | ☐ | ☐ | ☐ |
| 29 | Android 16 large-screen orientation | Pixel Tablet or Fold inner screen, targetSdk 36+ ignores `sensorLandscape` | Layouts hold in portrait | n/a | n/a | ☐ |
| 30 | Exact-alarm revoke (API 31-32 only) | Emulator on 12 | Banner shows "won't ring"; re-grant re-arms via SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED | emulator | | |
