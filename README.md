<a href="https://github.com/JyothishRK/perch/releases/latest">
  <img src="docs/media/banner.png" alt="Perch: a desk display for Android" width="100%">
</a>

<h4 align="center">
  <a href="https://github.com/JyothishRK/perch/releases/latest">Download</a> ·
  <a href="#features">Features</a> ·
  <a href="#install">Install</a> ·
  <a href="PRIVACY.md">Privacy</a> ·
  <a href="CONTRIBUTING.md">Contributing</a>
</h4>

<p align="center">
  <a href="https://github.com/JyothishRK/perch/releases/latest"><img alt="Latest release" src="https://img.shields.io/github/v/release/JyothishRK/perch?color=7FADF2&labelColor=1C1C1E&cacheSeconds=3600"></a>
  <a href="https://github.com/JyothishRK/perch/actions/workflows/ci.yml"><img alt="CI" src="https://img.shields.io/github/actions/workflow/status/JyothishRK/perch/ci.yml?branch=main&labelColor=1C1C1E&cacheSeconds=3600"></a>
  <img alt="Android 10+" src="https://img.shields.io/badge/Android-10%2B-7FADF2?labelColor=1C1C1E&logo=android&logoColor=white">
  <img alt="Kotlin and Jetpack Compose" src="https://img.shields.io/badge/Kotlin-Compose-7FADF2?labelColor=1C1C1E&logo=kotlin&logoColor=white">
  <a href="LICENSE"><img alt="MIT licence" src="https://img.shields.io/github/license/JyothishRK/perch?color=FF9F0A&labelColor=1C1C1E&cacheSeconds=3600"></a>
</p>

Perch turns a spare phone on a stand into a desk display: a big clock, focus timers and alarms, what's playing,
a photo frame and your Claude usage, all readable from across the room. It's dark, landscape and quiet, with no
accounts, no ads and no tracking.

<p align="center">
  <a href="docs/media/perch-launch.mp4"><img src="docs/media/demo.gif" alt="Perch in 20 seconds" width="800"></a>
  <br><sub><a href="docs/media/perch-launch.mp4">Watch with sound (MP4, 20 s)</a></sub>
</p>

## Features

- **Clock.** Huge numerals you can read from a metre away, with the date, 12 or 24 hour time, and a red night mode.
- **Timers and alarms.** One-tap focus presets (5, 25, 50 minutes) or a custom timer. Alarms ring on time, survive
  restarts, and warn you when a phone setting would silence them.
- **Now playing.** See and control what's playing on the phone, from any music app.
- **Claude usage.** Keep an eye on your Claude plan limits without opening a browser.
- **Photo frame.** Show photos from Google Photos or a folder on the phone, kept encrypted on the device.
- **Built for a stand.** Five full-screen pages in a horizontal pager. Swipe between them, hide the ones you don't
  use, and long-press for settings.

## Screenshots

<table>
  <tr>
    <td><img src="docs/media/screenshots/clock.png" alt="Clock page"></td>
    <td><img src="docs/media/screenshots/timer-and-alarms.png" alt="Focus timer and alarms"></td>
  </tr>
  <tr>
    <td><img src="docs/media/screenshots/timer-running.png" alt="A running timer"></td>
    <td><img src="docs/media/screenshots/alarm-editor.png" alt="Alarm editor"></td>
  </tr>
  <tr>
    <td><img src="docs/media/screenshots/custom-timer.png" alt="Custom timer"></td>
    <td><img src="docs/media/screenshots/welcome.png" alt="First-run setup"></td>
  </tr>
</table>

## Install

Perch is distributed as an APK on GitHub Releases. It needs Android 10 or newer. Each release has two APKs:

| APK | What it is |
| --- | --- |
| `perch-<version>.apk` | Full Perch, including the Music page (what's playing, with controls). |
| `perch-<version>-lite.apk` | Everything except the Music page. Installs from a browser even where Play Protect blocks the full build. |

1. Download an APK from the [latest release](https://github.com/JyothishRK/perch/releases/latest) and open it on your
   phone. Allow installs from your browser or file manager when Android asks.
2. Open Perch and follow the short setup. For alarms you can rely on, allow notifications and, on Xiaomi, Oppo,
   realme or Vivo phones, auto-launch and unrestricted battery. **Settings > Setup checklist** shows what's missing.
3. Music controls (full build only): on Android 13 and newer, a sideloaded app first needs **App info > ⋮ > Allow
   restricted settings** before you can grant notification access.

Each release lists the APKs' SHA-256 and the signing certificate fingerprint so you can check the download.

### "App blocked to protect your device"

In some countries (India, Singapore, Thailand, Brazil and others) Google Play Protect blocks any app that asks for
notification access when it's installed from a browser, messaging app or file manager. The full Perch needs notification
access to read the media session for the Music page, so it can be blocked there with only a **Got it** button. Perch
never reads your notifications; see [PRIVACY.md](PRIVACY.md). Keep Play Protect on and pick one of these:

- **Install Perch Lite** (`perch-<version>-lite.apk`). It has no notification access, so Play Protect lets it through.
  You get everything except the Music page. You can install the full build over it later and keep your settings.
- **Install from a computer** with `adb install perch-<version>.apk`. Play Protect doesn't apply this block to adb installs.

## Privacy

Perch has no accounts, no servers, no analytics, no ads and no crash reporting. Everything it keeps stays on your
phone, and uninstalling deletes all of it. The optional Claude and Google Photos connections talk only to those
services. The full policy is in [PRIVACY.md](PRIVACY.md).

## Contributing

Bug reports, ideas and pull requests are welcome. [CONTRIBUTING.md](CONTRIBUTING.md) explains how to build Perch,
run the tests and send a change.

## Licence

Perch is [MIT licensed](LICENSE). The Oswald and Inter fonts are bundled under the SIL Open Font License, and third-party
components keep their own licences (see [`app/src/main/assets/licenses/`](app/src/main/assets/licenses/)).
Perch is not affiliated with Apple, Google or Anthropic.
