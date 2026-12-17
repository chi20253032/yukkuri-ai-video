#!/bin/bash
# Audio + shrunk-build check: music decodes to the baked length and starts; effects load; BGM collection plays; no crashes.
TAG=$1
APK=MinecraftUltimate/app/build/outputs/apk/release/app-release.apk
PKG=com.mintplay.mcultimate
ls -l $APK
adb install -r -g "$APK"; adb shell settings put secure immersive_mode_confirmations confirmed; adb logcat -c
for p in "p1 140" "p2 600" "p5 400"; do set -- $p
  adb shell am force-stop $PKG; adb shell am start -W -n $PKG/.NativeViewerActivity --es part $1 --ef seek $2 >/dev/null; sleep 50; done
adb shell am force-stop $PKG; adb shell am start -W -n $PKG/.MainActivity --es open bgm; sleep 10
adb shell input keyevent KEYCODE_DPAD_RIGHT; sleep 2; adb shell input keyevent KEYCODE_DPAD_CENTER; sleep 15
adb shell input keyevent KEYCODE_DPAD_RIGHT; sleep 2; adb shell input keyevent KEYCODE_DPAD_CENTER; sleep 15
adb logcat -d | grep -E " MU |SoundPool|FATAL EXCEPTION|AndroidRuntime" | grep -E "decode|music start|bgmset|FATAL|AndroidRuntime|SoundPool.*(error|fail)" | head -80
