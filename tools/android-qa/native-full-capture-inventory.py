#!/usr/bin/env python3
"""Require every complete bilingual route and Standard/Titanium panel screenshot."""
import json
import struct
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
SCOPE = json.loads((ROOT / 'docs/android-parity-status.json').read_text())
CAPTURES = Path(sys.argv[1]) if len(sys.argv) > 1 else ROOT / 'DYNOVA/dynova/testing/build/reports/native-parity-full'

routes = {
    f'routes-{locale}/{"ACTIVITY_HUB" if route == "ACTIVITY_LIBRARY" else route}.png'
    for locale in ('en', 'fa') for route in SCOPE['routes']
}
panels = {
    f'panels-{mode}-{locale}/{scene.rsplit("/", 1)[1]}.png'
    for mode in ('standard', 'titanium') for locale in ('en', 'fa')
    for scene in SCOPE['panels'] if scene.startswith(f'{mode}/')
}
expected = routes | panels
found = {image.relative_to(CAPTURES).as_posix() for image in CAPTURES.rglob('*.png')} if CAPTURES.exists() else set()
missing, unexpected = sorted(expected - found), sorted(found - expected)
if missing or unexpected:
    message = f'Full native screenshot inventory mismatch: missing={missing}; unexpected={unexpected}'
    # Keep the exact mismatch visible in the check-run annotations even when runner logs
    # cannot be retrieved by API-only reviewers. This is diagnostic only; inventory remains strict.
    print(f'::error title=Native full capture inventory::{message}')
    raise SystemExit(message)
entries = []
for name in sorted(expected):
    data = (CAPTURES / name).read_bytes()
    if len(data) < 33 or data[:8] != b'\x89PNG\r\n\x1a\n' or data[12:16] != b'IHDR':
        raise SystemExit(f'Invalid PNG image: {name}')
    width, height = struct.unpack('>II', data[16:24])
    if width < 100 or height < 100:
        raise SystemExit(f'Unexpected PNG dimensions: {name} {width}x{height}')
    entries.append({'file': name, 'width': width, 'height': height})
(CAPTURES / 'inventory.json').write_text(json.dumps(entries, indent=2) + '\n')
print(f'{len(entries)} full native screenshots ready for inspection ({len(routes)} routes, {len(panels)} panel/mode/locale cases).')
