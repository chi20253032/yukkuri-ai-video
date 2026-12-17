#!/bin/bash
# Player UI check: drives the native player with taps and remote keys and prints screenshots (base64) into the log.
# usage: ui-check.sh <tag>
TAG=$1
APK=MinecraftUltimate/app/build/outputs/apk/release/app-release.apk
PKG=com.mintplay.mcultimate
mkdir -p shots/ui
adb install -r -g "$APK"
adb shell settings put secure immersive_mode_confirmations confirmed
shot() { sleep ${2:-6}; adb exec-out screencap -p > shots/ui/${TAG}_$1.png; echo "::group::SHOT_${TAG}_$1"; base64 -w0 shots/ui/${TAG}_$1.png; echo; echo "::endgroup::"; }
key() { adb shell input keyevent $1; sleep ${KS:-3}; }
[ "$TAG" = phone ] && KS=8
start() { adb shell am force-stop $PKG; adb shell am start -W -n $PKG/.NativeViewerActivity --es part $1 ${2:+--ef seek $2}; sleep 25; }
SZ=$(adb shell wm size | tail -1 | awk '{print $3}'); W=${SZ%x*}; H=${SZ#*x}; [ $W -lt $H ] && { T=$W; W=$H; H=$T; }
adb shell am start -W -n $PKG/.MainActivity; sleep 8; shot library 2
# bar after a tap, then paused
start p5 1600
adb shell input tap $((W/2)) $((H/5)); shot bar 4
key KEYCODE_MEDIA_PAUSE; shot paused 6
key KEYCODE_DPAD_UP; shot chapters 6
key KEYCODE_DPAD_DOWN; key KEYCODE_DPAD_DOWN; shot chapters_focus 4
key KEYCODE_BACK; shot focus_row 4
# bookmark: chapters button -> left is the flag button; add one, then open the chapter list (bookmark listed under the chapters)
key KEYCODE_DPAD_LEFT; key KEYCODE_DPAD_CENTER; shot bookmark_added 1
key KEYCODE_DPAD_RIGHT; key KEYCODE_DPAD_CENTER; shot bookmark_list 5
key KEYCODE_BACK
key KEYCODE_DPAD_RIGHT; key KEYCODE_DPAD_CENTER; shot settings 6
key KEYCODE_DPAD_DOWN; key KEYCODE_DPAD_CENTER; shot settings_toggle 4
# resume prompt: leave with HOME (saves the position) and open again without seek
key KEYCODE_HOME; sleep 3; adb shell am force-stop $PKG; adb shell am start -W -n $PKG/.NativeViewerActivity --es part p5; sleep 30; shot resume 2
key KEYCODE_DPAD_RIGHT; shot resume_focus 3
# end prompt
start p1 1199; shot end 30
key KEYCODE_DPAD_LEFT; shot end_focus 3
# library emoji check, BGM screen
adb shell am force-stop $PKG; adb shell am start -W -n $PKG/.MainActivity; sleep 8
for i in $(seq 1 8); do adb shell input keyevent KEYCODE_DPAD_DOWN; sleep .5; done; key KEYCODE_DPAD_CENTER; shot bgm 6
adb logcat -d | grep -E "AndroidRuntime|FATAL" -A20 | tail -40
