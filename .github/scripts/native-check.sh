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
for PT in p5; do
  adb shell rm -rf $DIR
  adb shell am start -W -n $PKG/.NativeViewerActivity --es part $PT --ez trace true
  for i in $(seq 1 150); do adb shell ls $DIR/done >/dev/null 2>&1 && break; sleep 2; done
  set +x; echo "::group::TRACE_$PT"; adb shell cat $DIR/trace.json; echo; echo "::endgroup::"; set -x
done
adb logcat -d | grep -E "AndroidRuntime|FATAL" -A12 | tail -30
for PT_T in p4:300 p4:1500 p5:400 p5:1600 p5:2800 p5:3300; do
  PT=${PT_T%%:*}; T=${PT_T##*:}
  adb shell am force-stop $PKG; adb shell rm -rf $DIR
  adb shell am start -W -n $PKG/.NativeViewerActivity --es part $PT --ef seek $T --ez snap true
  for i in $(seq 1 60); do adb shell ls $DIR/done >/dev/null 2>&1 && break; sleep 2; done
  adb pull $DIR/live.png shots/native/snap_${PT}_$T.png || true
  adb exec-out screencap -p > shots/native/live_${PT}_$T.png
  set +x; for K in snap live; do echo "::group::SHOT_native_${K}_${PT}_$T"; base64 -w0 shots/native/${K}_${PT}_$T.png; echo; echo "::endgroup::"; done; set -x
  adb logcat -d | grep -E " MU |AndroidRuntime" | tail -12; adb logcat -c
done
adb logcat -d | grep -E "AndroidRuntime|FATAL" -A20 | tail -40
