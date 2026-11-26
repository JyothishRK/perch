# Perch v1 — Implementation Plan

Source: "Perch — PRD & Technical Specification" (Claude Doc). Native Android, Kotlin + Compose, single activity, 5 pages in a `HorizontalPager`.

## Phase 0 — Setup (me, sequential)

1. `git init`, `gh repo create JyothishRK/perch --private` (switch gh to JyothishRK first; RKJyothish is currently active).
2. Install Android SDK command-line tools + platform/build-tools (none on this Mac yet; Java 21 present). Needed so agents can actually run `./gradlew build` and unit tests.
3. **Skeleton (Opus)**: Gradle version catalog, all 7 modules (`:app`, `:core`, `:feature-clock`, `:feature-timer`, `:feature-media`, `:feature-claude`, `:feature-photos`), Hilt, manifest (landscape, permissions), empty page composable per feature wired into the pager. Also `:core` contracts every feature codes against:
   - Design system: dark theme, amber `#F2A541`, Space Grotesk numerals, Inter text, `PageScaffold` with corner clock slot.
   - `ClockTicker` (minute-boundary `StateFlow`).
   - `SettingsRepository` (DataStore) + `SecretStore` interface (Keystore AES-GCM).
   - `AlarmsReader` interface (next enabled alarm) so Clock does not depend on `:feature-timer`.
   - `PageVisibility` signal (which page is visible) for polling features.
   - Local log sink (no tokens/cookies).
4. Initial commit + push to `main`.

Skeleton is the one hard dependency: after it, the feature modules only touch their own folder.

## Phase 1 — Parallel fan-out (subagents, each in its own git worktree/branch)

| # | Agent task | Model | Why that model |
|---|---|---|---|
| A | **Shell + Clock** (M1): pager order, dots w/ pill, NAV-3 last page restore, NAV-4 corner clock, NAV-6 keep-screen-on while charging, NAV-7 long-press settings entry, Clock page, burn-in pixel shift | Sonnet | Standard Compose UI |
| B | **Timer & alarms** (M2): Room schema, `setAlarmClock()` scheduling, end-time based timer, boot/time-change receivers, full-screen-intent `RingingActivity` (Stop/Snooze 5, 10 min auto-stop), permission prompts, NAV-5 jump-and-return | **Opus** | Highest correctness risk: Doze, process death, Android 14 FSI rules |
| C | **Now playing** (M3): `NotificationListenerService`, active session pick, metadata/state callbacks, progress ticker, transport controls, volume, onboarding deep link, empty state | Sonnet | Well-documented platform APIs |
| D | **Claude usage** (M4): WebView login + `sessionKey` capture, encrypted storage, org fetch/picker, usage fetch with lenient parsing, 5 min visible-only polling + backoff, reconnect/unavailable/stale states, kill switch, pasted-key fallback | **Opus** | Undocumented API, security-sensitive secrets, strict "never show stale as current" rule |
| E | **Photo frame — local folder** (M5 fallback): MediaStore `Pictures/Perch` or picked folder, rotation 10 s–10 min, shuffle, cross-fade, Coil disk cache (200 MB cap), overlay toggle, vertical swipe next/prev, empty states | Sonnet | Standard; this path is guaranteed to ship |
| F | **Settings screen**: Claude connect/disconnect, photo source/album, alarm sound picker, night dimming hours, log viewer | Haiku | Mostly forms bound to existing `SettingsRepository` |
| G | **Unit-test pass**: JUnit + Turbine for each ViewModel once A–E land | Haiku | Mechanical, follows existing code |

Ambient API (Google Photos primary path) is **not** fanned out: spec gates it on the M0 spike, which needs a Google Cloud project and a real phone. Built behind the same `PhotoSource` interface later.

## Phase 2 — Integrate (me, Opus)

Merge branches into `main` locally, resolve conflicts, `./gradlew assembleDebug test`, review each diff (correctness pass), wire NAV-8 night dimming + Compose UI tests for pager and ringing flow (M6 parts that span modules).

## Not covered by agents (needs you + phone)

- M0 spikes: real claude.ai usage response shape (agent D ships tolerant parsing against the community-reported shape, to be confirmed), Ambient API eligibility.
- 7-day reliability + soak tests, <100 ms swipe check on the target device.

## Open questions

1. Target phone model / Android version? (Plan assumes minSdk 29, target latest.)
2. Default alarm sound: system default or bundled? (Plan assumes system default.)
3. Claude login: email link or Google-only? (Plan builds both WebView and pasted-key paths either way.)
4. OK to install Android SDK command-line tools (~1 GB download from Google) on this Mac?

## Git / push rules

Only the initial repo + skeleton push to `main` happens without asking. Feature branches stay local until you approve pushing / PRs.
