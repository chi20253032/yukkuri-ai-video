#!/bin/bash
# usage: v3.sh <phone|tv> <home|player|photo|portrait|stills|look|soak|update> [args]
TAG=$1; MODE=$2; shift 2
PKG=com.mintplay.mcultimate; NV=$PKG/.NativeViewerActivity; mkdir -p shots
if [ $MODE != update ]; then adb install -r -g apk/app-release.apk; fi
adb shell settings put secure immersive_mode_confirmations confirmed; adb shell settings put global hide_error_dialogs 1; adb logcat -G 16M; adb logcat -c
jpg() { python3 -c "
from PIL import Image;import base64,io,sys
i=Image.open(sys.argv[1]).convert('RGB');i.thumbnail((int(sys.argv[2]),)*2);o=io.BytesIO();i.save(o,'JPEG',quality=int(sys.argv[3]));print(base64.b64encode(o.getvalue()).decode())" "$@"; }
shot() { sleep ${2:-3}; adb exec-out screencap -p > shots/$1.png; echo "::group::SHOT_${TAG}_$1"; jpg shots/$1.png 1280 82; echo "::endgroup::"; }
key() { for k in "$@"; do adb shell input keyevent KEYCODE_$k; sleep 1.2; done; }
ready() { for i in $(seq 1 ${1:-90}); do adb logcat -d -s MU | grep -q "seek done" && return; sleep 2; done; echo "NOT READY"; }   # the jump has finished
start() { adb shell am force-stop $PKG; adb logcat -c; adb shell am start -W -n $NV --es part $1 "${@:2}" >/dev/null; ready; [ -n "$LAND" ] && rot 1; sleep 3; }
rot() { adb shell settings put system accelerometer_rotation 0; adb shell settings put system user_rotation $1; sleep 4; }
SZ=$(adb shell wm size | tail -1 | awk '{print $3}'); W=${SZ%x*}; H=${SZ#*x}; [ $W -lt $H ] && { T=$W; W=$H; H=$T; }
DEN=$(adb shell wm density | tail -1 | awk '{print $3}'); dp() { echo $(( $1 * DEN / 160 )); }
errs() { adb logcat -d | grep -vE "SHOT" | grep -E "FATAL EXCEPTION|link:|shader|MU +: (photo|err)" -A14 | cut -c1-300 | head -50; echo "LOG:"; adb logcat -d -s MU | cut -c1-220 | grep -E "seek done|SOAK|trim|shot|photo" | tail -40; }
[ $MODE = covers ] && { MODE=stills; PX=1280; }
case $MODE in
  stills)  # preview pictures for the highlights, taken by the app itself: args "part:t,t,t"
    for a in "$@"; do p=${a%%:*}; adb shell am force-stop $PKG; adb shell am start -W -n $NV --es part $p --es shots "${a#*:}" >/dev/null
      D=/sdcard/Android/data/$PKG/files/shots; for i in $(seq 1 240); do adb shell ls $D/$p.done >/dev/null 2>&1 && break; sleep 4; done
      for f in $(adb shell ls $D | tr -d '\r' | grep "^${p}_"); do adb pull $D/$f shots/$f >/dev/null; echo "::group::SHOT_$f"; jpg shots/$f ${PX:-640} 90; echo "::endgroup::"; done; done ;;
  ab) # same frame with no / each / all effects: args part:t ...
    for a in "$@"; do p=${a%%:*}; t=${a#*:}; for x in - r s a rsa; do adb shell am force-stop $PKG; adb shell rm -rf /sdcard/Android/data/$PKG/files/shots; adb shell am start -W -n $NV --es part $p --es shots $t --ei q 1 --es fx "$x" >/dev/null
      D=/sdcard/Android/data/$PKG/files/shots; for i in $(seq 1 100); do adb shell ls $D/$p.done >/dev/null 2>&1 && break; sleep 2; done
      adb pull $D/${p}_$t.png shots/ab.png >/dev/null; echo "::group::SHOT_ab_${p}_${t}_$x"; jpg shots/ab.png 1280 92; echo "::endgroup::"; done; done ;;
  home)
    [ $TAG = phone ] && rot 0
    adb shell am start -W -n $PKG/.MainActivity >/dev/null; shot home1 12
    if [ $TAG = tv ]; then key DPAD_DOWN DPAD_DOWN DPAD_DOWN; shot home2; key DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_RIGHT DPAD_CENTER DPAD_DOWN DPAD_RIGHT; shot home3; key DPAD_DOWN; shot home4
    else adb shell input swipe 500 1800 500 500 400; shot home2; adb shell input swipe 500 1800 500 500 400; shot home3; adb shell input swipe 500 1800 500 500 400; shot home4; fi
    adb shell am force-stop $PKG; adb shell am start -W -n $PKG/.MainActivity --es open records >/dev/null; shot records 8
    adb shell am force-stop $PKG; adb shell am start -W -n $PKG/.MainActivity --es open bgm >/dev/null; shot bgm 8 ;;
  player)  # controls, settings, resume prompt, continue card, end prompt, long rewind
    [ $TAG = phone ] && LAND=1
    start p6 --ef seek 5900; shot play; adb shell input tap $((W/2)) $((H/3)); shot bar 1
    key MEDIA_PAUSE; key DPAD_UP; shot chapters; key BACK; key DPAD_RIGHT DPAD_CENTER; shot settings; for i in $(seq 15); do adb shell input keyevent KEYCODE_DPAD_DOWN; done; shot settings_end; key BACK
    adb logcat -c; key 1; ready; shot rewind 2; adb logcat -c; key 9; sleep .5; shot seeking 0; ready
    key HOME; sleep 2; adb shell am force-stop $PKG; adb shell am start -W -n $PKG/.MainActivity >/dev/null; shot continue 8
    adb logcat -c; adb shell am start -W -n $NV --es part p6 >/dev/null; ready; shot resume 5
    start p1 --ef seek 1190; shot end 20 ;;
  photo)
    [ $TAG = phone ] && LAND=1
    start p4 --ef seek 1180
    if [ $TAG = phone ]; then adb shell input tap $((W/2)) $((H/3)); sleep .6; adb shell input tap $((W-$(dp 82))) $(dp 32); shot free1 2; adb shell input swipe $((W/3)) $((H/2)) $((W*2/3)) $((H/3)) 600; shot free2 2
      adb shell input tap $((W/2)) $((H/3)); sleep .6; adb shell input tap $((W-$(dp 34))) $(dp 32); shot photo1 3; adb shell input swipe $((W*2/3)) $((H/2)) $((W/3)) $((H/2)) 600
      adb shell input tap $((W/2-$(dp 90))) $((H-$(dp 44))); adb shell input tap $((W/2-$(dp 90))) $((H-$(dp 44))); adb shell input tap $((W/2-$(dp 90))) $((H-$(dp 44))); shot photo2; adb shell input tap $((W/2)) $((H-$(dp 44))); shot saved 2
    else adb shell input keyevent KEYCODE_DPAD_DOWN KEYCODE_DPAD_UP KEYCODE_DPAD_UP KEYCODE_DPAD_RIGHT KEYCODE_DPAD_RIGHT KEYCODE_DPAD_CENTER; shot photo1; key DPAD_LEFT DPAD_LEFT DPAD_UP; shot photo2; key DPAD_CENTER; shot saved 2; fi
    for i in $(seq 40); do adb logcat -d -s MU | grep -q 'photo saved' && break; sleep 3; done; shot saved2 0; adb shell ls -l /sdcard/Pictures/MinecraftUltimate; for f in $(adb shell ls /sdcard/Pictures/MinecraftUltimate | tr -d '\r'); do adb pull /sdcard/Pictures/MinecraftUltimate/$f shots/photo_out.png; echo "::group::SHOT_photo_out"; jpg shots/photo_out.png 1280 85; echo "::endgroup::"; done ;;
  portrait)
    rot 0; start p5 --ef seek 1620; shot pt_play; adb shell input tap $((H/2)) $(( $(dp 24) + H*9/32 )); shot pt_bar 1; rot 1; shot pt_land 6; rot 0; shot pt_back 6 ;;
  look) [ $TAG = phone ] && LAND=1; for q in "$@"; do start ${q%%:*} --ef seek ${q#*:}; shot look_${q%%:*}_${q#*:} 4; done ;;
  fps) # frames per second, old release against this build with effects on/off, same scene; args part seek
    curl -sL -o old.apk https://github.com/chi20253032/yukkuri-ai-video/releases/download/mcultimate-v2.0.8/MinecraftUltimate-v2.0.8.apk
    m() { adb shell dumpsys SurfaceFlinger --timestats -clear -enable >/dev/null; sleep 25; adb shell dumpsys SurfaceFlinger --timestats -dump > ts.txt; python3 -c "
import re,sys
b=max(((int(m.group(1)),x.split(chr(10))[0]) for x in open('ts.txt').read().split('layerName = ')[1:] for m in [re.search(r'totalFrames = (\d+)',x)] if m and 'SurfaceView' in x.split(chr(10))[0]),default=(0,''))
print('FPS',sys.argv[1],b[0]/25,b[1][:50])" "$1"; }
    adb shell wm size 360x640; adb shell wm density 160   # small screen: the emulator draws on the CPU, so only then enough frames for a comparison
    for x in "all 1 rsa" "none 1 -" "reflect 1 r" "rays 1 s" "ao 1 a" "saver 2 -" "none2 1 -" "all2 1 rsa"; do set -- $1 $2 $x; start $1 --ef seek $2 --ei q $4 --es fx "$5"; rot 1; sleep 3; m $3; done
    adb shell dumpsys window displays | grep -m1 cur= ;;
  boss) # part, seek just before, "in" or "down": waits for the moment, then a burst of pictures
    start $1 --ef seek $2; for i in $(seq 1 400); do adb logcat -d -s MU | grep -q "boss $3" && break; sleep .5; done; adb logcat -d -s MU | grep boss
    for k in 1 2 3; do shot boss_$1_$3$k 0.2; done ;;
  top) # who uses the CPU while a part plays
    start $1 --ef seek $2; sleep 40; for k in 1 2; do adb shell top -H -b -n 1 -m 22 -d 5 -o PID,TID,%CPU,CMD,NAME | tail -23; echo; adb shell top -b -n 1 -m 10 | tail -11; sleep 8; done
    adb logcat -d -s MU | grep frame | tail; adb shell uptime ;;
  soak) # fast playback for a long stretch: part rate minutes
    start $1 --ef seek 0 --ef rate $2; for i in $(seq 1 $(($3*2))); do sleep 30; adb logcat -d -s MU | grep -q 'SOAK t=71[0-9][0-9]\|SOAK t=7200' && break; adb shell pidof $PKG >/dev/null || { echo "PROCESS GONE"; break; }; done; shot soak_end 1
    adb shell dumpsys meminfo $PKG | grep -E "TOTAL PSS|Graphics|Native Heap|Java Heap" | head ;;
  update)  # install the last public release, make progress, update in place, progress must survive
    curl -sL -o old.apk https://github.com/chi20253032/yukkuri-ai-video/releases/download/mcultimate-v2.0.8/MinecraftUltimate-v2.0.8.apk
    rot 0; adb install -g old.apk; adb shell am start -W -n $NV --es part p2 --ef seek 400 >/dev/null; sleep 60; key HOME; sleep 3; adb shell am force-stop $PKG
    adb install -r apk/app-release.apk; adb shell dumpsys package $PKG | grep -E "versionName|versionCode"; adb shell am start -W -n $PKG/.MainActivity >/dev/null; shot updated 10 ;;
esac
errs; true
