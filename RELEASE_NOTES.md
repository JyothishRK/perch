Perch is an Android desk display: a big clock, timers and alarms, what's playing, a photo frame and Claude usage, readable from across the room. Android 10 or newer.

## Install

1. Download `perch-<version>.apk` below and open it on your phone (allow installs from your browser or file manager).
2. **If you used an earlier test build of Perch, uninstall it first.** This release is signed with a new key, so Android won't update over the old build, and uninstalling removes its alarms, Claude sign-in code and downloaded photos.
3. Open Perch and follow the short setup. For alarms you can rely on, allow notifications and, on Xiaomi/Oppo/realme/Vivo phones, auto-launch and unrestricted battery (Settings > Setup checklist in Perch shows what's missing).
4. Music controls: on Android 13+, a sideloaded app first needs App info > ⋮ > Allow restricted settings before you can grant notification access.

## Check the download

- SHA-256 of the APK: in `perch-<version>.apk.sha256` below (`shasum -a 256 perch-<version>.apk`).
- Signing certificate SHA-256: `4e0e9ae318b93f2aea15d523d395a97bb44982c87853ed51cbfea46094fc6ae9`
  (`apksigner verify --print-certs perch-<version>.apk`).

## What's new in 3.0

- Setup checklist on first launch, a gesture hint, and "What's new" after updates.
- Settings regrouped (Display, Pages, Alarms & reliability, Music, Photos, Claude, About & privacy), 12/24-hour choice, show or hide pages, return to the clock after idle.
- Safer alarms: test sound in the editor, a warning when an alarm would be silent, a "Missed alarm" notice if a ring is interrupted, and many reliability fixes.
- Downloaded Google Photos copies are encrypted on the phone.
- Plain error messages, larger touch targets, TalkBack fixes, haptics.

Perch is not affiliated with Apple, Google or Anthropic. MIT licence.
