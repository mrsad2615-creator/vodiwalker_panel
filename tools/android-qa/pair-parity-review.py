#!/usr/bin/env python3
"""Create a portable, reviewable web/native evidence bundle. No automated acceptance."""
import argparse
import html
import json
from pathlib import Path
import shutil

p = argparse.ArgumentParser()
p.add_argument('web', type=Path)
p.add_argument('native', type=Path)
p.add_argument('out', type=Path)
a = p.parse_args()
web = set(json.loads((a.web / 'inventory.json').read_text())['images'])
native = {x['file'] for x in json.loads((a.native / 'inventory.json').read_text())}
if web != native or len(web) != 46:
    raise SystemExit(f'Expected 46 balanced review pairs; web-only={sorted(web-native)}, native-only={sorted(native-web)}')
for source, label in ((a.web, 'web'), (a.native, 'native')):
    for name in sorted(web):
        target = a.out / label / name
        target.parent.mkdir(parents=True, exist_ok=True)
        shutil.copyfile(source / name, target)
head = '''<!doctype html><html lang="en"><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>DYNOVA parity review</title><style>body{color:#eee;background:#151515;font:16px system-ui;margin:24px}section{margin:24px 0;border-top:1px solid #555}.pair{display:grid;grid-template-columns:1fr 1fr;gap:12px}img{display:block;width:100%;max-width:400px;height:auto}figure{margin:0;min-width:0}figcaption{margin:8px 0}</style>
<h1>DYNOVA Web / Native</h1><p>46 matched scenarios and screens. Native images are Robolectric renders, not device captures. Comparison and acceptance are manual.</p>'''
with (a.out / 'index.html').open('w', encoding='utf-8') as out:
    out.write(head)
    for name in sorted(web, key=lambda n: (not any(k in n for k in ('DASHBOARD', 'ACTIVITY_HUB')), n)):
        safe = html.escape(name, quote=True)
        out.write(f'<section><h2>{safe}</h2><div class="pair">')
        for label in ('web', 'native'):
            out.write(f'<figure><figcaption>{label.title()}</figcaption><img loading="lazy" alt="{label.title()} {safe}" src="{label}/{safe}"></figure>')
        out.write('</div></section>')
    out.write('</html>')
print(f'Wrote {len(web)} review pairs to {a.out / "index.html"}')
