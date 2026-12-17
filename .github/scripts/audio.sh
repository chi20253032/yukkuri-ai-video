#!/bin/bash
# Audio + shrunk-build check: music decodes to the baked length and starts; effects load; BGM collection plays; no crashes.
TAG=$1
APK=MinecraftUltimate/app/build/outputs/apk/release/app-release.apk
PKG=com.mintplay.mcultimate
ls -l $APK
adb install -r -g "$APK"; adb shell settings put secure immersive_mode_confirmations confirmed; adb logcat -c
for p in "p1 140" "p2 600" "p5 400"; do set -- $p
  adb shell am force-stop $PKG; adb shell am start -W -n $PKG/.NativeViewerActivity --es part $1 --ef seek $2 >/dev/null; sleep 50; done
adb shell am force-stop $PKG; adb shell am start -W -n $PKG/.MainActivity; sleep 8
tapText() { adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; adb pull /sdcard/ui.xml ui.xml >/dev/null 2>&1
  B=$(python3 -c "
import re,sys
x=open('ui.xml',encoding='utf8').read()
for n in re.findall(r'<node [^>]*>',x):
  if sys.argv[1] in n:
    b=list(map(int,re.findall(r'\d+',re.search(r'bounds=\"([^\"]*)\"',n).group(1))));print((b[0]+b[2])//2,(b[1]+b[3])//2);break" "$1"); echo "tap $1 -> $B"; [ -n "$B" ] && adb shell input tap $B; }
for i in 1 2 3; do tapText 聴く; sleep 6; adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; adb pull /sdcard/ui.xml ui.xml >/dev/null 2>&1; grep -q 聴く ui.xml || break; adb shell input swipe 500 900 500 300 300; sleep 2; done
sleep 4; tapText 再生; sleep 15
adb logcat -d | grep -E " MU |SoundPool|FATAL EXCEPTION|AndroidRuntime" | grep -E "decode|music start|bgmset|FATAL|AndroidRuntime|SoundPool.*(error|fail)" | head -80
