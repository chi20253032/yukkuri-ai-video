#!/bin/bash
# Runs the simulation checks of every part side by side (compile once, then plain JVMs instead of one Gradle run per part).
#   trace  = the part plays to its end and yields a trace   rewind = restored moments continue exactly like the original run
# usage: tools/check-all.sh [outdir] [parallel=3] [every=20]    exit code 1 if any part fails
cd "$(dirname "$0")/.."; OUT=$(realpath -m "${1:-build/checks}"); N=${2:-3}; EVERY=${3:-20}; mkdir -p "$OUT"
INIT=$(mktemp --suffix=.gradle)
echo 'allprojects { afterEvaluate { if (it.name=="app") it.tasks.register("printCp") { doLast { println "CP=" + it.project.tasks.getByName("testReleaseUnitTest").classpath.asPath } } } }' > "$INIT"
CP=$(./gradlew -q --build-cache -I "$INIT" compileReleaseUnitTestSources :app:bundleReleaseClassesToRuntimeJar printCp | sed -n 's/^CP=//p'); rm -f "$INIT"
[ -n "$CP" ] || { echo "compile failed"; exit 1; }
export CP OUT EVERY
one() { part=$1; kind=$2; log="$OUT/$part.$kind.log"
  if [ "$kind" = trace ]; then a="-Dstep=5 -Dout=$OUT/$part.trace.json"; c=TraceTest; else a="-Devery=$EVERY"; c=RewindTest; fi
  if (cd app && java -Xmx1500m -Dpart=$part $a -cp "$CP" org.junit.runner.JUnitCore com.mintplay.mcultimate.engine.$c) > "$log" 2>&1 && { [ $kind = rewind ] && grep -q "checks equal" "$log" || [ -s "$OUT/$part.trace.json" ]; }
  then echo "ok   $part $kind  $(grep 'checks equal' "$log")"; else echo "FAIL $part $kind"; tail -25 "$log"; return 1; fi; }
export -f one
for m in app/src/main/assets/native/p*.meta.json; do p=$(basename "$m" .meta.json); echo "$p trace"; echo "$p rewind"; done | xargs -P "$N" -L1 bash -c 'one $0 $1'
