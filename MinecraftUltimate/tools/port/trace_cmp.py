#!/usr/bin/env python3
"""Compares the Web trace with the native one sample by sample and points at the first divergence.
usage: tools/port/trace_cmp.py web.json native.json [tol=0.05]   (camera position gets 10x the tolerance: it is smoothed)"""
import json, sys
a, b = json.load(open(sys.argv[1])), json.load(open(sys.argv[2])); tol = float(sys.argv[3]) if len(sys.argv) > 3 else .05
keys = ['bx', 'by', 'bz', 'mobs', 'cx', 'cy', 'cz', 'key', 'mined', 'placed']
bad = []
for x, y in zip(a, b):
    diff = [k for k in keys if k in x and k in y and (abs(x[k] - y[k]) > (tol * 10 if k in ('cx', 'cy', 'cz') else tol) if isinstance(x[k], (int, float)) and not isinstance(x[k], bool) else x[k] != y[k])]
    if diff: bad.append((x['t'], diff, x, y))
print(f'{len(a)} web / {len(b)} native samples, {len(bad)} mismatches')
for t, d, x, y in bad[:8]:
    print(f'  t={t:8.1f} cam={x.get("key")}  ' + '  '.join(f'{k}: web={x[k]} native={y[k]}' for k in d))
if bad: print(f'first divergence at t={bad[0][0]:.1f}: rerun with -Dfrom={max(0, bad[0][0] - 10):.0f} -Dstep=0.5 to zoom in')
sys.exit(1 if bad or len(a) != len(b) else 0)
