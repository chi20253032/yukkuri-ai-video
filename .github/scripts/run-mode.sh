#!/bin/bash
# Dispatches an emulator check by mode: ui | bench (phone only) | all
case $1 in
  bench) [ "$2" = phone ] && bash .github/scripts/bench.sh ;;
  all) bash .github/scripts/allparts.sh $2 ;;
  *) bash .github/scripts/ui-check.sh $2 ;;
esac
true
