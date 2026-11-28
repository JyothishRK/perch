# Perch privacy policy

Last updated: 28 November 2026

Perch is a desk-display app for Android (clock, timers and alarms, now playing, photo frame and Claude usage).
It has no accounts, no servers, no analytics, no ads and no crash reporting service. Everything it keeps stays on
your phone, and uninstalling Perch deletes all of it.

## What Perch stores on your phone

- Your alarms, timer and settings.
- A small diagnostic log (no secrets, URLs are shortened to their host), which you can view, share or clear in
  Settings > Logs. It never leaves the phone unless you share it yourself.
- If you connect Claude: your Claude sign-in code, encrypted with a key held in the Android Keystore.
- If you use Google Photos: copies of the photos you pick, encrypted on the phone, plus their dates and file names.
- If you use a local folder: only Perch's permission to read the folder you choose.

## What Perch sends, and to whom

- **Claude (optional):** your sign-in code is sent only to claude.ai, to read your usage. Perch is not affiliated
  with Anthropic.
- **Google Photos (optional):** Perch signs in with Google to open the Google Photos picker and download the photos
  you pick. It asks only for the read-only Photos Picker scope, never uploads, shares, edits or deletes photos, and
  uses them only to show them on this phone. Perch's use and transfer of information received from Google APIs
  adheres to the [Google API Services User Data Policy](https://developers.google.com/terms/api-services-user-data-policy),
  including the Limited Use requirements.
- **Music:** notification access lets Perch read the active media session (title, artist, artwork, playback) to
  show and control it. Perch ignores the content of notifications and stores none of it.

Nothing is sold or shared with anyone else.

## Your choices

- Remove downloaded photos: Settings > Photos > Remove all downloaded photos (or remove one from the photo frame).
- Disconnect Claude: Settings > Claude > Disconnect.
- Revoke Google access: <https://myaccount.google.com/permissions>.
- Revoke notification access: Android Settings > Notifications > Device & app notifications.
- Delete everything: uninstall Perch.

## Contact

Questions: open an issue at <https://github.com/JyothishRK/perch/issues>.
