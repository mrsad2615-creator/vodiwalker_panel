#!/usr/bin/env python3
"""Check that the pre-APK native review produced every expected viewport capture."""
import hashlib
import json
import struct
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
CAPTURES = ROOT / 'DYNOVA/dynova/testing/build/reports/native-parity'
SCOPE = json.loads((ROOT / 'docs/android-parity-status.json').read_text())


def main():
    expected = {
        f'routes-{language}/{"ACTIVITY_HUB" if route == "ACTIVITY_LIBRARY" else route}.png'
        for language in ('fa', 'en') for route in SCOPE['routes']
    } | {f'panels-{scene}.png' for scene in SCOPE['panels']}
    found = {p.relative_to(CAPTURES).as_posix() for p in CAPTURES.rglob('*.png')}
    if expected != found:
        message = f'Missing captures: {sorted(expected - found)}; unexpected captures: {sorted(found - expected)}'
        # Preserve the strict failure while surfacing its actionable detail in check annotations.
        print(f'::error title=Native capture inventory::{message}')
        raise SystemExit(message)
    entries = []
    for name in sorted(expected):
        data = (CAPTURES / name).read_bytes()
        if data[:8] != b'\x89PNG\r\n\x1a\n' or data[12:16] != b'IHDR':
            raise SystemExit(f'Invalid PNG header: {name}')
        width, height = struct.unpack('>II', data[16:24])
        if width < 100 or height < 100:
            raise SystemExit(f'Unexpected capture dimensions: {name} {width}x{height}')
        entries.append(dict(file=name, width=width, height=height, sha256=hashlib.sha256(data).hexdigest()))
    (CAPTURES / 'inventory.json').write_text(json.dumps(entries, indent=2) + '\n')
    print(f'{len(entries)} native viewport captures ready for review; no visual parity score issued.')


if __name__ == '__main__':
    main()
