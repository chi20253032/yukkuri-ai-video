#!/bin/bash
# Dispatches an emulator check by mode: ui | bench (phone only) | all
case $1 in
  bench) [ "$2" = phone ] && bash .github/scripts/bench.sh ;;
  portrait) [ "$2" = phone ] && bash .github/scripts/portrait.sh $2 ;;
  look) [ "$2" = tv ] && bash .github/scripts/look.sh $2 ;;
  pink) [ "$2" = tv ] && bash .github/scripts/pink.sh $2 ;;
  audio) bash .github/scripts/audio.sh $2 ;;
  all) bash .github/scripts/allparts.sh $2 ;;
  *) bash .github/scripts/ui-check.sh $2 ;;
esac
true
