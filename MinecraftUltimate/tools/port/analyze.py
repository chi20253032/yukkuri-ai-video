#!/usr/bin/env python3
"""Writes a porting report for a new Web part: what is new and what the native engine lacks.
usage: tools/port/analyze.py N SRC_DIR [OLD_SRC_DIR]   ->  build/port_pN/REPORT.md"""
import os, re, sys, difflib
sys.path.insert(0, os.path.dirname(__file__)); from common import *

n, src = int(sys.argv[1]), sys.argv[2]; old = sys.argv[3] if len(sys.argv) > 3 else None
pj = page_json(src, n); out = []; P = out.append
P(f'# PART {n} 移植レポート: {pj.get("name", "")}\n')
P(f'- 長さ: {pj.get("seekmax")} 秒 / {pj.get("minutes", "")}\n- ボス: {pj.get("boss", "-")}\n- 説明: {pj.get("desc", "")}\n')

jb, kb = js_blocks(src, n), kt_blocks()
new = {k: v for k, v in jb.items() if k not in kb}
P('## 新しいブロック\n')
P('\n'.join(f'- `{k}` = {v}' for k, v in sorted(new.items(), key=lambda x: x[1])) or '- なし')
clash = {k: (v, kb[k]) for k, v in jb.items() if k in kb and kb[k] != v}
if clash: P('\n**番号の食い違い**: ' + ', '.join(f'{k} web={a} native={b}' for k, (a, b) in clash.items()))

data = read(f'{src}/parts/p{n}/data.js')
sfx = re.findall(r"\[\s*'([a-z0-9_]+)'\s*,\s*function", data)
have = set(os.path.splitext(f)[0] for f in os.listdir(f'{ASSETS}/audio'))
P('\n## 効果音\n'); P('\n'.join(f'- `{s}`' + ('' if 'sfx_' + s in have else '  ← 未収録') for s in sfx) or '- なし')
moods = sorted(set(re.findall(r"return\s*'([a-z0-9_]+)'", data[data.find('function moodAt'):])))
P('\n## BGM ムード\n'); P('\n'.join(f'- `{m}`' + ('' if 'bgm_' + m in have else '  ← 未収録') for m in moods) or '- なし')

P('\n## タイムライン (TL)\n'); P(', '.join(tl_keys(src, n)))

kn = kotlin_names(); P('\n## director.js の関数\n'); P('| 関数 | 行 | 長さ | ネイティブ |\n|---|---|---|---|')
for f in ['director.js', 'world.js', 'data.js']:
    p = f'{src}/parts/p{n}/{f}'
    if not os.path.exists(p): continue
    for name, (line, body, gen) in js_functions(read(p)).items():
        P(f'| `{name}`{"*" if gen else ""} | {f}:{line} | {body.count(chr(10)) + 1} | {"同名あり" if name in kn else "**要移植**"} |')
P('\n`*` はジェネレーター（Kotlin では `suspend fun Script.名前`）')

if old:
    P('\n## エンジンの変更（前回の Web 版との差分）\n')
    for f in sorted(os.listdir(f'{src}/engine')):
        if not f.endswith('.js'): continue
        a = js_functions(read(f'{old}/engine/{f}')) if os.path.exists(f'{old}/engine/{f}') else {}
        b = js_functions(read(f'{src}/engine/{f}'))
        add = [k for k in b if k not in a]; rem = [k for k in a if k not in b]
        chg = [k for k in b if k in a and a[k][1] != b[k][1]]
        if add or rem or chg:
            P(f'### {f}')
            for k in add: P(f'- 追加 `{k}`')
            for k in rem: P(f'- 削除 `{k}`')
            for k in chg:
                d = list(difflib.unified_diff(a[k][1].splitlines(), b[k][1].splitlines(), lineterm='', n=0))
                P(f'- 変更 `{k}`\n```diff\n' + '\n'.join(d[2:40]) + '\n```')
write(f'build/port_p{n}/REPORT.md', '\n'.join(out) + '\n'); print(f'build/port_p{n}/REPORT.md')
