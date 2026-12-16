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
cdp(){ adb shell cat /proc/net/unix | grep -a devtools; pid=$(adb shell pidof com.mintplay.mcultimate | tr -d '\r'); adb forward tcp:9222 localabstract:webview_devtools_remote_$pid >/dev/null; node .github/scripts/cdp.js "$1" "${2:-0}"; }
PROBE='JSON.stringify({cls:document.documentElement.className,css:!!document.getElementById("native-css"),vw:innerWidth,vh:innerHeight,dpr:devicePixelRatio,ua:navigator.userAgent,rects:["player","stage","gl","gate"].map(function(i){var e=document.getElementById(i);if(!e)return i+":none";var r=e.getBoundingClientRect();return i+":"+[r.x,r.y,r.width,r.height].map(Math.round)+":"+getComputedStyle(e).display+(e.hidden?":hidden":"")}),bar:(function(){var b=document.querySelector(".bar");return b?getComputedStyle(b).display:"none"})(),gl:(function(){var c=document.getElementById("gl");return c?c.width+"x"+c.height:""})(),nogl:(function(){var n=document.getElementById("nogl");return n?!n.hidden:null})(),gstat:(document.getElementById("gstat")||{}).textContent,load:(function(){var l=document.getElementById("load");return l?l.disabled+":"+l.textContent:""})(),mc:!!window.__mc})'
adb shell wm size; adb shell dumpsys window | grep -E "mCurrentFocus|InsetsSource|mStableInsets|mUnrestricted" | head -20
shot 1-library
tap_text "再生" "2240 880"; sleep 8; shot 2-gate; cdp "$PROBE"
tap_text "音声を生成して再生" "1200 600"; sleep 3; cdp "$PROBE" 40; shot 3-after-load; cdp "$PROBE"
adb shell input tap 1200 540; sleep 3; shot 4-controls; cdp "$PROBE"
adb shell dumpsys window windows | grep -E "Window #|mFrame=|mHasSurface|ParentFrame" | head -30
adb logcat -d | grep -iE "chromium|mcultimate|AndroidRuntime" | tail -60
# resume: play past 20 s, go back to the library, reopen the episode
cdp "window.__muSeek&&window.__muSeek(60);1"; sleep 8; cdp "JSON.stringify({t:window.__mc.t,saved:localStorage.getItem(\"mu-pos-part1\")})"
adb shell input keyevent KEYCODE_BACK; sleep 1; adb shell input keyevent KEYCODE_BACK; sleep 1; adb shell input keyevent KEYCODE_BACK; sleep 2; adb shell am start -W -n com.mintplay.mcultimate/.MainActivity; sleep 8
shot 5-library-again
tap_text "再生" "2240 880"; sleep 4; shot 6a-gate-early; sleep 25; shot 6-resume-gate
tap_text "続きから再生[^\"]*" "1200 588"; sleep 40; shot 7-resumed; cdp "JSON.stringify({t:window.__mc&&window.__mc.t})"
