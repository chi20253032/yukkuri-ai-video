#!/bin/bash
# Native renderer check: renders the baked check views with NativeViewerActivity (bake mode) and prints
# them into the job log as base64, then screenshots the live native viewer.
set -x
APK=MinecraftUltimate/app/build/outputs/apk/release/app-release.apk
PKG=com.mintplay.mcultimate
mkdir -p shots/native
adb install -r -g "$APK"
adb shell settings put global hide_error_dialogs 1
adb shell settings put secure immersive_mode_confirmations confirmed
DIR=/sdcard/Android/data/$PKG/files/m1
adb shell rm -rf $DIR
adb logcat -c
adb shell am start -W -n $PKG/.NativeViewerActivity --ez bake true --es part p1
for i in $(seq 1 90); do adb shell ls $DIR/done >/dev/null 2>&1 && break; sleep 2; done
adb shell ls -la $DIR
adb pull $DIR shots/native/ || true
set +x; for f in shots/native/m1/*.png; do n=$(basename $f .png); echo "::group::SHOT_native_$n"; base64 -w0 "$f"; echo; echo "::endgroup::"; done
set -x; adb logcat -d | grep -E "MU-M1|AndroidRuntime|mcultimate|GLSurface|shader|link" | tail -80
adb shell am start -W -n $PKG/.NativeViewerActivity --es part p1
sleep 10
adb exec-out screencap -p > shots/native/live.png
echo "::group::SHOT_native_live"; base64 -w0 shots/native/live.png; echo; echo "::endgroup::"
adb logcat -d | grep -E "AndroidRuntime|FATAL" -A20 | tail -40
