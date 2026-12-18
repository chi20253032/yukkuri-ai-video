"""Shared helpers for the part-porting tools (run from MinecraftUltimate/)."""
import json, os, re
ENG = 'app/src/main/java/com/mintplay/mcultimate/engine'
APP = 'app/src/main/java/com/mintplay/mcultimate'
ASSETS = 'app/src/main/assets/native'

def read(p):
    with open(p, encoding='utf-8') as f: return f.read()

def write(p, s):
    os.makedirs(os.path.dirname(p) or '.', exist_ok=True)
    with open(p, 'w', encoding='utf-8') as f: f.write(s)

def page_json(src, n):
    return json.loads(read(f'{src}/parts/p{n}/page.json'))

def js_functions(text):
    """Top-level JS functions: name -> (line, body). Bodies are cut by brace matching."""
    out = {}
    for m in re.finditer(r'^(?:async\s+)?function\s*(\*?)\s*([A-Za-z_$][\w$]*)\s*\(', text, re.M):
        i = text.index('{', m.end()); depth = 0; j = i
        while j < len(text):
            c = text[j]
            if c == '{': depth += 1
            elif c == '}':
                depth -= 1
                if depth == 0: break
            j += 1
        out[m.group(2)] = (text.count('\n', 0, m.start()) + 1, text[m.start():j + 1], bool(m.group(1)))
    return out

def kotlin_names():
    names = set()
    for f in os.listdir(ENG):
        if f.endswith('.kt'):
            names |= set(re.findall(r'fun\s+(?:Script\.)?([A-Za-z_]\w*)\s*\(', read(f'{ENG}/{f}')))
    return names

def js_blocks(src, n):
    t = ''.join(read(f'{src}/parts/p{n}/{f}') for f in os.listdir(f'{src}/parts/p{n}') if f.endswith('.js'))
    return {k: int(v) for k, v in re.findall(r'B\.([A-Z0-9_]+)\s*=\s*(\d+)', t)}

def kt_blocks():
    return {k: int(v) for k, v in re.findall(r'const val ([A-Z0-9_]+) = (\d+)', read(f'{ENG}/Blocks.kt'))}

def tl_keys(src, n):
    m = re.search(r'var TL=\{(.*?)\}', read(f'{src}/parts/p{n}/data.js'), re.S)
    return re.findall(r'([A-Za-z_]\w*)\s*:', m.group(1)) if m else []
