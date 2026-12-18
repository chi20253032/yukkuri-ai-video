#!/bin/bash
# Plays every part at several points of its timeline; reports crashes, ANRs and black or frozen frames.
TAG=$1
APK=MinecraftUltimate/app/build/outputs/apk/release/app-release.apk
PKG=com.mintplay.mcultimate
pip install -q pillow >/dev/null 2>&1 || python3 -m pip install -q --user pillow >/dev/null 2>&1
mkdir -p shots/all
adb install -r -g "$APK"
adb shell settings put secure immersive_mode_confirmations confirmed
adb logcat -c
declare -A LEN; PARTS=""
for m in MinecraftUltimate/app/src/main/assets/native/p*.meta.json; do p=$(basename $m .meta.json); LEN[$p]=$(python3 -c "import json,sys;print(int(json.load(open(sys.argv[1]))['end']))" $m); PARTS="$PARTS $p"; done
check() {  # name: grab two frames 6 s apart; print brightness and change
  adb exec-out screencap -p > shots/all/$1_a.png; sleep 6; adb exec-out screencap -p > shots/all/$1.png
  python3 - shots/all/$1_a.png shots/all/$1.png $1 <<'PY'
import sys
from PIL import Image, ImageChops, ImageStat
a=Image.open(sys.argv[1]).convert('L').resize((320,180)); b=Image.open(sys.argv[2]).convert('L').resize((320,180))
m=ImageStat.Stat(b).mean[0]; d=ImageStat.Stat(ImageChops.difference(a,b)).mean[0]
print('FRAME %s bright=%.1f change=%.2f %s'%(sys.argv[3],m,d,'BLACK' if m<8 else ('FROZEN' if d<0.05 else 'ok')))
PY
  echo "::group::SHOT_$1"; python3 -c "
from PIL import Image;import io,base64,sys
i=Image.open('shots/all/$1.png').convert('RGB');i.thumbnail((960,960));o=io.BytesIO();i.save(o,'JPEG',quality=70);print(base64.b64encode(o.getvalue()).decode())"; echo "::endgroup::"
}
# warm-up launch: the very first start on a fresh emulator can lose focus to system dialogs
adb shell am start -W -n $PKG/.NativeViewerActivity --es part p1 >/dev/null; sleep 30; adb shell input keyevent KEYCODE_BACK; adb shell am force-stop $PKG
for p in $PARTS; do
  L=${LEN[$p]}
  for f in 0 0.25 0.5 0.75 0.97; do
    s=$(python3 -c "print(int($L*$f))")
    adb shell am force-stop $PKG; adb shell am start -W -n $PKG/.NativeViewerActivity --es part $p --ef seek $s >/dev/null
    sleep 40
    if ! adb shell dumpsys activity top | grep -q NativeViewer; then  # retry once
      adb shell am start -W -n $PKG/.NativeViewerActivity --es part $p --ef seek $s >/dev/null; sleep 40; fi
    check ${TAG}_${p}_$s
    adb shell dumpsys activity top | grep -q NativeViewer || echo "LOST ${TAG}_${p}_$s (player not in front)"
  done
done
echo "CRASHES:"; adb logcat -d | grep -E "FATAL EXCEPTION|ANR in com.mintplay" -A25 | head -120
