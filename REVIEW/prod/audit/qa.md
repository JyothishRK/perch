> Note (added in consolidation): this audit read a snapshot whose `core/` came from `main` @98319a7, and the snapshot left out `perch_alarm.wav` and the gradlew exec bit. Findings about `R.raw.perch_alarm` missing, gradlew mode or missing core symbols are snapshot artifacts. See ../PRODUCTION_READINESS.md.

# Perch: QA, performance and accessibility audit

**Scope:** `/home/claude/work`, read-only, with no build tools. Every finding below comes from reading the code. Line numbers refer to this snapshot.
**Target:** realme RMX3381 (Android 13, 2400x1080, 408 dpi, about 941x423 dp in landscape), plus generic phones and tablets.
**Priority scale:** **Must** (before launch) / **Should** / **Nice**.

## 0. Snapshot caveats (verified)

The snapshot mixes source versions, so it **cannot compile as-is**. Re-check anything tagged **[core-old]** on `review/e2e-fixes`.

- **`core/` is older than its callers:**
  - `ClockTicker` has no `refresh()`, but `MainActivity.kt:107` calls it.
  - `ClockTicker` has no `is24Hour`, but `AlarmScheduler.kt:234` uses it.
  - There is no `com.perch.core.time.formatTime` / `rememberTimeFormatter` / `rememberIs24Hour` / `timePattern`. They are imported by ClockPage, TimerPage, AlarmEditor, RingingActivity, PhotoFramePage, ClaudeUsagePage and SettingsScreen.
  - `SettingsRepository` has no `keepScreenOn`, `nightBrightness` or `KeepScreenOn`, which `MainActivity.kt:67,77` needs.
- **`app/.../settings/SettingsViewModel.kt` is also old.** It has no `nightBrightness`, `setNightBrightness` or `keepScreenOn`, but `SettingsScreen.kt:114,203-215` uses them.
- **The ringtone resource is missing.** `RingService.kt:265` references `R.raw.perch_alarm`, but `feature-timer/src/main` has no `res/` directory. The C8 last-resort tone is therefore missing from this snapshot. Confirm it exists in the APK (Must, see T-13).
- **Test count:** the snapshot has 88 `@Test` methods in 16 files. ISSUES.md says 89.
- **No instrumented tests:** there is no `src/androidTest` in any module.
- **Unused test dependencies:** Turbine and `kotlinx-coroutines-test` are declared in 5 modules but no test uses them. `mockwebserver`, `room-testing` and `hilt-android-testing` are in the version catalog but no module uses them. There is no Robolectric, no `profileinstaller` and no baseline-profile or benchmark module.

---

## 1. Test coverage gap analysis

### 1.1 Inventory (`src/test`, JVM only)

| Module | File | Tests | Covers |
|---|---|---|---|
| app | `ShellLogicTest.kt` | 4 | `isNight` (crossing midnight, same-day, start==end); `burnInOffset` (bounds, step ≤2.5 dp, covers the ±11 box, floorMod); `isColorOs`, `reliabilityScreens`, `dontKillMyAppUrl` |
| core | `PerchLogSanitizeTest.kt` | 7 | Redaction of Cookie, sessionKey, Bearer, `sk-ant-`, long tokens and JSON tokens; ordinary text kept |
| feature-clock | `AlarmTextTest.kt` | 4 | `timeLeft` (h+m, minutes only, days from 24 h, past → 0) |
| feature-timer | `TimeTest.kt` | 12 | `nextOccurrence` (later today, crossing midnight, exactly now, repeat skip, same day next week, DST gap and overlap); mask round-trip; `daysText` (en-US only); 12/24 h round-trip; `remainingAt`; `formatDuration` |
| feature-timer | `RescheduleTest.kt` | 6 | `lateness` (ON_TIME/RING_NOW/MISSED, grace boundary); `timerEndAfterReschedule` (clock jump, after boot, past end) |
| feature-timer | `NextUpTest.kt` | 4 | `nextUp`: empty, alarm only, snooze beats a later alarm, running vs paused timer |
| feature-timer | `RingTest.kt` | 9 | `Ring.mergedWith` (labels, actions, flatten, dedupe); `nextSecondDelay`; `untilText` |
| feature-timer | `ReliabilityTest.kt` | 2 | `isAggressiveOem`; `Missing` ordering |
| feature-timer | `WheelTest.kt` | 1 | `wrap` (floorMod) |
| feature-media | `MediaLogicTest.kt` | 8 | `computePosition`; `pickSession` (playing, else first, empty); `formatTime`; `isActiveState`; skip/pause masks; `volumeFraction`/`volumeSteps`; `artScale` |
| feature-claude | `UsageParsingTest.kt` | 8 | `parseUsage` (good, community shape, null/missing, clamp, HTML/junk); `parseOrgs`/`planName`; `classify` (401/403/CF/HTML/429/5xx); `sessionKeyFrom` |
| feature-claude | `ClaudeStateTest.kt` | 3 | `deriveState` (all states, stale at 15 min); `FetchSchedule` (floor, 5 min poll, backoff 2/4/8/15, resume, reset) |
| feature-claude | `SessionKeyTest.kt` | 3 | `normalizeSessionKey` (wrappers, smart quotes, cookie string, bad chars) |
| feature-claude | `LoginLinkTest.kt` | 5 | Cookie parse, login-link allowlist, Google sign-in detection, `isAllowedLoginUrl` |
| feature-photos | `PhotoRotationTest.kt` | 6 | Sequential wrap; shuffle bag (full cycle, no immediate repeat); history prev/next; cap; empty/single; `grow` |
| feature-photos | `GooglePhotosIndexTest.kt` | 6 | `parseMediaItems`/`parseSession`/durations; `itemsToDownload`; index round-trip; poll backoff and codes; `pickWaitMessage`; `agoLabel` |

**The pattern:** pure functions are well covered. Everything with Android, Room, AlarmManager, coroutines or Compose has **zero** tests: AlarmScheduler, the receivers, RingService, every ViewModel, every repository, SecretStore, SettingsRepository, ClaudeApi over HTTP, GooglePhotosRepository and all UI.

### 1.2 Risk map

| Risky logic | Covered | Gap |
|---|---|---|
| Alarm next occurrence | Good (DST, midnight, repeat) | Year and leap boundaries, a zone change between saves, now at :59.999, mask 0x7F with time passed |
| Repeat masks | Round-trip, presets | Invalid bits (>0x7F, negative); `daysText` in a non-English locale (it returns English "Once"/"Weekdays": `Time.kt:39-42`) |
| Reschedule rules | `lateness` and the timer helper only | **The `AlarmScheduler.rescheduleAll` matrix has no tests at all** (`AlarmScheduler.kt:109-142`) |
| Snooze | `nextUp` display only | `snooze()` writes `snoozeUntil` asynchronously *after* arming (`AlarmScheduler.kt:173-174`), but `onSnoozeFired` drops the fire if `snoozeUntil == null` (`:152-156`). A lost write means a silent snooze, and it is untested. Cancel on edit/delete and the pre-C4 legacy snooze are also untested. |
| Missed alarms | `lateness` only | One-shot disabled plus notification; repeating re-armed; missed snooze cleared; notifications off |
| Usage parsing | Good | Fraction vs percent (E2) still unverified; no captured real body |
| Session-key extraction | Good | `normalizeSessionKey("a=1; xsessionKey=nope")` returns `"nope"` (`ClaudeApi.kt:88` uses a substring, unlike `sessionKeyFrom`); "SessionKey=" in another case; embedded newlines |
| Claude state machine | `deriveState` and `FetchSchedule` | `ClaudeRepository` (403/404 → reload orgs → retry once, AUTH stops auto-poll, transient Keystore null ≠ disconnect, connect/disconnect wipe, cache seeding); `durationLabel`/`agoLabel` (`ClaudeUsagePage.kt:186-203`) |
| Photo rotation/index | Good | `PhotoViewModel` "grew" logic, `onBroken` skip loop, interval restart on swipe, visibility gating; `formatInterval` |
| Media session picking | `pickSession` generic | `buildTrack` metadata fallbacks (TITLE → DISPLAY_TITLE, ART → ALBUM_ART → DISPLAY_ICON); remote vs local volume; optimistic play/pause expiry |
| Shell logic | Good | Saved-page clamp (`Shell.kt:72` coerceIn), first-read timeout fallback, back handling |
| Time formatting | `formatDuration`, `untilText`, `timeLeft` | **The shared 12/24 h helper in :core (B2) has no test** [core-old]; Claude/Photos labels; locale digits |

### 1.3 Missing unit tests, by priority

| ID | Prio | Where | Test class / names | Cases |
|---|---|---|---|---|
| T-01 | Must | `AlarmScheduler.kt:109-142` (Robolectric + in-memory Room + `ShadowAlarmManager`) | `AlarmSchedulerRescheduleTest`: `onTime_recomputesInNewZone`, `ringNow_armsPastTime`, `missedOneShot_disablesAndNotifies`, `missedRepeating_notifiesAndArmsNext`, `missedSnooze_clearedAndNotified`, `pendingSnooze_rearmed`, `disabledAlarm_snoozeStillRearmed`, `timer_afterBoot_trustsWallClock`, `timer_clockJump_keepsElapsed`, `concurrentLockedBootAndBoot_singleArm` | Assert `nextAt`/`enabled`/`snoozeUntil` in Room, the next scheduled `AlarmClockInfo.triggerTime`, and that a notification was posted (`ShadowNotificationManager`). Needs an injectable `Clock` (the scheduler calls `ZonedDateTime.now()`/`System.currentTimeMillis()` directly at `:69,193,252`). |
| T-02 | Must | `AlarmScheduler.kt:145-185` | `AlarmSchedulerFireTest`: `oneShotFire_disables`, `repeatingFire_armsNext`, `disabledOrDeletedFire_isStale`, `snoozeFire_clearsAndRings`, `snoozeFire_afterDelete_isStale`, **`snooze_fireBeforeDbWrite_stillRings`** (documents the race in 1.2), `saveAlarm_cancelsPendingSnooze`, `deleteAlarm_cancelsAlarmAndSnooze`, `undoDelete_reArmsSameId`, `addMinute_skipsWhenTimerRunning` | Use `StandardTestDispatcher`; replace `appScope` with an injected scope so the write can be awaited or reordered. |
| T-03 | Must | `Receivers.kt:15-46` (Robolectric) | `AlarmReceiverTest`: `dbThrows_ringsAnyway`, `staleFire_releasesWakeLock`, `legacySnooze_usesExtras`, `systemEvents_bootActionsSetAfterBoot` | Check `RingWakeLock` is held and released (`ShadowPowerManager.getLatestWakeLock()`). |
| T-04 | Must | :core time helper [core-old] | `TimeFormatTest`: `follows24hFlag`, `amPmSuffixLocale`, `hourNoLeadingZeroIn12h`, `midnightAndNoon`, `arabicLocaleDigits` | Covers B2/A13: the one formatter used everywhere. |
| T-05 | Should | `nextOccurrence` (`Time.kt:14-22`) | Extend `TimeTest`: `yearBoundaryRepeatMonday`, `leapDayOneShot`, `zoneChangeBetweenSaveAndFire`, `nowAt235959_999`, `invalidMaskBitsIgnored`, `daysText_nonEnglishLocale` (pins the English-only behaviour until it is localised) | |
| T-06 | Should | `ClaudeRepository.kt` (fake `SecretStore` and fake `ClaudeApi` via the internal constructor; DataStore under `TemporaryFolder`) | `ClaudeRepositoryTest`: `org403_reloadsOrgsAndRetriesOnce`, `auth_stopsAutoPoll_manualStillAllowedAfterFloor`, `keystoreNull_doesNotDisconnect`, `connect_invalid_noWrite`, `connect_storeFailed`, `disconnect_wipesCacheAndOrgs`, `restartWithFreshCache_noRefetchFor5Min`, `selectOrg_forcesRefresh`, `pollWhileVisible_onlyWhenVisible` (Turbine on `state`) | |
| T-07 | Should | `ClaudeApi.kt` (MockWebServer; the `ClaudeApi(client, base, ua)` constructor already allows it) | `ClaudeApiHttpTest`: `sendsCookieUaAccept`, `pathEncoding`, `cfMitigatedHeader_unavailable`, `htmlBody200_unavailable`, `socketTimeout_transient`, `noBodyLogged` (assert PerchLog has no key) | |
| T-08 | Should | `ClaudeApi.kt:83-93` | Extend `SessionKeyTest`: `xsessionKeyPrefix_rejected` (fails today), `caseVariantCookieName`, `embeddedNewline_rejected`, `veryLongKey` | |
| T-09 | Should | `ClaudeUsagePage.kt:186-203`, `PhotoSettingsSection.kt:125` | `LabelsTest`: `durationLabel` (<1m, 59m, 1h 0m, 25h); `agoLabel` (now, 59 min, 23 h, days, negative); `formatInterval` (10 s, 60, 90, 600) | |
| T-10 | Should | `PhotoViewModel.kt` (fake `PhotoProvider`, Turbine, `TestScope`) | `PhotoViewModelTest`: `importAppend_keepsRotation`, `sourceChange_resetsRotation`, `rotatesOnlyWhenVisibleResumedNotHidden`, `swipe_restartsInterval`, `brokenPhotos_skipsOneRoundThenStops`, `noPermission_emptyState` | Needs `GooglePhotosRepository` behind an interface: its `init` launches IO (`GooglePhotosRepository.kt:92-99`). |
| T-11 | Should | `NowPlayingViewModel.kt:211-241` | Extract `trackFrom(metadata, state)` as a pure function and test `titleFallsBackToDisplayTitle`, `artFallbackChain`, `unknownPositionZero`, `canPrevNextFromActions`; Robolectric `ShadowMediaSessionManager`: `attachOnlyWhenVisibleAndResumed`, `accessRevoked_setsNotGranted`, `optimisticPlay_expiresAfter1500ms` | |
| T-12 | Should | `SettingsRepository` [core-old] | `SettingsRepositoryTest` (internal DataStore ctor): `corruptFile_returnsDefaults` (A8), `photoInterval_clamped`, `nightTimes_roundTrip` | |
| T-13 | Must | `RingService.kt:155-157,265` | `BundledToneTest` (Robolectric): `bundledTone_resolves` (fails while `res/raw/perch_alarm` is missing) and `candidateOrder_customThenSettingsThenDefaultThenBundled` (extract the list builder) | |
| T-14 | Nice | `Wheel.kt`, `AlarmEditor.kt:139-148` | `TwelveHourWheelMapping`: `12AM→0`, `12PM→12`, flipping AM/PM keeps the hour, `step` at the ends of a non-looping wheel | |
| T-15 | Nice | `MainActivity.kt:72-74` | `FirstReadTest`: DataStore hangs → page 0 within 500 ms; throws → 0 | |

### 1.4 Instrumented and Compose UI tests (`src/androidTest`, `HiltAndroidRule` + `createAndroidComposeRule<MainActivity>`)

| ID | Prio | Test | Steps / asserts |
|---|---|---|---|
| T-20 | Must | `RoomMigrationTest` (feature-timer) | `MigrationTestHelper(instrumentation, TimerDatabase::class.java)`: `migrate1To2` (snooze defaults to 1), `migrate2To3` (nextAt/snoozeUntil/endElapsed null, rows kept), `migrate1To3_all`, and `openWithAllMigrations` via `Room.databaseBuilder(...).addMigrations(MIGRATION_1_2, MIGRATION_2_3)`. **Blocker:** `schemas/` holds only `2.json` and `3.json`. Regenerate `1.json` from the v1 commit (preferred), or create v1 with raw SQL (the v2 `createSql` minus `snooze`, `PRAGMA user_version=1`) and then `runMigrationsAndValidate(name, 3, true, ...)`. Add `androidTestImplementation(libs.room.testing)`. |
| T-21 | Must | `RingingScreenTest` (feature-timer) | Launch `RingingActivity` with `RingService.current` seeded: Stop calls `RingService.stop` and finishes; Snooze appears only when `canSnooze` and is hidden for a timer; "+1 min" only for a timer; Back does nothing (C6); the activity finishes when `current` becomes null. Repeat at font scale 1.3 and 2.0 and assert Stop `isDisplayed()` (see AX-01). |
| T-22 | Must | `AlarmEditorSaveTest` | Open Timer page → "Add alarm" → set the wheels via the semantics custom actions "Increase"/"Decrease" → toggle Mon and Fri (Role.Checkbox) → Save. Assert a Room row (hour, minute, mask 0b10001, enabled) and a scheduled `AlarmClockInfo` (`AlarmManager.nextAlarmClock`). Also: edit → Delete → Undo restores the same id. |
| T-23 | Must | `PagerNavigationTest` (app) | Swipe left 4 times → each page's anchor node is displayed; `PageVisibility.current` matches; dots description reads "Page N of 5"; Back from page 3 returns to Clock; Back on Clock does not finish; relaunch restores the last page. |
| T-24 | Must | `LongPressSettingsTest` (app) | Long-press on an empty area of Clock, Claude and Photos → Settings shown. Long-press on an alarm row → delete menu, not Settings (`consumeDown`). Gear on Clock opens Settings. Back closes Settings. |
| T-25 | Should | `NotificationAccessAbsentTest` (feature-media) | With the listener not granted (default on a test device): "Perch needs notification access…" and "Open settings" are shown. "App info" is shown only when not installed from Play on API 33+. Tapping fires `ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS` (Espresso-Intents). |
| T-26 | Should | `ClaudeStatesUiTest` | Fake repo state → each `ClaudeUiState` text; "Open Settings" button present; STALE tag after 15 min. |
| T-27 | Should | `SecretStoreInstrumentedTest` (core, real Keystore) | put/get round-trip; corrupt blob → null; on a Keystore error the value is not wiped (A14) [core-old]. |
| T-28 | Should | `AlarmEndToEndTest` (UiAutomator, on the device) | Alarm at now+2 min, screen off → full-screen ringing activity over the lock screen within 5 s of the minute; Snooze → fires 5 min later; reboot (`adb reboot`) with an alarm 3 min out → rings (locked boot). |
| T-29 | Nice | `AccessibilityChecksTest` | `AccessibilityChecks.enable()` (Espresso) / Compose `enableAccessibilityChecks()` across all 5 pages and Settings, in day and night themes. |

### 1.5 Tooling

- **Turbine** (already declared) for `StateFlow` assertions in the ViewModels and repositories, with `kotlinx-coroutines-test` `runTest` and a `MainDispatcherRule`.
- **MockWebServer** (in the catalog) for `ClaudeApi` and `GooglePhotosRepository`.
  - Photos first needs `API` (`GooglePhotosRepository.kt:405`) and the OkHttp client (`:78`) injectable.
  - Script these cases: session poll, `mediaItemsSet`, paginated `mediaItems`, a 403 on download leading to a re-list (F1), a 429/5xx backoff, and a 404 for a closed picker.
- **Robolectric** (`testOptions.unitTests.isIncludeAndroidResources = true`) for AlarmScheduler, the receivers, RingService, MediaSession and notifications.
- **Room testing:** `room-testing` for MigrationTestHelper, plus `Room.inMemoryDatabaseBuilder` for scheduler tests.
- **Compose UI test** (`ui-test-junit4`, already in `:app`), with `hilt-android-testing` and a `HiltTestRunner`.
- **Macrobenchmark and Baseline Profile:**
  - Create a new `:benchmark` module (`com.android.test`) and add `androidx.baselineprofile` to `:app`. Add `profileinstaller` to `:app`.
  - Run `BaselineProfileGenerator` over startup and a 5-page swipe. Section 2 has the targets.
- **Testability refactors** (small, unblock T-01/02/06/10):
  - Inject `java.time.Clock` into AlarmScheduler, ClaudeRepository and PhotoViewModel.
  - Wrap AlarmManager behind an `AlarmArmer` interface.
  - Inject the CoroutineScope that replaces `appScope`/`scope`.
  - Put `GooglePhotosRepository` behind an interface without `init` side effects.

---

## 2. Performance and battery (always-on display)

### 2.1 Findings

| ID | Prio | File:line | Finding | Fix |
|---|---|---|---|---|
| PF-01 | Should | `Shell.kt:92,116` | `ticker.now` is read at the root of `PerchShell` to compute the burn-in offset, so the whole shell body recomposes every minute; `offset(x.dp, y.dp)` takes values read during composition. | Read the minute inside `Modifier.offset { IntOffset(...) }` (layout phase only), or hoist the burn-in into its own small composable. |
| PF-02 | Should | `Shell.kt:103,125-126` | `chromeAlpha` is read during composition (`.alpha(chromeAlpha)` and `chromeAlpha > 0f`), so the root recomposes on every frame of each 600 ms fade. Every touch restarts it (`LaunchedEffect(touches, …)` `:98`). | Use `graphicsLayer { alpha = chromeAlpha }`. Keep the gear composed and gate only its visibility (this also fixes AX-05). |
| PF-03 | Should | `TimerPage.kt:315-372` | The countdown `remaining` is read at the `TimerPane` level, so the whole `BoxWithConstraints` (a subcomposition) with ring, labels and buttons recomposes once per second while visible. This is already gated by visibility (C19). | Pass `{ remaining }` into the Canvas draw lambda and move the time Text into a leaf composable; derive `fraction` inside `drawBehind`. |
| PF-04 | Should | `PhotoFramePage.kt:73,109,197` | The indeterminate `CircularProgressIndicator` (`Loading()`) runs an infinite animation. With `beyondViewportPageCount = 1` (`Shell.kt:148`), the Photos page stays composed while Claude (page 4) is on screen, so a loading or first-decode spinner keeps scheduling frames off-screen. | Show the spinner only when `PageVisibility.isVisible(PHOTOS)`, or use a static placeholder. Confirm with Layout Inspector recomposition counts and `dumpsys gfxinfo` while on page 4. |
| PF-05 | Should | [core-old] `ClockTicker.kt:41,44` | `TIME_TICK` is registered on the application context for the process lifetime, plus a forever minute loop on `Dispatchers.Default`. While the screen is on and Perch is backgrounded but cached, the process is woken every minute. `ClaudeRepository.state` (`ClaudeRepository.kt:75-78`, `Eagerly`) re-derives each tick as well. | Register in `ProcessLifecycleOwner` ON_START and unregister ON_STOP (alarms don't need it). Use `WhileSubscribed` for the Claude state. |
| PF-06 | Should | `NowPlayingPage.kt:85-93` | The one-second loop also calls `vm.refreshVolume()`, which makes two `AudioManager` binder calls per second while visible. | Observe `android.media.VOLUME_CHANGED_ACTION` or a `Settings.System` ContentObserver; keep the one-second tick for the progress bar only (it is already isolated in `Progress`). |
| PF-07 | Should | `PhotoImages.kt:15,21` | The 200 MB Coil **disk** cache never serves Perch's `file://`/`content://` photos (Coil disk-caches only network fetches), so it is dead weight. The memory cache is left at the default. Each decode is full-screen (2400x1080 ARGB, about 10 MB) and Crossfade holds two. | Drop the disk cache or size it small. Set `memoryCache { maxSizePercent(0.15) }`, `.scale(Scale.FILL)` and `precision(INEXACT)` explicitly on `photoRequest`, so the preload (`:89`) and `AsyncImage` share one key and a 4:3 local photo isn't decoded with FIT and then upscaled (verify on the device by comparing sharpness). |
| PF-08 | Nice | `NowPlayingViewModel.kt:243-252`, `MediaLogic.kt:41` | Art is downscaled to ≤1024 px (about 4 MB) and shown at about 400 dp ≈ 1020 px, which is correct. `Track` holds the Bitmap in a `StateFlow` and is an unstable data class, so `Player` can't skip. | Mark `@Immutable` or wrap the bitmap; fine as is. |
| PF-09 | Should | `MainActivity.kt:72` | `runBlocking` on main for up to 500 ms before `setContent`, on every cold start. | Keep the bound, but measure it in the startup benchmark (TTID). If DataStore p90 is above 50 ms, start on Clock and `scrollToPage` after the read. |
| PF-10 | Should | `MainActivity.kt:125-128` [core-old for `KeepScreenOn`] | Keep-screen-on is correct (EXTRA_PLUGGED covers 80% charge hold). In "Always" mode unplugged there is no battery guard: nothing dims or warns. Night brightness only applies within night hours. | When unplugged with "Always": dim to the night level after N idle minutes, or warn in Settings ("drains about X%/h"). |
| PF-11 | Nice | `GooglePhotosRepository.kt:251` | The picker poll keeps running in the background for the whole session timeout (by design, "ponytail"). Downloads hold no wakelock and are not a foreground service (F2 partial). | Fine for a desk device that is plugged in. If needed later, use a `dataSync` FGS. |
| PF-12 | Nice | `RingingActivity.kt:47-52` | The ringing clock reformats every second, but it shows HH:mm. | Tick on the minute (`ClockTicker`). |
| PF-13 | Should | `Receivers.kt:78`, `RingService.kt:122-130,135-141` | The wakelock lifecycle is sound: 60 s partial, handed from receiver to service, released after `play()`; then `MediaPlayer.setWakeMode` until stop or the 10-minute auto-stop. One gap: on the `startForeground` failure path (`:125-130`) it returns without `RingWakeLock.release()`, so it is held until the 60 s timeout. | Release it in that branch too. |
| PF-14 | Should | `Shell.kt:148` | `beyondViewportPageCount = 1` keeps three pages composed, so the neighbours' flows stay subscribed (Room alarm/timer observers, the Claude poll collector, the Photos VM). Polling is correctly gated by `PageVisibility`. | Keep it, but add the Macrobenchmark swipe test to prove a cold neighbour isn't janky; pages 3-5 could use `key`ed lightweight placeholders until settled. |
| PF-15 | Should (burn-in) | `ShellLogic.kt:328-340`, `Shell.kt:116` | Burn-in is a ±12 dp Lissajous (about ±31 px at 2.55x, tested) and the chrome fades after 8 s. The huge clock digits (`ClockPage.kt:130-157`, blue `#7FADF2` at full luminance) stay largely in place for hours, because a digit stroke is wider than the shift. The corner clock and Photos clock pill also stay put. | Add a slow luminance breath (for example −15% for 10 s every 10 min) or alternate the digit weight, and shift the corner clock on its own path. In the night theme, also cap the digits' luminance. Soak-test 8 h with a grey-field check for image retention. |

### 2.2 Baseline profile and Macrobenchmark plan

- **Modules:**
  - Add `:benchmark` (`com.android.test`, `targetProjectPath = ":app"`, a `benchmark` build type that is not debuggable and is minified like release).
  - Add `androidx.baselineprofile` to `:app` and `:benchmark`.
  - Add `androidx.profileinstaller:profileinstaller` to `:app`, because the app is sideloaded and Play does not install cloud profiles.
- **`BaselineProfileGenerator`:**
  1. `pressHome(); startActivityAndWait()`.
  2. Swipe the pager left 4 times, then right 4 times.
  3. Long-press → Settings → scroll → Back.
  4. Open the Add Alarm editor → Cancel.
- **`StartupBenchmark`** (`StartupTimingMetric`): COLD/WARM/HOT, with `CompilationMode.None()`, `Partial(BaselineProfileMode.Require)` and `Full()`, 10 iterations each.
- **`PagerSwipeBenchmark`** (`FrameTimingMetric`): 20 alternating flings across all 5 pages, plus a 30 s idle on Clock and on Timer with a running timer, which catches PF-03.
- **`IdleBatteryTrace`** (`PowerMetric` on supported devices, else a Perfetto trace): 10 minutes idle on each page.

**Targets on the RMX3381 (release + profile).** Measure the baseline first; these are the gates:

| Metric | Target |
|---|---|
| Cold start TTID (median / p90) | **< 600 ms / < 800 ms** (requires the PF-09 read ≤ 50 ms) |
| Warm start TTID | < 250 ms |
| Baseline-profile gain vs `None` | ≥ 20% on cold start |
| Pager swipe janky frames (`frameOverrunMs > 0`) | **< 2%** of frames; p99 `frameDurationCpuMs` < 12 ms (60 Hz budget 16.7 ms) |
| Idle recompositions on Clock | ≤ 1 per minute (Layout Inspector); 0 frames between minute ticks |
| Timer page, timer running | ≤ 1 frame/s; no other subtree recomposes |
| Battery, plugged in, Clock page, screen on | App CPU < 1% average, no partial wakelocks, 0 network (`dumpsys batterystats`) |
| Battery, unplugged, Clock page, 50% brightness | Total ≤ 8%/h, of which app-attributable (non-screen) ≤ 0.5%/h |
| Battery, unplugged, screen off (no ring) | < 0.3%/h; wakelock time 0; alarm wakeups = scheduled alarms only |
| Ring | Wakelock ≤ 10 min per ring; released ≤ 1 s after Stop |

**How to measure:**
- `adb shell dumpsys batterystats --reset` → run for 60 min → `adb bugreport` → Battery Historian.
- `adb shell dumpsys gfxinfo com.perch.app framestats`.
- Perfetto with the `power.rails` and `android.surfaceflinger.frametimeline` data sources.

---

## 3. Accessibility and localization

### 3.1 Findings

| ID | Prio | File:line | Finding | Fix |
|---|---|---|---|---|
| AX-01 | **Must** | `RingingActivity.kt:53-75` | The ringing screen is a non-scrolling `SpaceEvenly` Column: 40 sp label + 160 sp time + fixed 88 dp buttons. At font 1.3x it needs about 406 of 423 dp. With "Largest" font plus a larger *display size* (Android 13 density bump), the Stop row overflows and clips. Stop is safety-critical (the notification Stop is the only fallback). Labels are fixed at 30 sp in 88 dp. | Size the time from constraints (as in `BigTime`), cap the label to 2 lines, keep the buttons anchored at the bottom with `Modifier.weight` above, and use `heightIn(min = 88.dp)`. Add the T-21 font-scale test. |
| AX-02 | **Must** | `ClockPage.kt:143-148` | `BigTime` emits one `Text` per character, so TalkBack reads "1", "2", ":", "3", "0" as separate stops. | `Modifier.clearAndSetSemantics { contentDescription = <localized time> }` on the `BoxWithConstraints`. |
| AX-03 | **Must** (re-verify) | [core-old] `Theme.kt:36-37` | Night palette contrast on black, measured: NightOnBackground `#A8352C` **3.21:1**; NightMuted `#7A2620` **2.13:1** (2.01:1 on NightSurface); NightRed 4.84:1; NightHairline 1.30:1. At night brightness 0.05 the effective contrast is even lower. ISSUES says A4 is fixed on the branch, but the snapshot's core is old. | Re-measure on the branch. Body text must be ≥ 4.5:1 and large/numeric text ≥ 3:1; for example NightMuted ≥ `#B0413A`. |
| AX-04 | Should | `TimerPage.kt:471-472`, `Wheel.kt:146-148`, `NowPlayingPage.kt:221` | Alpha-dimmed text: a disabled alarm row is 0.6 × Muted on Surface = **2.72:1** (night **1.42:1**). Wheel rows at d=1 are 2.83:1 and at d=2 1.48:1 (decorative, acceptable). A disabled transport button is 0.38 alpha. | Disabled alarms ≥ 3:1: use Muted without alpha plus a strikethrough or "Off" state text. |
| AX-05 | Should | `Shell.kt:126-136` | The pages 2-5 gear is **removed from composition** once `chromeAlpha` reaches 0 (8 s idle). TalkBack explore-by-touch sends hover events, not pointer downs, so `touches++` (`:111`) never fires and the gear never returns for TalkBack users. Settings then stays reachable only from the Clock page gear or the Claude/Photos long-press. | Keep it composed (alpha only), or keep the chrome visible while `AccessibilityManager.isTouchExplorationEnabled`. Also add a `customActions("Open settings")` on the pager. |
| AX-06 | Should | `PhotoFramePage.kt:148-155` | The photo "Hide photos"/"Remove" pills are a `Text` with `clickable` and 10 dp vertical padding: 24 sp line + 20 = **44 dp** < 48 (foundation `clickable` doesn't enforce a minimum). | `heightIn(min = 48.dp)` or `minimumInteractiveComponentSize()`. |
| AX-07 | Should | `ClaudeSettingsSection.kt:86-94` (org radio rows), `:73-81` ("Show Claude usage" row), `SettingsScreen.kt:183-191` ("Dim at night" row) | Rows use `RadioButton/Switch(onClick/onCheckedChange = null)`, which drops M3's 48 dp minimum. The rows end up about 28 dp (org), about 32 dp (Claude switch) and about 40 dp (night switch, 4 dp padding). | `heightIn(min = 48.dp)` on the toggleable/selectable Row. Verify with Accessibility Scanner. |
| AX-08 | Should | `PhotoFramePage.kt:97-107` | Next/previous photo is a vertical drag only; the overlay toggle is a tap; the image has `contentDescription = null` (`:109`). There are no semantics actions. | `semantics { customActions = listOf("Next photo", "Previous photo", "Show/Hide caption") }`; describe the photo by its caption/date. |
| AX-09 | Should | `NowPlayingPage.kt:154` | The art tap target has an `onClickLabel` but no label, so TalkBack says "Unlabeled, button". | `semantics { contentDescription = "Album art" }`; label "Open ${appName}". |
| AX-10 | Should | `NowPlayingPage.kt:209-213` | In RTL the transport Row mirrors (Next lands on the left) while the Canvas glyphs don't, so the arrows point the wrong way. | Wrap Controls in `LocalLayoutDirection provides Ltr` (media controls aren't mirrored). |
| AX-11 | Should | `AlarmEditor.kt:136-150,233-238` | The hour : minute wheels sit in a plain Row, so RTL shows minute:hour. | Force LTR, as `BigTime` already does (`ClockPage.kt:131`). |
| AX-12 | Should | `TimerPage.kt:159-193,291-300` | Notice banners (Ringing, "Deleted alarm" + Undo, Snoozed, permission problems) appear silently, and Undo lasts 6 s (`TimerViewModel.kt` `UNDO_MS`), which is too short with TalkBack. | `liveRegion = LiveRegionMode.Polite` on Notice; use `AccessibilityManager.getRecommendedTimeoutMillis(6000, FLAG_CONTENT_CONTROLS)`. Also make the Photos import status (`PhotoFramePage.kt` GoogleEmptyTile) a live region. |
| AX-13 | Should | `TimerPage.kt:358-364`, `Wheel.kt:147`, `RingingActivity.kt:64-73` | Font-scale survival: the countdown is `72.sp * scale`, so it scales with *both* ring size and fontScale. On the target at 1.3x, "25:00" is about 268 dp in a ring of about 255 dp and overlaps the Cancel/Start circles. Wheel digits are 44 sp in fixed 56 dp rows (about 68 dp of line at 1.3x) and clip. CircleButton labels ("Resume" at 20 sp × 2) clip in 72 dp. | Use dp-derived sizes for display numerals (`with(density) { dp.toSp() }`, as BigTime does); `heightIn` the wheel rows or scale `RowHeight` with fontScale; use icons in the circle buttons. |
| AX-14 | Should | `ClaudeUsagePage.kt:81,119` | "Unavailable" tells TalkBack users to "Pull to retry" with no button. The whole usage column is a `combinedClickable` with no action labels. | Add a Retry button; `onClickLabel = "Refresh"` and `onLongClickLabel = "Open settings"`. |
| AX-15 | Should | (none found) | Repo-wide there is no `semantics { heading() }`. Section titles (Settings sections, "Alarms", Claude titles) can't be navigated by heading. | `Modifier.semantics { heading() }` on `SettingsSection` titles (`SettingsScreen.kt:128`), on "Alarms" (`TimerPage.kt:431`) and on page titles. |
| AX-16 | Nice | `ClockPage.kt:94`, `SettingsScreen.kt:106`, `TimerPage.kt:434-439`, `RingingActivity.kt:64` | `clickable` without `Role.Button` (Clock gear). The "← Back" glyph is read aloud. "+" text is read after "Add alarm". "Snooze 5" is ambiguous. | Add a Role; `contentDescription = "Back"`; `clearAndSetSemantics` on "+"; "Snooze 5 minutes". |
| AX-17 | Should (TalkBack order) | `Shell.kt:118-136`, `PageScaffold.kt:44-45` | Order is page content → dots ("Page N of 5") → gear, with the corner clock read last on every page. That is acceptable, but on Timer the corner clock comes after the whole alarm list. | `isTraversalGroup` per page plus `traversalIndex = -1f` for the corner clock, or leave as is. Verify with TalkBack (script step 34). |
| AX-18 | Should (L10n) | all modules, see 3.3 | Almost all UI text is hardcoded. Only `:feature-clock` uses `strings.xml` (6 strings). `daysText` returns English presets in every locale (`Time.kt:38-44`). Plurals are hand-rolled ("1 year ago", "$min min ago"). | Move to `res/values/strings.xml` per module with `<plurals>`. Lint `HardcodedText` won't catch Compose literals, so add a review checklist or detekt rule. |
| AX-19 | Should (L10n) | `PhotoFramePage.kt:173`, `ClaudeUsagePage.kt:182-183`, `TimerPage.kt:531-534`, `MediaLogic.kt:16-19` | Fixed patterns: `"d MMM yyyy"`; `"EEE " + time` without a locale-aware skeleton; `"%02d:%02d".format` with the default locale (Arabic-Indic digits, which Oswald may lack, so a fallback font mixes with the big clock's ASCII digits). | `DateTimeFormatter.ofLocalizedDate(MEDIUM)` / `DateFormat.getBestDateTimePattern(locale, "EEEhmm")`; choose one digit policy app-wide. |
| AX-20 | Should (12/24 h) | [core-old] `PageScaffold.kt:56`; `ClockPage.kt:65-72`; `TimerPage.kt:474-482`; `AlarmEditor.kt:137-149`; `SettingsScreen.kt:242`; `AlarmScheduler.kt:234`; `PhotoFramePage.kt` ClockPill | Every screen now asks a shared helper, except the AlarmRow and editor, which use their own `to12h` path (consistent, and tested at T-14). The old core corner clock caches `is24HourFormat` in `remember {}` with no key, so it is stale after the user toggles the system setting. I couldn't verify that `rememberIs24Hour` observes `ACTION_TIME_CHANGED`/`EXTRA_TIME_PREF_24_HOUR_FORMAT`, because the helper isn't in the snapshot. | Observe `Settings.System.TIME_12_24` with a ContentObserver in the helper; add T-04 and script step 38. |
| AX-21 | Nice | `MainActivity.kt` / manifest `android:supportsRtl="true"` | Pager order flips in RTL (expected); BigTime is forced LTR. Untested otherwise. | Run the script in `ar` or with "Force RTL layout direction" (step 37). |

### 3.2 Touch targets (48 dp), checked

| OK (≥ 48 dp) | Below 48 dp |
|---|---|
| Clock gear 10+28+10 (`ClockPage.kt:94`); Shell gear IconButton 48; Timer CircleButton 72, Pill 48, Add 48, DayChip 48, Wheel row 56, AlarmRow ≥ 88; ringing buttons 88; media 56/72; M3 TextButton/Slider/Switch with callbacks; Photos SourceRow 24+24 | Photos pills about 44 (AX-06); Claude org rows about 28, Claude switch row about 32, night switch row about 40 (AX-07) |

### 3.3 Hardcoded user-facing strings per module

**Method:** I counted quoted literals in `src/main` that start with a capitalised word or a sentence fragment (for example `"in "` or `"of "`), excluding SQL, URLs, log tags, JSON keys, annotations, comments and regexes. Expect roughly ±10%. Everything counted is hardcoded in Kotlin. The `strings.xml` column counts the strings that are already resources.

| Module | Hardcoded literals | `strings.xml` |
|---|---|---|
| :app | ~49 | 0 (no values/strings.xml) |
| :core | ~1 | 0 |
| :feature-clock | 0 | **6** |
| :feature-timer | ~110 (includes notification channel names and titles, and `Missing` messages) | 0 |
| :feature-media | ~13 | 0 |
| :feature-claude | ~57 | 0 |
| :feature-photos | ~78 (includes Google import status and error messages) | 0 |
| **Total** | **~308** | **6** |

---

## 4. Manual pre-launch test script

The walk takes about 45 minutes on the RMX3381. Setup before step 1:
- Release APK installed over the previous build.
- Wireless adb attached.
- Phone plugged in, landscape on a stand.
- Battery not exempted yet.
- TalkBack off unless a step says otherwise.

Tick each box.

**A. Install, start, shell (6 min)**
1. ☐ `adb install -r app-release.apk`. Open Perch. It opens on the last page you used, with no crash and no system bars.
2. ☐ `adb shell am start -W com.perch.app/.MainActivity` (cold, after `am force-stop`). Note TotalTime: target < 800 ms.
3. ☐ Swipe through all 5 pages and back. Nothing blank or stuttering; dots follow; corner clock on pages 2-5 only.
4. ☐ Wait 10 s without touching. Dots and gear fade. Touch: they return.
5. ☐ Back on page 3 goes to Clock. Back on Clock does nothing (the app stays).
6. ☐ Long-press an empty area on Clock: Settings opens. Back closes it. Gear on page 2 also opens Settings.

**B. Clock (3 min)**
7. ☐ The time matches the status bar within the same minute. Lock the screen for 2 min, unlock: the time is current immediately (A1).
8. ☐ Day and date are correct. With an alarm set, the next-alarm line shows the time and "in X h Y min"; for an alarm 2 days out it shows the day name and "in N d H h".
9. ☐ Pull the charger: the screen sleeps on the system timeout (Keep screen on = When charging). Plug it back in: it stays on.

**C. Timer & alarms (10 min)**
10. ☐ Timer page: tap "5 min". The countdown ticks once a second, the ring shrinks, and Pause/Resume/Cancel work. On first use the notification permission prompt appears.
11. ☐ Start "Custom" 0 h 1 min. Swipe to page 4 and wait: it rings over the pager with sound and vibration. "+1 min" restarts it; Stop ends it.
12. ☐ Add alarm: set now + 2 min with the wheels, label "QA", repeat Mon/Fri (chips), Snooze on, Save. A toast says "Alarm in 2 min" (or 1). The row shows time, label and days.
13. ☐ Lock the screen. At the minute, the full-screen ringing screen lights up over the lock screen within 5 s.
14. ☐ Back does nothing on the ringing screen. Tap Snooze: the banner shows "Snoozed: QA until hh:mm", and the Clock next-alarm line shows "(snoozed)".
15. ☐ "Cancel snooze" on the banner: the banner disappears and nothing rings 5 min later. (Or let it ring at +5 min, then tap Stop.)
16. ☐ While ringing, swipe the notification away: it comes back with Stop (C6).
17. ☐ Long-press the QA row → Delete → Undo within 6 s: it is restored with the same settings.
18. ☐ Edit an alarm, change the sound to a downloaded file: no "can't open" warning. Pick an unreadable one, if you have one: the warning shows.
19. ☐ Set alarm volume to 0: the banner says "Alarm volume is off". "Turn up" raises it.
20. ☐ Settings › Keep alarms reliable: every row has a status. "Allow auto-launch" opens the realme screen; turn it on; tap "I've turned these on".
21. ☐ Alarm at now + 4 min, then `adb reboot`, and don't unlock: it rings on the lock screen (direct boot).
22. ☐ Alarm at now + 2 min, power off for 15 min, power on: a "Missed alarm" notification appears and the one-shot is switched off.

**D. Now playing (5 min)**
23. ☐ Without notification access, page 3 shows "needs notification access", "Open settings" and, because the APK is sideloaded, the restricted-settings steps plus "App info". Follow the steps and grant access.
24. ☐ Play Spotify or YouTube Music: the art, title, artist, app name and progress appear. Prev/Play/Next work; Play/Pause flips instantly.
25. ☐ Drag the volume: the phone's media volume follows with no snap-back. Press the hardware volume keys: the slider follows within 1 s.
26. ☐ Tap the art: the player app opens. Stop the music: "Nothing playing" plus "Open music app".

**E. Claude usage (5 min)**
27. ☐ Not connected: page 4 shows "Connect Claude" with an Open Settings button.
28. ☐ Settings › Claude: paste a wrong key, then Connect. Page 4 says "Claude didn't accept this key".
29. ☐ Paste a valid key. Within about 10 s: plan, session %, weekly %, reset times, "Updated just now". Compare the % with claude.ai › Usage (E2).
30. ☐ Tap twice quickly: the toast says "Already up to date…". Turn on airplane mode for 20 min: "STALE" plus a problem line, and the numbers are greyed out.
31. ☐ Turn "Show Claude usage" off: "Claude usage is off". Disconnect: "Connect Claude"; the key is gone after an app restart.

**F. Photos (5 min)**
32. ☐ Local: put 3 images in Pictures/Perch and allow access. They rotate at the set interval with a cross-fade; swipe up and down for next/previous; tap toggles the caption; the clock pill shows.
33. ☐ Google: "Use Google Photos" → Add photos → pick 30 → Done → return. You see "Downloading N of 30", photos appear as they land, "Remove" deletes one, "Hide photos" shows a plain tile, and the setting survives a restart.

**G. Night, a11y, locale (6 min)**
34. ☐ Settings: set the night window to now−1 min … now+30 min. The palette turns red, brightness goes to the night level, and muted text is still readable at 1 m. Restore the window afterwards.
35. ☐ TalkBack on, on each page:
    - Clock reads the time once, not digit by digit (AX-02).
    - Transport buttons, Volume, Add alarm, switches and day chips are all labelled.
    - The Settings gear is reachable on pages 2-5 after 10 s (AX-05).
36. ☐ Font size Largest and Display size Large (Settings › Display):
    - Ringing screen: Stop fully visible (fire a 1 min timer; AX-01).
    - Timer countdown inside the ring.
    - Wheel digits not clipped.
    - Music layout not overflowing.
    - Restore the sizes afterwards.
37. ☐ Developer options › Force RTL. The clock digits stay LTR; check transport arrows (AX-10) and editor wheels hour-then-minute (AX-11). Turn it off afterwards.
38. ☐ System Settings › Time › 24-hour toggle while Perch is open. The big clock, corner clock, alarm rows, editor, Settings night times and Photos pill all switch within a minute and agree (AX-20).

**H. Soak and battery (start now, check at the end)**
39. ☐ `adb shell dumpsys batterystats --reset`. Leave it on the Clock page, plugged in, for 30 min. Then:
    - `dumpsys batterystats com.perch.app` shows no partial wakelocks except during a ring and no network.
    - `dumpsys gfxinfo com.perch.app` shows ≤ 1 frame/min while idle.
40. ☐ Check the logs in Settings: no key, cookie or token values appear (redaction).
