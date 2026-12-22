#!/bin/bash
# Quick health check. Run any time notifications seem late.
set -uo pipefail
PKG=me.mehadi.hyperosnotificationfix
GMS_UID=$(adb shell pm list packages -U com.google.android.gms | tr -d '\r' | sed -n 's/^package:com\.google\.android\.gms uid:\([0-9]*\).*/\1/p')

echo "== Build";            adb shell getprop ro.build.version.incremental
echo "== Region";           adb shell getprop ro.miui.region
echo "== Thaw running"; adb shell pidof $PKG || echo "NOT RUNNING (open the app to restart it)"
echo "== Play services on exemption list"
adb shell settings get system MILLET_NO_RESTRICT_APP | grep -oE "com\.google\.android\.gms(,|$)" || echo "MISSING"
echo "== Recent Play services freezes (uid $GMS_UID). Empty is good."
adb shell dumpsys greezer | grep "FZ uid = $GMS_UID " | tail -5
echo "== Google push connection"
adb shell dumpsys activity service com.google.android.gms/.gcm.GcmService \
  | grep -iE "^ *(Connected|Not connected)|Is client connected" | head -3
echo "== Thaw log"
adb logcat -d -s Thaw | tail -5
