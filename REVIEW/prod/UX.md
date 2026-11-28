# Perch UX audit (Phase 2.5, step 1)

Done on 2026-11-28 on the owner's realme RMX3381 (Android 13), running the Phase 2 debug build (3.0.0-dev),
landscape 2400×1080, font scale 1.0. Method: Nielsen's 10 heuristics plus "readable from 2 m", from
screenshots plus a read of the UI copy in the code.

Screenshots are in `REVIEW/prod/ux/before/`. They are **gitignored**, because they show the owner's real
photos and Claude account. Phase 4 retakes them from a seeded demo state for the "after" set.

**Not covered yet:**
- **1.3x font:** realme refuses `settings put system font_scale` over adb. To capture it, either change the
  font size by hand or turn on Developer options > "Disable permission monitoring".
- **Night dimming:** it is off, and it only runs 11 PM–7 AM.
- **Empty, error and permission-missing states:** reaching them means clearing app data on the owner's phone.
  They are reviewed from the code here, and checked visually on the fresh-install walk in Phase 4.

| Shot | What |
|---|---|
| 02-clock | Clock page |
| 03-timer, 22-timer | Timer and alarms page (two leftover test alarms, both off) |
| 04-media | Music page (Spotify playing) |
| 05-claude | Claude usage page |
| 06-photos | Photo frame with Hide photos / Remove pills |
| 10–16-settings | Settings, top to bottom |
| 20-licences | Open-source licences dialog |
| 23-alarm-editor | Add alarm |
| 25-custom-timer | Custom timer |

## What already works

- **Readable from 2 m:** the clock, the timer ring, the music title and the usage percentages all are.
- **Status at a glance:** the "Keep alarms reliable" checklist is clear, with a check mark and On for each item.
- **Confirmations:** a new alarm shows a toast with how long until it rings, and deleting an alarm offers Undo.
- **Consistent look:** one look across all pages.

## Findings

### Must

| ID | Heuristic | Finding | Evidence | Proposed fix |
|---|---|---|---|---|
| UX1 | Help & documentation, recognition | There is no first-run flow. A new user sees the clock and has to find five permissions alone (notifications, exact and full-screen alarms, battery, notification access, photos). | Code: no onboarding; the permission checks live only in Settings > Keep alarms reliable | Skippable 3–4 screen onboarding: what Perch is, a demo of the two gestures, then a permissions checklist in priority order, each with its status, Grant and Skip. Re-open it from Settings as "Setup checklist". The clock is never blocked. |
| UX2 | Visibility, recognition over recall | Swiping between pages and long-press for Settings are invisible. The page dots fade out. The Clock page has a gear but no hint that other pages exist. | 02-clock, 03-timer | One-time hint after onboarding (swipe, long-press). Dots come back on any touch (already the case) and briefly on page change. The gear shows on every page (the Clock page shows it already). |
| UX3 | Aesthetic, error prevention | The Add alarm and Custom timer screens draw under the status bar: the time and notification icons sit on top of Cancel and Save / Start. | 23-alarm-editor, 25-custom-timer | Apply the status-bar insets (or hide the status bar like the main pager does) in both editors. |
| UX4 | Error prevention | On the Photos page the Settings gear overlaps the "Remove" pill, so a tap meant for one can hit the other, and "Remove" has no undo. | 06-photos | Move the pills clear of the gear's 48 dp area. Add "Photo removed · Undo" (8 s). |
| UX5 | Error recovery, match with the real world | Error text leaks internals: "Google Photos import failed (ExceptionName)", "Google refused access (403). In Google Cloud, check…", "OAuth consent screen", "code N", "WebView call failed". | Code: GooglePhotosRepository, Photo settings, ClaudeSettingsSection | One plain message and one action each, e.g. "Couldn't reach Google Photos. Check your connection and try again." Details go to the log only. |
| UX6 | Error prevention | The alarm editor has no way to hear the alarm (no test ring), and it doesn't warn when the alarm would be silent (alarm volume 0, Do Not Disturb, a blocked channel). Settings shows the alarm volume only in the reliability list. | 23-alarm-editor | "Test sound" button in the editor (plays 3 s at alarm volume). Warning line in the editor and on the Timer page when the alarm volume is 0 or the ring channel is blocked. |
| UX7 | Consistency, user control | Settings opens on Claude, with a seven-line DevTools how-to, while everyday settings (screen, night, alarm sound) are buried halfway down. There is no Display group and no 12/24 h choice. | 10–16-settings | Group as Display (night dimming, brightness, keep screen on, 12/24 h), Alarms & reliability, Music, Photos, Claude, About & privacy. Fold the Claude how-to behind "How do I get this?". Rows 48 dp. |

### Should

| ID | Finding | Evidence | Proposed fix |
|---|---|---|---|
| UX8 | The alarm sound shows a file id: "Phone default (ringtone_008)", in Settings and in the editor. | 13-settings-s3, 23 | Show the ringtone's title (`Ringtone.getTitle`) or just "Phone default". |
| UX9 | "Session key", "sessionKey", "DevTools" and "Paste session key" are the main Claude connect path (owner decision 2026-11-26). The plan asks for no jargon in the UI. **Owner decision needed:** rename it to "Claude sign-in code" in labels and keep the technical steps only inside the how-to? | 10, 11 | Recommended: rename the labels, keep the steps. |
| UX10 | Show and hide pages (and optionally reorder them). A disabled feature (Claude usage off) still shows a page. There is no "go back to the Clock after N minutes idle" (ISSUES Q15). | Code: Pager, ClaudeState | Pages section in Settings with toggles. Hidden or disabled pages leave the pager. Idle-return option, default off. |
| UX11 | The licences dialog is a narrow column in landscape. It says "full text in OFL.txt", which the user can't open, and calls itself "Shown in Settings > About & privacy". | 20-licences | Full-width scrollable sheet, with the OFL text inline and the self-reference removed. |
| UX12 | Claude org rows and radio rows look under 48 dp tall (AX-07). The photo pills (AX-06) are close to it. | 10, 06 | Make the whole row the radio target, at least 48 dp. |
| UX13 | Stale and empty states aren't uniform ("Usage unavailable", "Couldn't refresh"). Each needs one action. | Code | Shared message composable: title, one line, one button. |

### Nice

| ID | Finding | Proposed fix |
|---|---|---|
| UX14 | No splash screen, and the launch flashes black. | SplashScreen API with the icon. |
| UX15 | The themed (monochrome) icon reuses the foreground layer. | A real monochrome layer. |
| UX16 | No haptics on Start, Save, Stop or Snooze. | `HapticFeedbackType.Confirm` on primary actions. |
| UX17 | No "What's new" after an update. The first release also needs a reinstall warning (key change). | A one-time sheet keyed on versionCode. The reinstall note goes in the release notes. |

## Must list for the owner

UX1 onboarding, UX2 gesture discoverability, UX3 editors under the status bar, UX4 Photos gear overlap plus
undo, UX5 plain error messages, UX6 test sound and silent-alarm warning, UX7 Settings structure.
Decision needed: UX9 (rename "session key").

## Usability test script (item 10)

Run this with 2–3 people who haven't used Perch. Use a fresh install, phone on its side on a stand, Perch
open on the Clock. Say only: "This is a desk clock app. Please think aloud. I can't help, but you can
give up on any task." Time each task from the moment you finish reading it to when they say "done" or
give up. Don't hint.

| # | Task (read aloud) | Success means | Time | Errors / wrong turns | Quotes |
|---|---|---|---|---|---|
| T1 | "Set an alarm for 6:30 tomorrow morning." | An enabled 6:30 AM alarm exists | | | |
| T2 | "Start a 10-minute timer." | A 10:00 timer is running | | | |
| T3 | "Make the music you're playing on this phone show up and pause it from Perch." | Now playing shows the track and pause works (includes granting notification access) | | | |
| T4 | "Add a few of your own photos to the photo frame." | The Photos page shows a photo they picked (local folder or Google Photos) | | | |
| T5 | "Make the screen dim at night so it doesn't light up the room." | Dim at night is on, with times set | | | |

Then ask:
1. "What was the hardest part?"
2. "Was anything confusing about moving between screens?"
3. "On a scale of 1 to 5, how confident are you the alarm will ring?"

Record time on task, errors (wrong page, wrong menu, backtracking), and quotes in the table, one copy per
person. Fix anything two or more people stumbled on.

## After (2026-11-28, on the phone, update install)

Screenshots in `REVIEW/prod/ux/after/` (gitignored). Checked: What's new after the update, the gesture hint,
Settings in the new order (Display with Clock format, Pages, Alarms & reliability with Setup checklist and
"Phone default (Ringtone 8)", Music, Photos, Claude with "Claude sign-in code" and the folded how-to, About &
privacy), the Edit alarm and Custom timer screens clear of the status bar, Test sound and "Delete alarm",
the empty alarms state ("No alarms" + Add alarm), the delete Undo banner, Photos pills clear of the gear,
and encrypted photos displaying after the in-place migration.

- Bug found and fixed (febb328): the setup checklist and gesture hint drew their titles black on black.
- Small leftovers (Nice): the What's new dialog is narrow in landscape; the checklist's Done button
  overlaps the last row's "On" until you scroll.
- Not yet seen: the first-run welcome and gesture screens (need a fresh install, Phase 4), 1.3x font,
  night dimming, the silent-alarm warning (needs alarm volume 0), photo Remove + Undo (skipped so none of
  your photos got removed).
