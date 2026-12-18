#!/usr/bin/env python3
"""Registers a new part in the app: Parts.make/LAST, Catalog entry from page.json, new block ids in Blocks.kt.
usage: tools/port/register.py N SRC_DIR   (safe to run twice)"""
import os, re, sys, json
sys.path.insert(0, os.path.dirname(__file__)); from common import *

n, src = int(sys.argv[1]), sys.argv[2]; pj = page_json(src, n); done = []
p = f'{ENG}/Parts.kt'; s = read(p)
if f'{n} -> Part{n}(' not in s:
    s = s.replace('        // @register-part', f'        {n} -> Part{n}(w, g, f)\n        // @register-part')
s = re.sub(r'const val LAST = \d+', f'const val LAST = {max(n, int(re.search(r"LAST = (\d+)", s).group(1)))}', s); write(p, s); done.append('Parts.kt')

p = f'{APP}/Catalog.kt'; s = read(p)
if f'Episode("p{n}"' not in s:
    mins = re.search(r'約\d+分', pj.get('minutes', '') + pj.get('meta', '')); mins = mins.group(0) if mins else f'約{int(pj.get("seekmax", 1200)) // 60}分'
    q = lambda t: json.dumps(t, ensure_ascii=False)
    entry = (f'        Episode("p{n}", "PART {n}", {q(pj.get("name", ""))}, {q(mins)}, {q(pj.get("desc", ""))}, "p{n}.html",\n'
             f'            listOf(Color(0xFF101018), Color(0xFF5FAE3A), Color(0xFF3A3A4A), Color(0xFFC9B3D9))),\n')
    i = s.index('    )\n', s.index('val episodes = listOf('))
    s = s[:i] + entry + s[i:]; write(p, s); done.append('Catalog.kt (表紙の色は仮)')

jb, kb = js_blocks(src, n), kt_blocks(); new = sorted(((v, k) for k, v in jb.items() if k not in kb))
if new:
    p = f'{ENG}/Blocks.kt'; s = read(p)
    line = '    ' + '; '.join(f'const val {k} = {v}' for v, k in new) + f'   // PART {n} (tools/port/register.py)\n'
    i = s.index('\n', s.index('const val CRACK')) + 1; s = s[:i] + line + s[i:]; write(p, s)
    done.append(f'Blocks.kt: {len(new)} 個のブロック定数 (solid/face/emit の表は手で追加)')
print('\n'.join(done))
