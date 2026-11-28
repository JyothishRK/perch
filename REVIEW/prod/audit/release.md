> Note (added in consolidation): this audit read a snapshot whose `core/` came from `main` @98319a7, and the snapshot left out `perch_alarm.wav` and the gradlew exec bit. Findings about `R.raw.perch_alarm` missing, gradlew mode or missing core symbols are snapshot artifacts. See ../PRODUCTION_READINESS.md.

# Perch: release-readiness audit (build and shipping)

Scope: a static, read-only audit of `/home/claude/work` at `a8d6119` ("snapshot of Mac working tree (core from main)"). Nothing was built, because Maven and Gradle cannot be reached from here. Every finding below cites a file and line I read. Wherever a finding depends on library behaviour I could not inspect offline (consumer ProGuard rules, for example), it says so and gives the command that confirms it.

## Verdict

**Not ready for Google Play. Close to ready for a signed GitHub/sideload release.** The code side is in good shape:
- R8 risk is low. All JSON goes through the kotlinx `JsonElement` tree API. There are no `@Serializable` classes, no Gson and no `@JavascriptInterface`, so no hand-written keep rules are needed.
- `repositoriesMode` is strict.
- Room schemas 2 and 3 are exported, the 1→2→3 migrations exist, and there is no destructive fallback.
- `.gitignore` already covers APKs, AABs, keystores and `marketing/`.

The shipping setup is what blocks a release:
- The release build is signed with the debug key.
- The Google Photos OAuth client is tied to that key's SHA-1 and its consent screen is in Testing mode.
- A clean checkout cannot build: `gradlew` is not executable in git, `R.raw.perch_alarm` has no tracked resource, and the snapshot's `:core` lacks symbols the features import.
- versionCode is hard-coded.
- There is no CI, no lint gate, no dependency verification, no crash or ANR visibility, no licence notices, and no instrumented or migration tests.

For Play, add the policy work: permission declarations for exact alarm, full-screen intent, the FGS type, battery-optimisation exemption and media images; a privacy policy and Data safety form; and owner decisions on the Google Photos caching rules and the undocumented claude.ai endpoint.

The first public release must also break the upgrade path. The owner's current install is signed with the debug key, so a build signed with the upload key or the Play key cannot update it. It has to be uninstalled, and with `allowBackup=false` its data is lost.

**Shortest path:**
1. Fix R1–R6.
2. Ship to the Play **internal testing** track (owner only).
3. Fix the Major items before a closed or production track.

## Checklist

Severity: **Blocker** = cannot ship to Play, or a clean build or CI fails. **Major** = should be fixed before the first public build. **Minor** = hygiene.

| ID | Sev | File:line | Issue | Exact fix |
|---|---|---|---|---|
| R1 | Blocker | `app/build.gradle.kts:24-25` | `release` uses `signingConfigs.getByName("debug")`. The debug key cannot be used for Play, is shared by every Android SDK install, and can't be rotated. | See **§1 Signing**: an upload key plus Play App Signing, a keystore outside the repo, and properties or env injection. |
| R2 | Blocker | `REVIEW/map.md:90`; `GooglePhotosRepository.kt:378` (`Identity.getAuthorizationClient(...).authorize`) | The Google Cloud Android OAuth client is registered with the package name and the SHA-1 of the current (debug) key. Under Play App Signing, users install APKs signed with **Google's app-signing key**, so `authorize()` fails **only in Play-installed builds**. The consent screen is also in **Testing** mode (`map.md:90`, ISSUES F8/Q11): only listed test users can authorise, and tokens expire after 7 days. | In Google Cloud → Credentials, add **three** Android OAuth clients with the same package `com.perch.app`: the app-signing key SHA-1 (Play Console → Test and release → App integrity), the upload key SHA-1 (`keytool -list -v -keystore ~/.android-keys/perch-upload.jks`), and the debug SHA-1 for dev builds. Publish the consent screen to Production before any external tester uses it. |
| R3 | Blocker | `gradlew` (git mode `100644`) | `git ls-files -s gradlew` shows mode 100644, so `./gradlew` fails with "Permission denied" on Linux CI runners and on fresh clones. | `git update-index --chmod=+x gradlew && git commit -m "build: make gradlew executable"` |
| R4 | Blocker | `feature-timer/src/main/java/com/perch/timer/RingService.kt:265` | `R.raw.perch_alarm` is referenced, but there is **no `feature-timer/src/main/res/` in the repo**. It isn't in `98319a7` either, and `.gitignore` doesn't exclude it. A clean checkout fails to compile with an unresolved `R.raw`. The owner's machine presumably has the file untracked. | Commit `feature-timer/src/main/res/raw/perch_alarm.ogg`. Record its source and licence next to the font notices (R17). |
| R5 | Blocker (for CI) | `core/src/main/java/...` vs imports in `app/` and `feature-*` | Per the stated caveat, the `:core` sources are the `main` versions. The features import `com.perch.core.settings.KeepScreenOn`, `com.perch.core.time.formatTime`, `rememberTimeFormatter`, `timePattern` and `rememberIs…`, none of which exist in the tracked `:core`. CI built from this tree fails. | Commit the real `:core` working tree (batch 0 of `REVIEW/ISSUES.md`) before wiring CI. Make CI the gate that stops this from recurring (R9). |
| R6 | Blocker (Play) | none (no privacy policy in repo); `app/src/main/AndroidManifest.xml:9-19`; `feature-media/.../AndroidManifest.xml:14-22` | Perch reads photos (MediaStore/SAF and Google Photos), reads media-session metadata through a NotificationListener, stores a third-party session cookie, and makes network calls. Play requires a privacy policy URL and an accurate **Data safety** form for this. | Write a privacy policy page covering: photos stay on the device; the Claude session key is encrypted locally (`SecretStore`) and sent only to claude.ai; notification access is used only to read media sessions; no analytics (or whatever R14 decides). Data safety: "Photos" (collected = no, processed on device), "App activity" none, "Crash logs" per R14, encryption in transit = yes. |
| R7 | Major | `app/build.gradle.kts:15-16` | `versionCode = 2` and `versionName = "2.0"` are hard-coded, so every Play upload needs a manual bump, and two CI builds can collide on the same code. Settings reads the name at runtime (`SettingsScreen.kt:258`), so a wrong name is user-visible. | See **§3 Versioning**. |
| R8 | Major | `app/build.gradle.kts:21-23`; no `proguard-rules.pro` anywhere | Minify and resource shrinking are on with only `proguard-android-optimize.txt`. No app keep rules are *required* (see **§2 R8 analysis**). Stack traces still lose file and line info, and user-visible error text built from `e.javaClass.simpleName` shows **obfuscated** class names in release only (`GooglePhotosRepository.kt:229,428` show "Google Photos import failed (a0)"; `ClaudeApi.kt:58`; `ClaudeRepository.kt:198`). | Add `app/proguard-rules.pro` (snippet in §2) and `proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")`. For user-facing text, map the exception to a fixed category string instead of using `simpleName`. Archive `mapping.txt` for every build (R12). |
| R9 | Major | none (no `.github/`) | There is no CI. R3, R4 and R5 would all have been caught by one clean build. | Add `.github/workflows/android.yml` from **§4 CI**. |
| R10 | Major | none (no `lint {}` block in any `build.gradle.kts`; no `lint.xml` or baseline) | Lint runs on AGP defaults: `abortOnError = true`, but warnings never fail the build. `ISSUES.md` records 14 warnings at baseline. Nothing stops new warnings in policy-sensitive areas (exact alarms, FGS, intents). | See **§5 Lint**: a baseline for the existing warnings, `warningsAsErrors = true` for new ones, `checkDependencies = true` from `:app`. |
| R11 | Major | `gradle/wrapper/gradle-wrapper.properties:3`; repo root (no `gradle/verification-metadata.xml`, no `*.lockfile`) | The wrapper URL pins Gradle 9.9.2 but has **no `distributionSha256Sum`**; `validateDistributionUrl=true` only checks that the URL resolves. There is no dependency locking and no dependency verification, so a dynamic or transitive version change or a tampered artifact goes unnoticed, and a vulnerability scanner has no lockfile to read. | 1) `./gradlew wrapper --gradle-version 9.9.2 --distribution-type bin --gradle-distribution-sha256-sum <sha256 from gradle.org/release-checksums>`. 2) In root `build.gradle.kts`: `allprojects { dependencyLocking { lockAllConfigurations() } }`, then `./gradlew dependencies --write-locks` (or `:app:dependencies --write-locks` per module), and commit the `gradle.lockfile`s. 3) `./gradlew --write-verification-metadata sha256 help assembleRelease bundleRelease test lint` and commit `gradle/verification-metadata.xml`. 4) In CI, `gradle/actions/wrapper-validation`. |
| R12 | Major | `app/build.gradle.kts:19-27` | Release is APK-centric (`map.md:17-18`: `adb install ... app-release.apk`). Play requires an **AAB**. There is no setting for native debug symbols and no plan for keeping R8 mappings. | `./gradlew :app:bundleRelease` gives `app/build/outputs/bundle/release/app-release.aab`. AGP embeds `mapping.txt` in the bundle (`BUNDLE-METADATA/com.android.tools.build.obfuscation/proguard.map`), and Play deobfuscates vitals from it. Confirm under App bundle explorer → Downloads. Keep `app/build/outputs/mapping/release/mapping.txt` as a CI artifact for every build, and attach it **privately** to GitHub releases (it reveals class names). No first-party native code or NDK deps were found, so native symbols should be N/A. If Play Console warns, add `android { defaultConfig { ndk { debugSymbolLevel = "SYMBOL_TABLE" } } }`. Keep the default bundle splits (language, density, ABI). For sideload, see R20. |
| R13 | Major | `app/src/main/AndroidManifest.xml:11,13,15,19`; `feature-timer/src/main/AndroidManifest.xml:10,29` | These are Play policy-gated permissions, and each needs a Play Console declaration or a change: **USE_EXACT_ALARM** (only for apps whose core function is an alarm clock or calendar; Perch has a full alarm editor, so declare it as an alarm clock); **USE_FULL_SCREEN_INTENT** (alarm/calling apps only; declare it); **FOREGROUND_SERVICE_SYSTEM_EXEMPTED** plus `foregroundServiceType="systemExempted"` (FGS-type declaration with a video of an alarm ringing); **REQUEST_IGNORE_BATTERY_OPTIMIZATIONS** (restricted, and the direct-request intent is often rejected); **READ_MEDIA_IMAGES** (the Photo and Video Permissions policy expects the photo picker unless broad access is core). | Declare the first three in Play Console → App content. For the battery permission, drop it and open `Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS`, which needs no permission. For READ_MEDIA_IMAGES (`PhotoViewModel.kt:46`), SAF (`OpenDocumentTree`, `PhotoSettingsSection.kt:74`) already covers the local folder. Make SAF the only local path in the Play build and remove the permission, or declare "photo frame/gallery is core functionality" and expect review. |
| R14 | Major | none (no `UncaughtExceptionHandler` or `ApplicationExitInfo` use; `PerchApp.kt:8-13`) | There is no crash or ANR reporting. Field failures (realme/ColorOS kills, R8-only crashes) are invisible, and sideloaded installs don't feed Play vitals. | See **§6 Observability**. Recommended: Play vitals plus a local, sanitized crash/exit log now; Sentry, opt-in with `beforeSend` scrubbing, only if remote reports are wanted for sideload. |
| R15 | Major | `feature-timer/src/main/java/com/perch/timer/TimerModule.kt:43-56,66`; `feature-timer/schemas/.../2.json, 3.json`; no `androidTest/` | The migrations are in **TimerModule.kt**, not Data.kt. `MIGRATION_1_2` adds `snooze INTEGER NOT NULL DEFAULT 1`; `MIGRATION_2_3` adds `alarms.nextAt`, `alarms.snoozeUntil` and `timer.endElapsed`, which matches `3.json`. There is no `fallbackToDestructiveMigration` (good: alarms are never silently wiped, but a downgrade install crashes on open). **There is no migration test**: `room-testing` is in the catalog (`libs.versions.toml:48`) but unused, and `1.json` was never exported, so 1→2 cannot use `MigrationTestHelper` from a schema. | Add an instrumented test (snippet in §7). For v1, create the v1 table by hand in the test using the v1 `CREATE TABLE` (the v2 SQL without `snooze`). |
| R16 | Major | `README.md:39`; `map.md` §5; `REVIEW/ISSUES.md:56,206` | **Distribution policy items for the owner.** (a) Google Photos picked items are downloaded and kept indefinitely; the README says this must be checked against the Photos API caching rules before publishing. (b) The Claude page uses undocumented claude.ai endpoints with a session cookie captured from a WebView login. That may break, and on Play it invites a review for third-party credential handling or impersonation. Don't use "Claude" in the store listing without permission. | Decide before a public Play track. A low-cost option is a `play` product flavor that leaves out `:feature-claude` (or ships with it off) and caps or expires Google Photos copies per the policy, with an unrestricted `sideload` flavor for GitHub. |
| R17 | Major | `core/src/main/res/font/inter.ttf`, `oswald.ttf`; no `LICENSE` or `OFL.txt` anywhere | OFL 1.1 requires the copyright notice **and the licence** to travel with the font. The fonts' `name` table has the copyright (ID 0) and only a one-line licence description plus URL (IDs 13/14), not the licence text. There is also no repo `LICENSE`, and no third-party notices for the Apache-2.0 dependencies (AGP's default packaging strips `META-INF/LICENSE*`/`NOTICE*`). | Add `core/src/main/assets/licenses/OFL-Inter.txt` and `OFL-Oswald.txt` (the full OFL text with each font's copyright line), a "Open-source licences" row in Settings → About that lists them, and the dependency notices (AboutLibraries or `com.google.android.gms.oss-licenses-plugin`). Add a repo `LICENSE` (or "All rights reserved") before any public GitHub release. Include the alarm tone's licence (R4). |
| R18 | Major | none (no `androidTest/` in any module); `app/build.gradle.kts:17,45-49`; `PLAN.md:36`; `REVIEW/ISSUES.md:188` | JVM unit tests by module (count of `@Test`): app 4, core 7 (main version), clock 4, timer 34, media 8, claude 19, photos 12. **There are no instrumented tests and no Compose UI tests**, although `:app` declares the runner and the `ui-test-junit4` deps, and PLAN Phase 2 promised pager and ringing-flow UI tests. The release build was only exercised for the upgrade and the alarm re-arm, with no screen walk. That leaves R8-only failures in Photos auth, Coil and the WebView untested. | Add `app/src/androidTest/.../PagerTest.kt` (swipe through 5 pages, long-press opens Settings) and `feature-timer/src/androidTest/.../RingingActivityTest.kt`, plus R15. Add `testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"` to each library that gets tests. Before each Play upload, do a manual smoke test of the **minified** build installed from the AAB (`bundletool build-apks --bundle app-release.aab --output perch.apks --local-testing && bundletool install-apks --apks perch.apks`, or Play internal app sharing): Photos authorise and import, the Claude paste and WebView login, an alarm ringing from the lock screen, Now playing art. |
| R19 | Major | n/a (process) | **Signing-key change breaks upgrades.** The owner's install is debug-signed. The first upload-key or Play-signed build fails with `INSTALL_FAILED_UPDATE_INCOMPATIBLE`, and because `allowBackup="false"` (`AndroidManifest.xml:27`), uninstalling loses alarms, the Claude key and imported photos. | Write the alarm list down first, then uninstall and install the new build once. If a sideload channel continues, sign it with the **same upload key** as Play builds are built from. They still won't upgrade into each other, because Play installs carry Google's key, so tell users to pick one channel. |
| R20 | Minor | `app/build.gradle.kts:11-18` | The app has only English strings (`feature-clock/src/main/res/values/strings.xml`), but AndroidX, Material and Play services ship dozens of locales. The AAB handles this through language splits; a sideload APK carries them all. | `android { androidResources { localeFilters += listOf("en") } }`. Widen it if translations are added. Leave ABI and density splits alone, since the app has no native libraries. |
| R21 | Minor | none (no `:baselineprofile` module, no `profileinstaller`) | There is no app baseline profile. Compose ships library profiles, but the app's own `HorizontalPager` paths (`Shell.kt:145-148`, `beyondViewportPageCount = 1`) and the page composables are JIT-compiled on first swipes. Play applies cloud profiles over time; sideloaded APKs get nothing without `profileinstaller`. | Add a `:baselineprofile` module (`com.android.test` + `androidx.baselineprofile` plugin) whose generator launches `MainActivity`, then flings the pager 0→4→0 twice and opens Settings. In `:app`, apply `id("androidx.baselineprofile")`, add `baselineProfile(project(":baselineprofile"))` and `implementation("androidx.profileinstaller:profileinstaller:<ver>")` (add both to the catalog). Generate with `./gradlew :app:generateReleaseBaselineProfile` on a device, commit `app/src/release/generated/baselineProfiles/baseline-prof.txt`, and measure swipe frame timing with a Macrobenchmark `FrameTimingMetric` before and after. |
| R22 | Minor | `gradle/libs.versions.toml` | Catalog hygiene. These entries are **unused**: plugin `kotlin-serialization` (declared `apply false` in root `build.gradle.kts:6`, applied nowhere), `androidx-webkit` (`:13,29`), `okhttp-mockwebserver` (`:51`), `room-testing` (`:48`, until R15), `hilt-android-testing` (`:42`). Redundant declarations: `activity-compose` is `api` in `:core` and declared again in `:app`, photos and timer; `datastore` is `implementation` in `:core` and again in `:feature-claude`. Otherwise tidy: one BOM and every version comes from the catalog. | Remove the unused entries, or use them (R15 and the tests). Running `./gradlew :app:dependencies` after R11 locking makes later drift visible in PRs. Optionally enable the Dependabot `gradle` ecosystem (it reads `libs.versions.toml`). |
| R23 | Minor | `settings.gradle.kts:2-13` | `repositoriesMode = FAIL_ON_PROJECT_REPOS` with `google()` and `mavenCentral()` is good. `pluginManagement` also allows `gradlePluginPortal()`, and there is no content filtering, so any group can resolve from any repository (a dependency-confusion surface). | `google { content { includeGroupByRegex("com\\.android.*"); includeGroupByRegex("com\\.google.*"); includeGroupByRegex("androidx.*") } }` in both blocks, and `mavenCentral()` as is. |
| R24 | Minor | `README.md:27`; all `build.gradle.kts` (`compileSdk { version = release(37) { minorApiLevel = 2 } }`, `targetSdk = 37` at `app/build.gradle.kts:14`, `jvmToolchain(21)`) | SDK levels are fine for Play: target 37 is above the current requirement, and minSdk 29 is reasonable. `buildToolsVersion` isn't set, so AGP's default is used while the README says 37.0.0. `jvmToolchain(21)` has no toolchain resolver in `settings.gradle.kts`, so the machine or CI must provide JDK 21. | Either delete the README build-tools line or pin `buildToolsVersion = "37.0.0"` in every module. In CI, `actions/setup-java` with `java-version: 21` (§4). Optionally add `plugins { id("org.gradle.toolchains.foojay-resolver-convention") version "<ver>" }` to `settings.gradle.kts`. |
| R25 | Minor | `.gitignore:1-15` | `*.apk` (line 11) and `*.aab` (12) cover `perch.apk` and `perch-review.apk`. **No APKs exist in this snapshot**, so if the owner's working tree has them, they are ignored. `marketing/` (15), `*.keystore` and `*.jks` (13-14) are ignored. Missing: the signing properties file and other key formats. | Append `keystore.properties`, `signing.properties`, `*.p12`, `*.pepk`, `*.der`, `*.pem`, `google-services.json` (if R14 picks Firebase), `.env`. Run `git log --all -- '*.jks' '*.keystore' '*.apk'` once to confirm nothing was committed historically. Found none in this repo's two commits. |
| R26 | Minor | `core/src/main/java/com/perch/core/log/PerchLog.kt:52` | Release builds still write every `PerchLog` line, `d` included, to logcat (sanitized). That is acceptable, but debug noise remains readable over adb on a shipped build. | Gate it with `if (priority >= Log.INFO \|\| BuildConfig.DEBUG)`. This needs `buildFeatures { buildConfig = true }` in `:core`, or the flag passed in through `init()` from `:app`. Keep the file sink, which R14 uses. |
| R27 | Minor | `gradle.properties:1-5` | The configuration cache isn't enabled. CI is slower, but nothing breaks. | `org.gradle.configuration-cache=true` (check that `./gradlew help --configuration-cache` is clean first). |
| R28 | Minor | `app/build.gradle.kts:12` | `applicationId = "com.perch.app"` becomes permanent with the first Play upload. Make sure it is free on Play and is what you want long term (a domain you control is conventional). | Decide before R1; changing it later means a new app listing. |

---

## §1 Signing (R1): upload key plus Play App Signing

1. **Create the upload key** outside the repo, on the owner's Mac:
   ```bash
   mkdir -p ~/.android-keys && chmod 700 ~/.android-keys
   keytool -genkeypair -v -keystore ~/.android-keys/perch-upload.jks \
     -alias perch-upload -keyalg RSA -keysize 4096 -validity 10000 \
     -dname "CN=Perch, O=<owner>, C=IN"
   ```
   Back up the `.jks` and both passwords in a password manager plus one offline copy. With Play App Signing a lost upload key **can be reset** through Play support, but a lost key for a sideload-only channel cannot.
2. **Play App Signing.** On the first app in Play Console, keep the default "Google-generated app signing key". Upload the AAB signed with the upload key. Then copy the **app-signing** SHA-1 and SHA-256 from App integrity, and do R2 (OAuth clients).
3. **Properties outside the repo.** Put this in `~/.gradle/gradle.properties`, which is per user and never committed:
   ```properties
   PERCH_UPLOAD_STORE_FILE=/Users/<you>/.android-keys/perch-upload.jks
   PERCH_UPLOAD_STORE_PASSWORD=...
   PERCH_UPLOAD_KEY_ALIAS=perch-upload
   PERCH_UPLOAD_KEY_PASSWORD=...
   ```
4. **`app/build.gradle.kts`.** This replaces lines 19-27. Env vars are read first for CI, then Gradle properties for local builds. If neither is set, release stays unsigned, so the build can't fall back to the debug key by accident:
   ```kotlin
   fun secret(name: String): String? =
       providers.environmentVariable(name).orElse(providers.gradleProperty(name)).orNull

   android {
       signingConfigs {
           create("upload") {
               val path = secret("PERCH_UPLOAD_STORE_FILE")
               if (path != null) {
                   storeFile = file(path)
                   storePassword = secret("PERCH_UPLOAD_STORE_PASSWORD")
                   keyAlias = secret("PERCH_UPLOAD_KEY_ALIAS")
                   keyPassword = secret("PERCH_UPLOAD_KEY_PASSWORD")
               }
           }
       }
       buildTypes {
           release {
               isMinifyEnabled = true
               isShrinkResources = true
               proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
               signingConfig = signingConfigs.getByName("upload").takeIf { it.storeFile != null }
           }
       }
   }
   ```
   For quick local checks of a minified build on the old debug-signed install, use a separate build type rather than re-adding debug signing to `release`:
   ```kotlin
   create("qa") { initWith(getByName("release")); signingConfig = signingConfigs.getByName("debug"); applicationIdSuffix = ".qa"; matchingFallbacks += "release" }
   ```
   The `.qa` suffix needs its own OAuth client if Photos is tested on it.
5. **CI secrets.** Under GitHub → Settings → Secrets and variables → Actions, add `PERCH_UPLOAD_KEYSTORE_B64` (`base64 -i ~/.android-keys/perch-upload.jks | pbcopy`), `PERCH_UPLOAD_STORE_PASSWORD`, `PERCH_UPLOAD_KEY_ALIAS` and `PERCH_UPLOAD_KEY_PASSWORD`. Put them in an **Environment** called `release` with required reviewers, so only tagged release jobs can read them. The workflow decodes the keystore to `$RUNNER_TEMP` (§4). PR builds never see the secrets, and they build unsigned.

## §2 R8 / ProGuard analysis (R8)

| Area | What the code does (verified) | Keep rule needed? |
|---|---|---|
| kotlinx.serialization | Only `Json.parseToJsonElement` / `buildJsonArray` tree APIs (`UsageParsing.kt:28,46`; `GooglePhotosIndex.kt:35,48,64,70`). No `@Serializable` anywhere, and the serialization compiler plugin is not applied in any module (root `build.gradle.kts:6` is `apply false`; module comments say "JsonElement only"). | **No.** Tree parsing makes no reflective lookup of serializers. If `@Serializable` is added later, the library's bundled rules cover generated serializers. |
| "Gson/JSON parsing" for the Photos index and Claude usage | **No Gson in the project** (no dependency, no import). Both are hand-mapped from `JsonObject` into `internal data class`es (`GPhoto`, `PickedItem`, `PickerSession`, `UsageWindow`, `ClaudeOrg`). Field names come from string literals, not from Kotlin property names. | **No.** Renaming the data classes can't break parsing. `index.json` is written and read with literal keys (`GooglePhotosIndex.kt:71`), so it stays compatible across obfuscated builds. |
| Room | `@Database TimerDatabase`, `@Entity AlarmEntity/TimerEntity`, `@Dao TimerDao`, built with `Room.databaseBuilder(..., TimerDatabase::class.java, ...)` (`TimerModule.kt:66`). Room finds `TimerDatabase_Impl` reflectively by name. | **No app rule.** `room-runtime` ships a consumer rule that keeps `RoomDatabase` subclasses' no-arg constructors. Entities are accessed by generated code, not reflection. Verify in `app/build/outputs/mapping/release/configuration.txt` (search for `androidx.room.RoomDatabase`). |
| Hilt | `@HiltAndroidApp PerchApp`; `@EntryPoint` interfaces read through `EntryPointAccessors.fromApplication(..., X::class.java)` (`TimerModule.kt:89`; `PageScaffold.kt:53`); `ClaudeApi` with a secondary `@Inject` constructor (`ClaudeApi.kt:30`). | **No.** Hilt and Dagger generate direct code and ship consumer rules. The entry-point cast is to an interface the generated component implements. |
| Manifest components | `RingService`, `RingingActivity`, `AlarmReceiver`, `SystemEventsReceiver`, `PerchNotificationListener` (manifests). | **No.** AAPT2 generates keep rules for manifest-declared classes. |
| WebView | A plain `WebView`, `WebViewClient` and `WebChromeClient` (`ClaudeSettingsSection.kt:270-316`). **No `addJavascriptInterface` / `@JavascriptInterface`** anywhere. | **No.** The anonymous client subclasses override framework methods, which R8 keeps. |
| OkHttp 5 | `OkHttpClient`, `Request` and `Callback` in Claude and Photos. | **No.** OkHttp ships its own consumer rules (they cover the optional Conscrypt/BouncyCastle platform classes). |
| Coil 3 | `coil-compose` (media, photos) and `coil-network-okhttp` (media only). Coil 3 finds the network fetcher through `ServiceLoader`. | **No app rule**; Coil ships rules for its service-loader targets. **Smoke-test** Now playing artwork from an `http(s)` URI on the minified build, since that is the one path where a missing service file would quietly show a blank square. |
| play-services-auth | `Identity.getAuthorizationClient`, and a local `Task.await` (`GooglePhotosRepository.kt:378,434`). | **No.** Play services AARs ship consumer rules. (The real release-only failure here is the signing SHA-1, R2.) |
| Enums persisted by name | `PhotoSource.name` stored in DataStore (`SettingsRepository.kt:55-56`, main version); `SecretKey.name` used as a pref key (`SecretStore.kt:64`). | **No.** R8 keeps `Enum.name()` and `valueOf` semantics, including under enum unboxing. A short test of `PhotoSource.entries.map { it.name }` against literal strings guards the stored format anyway. |
| Resources | `R.raw.perch_alarm` turned into an `android.resource://pkg/<id>` URI (`RingService.kt:265`), a direct `R.` reference that the shrinker keeps. There is no `getIdentifier`. | **No `keep.xml` needed** (after R4). |
| Error text | `e.javaClass.simpleName` shown in UI and logs (`GooglePhotosRepository.kt:229,428`; `ClaudeApi.kt:58`; `ClaudeRepository.kt:198`; `PerchLog.kt:51`). | Not a crash, but **release-only output changes** (obfuscated names). Fix the messages (R8 row). |

**Conclusion:** nothing found is likely to *crash* only in release because of missing keep rules. The release-only failure modes found are signing-related (R2) and cosmetic (obfuscated class names). Recommended `app/proguard-rules.pro`:

```proguard
# Readable stack traces in Play vitals / Sentry (deobfuscated with mapping.txt)
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# No app-specific keeps are required today: JSON is parsed with the kotlinx JsonElement tree API,
# there are no @Serializable / Gson models and no @JavascriptInterface. Room, Hilt, OkHttp, Coil and
# Play services ship consumer rules. Add rules here only with a comment naming the reflective call site.
```

After the first release build, check `app/build/outputs/mapping/release/configuration.txt` (the merged rules) and `usage.txt` (what was removed). Confirm that `TimerDatabase_Impl` and the `*_HiltComponents*` classes are not in `usage.txt`.

## §3 Versioning (R7)

The version should come from git, so the tag is the version and CI never reuses a code:

```kotlin
// app/build.gradle.kts
val versionNameProp = providers.environmentVariable("PERCH_VERSION_NAME")
    .orElse(providers.gradleProperty("perch.versionName")).orElse("2.0.0-dev")
val versionCodeProp = providers.environmentVariable("PERCH_VERSION_CODE")
    .orElse(providers.gradleProperty("perch.versionCode")).orElse("3")

android {
    defaultConfig {
        versionCode = versionCodeProp.get().toInt()
        versionName = versionNameProp.get()
    }
}
```

- Releases are tagged `vMAJOR.MINOR.PATCH`.
- CI sets `PERCH_VERSION_NAME=${GITHUB_REF_NAME#v}` and `PERCH_VERSION_CODE=$((MAJOR*10000 + MINOR*100 + PATCH))`, which keeps codes monotonic and above the current `2`.
- Alternatively, use `PERCH_VERSION_CODE=${{ github.run_number }} + 100` for every build.
- Never reuse or lower a code. Play rejects it, and Android blocks the downgrade for sideload users.
- Settings → About already shows `versionName` (`SettingsScreen.kt:257-260`).

## §4 CI (R9): minimal GitHub Actions

`.github/workflows/android.yml`:

```yaml
name: android
on:
  pull_request:
  push:
    branches: [main]
    tags: ['v*']

permissions:
  contents: read

concurrency:
  group: ${{ github.workflow }}-${{ github.ref }}
  cancel-in-progress: true

jobs:
  build:
    runs-on: ubuntu-latest
    timeout-minutes: 45
    steps:
      - uses: actions/checkout@v4
        with: { fetch-depth: 0 }          # gitleaks scans history
      - uses: gradle/actions/wrapper-validation@v4
      - uses: actions/setup-java@v4
        with: { distribution: temurin, java-version: '21' }
      - uses: android-actions/setup-android@v3
      - run: sdkmanager "platforms;android-37.2" "build-tools;37.0.0"   # match README / R24
      - uses: gradle/actions/setup-gradle@v4
      - name: Test and lint
        run: ./gradlew --stacktrace test lint
      - name: Unsigned release (PRs) - proves R8 + resource shrinking
        if: ${{ !startsWith(github.ref, 'refs/tags/') }}
        run: ./gradlew :app:assembleRelease :app:bundleRelease
      - uses: actions/upload-artifact@v4
        if: always()
        with:
          name: reports
          path: |
            **/build/reports/**
            **/build/test-results/**
      - uses: actions/upload-artifact@v4
        with:
          name: mapping
          path: app/build/outputs/mapping/release/mapping.txt
          if-no-files-found: ignore

  security:
    runs-on: ubuntu-latest
    permissions: { contents: read, security-events: write }
    steps:
      - uses: actions/checkout@v4
        with: { fetch-depth: 0 }
      - name: Secret scan
        uses: gitleaks/gitleaks-action@v2
        env: { GITHUB_TOKEN: ${{ secrets.GITHUB_TOKEN }} }
      - name: Dependency vulnerability scan (reads gradle.lockfile from R11)
        uses: google/osv-scanner-action/osv-scanner-action@v2
        with:
          scan-args: |-
            --recursive
            ./

  release:
    if: startsWith(github.ref, 'refs/tags/v')
    needs: [build, security]
    runs-on: ubuntu-latest
    environment: release                   # secrets only readable here, with required reviewers
    permissions: { contents: write }
    steps:
      - uses: actions/checkout@v4
      - uses: actions/setup-java@v4
        with: { distribution: temurin, java-version: '21' }
      - uses: android-actions/setup-android@v3
      - run: sdkmanager "platforms;android-37.2" "build-tools;37.0.0"
      - uses: gradle/actions/setup-gradle@v4
      - name: Decode upload key
        run: echo "${{ secrets.PERCH_UPLOAD_KEYSTORE_B64 }}" | base64 -d > "$RUNNER_TEMP/upload.jks"
      - name: Signed AAB + APK
        env:
          PERCH_UPLOAD_STORE_FILE: ${{ runner.temp }}/upload.jks
          PERCH_UPLOAD_STORE_PASSWORD: ${{ secrets.PERCH_UPLOAD_STORE_PASSWORD }}
          PERCH_UPLOAD_KEY_ALIAS: ${{ secrets.PERCH_UPLOAD_KEY_ALIAS }}
          PERCH_UPLOAD_KEY_PASSWORD: ${{ secrets.PERCH_UPLOAD_KEY_PASSWORD }}
        run: |
          V="${GITHUB_REF_NAME#v}"; IFS=. read MA MI PA <<<"$V"
          export PERCH_VERSION_NAME="$V" PERCH_VERSION_CODE=$((MA*10000+MI*100+PA))
          ./gradlew :app:bundleRelease :app:assembleRelease
      - name: Remove key
        if: always()
        run: rm -f "$RUNNER_TEMP/upload.jks"
      - uses: actions/upload-artifact@v4
        with:
          name: release-${{ github.ref_name }}
          path: |
            app/build/outputs/bundle/release/app-release.aab
            app/build/outputs/apk/release/app-release.apk
            app/build/outputs/mapping/release/mapping.txt
      # Optional next steps: r0adkll/upload-google-play (internal track, service-account JSON secret)
      # and/or softprops/action-gh-release with the APK only (keep mapping.txt out of public releases).
```

Notes:
- The vulnerability scan only becomes meaningful once R11 lockfiles exist. Alternatively, add `gradle/actions/dependency-submission@v4` and turn on Dependabot alerts.
- Also enable GitHub's built-in secret scanning and push protection on the repo.
- An instrumented job (`reactivecircus/android-emulator-runner`) can come later, with R15 and R18.

## §5 Lint (R10)

In `app/build.gradle.kts`. With `checkDependencies`, one `:app:lintRelease` covers all modules:

```kotlin
android {
    lint {
        checkDependencies = true
        abortOnError = true          // default, made explicit
        warningsAsErrors = true      // new warnings fail CI…
        baseline = file("lint-baseline.xml")   // …existing 14 are frozen here
        checkReleaseBuilds = true
        htmlReport = true; sarifReport = true
        disable += listOf("GradleDependency", "NewerVersionAvailable", "AndroidGradlePluginVersion") // version nags: Dependabot's job, not a build failure
    }
}
```

Generate the baseline once with `./gradlew :app:updateLintBaseline` and commit it. Then work it down to empty. **Warnings should be errors**, with that baseline. The policy-sensitive surface (exact alarms, FGS types, full-screen intents, exported receivers) is exactly where lint warns rather than errs, and a solo project has no reviewer to catch the regression. Upload `app/build/reports/lint-results-release.sarif` to code scanning if you want annotations on PRs.

## §6 Observability (R14): crash and ANR options

Constraints: the app holds a claude.ai `sessionKey` and Google OAuth tokens. Exceptions from OkHttp and Play services can carry URLs (Picker `baseUrl`s are signed, short-lived URLs) in their messages. `PerchLog.sanitize` (`PerchLog.kt:65-79`) already redacts cookie, bearer, key=value and long token runs, which is a good scrubber to reuse.

| Option | Covers | Privacy | Cost / effort | Fit |
|---|---|---|---|---|
| **Play Console vitals only** | Crashes and ANRs from **Play installs** of users who opted into "usage and diagnostics", deobfuscated from the AAB mapping. No sideload coverage, no custom context, sampled, and delayed by about a day. | Best: no SDK, no extra disclosure. | Zero code. | Enough for a small Play release. Blind for GitHub/sideload. |
| **Firebase Crashlytics** | Crashes plus non-fatals. ANRs have been reported on recent SDKs. Includes sideload builds, and the Gradle plugin uploads mappings. | Needs `google-services.json` and the Firebase installation ID, and data goes to Google. There is no first-class `beforeSend` scrubbing hook for exception messages. You can disable auto-collection (`firebase_crashlytics_collection_enabled=false`) and opt in after consent. Data safety: "Crash logs" and "Diagnostics" collected. | Medium. Adds the Google Services plugin and Firebase BOM. | Workable, but the weakest message scrubbing for a cookie-holding app. |
| **Sentry (SaaS or self-hosted)** | Crashes, ANR detection (built in, minSdk 29 is fine), and NDK if ever needed. Includes sideload builds, and the Gradle plugin uploads mappings. | `beforeSend` / `beforeBreadcrumb` let you run every message and breadcrumb through `PerchLog.sanitize`. Set `sendDefaultPii = false` and turn off the OkHttp, WebView and network breadcrumb integrations. Can be self-hosted. Opt-in toggle in Settings. | Medium. Free tier is fine for this volume. | Best remote option if you want sideload coverage. |
| **Local only (recommended first step)** | Crashes and the last exit reason (ANR, low-memory kill, OEM force-stop) from `ActivityManager.getHistoricalProcessExitReasons` (API 30+; guard for 29). Written to the existing `PerchLog` file and shared by the user from the log viewer. | Nothing leaves the device unless the user shares it. | Small. | Matches the app's privacy stance, and directly useful for the realme/ColorOS kill issue (ISSUES C1). |

Local-only sketch, added to `PerchApp.onCreate` after `PerchLog.init`:

```kotlin
val prev = Thread.getDefaultUncaughtExceptionHandler()
Thread.setDefaultUncaughtExceptionHandler { t, e ->
    PerchLog.e("Crash", "uncaught on ${t.name}: ${e.stackTraceToString().take(4000)}") // sanitized by PerchLog
    prev?.uncaughtException(t, e)
}
if (Build.VERSION.SDK_INT >= 30) {
    getSystemService(ActivityManager::class.java)
        .getHistoricalProcessExitReasons(packageName, 0, 5)
        .forEach { PerchLog.i("Exit", "reason=${it.reason} desc=${it.description} at=${it.timestamp}") }
}
```

(`PerchLog` writes on a background executor, so add a synchronous flush for the crash path, otherwise the last line can be lost.)

**Recommendation:** Play vitals plus local-only now. Add Sentry, opt-in and scrubbed, only if GitHub/sideload installs matter enough to need remote crash data. Avoid Crashlytics here, because its message scrubbing is weak.

## §7 Room migration test (R15)

```kotlin
// feature-timer/build.gradle.kts
android { defaultConfig { testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner" } }
dependencies {
    androidTestImplementation(libs.room.testing)
    androidTestImplementation(libs.androidx.test.ext.junit)
}
// The androidx.room Gradle plugin (already applied, schemaDirectory set at :19) wires schemas/ into androidTest assets.
```

```kotlin
// feature-timer/src/androidTest/java/com/perch/timer/MigrationTest.kt
@RunWith(AndroidJUnit4::class)
class MigrationTest {
    @get:Rule val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), TimerDatabase::class.java)

    @Test fun v2_to_v3_keeps_alarms() {
        helper.createDatabase("t", 2).use { it.execSQL("INSERT INTO alarms (hour,minute,label,days,enabled,soundUri,snooze) VALUES (7,30,'w',62,1,NULL,1)") }
        helper.runMigrationsAndValidate("t", 3, true, MIGRATION_2_3).use { db ->
            db.query("SELECT hour, nextAt, snoozeUntil FROM alarms").use { c -> c.moveToFirst(); assertEquals(7, c.getInt(0)); assertTrue(c.isNull(1)); assertTrue(c.isNull(2)) }
        }
    }

    @Test fun v1_to_v3() {
        // No 1.json was exported: build v1 by hand from the v2 CREATE without `snooze`.
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        ctx.deleteDatabase("t1")
        ctx.openOrCreateDatabase("t1", 0, null).use { db ->
            db.execSQL("CREATE TABLE alarms (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, hour INTEGER NOT NULL, minute INTEGER NOT NULL, label TEXT NOT NULL, days INTEGER NOT NULL, enabled INTEGER NOT NULL, soundUri TEXT)")
            db.execSQL("CREATE TABLE timer (id INTEGER NOT NULL, label TEXT NOT NULL, totalMs INTEGER NOT NULL, endAt INTEGER, pausedRemainingMs INTEGER, PRIMARY KEY(id))")
            db.execSQL("INSERT INTO alarms (hour,minute,label,days,enabled) VALUES (6,0,'',0,1)")
            db.version = 1
        }
        helper.runMigrationsAndValidate("t1", 3, true, MIGRATION_1_2, MIGRATION_2_3).use { db ->
            db.query("SELECT snooze FROM alarms").use { c -> c.moveToFirst(); assertEquals(1, c.getInt(0)) }
        }
    }
}
```

`MIGRATION_1_2` and `MIGRATION_2_3` are `internal` in the same module, so the androidTest source set can see them. Keep **no** `fallbackToDestructiveMigration()`: losing alarms silently is worse than a crash that shows up in vitals. Add `fallbackToDestructiveMigrationOnDowngrade(dropAllTables = true)` only if you accept wiping alarms when a sideloaded older build is installed with `adb install -d`.

## Sideload / GitHub-release differences

- **Signing:** use the same upload key (never debug). Play and GitHub installs won't upgrade into each other (R19).
- **Format:** a universal APK (`assembleRelease`), plus R20's locale filter. Publish the SHA-256 of the APK and the signing cert fingerprint in the release notes, so users can check them with `apksigner verify --print-certs`.
- **Mapping:** keep it in CI artifacts or a private release asset, not public.
- **Profiles:** without `profileinstaller` (R21), sideload users never get AOT for app code.
- **Restricted settings:** on Android 13+, sideloaded apps hit "Restricted setting" for notification-listener access (already handled in-app, ISSUES D11). Play installs don't.
- **Policy:** R13 and R16 apply only to Play. The `sideload` flavor can keep `READ_MEDIA_IMAGES`, the battery-exemption request and the Claude page.
- **OAuth:** R2 still applies. The Photos OAuth client must include the upload key's SHA-1.
- **Updates:** there is no auto-update. Consider a "check GitHub releases" row in About, or Obtainium.

## Not verifiable here (do on the owner's machine or device)

- That `./gradlew clean :app:bundleRelease` succeeds after R3–R5 (ISSUES line 188 reports that `assembleRelease test lint` passed on the owner's full tree).
- The merged R8 configuration (`configuration.txt`), to confirm the consumer rules in §2.
- Whether any transitive dependency ships `.so` files (`unzip -l app-release.aab | grep '\.so$'`), which decides native symbols in R12.
- The release smoke test from R18 on the realme RMX3381.
