# Perch review: issues (Phase 2)

There are six audits: A Shell, B Clock, C Timer & alarms, D Now playing, E Claude usage, F Photos.
- **Roles:** PM, Designer and UI/UX Engineer.
- **Method:** every audit worked from the code; no device was attached. I re-checked every P1 against the code myself.
- **Baseline:** main @ 98319a7. 58 unit tests pass. Lint shows 0 errors and 14 warnings.

## Summary

**Counts after de-duplication.** Five duplicates were merged, so 90 issues remain:

| Severity | Count |
|---|---|
| P0 blocker | 0 |
| P1 major | 11 |
| P2 minor | 39 |
| P3 polish | 38 |
| No action (informational) | 2 |

**The 3 biggest themes**
1. **Alarm reliability on a real phone (C1, C2, C3, C4, C5, C6, C8).** Scheduling itself is solid: `setAlarmClock`, direct boot, Room migration. The risks are around it:
   - realme/ColorOS killing or not auto-starting Perch.
   - Alarm volume at 0.
   - Missed one-shot alarms silently moving to the next day.
   - A snooze that outlives a deleted alarm.
2. **Glanceability and consistency (A1/B1, B2/A13, A3, A4/E15, B5, B8, D1).**
   - The clock can show the old time for up to a minute after the screen wakes.
   - 12/24 h is mixed between screens.
   - Night text is near-invisible.
   - The burn-in shift is too small.
   - Some text is too small for 2 m, and the music layout overflows on small or zoomed screens.
3. **Robustness of the integrations (F1, F2, F3, E3/A14, E4, A8, D3, D12).**
   - Google Photos imports die on expired links, process death or one network blip.
   - A transient Keystore error deletes the Claude key.
   - A wrong key is reported as "expired".
   - A corrupt settings file crash-loops the app.

**Top 5 quick wins (S effort, high impact)**
1. **A1/B1:** refresh the clock on screen-on and resume.
2. **C2:** warn and offer "Turn up" when alarm volume is 0.
3. **A8:** DataStore corruption handler and a safe first-frame read (prevents a crash loop).
4. **A4/E15:** raise night-mode muted and secondary colours to a readable contrast.
5. **A14/E3:** only wipe the Claude key when it is truly invalid.

## P1 (major)

| ID | Area | Role | Title | Evidence | Fix | Effort | Batch |
|---|---|---|---|---|---|---|---|
| A1 (=B1) | Shell/Clock | PM, Eng | Clock shows the old time for up to 60 s after the screen wakes | `ClockTicker.kt:32-51`. Only TIME_TICK, TIME_CHANGED and TIMEZONE_CHANGED are registered; the `delay` loop pauses in deep sleep; nothing refreshes on resume or SCREEN_ON. Verified. | Register SCREEN_ON and USER_PRESENT; add `refresh()` called on ON_START | S | 0 |
| A8 | Shell | Eng | A corrupt settings DataStore crash-loops the app at launch | `SettingsRepository.kt:21` has no corruption handler, and `MainActivity.kt:55` calls `runBlocking { lastPage.first() }` in onCreate. Verified. | Add `ReplaceFileCorruptionHandler`; runCatching plus a timeout around the first read, default 0 | S | 0 |
| B2 (=A13, +B4) | Clock/consistency | PM, Designer | 12/24 h is mixed | Big clock and alarm line use fixed `HH:mm` (`ClockPage.kt:45,57,85`). Corner clock, editor and ringing screen follow the system (`PageScaffold.kt:56`, which is also stale because `remember` has no key). Settings prints `%02d:%02d`. | One shared `timeFormatter()` in :core used everywhere; follow the system setting (owner question Q1) | S | 0 + 2 |
| C1 | Alarms | PM, Eng | No guidance for OEM background killers; after a reboot, alarms stay unarmed until Perch is opened on ColorOS | `feature-timer/AndroidManifest.xml:33-43`. ColorOS skips BOOT_COMPLETED without auto-launch, and swipe-away force-stops the app. | A "Keep alarms reliable" card in Settings and a Timer banner, with OEM deep links (auto-launch, battery) and a fallback; add QUICKBOOT_POWERON; device test | M | 0 (Settings card) + 1 (banner, receiver) |
| C2 | Alarms | PM, Eng | Alarm volume 0 means a silent alarm (vibration only) with no warning | `RingService.kt:109-139` never checks `STREAM_ALARM`. Verified, no matches. | `Missing.ALARM_VOLUME` banner with "Turn up" (Q6: also raise to a floor while ringing?) | S | 1 |
| D1 | Now playing | Eng | Player column overflows on a 360 dp-tall phone or at 1.3x font; no slack even on the test phone | `NowPlayingPage.kt:138-156`, about 374 dp stacked. | Size to height with BoxWithConstraints: compact the title, hide album/volume when short | M | 3 |
| D2 | Now playing | Eng | Transport buttons, art tap and volume have no semantics | `NowPlayingPage.kt:198-217` are Canvas glyphs in a clickable Box. Verified, no `contentDescription`. | Add role and contentDescription ("Previous", "Pause", "Next", "Open Spotify", "Volume") | S | 3 |
| E1 | Claude | PM | Data comes from undocumented claude.ai web endpoints using the session cookie | `ClaudeApi.kt:23-48`. It can break or be blocked at any time, and the terms are unclear. | Keep as best effort (failures already show "Usage unavailable"); owner decision Q7 | S | — |
| F1 | Photos | Eng | Picker download links expire after about 60 min during a big import; the import aborts with a misleading "Google Cloud setup" 403 message | `GooglePhotosRepository.kt:204,266`. Verified: a 403 on download throws the Cloud-setup message. | On a 403 during download, re-list the session for fresh links and retry; keep the setup message for session calls only | M | 5 |
| F2 | Photos | PM | The import isn't persisted or foreground; process death loses the user's pick and leaves `.part` files | `GooglePhotosRepository.kt:74-76,126-140` | Persist the session id; resume on next start; clean stale `.part` files; optionally a short `dataSync` foreground service | M | 5 |
| F6 | Photos/privacy | PM | No way to hide or pause memories, or drop one photo, on a screen anyone can see | `PhotoFramePage.kt:96-109`; Settings only has "Remove all" | A quick hide/pause toggle and "Remove this photo" (Q4) | M | 5 |

## P2 (minor)

| ID | Area | Title | Files | Fix | Batch |
|---|---|---|---|---|---|
| A2 | Shell | Back on the pager exits the app | Shell.kt:71 | BackHandler goes to the Clock page, or swallow back (Q3) | 0 |
| A3 | Shell | Burn-in shift is ±4 px (about 1.5 dp) on a random walk that sticks at the clamp; dots and gear never fade | ShellLogic.kt:13-18, Shell.kt:70-77 | ±12 dp on a deterministic path; auto-hide dots and gear when idle | 0 |
| A4 (=E15) | Shell/Theme | Night muted text is about 2:1 contrast and the gear about 1.2:1 | Theme.kt:36-37, Shell.kt:83-88 | Raise NightMuted and NightOnBackground; drop the gear alpha | 0 |
| A5 | Shell | Corner gear on pages 2-5 is a text glyph with a small target and no label | Shell.kt:83-89 | Vector IconButton, 48 dp, labelled "Settings" | 0 |
| A7 | Shell | Bars only hidden in onCreate; they come back after dialogs or the shade; no cutout mode | MainActivity.kt:49-53 | Re-hide on focus gain; cutout mode shortEdges | 0 |
| A10 | Shell | Screen sleeps when unplugged, with no setting | MainActivity.kt:78-92 | "Keep screen on: always / when charging" (Q2) | 0 |
| A11 | Settings | "Dim at night" row isn't a toggle row; switch has no label | SettingsScreen.kt:144-155 | `toggleable(role = Switch)` on the row | 0 |
| A12 | Settings | Missing controls: night brightness is hardcoded at 0.05, no hint when start equals end, no version row | SettingsScreen.kt:88-93, MainActivity.kt:98 | Brightness slider, hint, version row (12/24 h via B2) | 0 |
| A14 (=E3) | Core | Any decrypt exception wipes the Claude key | SecretStore.kt:47-48 (verified) | Clear only on AEADBadTag, KeyPermanentlyInvalidated or a bad blob; wrap the DataStore read | 0 |
| A15 | Shell | Dots always on (static OLED pixels) and have no semantics; next page composes at drag start | Shell.kt:98-124 | Auto-hide dots; "Page N of 5"; try `beyondViewportPageCount = 1` | 0 |
| B3 | Clock | Digits render reversed in RTL locales | ClockPage.kt:107-112 | Force LTR on BigTime | 2 |
| B5 | Clock | A far-off alarm shows "in 108 h 0 min" with no day | ClockViewModel.kt:22-27 | Day name plus "in N d H h" when 24 h or more | 2 |
| B6 | Clock | Next-alarm line ignores a pending snooze and the timer | TimerModule.kt:26-29 | Use `AlarmManager.getNextAlarmClock()` (Q5) | 1 |
| B7 | Clock | Right column fixed at 220 dp; day/date clips at large font or in long locales | ClockPage.kt:58-72 | widthIn plus ellipsis | 2 |
| B8 | Clock | "in 8 h 12 min" is 14 sp grey, unreadable at 2 m | ClockPage.kt:86 | headlineSmall or larger | 2 |
| B9 | Clock | Hardcoded English strings; mixed digit scripts | ClockViewModel.kt:26, ClockPage.kt:67,76 | String resources; NumberFormat | 2 |
| C3 | Alarms | A one-shot alarm missed while the phone was off silently moves to tomorrow | AlarmScheduler.kt:67-70 | Store `nextAt`; disable the alarm and post "Missed alarm" (Q8) | 1 |
| C4 | Alarms | Snooze can't be seen or cancelled, outlives a deleted alarm, and is lost on reboot | AlarmScheduler.kt:36-44,86-90 | Snooze carries the alarm id; cancel it on delete or edit; persist `snoozeUntil`; show it on the banner | 1 |
| C5 | Alarms | No wakelock between the receiver and the ring starting | Receivers.kt:40-50, RingService.kt:76-107 | 60 s partial wakelock handed from receiver to service | 1 |
| C6 | Alarms | Back on the ringing screen, or swiping the FGS notification on 14+, leaves the alarm ringing with no Stop | RingingActivity.kt:35-72, RingService.kt:249 | Block Back; re-post the notification on dismiss | 1 |
| C7 | Alarms | Exact-alarm banner says "may ring late" when alarms won't ring at all (API 31-32) | TimerPage.kt:429 | Fix the wording | 1 |
| C8 | Alarms | A custom shared-storage tone may fail; there is no bundled last-resort tone (before unlock, vibration only) | RingService.kt:114-137 | Bundle `res/raw/alarm.ogg` as the last candidate; check the URI at pick time | 1 |
| C9 | Alarms | Timer pane overflows at about 780 dp (button row 376 dp in a 354 dp pane); ring is small on a tablet | TimerPage.kt:259-314 | Size the ring from constraints; FlowRow for the pills | 1 |
| D3 | Now playing | BUFFERING, CONNECTING and SKIPPING count as "not playing", so the session flips and the button shows Play | NowPlayingViewModel.kt:130,157; MediaLogic.kt:6 | Treat them as active; use the actions mask for play/pause | 3 |
| D4 | Now playing | No optimistic play/pause; unsupported skip isn't dimmed | NowPlayingViewModel.kt:175-180 | Optimistic override; dim from the actions mask | 3 |
| D5 | Now playing | Volume thumb snaps back for up to 1 s after a drag | NowPlayingPage.kt:209-216 | `refreshVolume()` after set | 3 |
| D7 | Now playing | Art fallback misses DISPLAY_ICON(_URI); a URI that fails to load shows a blank square | NowPlayingViewModel.kt:151; NowPlayingPage.kt:159-169 | Extend the chain; `AsyncImage` error/fallback | 3 |
| D8 | Now playing | Every callback reloads the app label and icon and writes prefs on main | NowPlayingViewModel.kt:129-155 | Cache per package; write only on change | 3 |
| D11 | Now playing | Restricted-settings hint is vague and small | NowPlayingPage.kt:90-131 | Numbered steps; show only for non-Play installs; bigger text | 3 |
| D12 | Now playing | Listener never asks to rebind after an OEM kill or force-stop | PerchNotificationListener.kt:6 | `onListenerDisconnected` calls `requestRebind` | 3 |
| E2 | Claude | Whether utilization is a percent or a fraction is unverified | UsageParsing.kt:35-39 | Compare once with claude.ai > Usage on the device; add a test with a captured body | 4 (device) |
| E4 | Claude | A wrong or truncated key is reported as "session expired" | ClaudeRepository.kt:178-189 | Until the first success, say "claude.ai didn't accept this key" | 4 |
| E5 | Claude | Paste steps don't warn that signing out on the computer kills the key, or that it should be sent privately | ClaudeSettingsSection.kt:134-142 | Add both warnings | 4 |
| E6 | Claude | With "Show Claude usage" off, page 4 still asks you to connect | ClaudeState.kt:46 | Disabled state ("Claude usage is off") (Q9) | 4 |
| F3 | Photos | One network blip while in the picker kills the import and loses the pick | GooglePhotosRepository.kt:92-97 | Retry polls with backoff until the deadline | 5 |
| F5 | Photos | Preload request size doesn't match `AsyncImage`, so the cross-fade can start blank; a corrupt file stays black | PhotoImages.kt:19-22; PhotoFramePage.kt:75-94 | Same ImageRequest; skip on error | 5 |
| F7 | Photos | Unbounded storage and no free-space check | GooglePhotosRepository.kt:46-56 | StatFs check; cap or "remove oldest"; consider 1920 px (Q10) | 5 |
| F8 | Photos | The 7-day Testing-mode consent expiry gives vague errors | GooglePhotosRepository.kt:88-96,178-190 | One clear "Google sign-in expired, tap Add photos" message; or publish the consent screen (Q11) | 5 |
| F9 | Photos | Black screen while loading or on a decode error; the local empty tile has no route to Google | PhotoFramePage.kt:61,93-95,135-168 | Loading fade; skip on error; "Use Google Photos" button | 5 |

## P3 (polish)

- **A (Shell)**
  - A6: add `uiMode|fontScale|locale|density|smallestScreenSize` to `configChanges`.
  - A16: log viewer stays blank after recreation; no Share.
  - A17: catch the battery-optimisation intent, with a fallback.
  - A19: cap the Settings width on tablets.
- **B (Clock)**
  - B10: semantics for the alarm block.
  - B11: reset the TimeZone default on TIMEZONE_CHANGED.
  - B12: check big-time vertical centring on three sizes.
- **C (Timer & alarms)**
  - C10: when two rings collide, show both labels.
  - C11: timer rings offer Snooze (Q12).
  - C12: the editor's "Default (X)" should name the Settings sound.
  - C13: the timer shifts on TIME_SET and shows as the system's next alarm.
  - C14: export the Room schema and add a migration test.
  - C15: undo after delete.
  - C16: label the alarm-row switch.
  - C17: `MediaPlayer.prepare()` runs on main.
  - C18: "Alarm in 7 h 23 min" confirmation on save.
  - C19: timer redraws every 200 ms; tick per second instead.
  - C20: detect a blocked ring channel.
- **D (Now playing)**
  - D6: volume should follow the cast/remote session (Q13).
  - D9: the whole player recomposes every second.
  - D10: hide progress for unknown duration or live streams; optional seek (Q14).
  - D13: stale track, or a flash of "Nothing playing", on page entry.
  - D14: check the Android 14 PendingIntent result and fall back.
  - D15: long app name; the message layout isn't scrollable.
  - D16: downscale large art bitmaps.
- **E (Claude)**
  - E7: reload orgs on 403/404.
  - E8: the AUTH error stays even after a successful call.
  - E9: Keystore calls run on main.
  - E10: catch `secrets.put` exceptions.
  - E11: extract `sessionKey` from a full cookie string.
  - E12: no feedback on the 60 s tap-refresh floor.
  - E13: cap the backoff at 15 min / reset on visible.
  - E14: TalkBack semantics on bars, switch, org rows; IME Done.
- **F (Photos)**
  - F4: treat a 404 or expired session as "picker closed"; show remaining time.
  - F10: Add is ignored silently during Remove all.
  - F11: debounce library emissions during import.
  - F12: tappable radio rows; FlowRow buttons; caption maxLines.
  - F13: README note: personal use only (Picker caching policy).

**No action:** A9 (always-on cost is low; checked) and A18 (no Apple assets or fonts; iOS colour values are fine, keep "StandBy" out of the UI).

## Batch plan (no overlapping files between batches)

| Batch | Runs | Model | Files | Issues |
|---|---|---|---|---|
| **0: shared** | alone, first | Opus | :core (Theme, ClockTicker, PageScaffold plus a new TimeFormat helper, SettingsRepository, SecretStore); :app (MainActivity, Shell, ShellLogic, SettingsScreen, SettingsViewModel, manifest) | A1/B1, A8, B2 (helper and corner clock), A2, A3, A4/E15, A5, A6, A7, A10, A11, A12, A14/E3, A15, A16, A17, A19, C1 (Settings card), B4, B11 |
| **1: timer & alarms** | parallel after 0 | Opus | feature-timer/** | C1 (banner, receiver), C2-C20, B6 |
| **2: clock** | parallel after 0 | Sonnet | feature-clock/** | B2 (apply), B3, B5, B7, B8, B9, B10, B12 |
| **3: now playing** | parallel after 0 | Sonnet | feature-media/** | D1-D16 |
| **4: Claude** | parallel after 0 | Sonnet | feature-claude/** (SecretStore is already done in batch 0) | E4-E14 (E2 needs the device) |
| **5: photos** | parallel after 0 | Opus (lifecycle and persistence) | feature-photos/** | F1-F12 (F6 pending Q4), F13 note in README |

Each batch runs in its own clone (not a worktree), with one commit per issue as `fix(<screen>): ID description`. Tests are added for the logic fixes. `./gradlew test lint` must be green. Then everything is merged into `review/e2e-fixes`, and a fresh verifier agent re-runs the tests and, if you hand over the phone, walks every screen on it. Nothing is pushed and no PR is opened unless you ask.

## Questions for owner

1. **12/24 h:** should everything follow the phone's setting, or always be 24 h? (B2)
2. **Screen off when unplugged:** keep it sleeping, or add "keep screen on always"? (A10)
3. **Back gesture on the main screen:** go to the Clock page, or exit to the launcher? (A2)
4. **Photo privacy:** do you want a quick "hide photos" toggle and "remove this photo"? (F6)
5. **Next-alarm line on the Clock:** should it include a pending snooze and a running timer? (B6)
6. **Alarm volume at 0:** only warn, or also raise it automatically while ringing? (C2)
7. **Claude endpoint:** are you OK relying on claude.ai's undocumented endpoint with your session key, accepting that it may break without notice? (E1)
8. **Missed alarm:** when an alarm was missed (phone off), show a "Missed alarm" notice? (C3)
9. **Claude switched off:** hide the Claude page from the swipe pages, or show "Claude usage is off"? (E6)
10. **Photo storage:** cap it? Is a 2048 px download fine, or should it be 1920 px to save space? (F7)
11. **Google consent screen:** OK to move it from Testing to Production to stop the weekly re-consent? The scope is non-sensitive, so check in Google Cloud. (F8)
12. **Timer finished:** offer Snooze, "+1 min", or Stop only? (C11)
13. **Music volume:** follow the cast speaker's volume, or the phone's? (D6)
14. **Music page:** add seeking, or keep it display-only? (D10)
15. **Return to Clock:** go back to the Clock page after a few idle minutes, like StandBy, or stay on the last page?
16. **Play Store:** will Perch ever be published there? That changes the severity of the exact-alarm, full-screen-intent and Photos policy items.

## Status (Phase 4, review/e2e-fixes)

Phase 4 checks so far: `./gradlew clean assembleRelease test lint` passes, with 89 unit tests (0 failures) and 0 lint errors. On the phone, only the upgrade install and the alarm re-arm have been verified. The phone was PIN-locked, so the screen walk is still to do.

- **Fixed (from reading the code):**
  - Shell: A1/B1, A2, A3, A4/E15, A5, A6, A7, A8, A10, A11, A12, A13 (via B2), A14/E3, A15, A16, A17, A19
  - Clock: B2/B4, B3, B5, B6, B7, B8, B9, B10, B11
  - Timer & alarms: C2 (warn + Turn up), C3–C13, C15–C20
  - Now playing: D1–D9, D11–D16
  - Claude: E4–E14
  - Photos: F1–F13
    - F2 has no foreground service.
    - F6 "Remove this photo" covers Google imports only.
- **Partial:**
  - C1: realme deep link not tested on the device.
  - C14: schema exported; migration test is an instrumented follow-up.
  - D10: progress hidden, no seek, by design (Q14).
  - B12: not checked on the three screen sizes.
  - D14: no explicit PendingIntent result check; fallback kept.
- **Not fixed:** E2. It needs a comparison against claude.ai > Usage on a real account.
- **Won't fix:** E1 (owner decision, Q7).
- **No action:** A9, A18.
- **Verified on the device:** upgrade install over v2 (no crash; alarms re-armed on MY_PACKAGE_REPLACED).
