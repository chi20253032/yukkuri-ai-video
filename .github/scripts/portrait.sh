#!/bin/bash
# Portrait check (phone): library, BGM and the player in portrait, then rotate to landscape while playing.
TAG=$1
APK=MinecraftUltimate/app/build/outputs/apk/release/app-release.apk
PKG=com.mintplay.mcultimate
pip install -q pillow >/dev/null 2>&1 || python3 -m pip install -q --user pillow >/dev/null 2>&1
mkdir -p shots/pt
adb install -r -g "$APK"
adb shell settings put secure immersive_mode_confirmations confirmed
rot() { adb shell settings put system accelerometer_rotation 0; adb shell settings put system user_rotation $1; }
shot() { sleep ${2:-6}; adb exec-out screencap -p > shots/pt/$1.png; echo "::group::SHOT_${TAG}_$1"; python3 -c "
from PIL import Image;import io,base64
i=Image.open('shots/pt/$1.png').convert('RGB');i.thumbnail((960,960));o=io.BytesIO();i.save(o,'JPEG',quality=75);print(base64.b64encode(o.getvalue()).decode())"; echo "::endgroup::"; }
rot 0
adb shell am start -W -n $PKG/.MainActivity; shot p_library 10
adb shell input swipe 500 1800 500 400 400; shot p_library2 4
adb shell am start -W -n $PKG/.NativeViewerActivity --es part p1 --ef seek 300; shot p_player 40
SZ=$(adb shell wm size | tail -1 | awk '{print $3}'); W=${SZ%x*}; H=${SZ#*x}
adb shell input tap $((W/2)) $((W*9/32+100)); shot p_bar 4
rot 1; shot l_player 25
rot 0; shot p_back 25
adb shell am force-stop $PKG; adb shell am start -W -n $PKG/.MainActivity; sleep 8
adb shell input swipe 500 1800 500 200 300; sleep 2; adb shell input swipe 500 1800 500 200 300; sleep 3
adb shell uiautomator dump /sdcard/ui.xml >/dev/null; adb pull /sdcard/ui.xml ui.xml >/dev/null
B=$(python3 -c "
import re
x=open('ui.xml',encoding='utf8').read()
for n in re.findall(r'<node [^>]*>',x):
  if '聴く' in n:
    b=list(map(int,re.findall(r'\d+',re.search(r'bounds=\"([^\"]*)\"',n).group(1))));print((b[0]+b[2])//2,(b[1]+b[3])//2);break")
adb shell input tap $B; shot p_bgm 6
adb logcat -d | grep -E "FATAL EXCEPTION" -A25 | head -60
