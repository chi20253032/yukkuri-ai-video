#!/bin/bash
# Imports a new episode from the Web build into the native app in one go.
# usage (from MinecraftUltimate/):  tools/bake/import_part.sh 7 /path/to/dist [/path/to/three.min.js]
#   dist must hold pN.html (and bgm.html if the jukebox changed).
# Afterwards: add the Part class (engine/PartN.kt), the Catalog entry and makeSim/TraceTest cases,
# then compare traces:  ./gradlew -q testReleaseUnitTest -Dpart=pN -Dstep=5 -Dout=native.json  vs  build/pN.trace.json
set -e
N=$1; D=$2; P=p$N; A=app/src/main/assets/native; W=tools/web; O=build/import_$P
[ -n "$N" ] && [ -f "$D/$P.html" ] || { echo "usage: $0 N dist_dir [three.min.js]"; exit 1; }
export THREE_JS=${3:-${THREE_JS:-$W/three.min.js}}
mkdir -p $O; cp "$D/$P.html" $W/; [ -f "$D/bgm.html" ] && cp "$D/bgm.html" $W/
B="node tools/bake"
echo "[1/7] world";   $B/world.js $W/$P.html $A/$P.muw
echo "[2/7] gen";     $B/gen.js   $W/$P.html $P $A
echo "[3/7] ui";      $B/ui.js    $W/$P.html $A/$P.ui.json
echo "[4/7] meta";    $B/m1.js    $W/$P.html $P $A $O/ref
[ -f $A/$P.m1views.json ] || cp $A/p$((N-1)).m1views.json $A/$P.m1views.json
echo "[5/7] atlas";   $B/atlas.js $W/$P.html $O/atlas.png
echo "    -> check $O/atlas.png against $A/atlas.png (new block tiles)"
echo "[6/7] audio";   $B/audio.js $W/$P.html $A/audio ""
[ -f $W/bgm.html ] && $B/bgmset.js $W/bgm.html $A/bgmset
tools/bake/encode-audio.sh
echo "[7/7] trace";   $B/trace.js $W/$P.html build/$P.trace.json
echo "done: assets in $A, reference trace build/$P.trace.json"
