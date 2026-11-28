#!/usr/bin/env bash
# Usage: check-apk-permissions.sh FULL_APK LITE_APK
# Play Protect blocks browser installs (in some countries) of apps that declare a notification listener,
# accessibility service or SMS permissions. Lite must declare none of them; the full build declares only the
# notification listener. Both need a PNG launcher icon, which Play Protect and the installer show.
set -euo pipefail
full=$1 lite=$2
aapt2="$(ls -d "$ANDROID_HOME"/build-tools/*/ | sort -V | tail -1)aapt2"
sensitive='BIND_NOTIFICATION_LISTENER_SERVICE|BIND_ACCESSIBILITY_SERVICE|RECEIVE_SMS|READ_SMS'

manifest() { "$aapt2" dump xmltree --file AndroidManifest.xml "$1"; }

if manifest "$lite" | grep -Eq "$sensitive"; then
  echo "::error::$lite declares a permission that makes Play Protect block browser installs"
  manifest "$lite" | grep -E "$sensitive"
  exit 1
fi
if manifest "$full" | grep -E "$sensitive" | grep -vq BIND_NOTIFICATION_LISTENER_SERVICE; then
  echo "::error::$full declares a sensitive permission other than the notification listener"
  exit 1
fi
for apk in "$full" "$lite"; do
  unzip -l "$apk" | grep -Eq 'res/.*\.png' || { echo "::error::$apk has no PNG resources (launcher icon fallback missing)"; exit 1; }
done
echo "Permission and icon checks passed"
