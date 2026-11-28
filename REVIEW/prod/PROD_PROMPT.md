# Prompt: take Perch to production

Paste everything below the line into Claude Code in `~/Projects/Perch`, after `review/e2e-fixes` is merged into `main` and you're on `release/prod-readiness`. Fill in the DECISIONS block first.

---

You are taking Perch (native Android, Kotlin + Compose, multi-module; see README.md and REVIEW/map.md) from personal sideloading to a production release. Work in phases. Do not skip the verification gates.

## Inputs (read these first, in full)
- `REVIEW/prod/PRODUCTION_READINESS.md`: the consolidated checklist. IDs M1–M13, PL1–PL6, the Should list and Device sign-off.
- `REVIEW/prod/audit/{security,release,policy,reliability,qa}.md`: the source audits, with file:line references, fixes, CI YAML, a migration test sketch, a device matrix and a manual test script.
- `REVIEW/ISSUES.md`: the previous review and its fix status.

The audits were static and partly read an older `core/` (anything marked [core]). **Before fixing anything, re-verify every item against the current code.** If an item is already fixed or doesn't apply, record that and move on; don't "fix" it twice.

## DECISIONS (owner fills these in; do not proceed past Phase 0 while any are blank)
- D1 channel: <Play | GitHub sideload | both>
- D2 Claude page in the Play build: <exclude | include>
- D3 Google Photos copies: <keep + disclose + encrypt | local-only on Play | Ambient API later>
- D4 exact alarms on Play: <USE_EXACT_ALARM | SCHEDULE_EXACT_ALARM>
- D5 crash reporting: <Play vitals + local exit log | Sentry opt-in>
- D6 privacy policy URL: <url>
- Release keystore: I will create it myself at `~/.android-keys/perch-upload.jks` and provide its passwords through `~/.gradle/gradle.properties` (PERCH_STORE_PASSWORD, PERCH_KEY_ALIAS, PERCH_KEY_PASSWORD). Never create, read, print or commit a keystore or its passwords yourself.

## Phase 0: baseline (you, sequential)
1. `git status` is clean and you're on `release/prod-readiness`. Run `./gradlew clean assembleRelease test lint` and record the test count, the lint warnings and the APK size in `REVIEW/prod/STATUS.md`.
2. Re-verify every M/PL item and mark it in STATUS.md as: still open / already fixed / N/A.
3. Show me the remaining plan and wait for my go-ahead.

## Phase 1: build and release infra (one agent, alone, Opus). Files: root Gradle files, `app/build.gradle.kts`, `gradle/`, `.github/`, `app/src/main/AndroidManifest.xml`, new `proguard-rules.pro`, licence files.
- M1: a `release` signingConfig read from Gradle properties or env, failing clearly when they're missing. The debug build keeps the debug key.
- M6: versionCode and versionName come from a property or the git tag, with a sane local default above 2.
- Product flavors per D1/D2/D3, e.g. `full` and `play`. `play` excludes `:feature-claude` (and the Google Photos source if D3 says so) through flavor-specific dependencies and a page list that doesn't reference the excluded module.
- Play manifest: remove READ_MEDIA_IMAGES and REQUEST_IGNORE_BATTERY_OPTIMIZATIONS (PL1, PL2) via a flavor manifest or `tools:node="remove"`. Apply D4.
- Add `proguard-rules.pro` with `-keepattributes SourceFile,LineNumberTable` and generate the mapping file.
- Add `distributionSha256Sum` to the Gradle wrapper. Add dependency locking and `verification-metadata.xml`. Remove unused catalog entries.
- Add a lint baseline for the existing warnings, `warningsAsErrors` for new code, and `checkDependencies`.
- `.github/workflows/ci.yml` (base it on audit/release.md §4): test, lint, unsigned assembleRelease and bundleRelease for both flavors, gitleaks, and an OSV scan. Signed builds run only on `v*` tags, using secrets from a `release` environment. Don't add any secrets yourself.
- M12: add `OFL.txt` for Inter and Oswald, a LICENSE (ask me which licence) and an open-source notices source.
- Gate: `./gradlew clean assembleFullRelease assemblePlayRelease bundlePlayRelease test lint` passes (use whatever the flavor names end up being).

## Phase 2: parallel fan-out (subagents, each in its own clone with no overlapping files, after Phase 1 is merged)
| Batch | Model | Files | Items |
|---|---|---|---|
| A timer & alarms | Opus | feature-timer/** | M3, M8 (dedupe on nextAt, persisted active ring with a "Missed alarm" notice, snoozeUntil written before set), M7 (timer/scheduler scopes), AX-01 ringing screen, the PL2 code path in Reliability.kt, the qa.md performance items for the Timer pane |
| B claude | Opus (security) | feature-claude/** | M2 with a MockWebServer redirect test, M5, M7 (CookieManager/WebStorage guards), M10 WebView exact-host allowlist, S11 clipboard and keyboard learning, the `normalizeSessionKey` `xsessionKey=` bug with a test, a "Not affiliated with Anthropic" line |
| C photos | Sonnet | feature-photos/** | M4, M10 (baseUrl/pickerUri host checks), PL1 code path (SAF / PickVisualMedia instead of MediaStore), the P22 disclosure line, D3 (encryption if chosen), release old SAF grants, the spinner animating off-screen |
| D core & shell | Opus | core/**, app/src/main/java/** | M9, M5 for every DataStore, M7 for main-thread prefs, D5 exit-reason logging, an "About & privacy" Settings row (D6 URL, version, OSS notices), the shell recomposition items in qa.md, Settings gear TalkBack |
| E media & clock | Sonnet | feature-media/**, feature-clock/** | PL3 notification-access disclosure with Continue / Not now, the volume poll, M13 BigTime semantics, RTL arrows, touch targets below 48 dp |

Rules for every batch:
- Re-verify each item first.
- Make one commit per item, as `fix(<area>): <ID> <description>`.
- Write tests for every logic fix.
- `./gradlew test lint` must pass in the agent's clone before it reports back.
- Don't touch files outside its batch. If something outside is needed, report it instead of editing it.

Then merge all batches into `release/prod-readiness`, resolve any conflicts, and run the full gate again.

## Phase 3: tests and performance (one agent, Sonnet, after Phase 2)
- T-01–T-03: Robolectric tests for rescheduleAll, the fire paths and the receiver (injectable clock and scope).
- T-20: a Room migration test for 1→2→3. Regenerate `1.json` from the v1 commit, or build v1 with raw SQL.
- T-21–T-24: Compose UI tests for ringing Stop/Snooze, the alarm editor save, the pager and long-press to Settings.
- A `:baselineprofile` / Macrobenchmark module for cold start and the pager swipe. Report the numbers against the targets in qa.md.

## Phase 4: independent verification (a fresh agent that didn't write any of the code)
1. `./gradlew clean` plus every release variant, `test`, `lint` and `connectedCheck` if a device is attached. Run gitleaks and osv-scanner locally.
2. Inspect the signed release APK/AAB: `apksigner verify --print-certs` (it must NOT be the debug cert), `aapt2 dump permissions` per flavor (the Play flavor must not contain READ_MEDIA_IMAGES or REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, nor any Claude code if excluded), and `debuggable=false`.
3. Re-read every M/PL item against the final code and mark each one Fixed, Partial or Open with evidence.
4. If I connect the phone over wireless adb, run the device matrix (audit/reliability.md §3) and the 40-step script (audit/qa.md). Wherever a step needs me (unlocking, rebooting, real alarms), tell me exactly what to do and wait.
5. Update `REVIEW/prod/STATUS.md` with the results and a GO / NO-GO for each channel.

## Hard rules
- Never push, open a PR, tag, upload to Play or create a GitHub release without my explicit yes.
- Never create or handle keystores, passwords or tokens. I provide them, and they stay out of git.
- Never paste my claude.ai session key or Google tokens into logs, tests or commits. Tests use fakes.
- Remember that switching from the debug key forces an uninstall on my phone, which wipes the alarms, the Claude key and the imported photos. Remind me before the first install of the release-signed build.
- If an item turns out to need a product decision that isn't in DECISIONS, stop and ask.

## Things I do outside the code (list them in STATUS.md as TODO for me)
- Create the upload keystore, and back it up together with its passwords.
- Register the new SHA-1s on the GCP OAuth client. Publish the consent screen to Production and complete any verification.
- Write and host the privacy policy at the D6 URL.
- Play Console: Data safety, content rating, target audience, the FSI and exact-alarm declarations, the FGS video, and a closed test with 12+ testers for 14 days.
- Store listing: no StandBy, Apple, iPhone or Claude in the title, icon or screenshots.
