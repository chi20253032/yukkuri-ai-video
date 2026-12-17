#!/bin/bash
# Converts the baked WAV music and effects in assets/native to Ogg Vorbis and records each file's exact
# sample count in lengths.json, so the app can trim decoder padding and keep loops seamless.
# usage: tools/bake/encode-audio.sh   (run from MinecraftUltimate/, after the bake scripts wrote the .wav files)
set -e
A=app/src/main/assets/native
for d in audio bgmset; do
  echo "{" > $A/$d/lengths.json; first=1
  for f in $A/$d/*.wav; do
    [ -e "$f" ] || continue
    n=$(python3 -c "import wave,sys;print(wave.open(sys.argv[1]).getnframes())" "$f")
    q=5; case $(basename $f) in sfx_*) q=4;; esac
    ffmpeg -loglevel error -y -i "$f" -c:a libvorbis -q:a $q "${f%.wav}.ogg"
    [ $first = 1 ] || echo "," >> $A/$d/lengths.json; first=0
    printf '"%s": %s' "$(basename ${f%.wav})" "$n" >> $A/$d/lengths.json
    rm "$f"
  done
  echo "}" >> $A/$d/lengths.json
done
du -sh $A/audio $A/bgmset
