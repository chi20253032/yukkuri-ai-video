"""Every highlight must have its picture (run before a release)."""
import re, os, sys
s = open('app/src/main/java/com/mintplay/mcultimate/Scenes.kt', encoding='utf8').read()
m = [f'{p}_{t}' for p, t in re.findall(r'Scene\("(p\d+)", (\d+)', s) if not os.path.exists(f'app/src/main/assets/scenes/{p}_{t}.webp')]
print('missing scene pictures:', m) if m else print('scene pictures ok'); sys.exit(bool(m))
