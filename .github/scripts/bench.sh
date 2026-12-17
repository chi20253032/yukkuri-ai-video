#!/bin/bash
# Performance comparison: WebView build (v1.0.7) vs native build (this commit), same emulator, PART 3.
PKG=com.mintplay.mcultimate
mkdir -p shots/bench
curl -sL -o old.apk https://github.com/chi20253032/yukkuri-ai-video/releases/download/mcultimate-v1.0.7/MinecraftUltimate-v1.0.7.apk
NEW=MinecraftUltimate/app/build/outputs/apk/release/app-release.apk
adb shell settings put secure immersive_mode_confirmations confirmed
tapText() {  # tap the first UI node whose text or content-desc contains $1
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; adb pull /sdcard/ui.xml ui.xml >/dev/null 2>&1
  python3 - "$1" <<'PY'
import sys,re,subprocess
x=open('ui.xml',encoding='utf8').read()
for m in re.finditer(r'<node [^>]*>',x):
  n=m.group(0)
  t=re.search(r' text="([^"]*)"',n).group(1)+re.search(r'content-desc="([^"]*)"',n).group(1)
  if sys.argv[1] in t:
    b=list(map(int,re.findall(r'\d+',re.search(r'bounds="([^"]*)"',n).group(1))))
    subprocess.run(['adb','shell','input','tap',str((b[0]+b[2])//2),str((b[1]+b[3])//2)]); print('tap',sys.argv[1],b); break
else: print('notfound',sys.argv[1])
PY
}
fps() {  # frames presented by the busiest layer over 10 s
  adb shell dumpsys SurfaceFlinger --timestats -clear -enable >/dev/null
  sleep 10
  adb shell dumpsys SurfaceFlinger --timestats -dump > ts.txt; adb shell dumpsys SurfaceFlinger --timestats -disable >/dev/null
  python3 - <<'PY'
import re
t=open('ts.txt').read(); best=('',0,0)
for blk in t.split('layerName = ')[1:]:
  name=blk.split('\n')[0]; tf=re.search(r'totalFrames = (\d+)',blk); df=re.search(r'droppedFrames = (\d+)',blk)
  if tf and int(tf.group(1))>best[1]: best=(name,int(tf.group(1)),int(df.group(1)) if df else 0)
print('FPS %.1f layer=%s frames=%d dropped=%d'%(best[1]/10,best[0][:60],best[1],best[2]))
PY
}
run() {
  TAG=$1; APK=$2
  adb uninstall $PKG >/dev/null 2>&1; adb install -r -g "$APK"; echo "APK_SIZE $TAG $(stat -c %s $APK)"
  adb shell am start -W -n $PKG/.MainActivity; sleep 10
  T0=$(date +%s.%N); tapText "はじめの一歩"; sleep 2
  if [ $TAG = webview ]; then
    for i in $(seq 1 20); do tapText "音声を生成" | grep -q tap && break; sleep 2; done
    T0=$(date +%s.%N)
    for i in $(seq 1 120); do adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; adb pull /sdcard/ui.xml ui.xml >/dev/null 2>&1
      grep -qE '音声を生成|準備|生成中|%' ui.xml || break; sleep 1; done
  else
    for i in $(seq 1 60); do adb shell dumpsys activity top | grep -q NativeViewer && break; sleep 0.5; done
  fi
  echo "OPEN $TAG $(echo "$(date +%s.%N) - $T0" | bc)"
  adb exec-out screencap -p > shots/bench/${TAG}_10s.png; sleep 20
  adb exec-out screencap -p > shots/bench/${TAG}_30s.png
  for k in 1 2 3; do echo "RUN $TAG $k"; fps; done
  echo "CPU $TAG"; adb shell top -b -n 4 -d 3 -o PID,%CPU,RES,ARGS | grep -E "mcultimate|sandboxed" | head -12
  echo "MEM $TAG"; adb shell dumpsys meminfo $PKG | grep -E "TOTAL PSS|TOTAL:|Graphics|Native Heap|Java Heap" | head -6
  adb shell dumpsys meminfo -s | grep -E "K: |sandboxed|mcultimate" | grep -E "mcultimate|sandboxed" | head -6
  adb exec-out screencap -p > shots/bench/${TAG}_end.png
  for f in 10s 30s end; do echo "::group::SHOT_${TAG}_$f"; base64 -w0 shots/bench/${TAG}_$f.png; echo; echo "::endgroup::"; done
}
run webview old.apk
run native $NEW
