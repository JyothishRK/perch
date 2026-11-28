# Perch production readiness (Phase 5)

This was built on 2026-11-27 from five parallel static audits: security, release, Play policy, reliability and QA/accessibility/performance. The full reports are next to this file in `audit/`. I then re-checked the top findings against the code myself.

**Coverage caveat:** the audits read your Mac working tree, except `core/` and `app/.../settings/SettingsViewModel.kt`, which came from GitHub `main` @98319a7. Nothing was built and no device was used. Anything marked **[core]** must be re-checked against the real `core/`.

**Removed as snapshot artifacts (not real issues):**
- "gradlew not executable": it is `100755` on main.
- "`R.raw.perch_alarm` missing": the file is on the Mac.
- "`:core` lacks `KeepScreenOn` / `formatTime`": those come from the old `core/` copy.

## Verdict

- **Sideload / GitHub release:** close. Needs a real signing key, roughly 8 crash and robustness fixes, a privacy policy (for Google OAuth production), and a device test pass.
- **Google Play:** not shippable as it stands. Six blockers, two of which are owner decisions (the Claude page and Google Photos copies). The simplest route is two product flavors: `play` without `:feature-claude` (and possibly without Google Photos), and `full` for sideloading.

## Owner decisions (answer these before anything else)

| # | Decision | Options | Recommended |
|---|---|---|---|
| D1 | Distribution channel | Play / GitHub sideload / both | Both, via `play` and `full` flavors |
| D2 | Claude usage page (undocumented claude.ai endpoints plus a session cookie; conflicts on its face with Anthropic's Consumer Terms on automated access, scraping and brand use; Play may read the cookie-capture WebView as credential harvesting) | Drop from Play / keep everywhere / ask Anthropic for an API | Exclude from `play`; in `full`, add "Not affiliated with Anthropic" |
| D3 | Google Photos stored copies | Keep plus disclose / move to the Ambient API / Play uses local photos only | Keep plus disclose, encrypt at rest, confirm with Google |
| D4 | USE_EXACT_ALARM vs SCHEDULE_EXACT_ALARM on Play | Keep and list it as a clock/alarm app / switch | Keep; position the listing as "desk clock and alarm" |
| D5 | Crash reporting | Play vitals plus a local exit-reason log / Sentry, opt-in | Play vitals plus `ApplicationExitInfo` into PerchLog |
| D6 | Privacy policy host | GitHub Pages / own domain | A domain you own (needed for OAuth verification) |

## Must fix — every channel

| ID | Source | Issue | Fix |
|---|---|---|---|
| M1 | S2, R1, P1 | The release build is signed with the debug key (`app/build.gradle.kts:24-25`). The Google OAuth client is tied to the debug SHA-1. | Create an upload/release keystore in `~/.android-keys`, passed in through env vars or `~/.gradle/gradle.properties`. Add a `release` signingConfig. Register the new SHA-1s (upload key and Play app signing) in GCP. **Changing the key forces an uninstall**, which wipes alarms, the key and photos (allowBackup=false). Warn yourself and testers. |
| M2 | S1 (verified) | The `sessionKey` goes in a hand-set `Cookie` header on an OkHttp client that follows redirects. OkHttp strips only `Authorization` on a cross-host redirect, so a 3xx off claude.ai would leak the cookie (`ClaudeApi.kt:31,45`). | `followRedirects(false)` plus `followSslRedirects(false)`, or an interceptor that drops the Cookie when the host isn't `claude.ai`. Add a MockWebServer test for it. |
| M3 | N5 (verified) | When `startForeground` fails in `RingService`, the retry still uses the manifest's `systemExempted` type, and the code returns without `stopSelf()` or arming the auto-stop (`RingService.kt:122-130`). That can crash the ring or leave it running. | Arm the 10-minute stop and the wakelock release on every path. Call `stopSelf()` if the retry fails. |
| M4 | N4 (verified) | Photos import: `writeIndex` in the `finally` block can throw ENOSPC outside any catch, crashing in the disk-full case (`GooglePhotosRepository.kt:230-236`). | Wrap each step of the `finally` in `runCatching` and surface "storage full". |
| M5 | N3 | The `claude_usage_cache` DataStore has no corruption handler, and its scope has no exception handler, so a corrupt file causes a crash loop. | `ReplaceFileCorruptionHandler` plus a `CoroutineExceptionHandler`. Do the same for every DataStore **[core]**. |
| M6 | N2 | The DB is at v3 but versionCode is 2. Re-installing an old v2 APK leaves alarms unreadable. | Bump versionCode with every release, derived from the git tag (R-versioning). |
| M7 | N6, N11, N12 | Coroutine scopes without handlers (`AlarmScheduler`, `TimerViewModel`). Unguarded `CookieManager`/`WebStorage` calls crash while WebView is updating. Prefs and permission checks run on main. | Add handlers, `runCatching`, and move the work to IO. |
| M8 | N7, N8, snooze (verified) | A repeating alarm can ring twice after a reboot (LOCKED_BOOT plus BOOT). A ring exists only in memory, so process death loses it silently. The snooze is armed before `snoozeUntil` is persisted, so if that write is lost, the snooze never rings (`AlarmScheduler.kt:152-156,166-175`). | Dedupe on `nextAt` in `onAlarmFired`. Persist the active ring and post "Missed alarm" on restart. Write `snoozeUntil` before `set()`. |
| M9 | S3, S4 **[core]** | Logs go to logcat in release, and the log file sits in device-protected storage. SecretStore wipes the key on any decrypt error and doesn't bind the ciphertext to its slot (ISSUES says A14 is fixed; verify). | Make logcat debug-only, and keep only non-sensitive logs in DE storage. Clear the key only on AEADBadTag or KeyPermanentlyInvalidated. Use the slot name as AAD. |
| M10 | S5, S7 | The WebView allowlist accepts any `*.google.com` or `*.anthropic.com`. The Google token is sent to an API-returned `baseUrl`, and `pickerUri` is opened, with no host check. | Exact-host allowlists, and check the host before sending the token or opening the URL. |
| M11 | P2, P10, P22 | There's no privacy policy. The Google OAuth consent screen is in Testing (7-day expiry, test users only). | Write and host a policy, add an "About & privacy" row in Settings, add a Limited Use line before the picker, and publish the consent screen to Production (plus verification if asked). |
| M12 | R-licences | There's no OFL licence text for Inter or Oswald, no repo LICENSE, no OSS notices, and no record of where the alarm tone came from. | Add `OFL.txt` for both fonts, an open-source licences screen, a LICENSE file and a note on the tone's provenance. |
| M13 | AX-01, AX-02 | The ringing screen doesn't scroll, so Stop can be cut off at max font plus display size. TalkBack reads the big clock digit by digit. | Make the ringing column scrollable and keep Stop pinned. Give BigTime a single semantics label. |

## Must fix — Play only

| ID | Issue | Fix |
|---|---|---|
| PL1 | READ_MEDIA_IMAGES is used only for `Pictures/Perch` (P3). | Remove it and use the existing SAF folder picker or `PickVisualMedia`. |
| PL2 | The battery exemption is requested directly (P4). | Remove the permission and the request intent, and open `ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS` instead. |
| PL3 | The notification-access prompt isn't a proper disclosure (P9). | Explain that Android grants access to all notifications and that Perch ignores and never stores them. Add explicit Continue / Not now buttons. |
| PL4 | The Claude page (D2) | Leave `:feature-claude` out of the `play` flavor. |
| PL5 | Console | Data safety form, content rating (18+ if Claude is included), the FSI "alarm" declaration, the USE_EXACT_ALARM declaration, the FGS video, and a closed test with 12+ testers for 14 days (new personal account). |
| PL6 | Listing | No "StandBy", "Apple", "iPhone" or "Claude" in the title, icon or screenshots. |

## Should fix before launch

- **CI:** a GitHub Actions workflow running `test lint assembleRelease bundleRelease`, plus gitleaks, plus an OSV scan. Signed artifacts only on tags. The full YAML is in `audit/release.md` §4.
- **Supply chain:**
  - `distributionSha256Sum` in the Gradle wrapper.
  - Dependency lockfiles.
  - `verification-metadata.xml`.
  - Removal of the 5 unused catalog entries.
  - A dependency-check or OSV run (versions not checked offline).
- **Lint:** add a baseline for the 14 existing warnings, set `warningsAsErrors` for new code, and turn on `checkDependencies`.
- **R8:** no keep rules are needed (JSON goes through the JsonElement API). Add `proguard-rules.pro` with `-keepattributes SourceFile,LineNumberTable` and upload the mapping. UI error text that uses `e.javaClass.simpleName` will show obfuscated names (`GooglePhotosRepository.kt:229,428`).
- **Tests:** there are 88 JVM tests, zero instrumented and zero UI. Add:
  - Robolectric tests for `rescheduleAll`, the fire paths and the receiver (T-01–T-03).
  - A Room migration test (regenerate `1.json` or build v1 with raw SQL; T-20).
  - Compose UI tests: ringing Stop/Snooze, editor save, pager, long-press to Settings (T-21–T-24).
  - A MockWebServer test for ClaudeApi (M2).
- **Performance:** add a baseline profile plus a Macrobenchmark; targets are cold start p50 under 600 ms, janky pager frames under 2%, and idle Clock recomposition at most once a minute. Also:
  - Stop the whole-shell recomposition for the burn-in shift and chrome fade.
  - Stop the Timer pane's once-a-second full recomposition.
  - Stop the Photos spinner animating off-screen.
  - Drop the once-a-second volume poll.
- **Accessibility:** raise the touch targets below 48 dp (photo pills, Claude org rows, switch rows). Make the Settings gear stay in the TalkBack tree. Fix the RTL mirroring of the media arrows and wheels, and the clipping at 1.3x font.
- **Small security items:** `normalizeSessionKey` accepts `xsessionKey=` (verified, `ClaudeApi.kt:88`). Release old SAF permissions. Clear the clipboard after a paste. Use `noPersonalizedLearning` on the key and link fields.

## Later

- Move about 308 hardcoded strings to resources (only 6 are in `strings.xml` today).
- Localization.
- Tablet layouts.
- A Sentry opt-in, if sideload crash data matters.

## Device sign-off (blocks "live")

Run the 30-scenario matrix in `audit/reliability.md` §3 and the 40-step script in `audit/qa.md` (about 45 minutes) on the realme RMX3381 (Android 13) and on at least one Pixel with Android 15 or 16. The non-negotiables:
- Alarm in Doze.
- Alarm after a reboot without unlocking.
- Alarm after a force-stop or ColorOS swipe-away.
- Volume 0 and Do Not Disturb.
- Notifications or full-screen intent denied.
- Killing the app mid-ring.
- Upgrade from the current v2 install.
- Near-full disk during a Photos import.
- Corrupt settings file.
