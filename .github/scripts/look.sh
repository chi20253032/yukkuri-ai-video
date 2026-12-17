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
play p1 140 p1_trees
play p1 300 p1_house
play p2 600 p2_nether
play p4 1800 p4_day
play p5 400 p5_sea
adb logcat -d | grep -E "FATAL EXCEPTION|shader|link:" -A12 | head -60
