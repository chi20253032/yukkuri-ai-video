#!/bin/bash
# Visual check: a few daytime / lamp / lava scenes at full size, plus the same scene with quality "battery saver" for comparison.
TAG=$1
APK=MinecraftUltimate/app/build/outputs/apk/release/app-release.apk
PKG=com.mintplay.mcultimate
pip install -q pillow >/dev/null 2>&1
mkdir -p shots/look
adb install -r -g "$APK"
adb shell settings put secure immersive_mode_confirmations confirmed
shot() { adb exec-out screencap -p > shots/look/$1.png; echo "::group::SHOT_${TAG}_$1"; python3 -c "
from PIL import Image;import io,base64
i=Image.open('shots/look/$1.png').convert('RGB');i.thumbnail((1280,1280));o=io.BytesIO();i.save(o,'JPEG',quality=85);print(base64.b64encode(o.getvalue()).decode())"; echo "::endgroup::"; }
play() { adb shell am force-stop $PKG; adb shell am start -W -n $PKG/.NativeViewerActivity --es part $1 --ef seek $2 >/dev/null; sleep 45; shot $3; }
play p1 300 p1_plants
play p1 820 p1_rain
play p1 1100 p1_thunder
play p4 2750 p4_storm
play p5 1900 p5_rain
adb logcat -d | grep -E "FATAL EXCEPTION|shader|link:" -A12 | head -60
