#!/bin/bash
# Drives the app on the emulator: library -> episode 1 -> load, with screenshots + layout info in the job log.
set -x
APK=MinecraftUltimate/app/build/outputs/apk/release/app-release.apk
adb install -r -g "$APK"
adb shell settings put global hide_error_dialogs 1
adb shell settings put secure immersive_mode_confirmations confirmed
adb shell am start -W -n com.mintplay.mcultimate/.MainActivity
sleep 8
shot(){ adb exec-out screencap -p > "shots/$1.png"; echo "::group::SHOT_$1"; base64 -w0 "shots/$1.png"; echo; echo "::endgroup::"; }
tap_text(){ # tap the centre of the first node whose text matches $1
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null; adb pull /sdcard/ui.xml ui.xml >/dev/null
  b=$(python3 -c "import re,sys;s=open('ui.xml',encoding='utf-8').read();m=re.search(r'text=\"'+sys.argv[1]+r'\"[^>]*?bounds=\"\[(\d+),(\d+)\]\[(\d+),(\d+)\]\"',s);print('' if not m else ' '.join(str((int(m.group(i))+int(m.group(i+2)))//2) for i in (1,2)))" "$1")
  echo "tap $1 at [$b]"; [ -n "$b" ] && adb shell input tap $b || { echo "fallback tap $2"; adb shell input tap $2; }; }
mkdir -p shots
adb shell wm size; adb shell dumpsys window | grep -E "mCurrentFocus|InsetsSource|mStableInsets|mUnrestricted" | head -20
shot 1-library
tap_text "再生" "2240 880"; sleep 8; shot 2-gate
tap_text "音声を生成して再生" "1200 600"; sleep 45; shot 3-after-load
adb shell input tap 1200 540; sleep 3; shot 4-controls
adb shell dumpsys window windows | grep -E "Window #|mFrame=|mHasSurface|ParentFrame" | head -30
adb logcat -d | grep -iE "chromium|mcultimate|AndroidRuntime" | tail -60
