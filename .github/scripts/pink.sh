#!/bin/bash
# Is the ocean monument tinted pink, or was that the hurt flash? Six shots 5 s apart, mean colour of each.
TAG=$1
APK=MinecraftUltimate/app/build/outputs/apk/release/app-release.apk
PKG=com.mintplay.mcultimate
pip install -q pillow >/dev/null 2>&1
mkdir -p shots/pk; adb install -r -g "$APK"; adb shell settings put secure immersive_mode_confirmations confirmed
adb shell am start -W -n $PKG/.NativeViewerActivity --es part p5 --ef seek 400 >/dev/null; sleep 40
for i in 1 2 3 4 5 6; do adb exec-out screencap -p > shots/pk/s$i.png
  python3 -c "
from PIL import Image,ImageStat;import io,base64
i=Image.open('shots/pk/s$i.png').convert('RGB');w,h=i.size;m=ImageStat.Stat(i.crop((w//4,h//4,3*w//4,3*h//4))).mean
print('MEAN s$i R=%.0f G=%.0f B=%.0f %s'%(m[0],m[1],m[2],'PINK' if m[0]>m[1]+15 else 'normal'))
i.thumbnail((640,640));o=io.BytesIO();i.save(o,'JPEG',quality=70);print('##[group]SHOT_pk_s$i');print(base64.b64encode(o.getvalue()).decode())"
  sleep 5; done
