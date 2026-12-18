#!/bin/bash
# One command for a new Web part: bake assets, write the report, register the part, create the Kotlin skeleton,
# then (once PartN.kt is ported) build and compare traces.
# usage (from MinecraftUltimate/):  tools/port/port.sh N SRC_DIR [OLD_SRC_DIR]
#   SRC_DIR is the unpacked Web source (engine/, parts/pN/, dist/pN.html).   Re-run any time; every step is idempotent.
set -e
N=$1; SRC=$2; OLD=$3; P=p$N
[ -f "$SRC/parts/$P/page.json" ] || { echo "usage: $0 N SRC_DIR [OLD_SRC_DIR]"; exit 1; }
tools/bake/import_part.sh $N "$SRC/dist"
python3 tools/port/analyze.py $N "$SRC" $OLD
python3 tools/port/register.py $N "$SRC"
python3 tools/port/skeleton.py $N "$SRC"
if grep -q 'TODO("port' app/src/main/java/com/mintplay/mcultimate/engine/Part$N.kt; then
  echo; echo "次: build/port_$P/REPORT.md を見ながら Part$N.kt の TODO を埋めて、もう一度 $0 を実行"; exit 0; fi
./gradlew -q assembleRelease
./gradlew -q testReleaseUnitTest --rerun-tasks -Dpart=$P -Dstep=5 -Dout=$PWD/build/$P.native.json
python3 tools/port/trace_cmp.py build/$P.trace.json build/$P.native.json && echo "一致: Web 版と同じ動き"
