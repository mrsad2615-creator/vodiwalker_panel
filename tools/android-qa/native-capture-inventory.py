#!/usr/bin/env python3
"""Validate native capture files and their shared viewport/state sidecars."""
import hashlib
import json
import struct
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
CAPTURES = ROOT / 'DYNOVA/dynova/testing/build/reports/native-parity'
FIXTURE = ROOT / 'DYNOVA/dynova/testing/src/test/resources/parity-fixture.json'
SCOPE = json.loads((ROOT / 'docs/android-parity-status.json').read_text())
FIXTURE_BYTES = FIXTURE.read_bytes()
FIXTURE_JSON = json.loads(FIXTURE_BYTES)
FIXTURE_SHA256 = hashlib.sha256(FIXTURE_BYTES).hexdigest()


def main():
    expected = {
        f'routes-{language}/{"ACTIVITY_HUB" if route == "ACTIVITY_LIBRARY" else route}.png'
        for language in ('fa', 'en') for route in SCOPE['routes']
    } | {f'panels-{scene}.png' for scene in SCOPE['panels']}
    found = {p.relative_to(CAPTURES).as_posix() for p in CAPTURES.rglob('*.png')}
    if expected != found:
        message = f'Missing captures: {sorted(expected - found)}; unexpected captures: {sorted(found - expected)}'
        print(f'::error title=Native capture inventory::{message}')
        raise SystemExit(message)

    entries = []
    for name in sorted(expected):
        image_path = CAPTURES / name
        data = image_path.read_bytes()
        if data[:8] != b'\x89PNG\r\n\x1a\n' or data[12:16] != b'IHDR':
            raise SystemExit(f'Invalid PNG header: {name}')
        width, height = struct.unpack('>II', data[16:24])
        if width < 100 or height < 100:
            raise SystemExit(f'Unexpected capture dimensions: {name} {width}x{height}')
        sidecar_path = image_path.with_name(f'{image_path.stem}.viewport.json')
        if not sidecar_path.is_file():
            raise SystemExit(f'Missing viewport/state evidence for {name}: {sidecar_path.name}')
        sidecar = json.loads(sidecar_path.read_text())
        if sidecar.get('fixtureId') != FIXTURE_JSON['fixtureId'] or sidecar.get('fixtureSha256') != FIXTURE_SHA256:
            raise SystemExit(f'Fixture fingerprint mismatch in {sidecar_path}')
        if sidecar.get('file') != image_path.name or sidecar.get('capturePx') != {'width': width, 'height': height}:
            raise SystemExit(f'Capture dimensions/path mismatch in {sidecar_path}')
        if sidecar.get('densityDpi') != FIXTURE_JSON['native']['expectedDensityDpi']:
            raise SystemExit(f'Native density mismatch in {sidecar_path}: {sidecar.get("densityDpi")}')
        if abs(sidecar.get('maxIslandWidthDp', -1) - FIXTURE_JSON['native']['maxIslandWidthDp']) > 0.01:
            raise SystemExit(f'Native safe panel width mismatch in {sidecar_path}: {sidecar.get("maxIslandWidthDp")}dp')
        if abs(sidecar.get('fontScale', -99) - FIXTURE_JSON['app']['fontScale']) > 0.001:
            raise SystemExit(f'Native font scale mismatch in {sidecar_path}: {sidecar.get("fontScale")}')
        root_bounds = sidecar.get('contentRootPx', {})
        if root_bounds != FIXTURE_JSON['native']['expectedCapturePx']:
            raise SystemExit(f'Native content bounds mismatch in {sidecar_path}: {root_bounds}')
        if not isinstance(sidecar.get('state'), dict):
            raise SystemExit(f'Missing explicit app state in {sidecar_path}')
        route_file = Path(name).parts[0].startswith('routes-')
        group, case = Path(name).parts[0], image_path.stem
        locale = 'fa' if group.endswith('-fa') else 'en'
        expected_state = {
            'kind': 'route' if route_file else 'panel',
            'locale': locale,
            'route': case if route_file else None,
            'theme': FIXTURE_JSON['app']['theme'],
            'panelMode': group.removeprefix('panels-') if not route_file else None,
            'scenario': case if not route_file else None,
            'size': 'LARGE' if not route_file else None
        }
        if sidecar['state'] != expected_state:
            raise SystemExit(f'App state mismatch in {sidecar_path}: {sidecar["state"]} != {expected_state}')
        entries.append({
            'file': name,
            'width': width,
            'height': height,
            'sha256': hashlib.sha256(data).hexdigest(),
            'fixtureId': sidecar['fixtureId'],
            'fixtureSha256': sidecar['fixtureSha256'],
            'state': sidecar['state'],
            'source': sidecar.get('source'),
            'apiLevel': sidecar.get('apiLevel'),
            'density': sidecar.get('density'),
            'densityDpi': sidecar.get('densityDpi'),
            'fontScale': sidecar.get('fontScale'),
            'maxIslandWidthDp': sidecar.get('maxIslandWidthDp'),
            'systemInsetsAvailable': sidecar.get('systemInsetsAvailable', False),
            'systemBarsInsetsPx': sidecar.get('systemBarsInsetsPx'),
            'statusBarsInsetsPx': sidecar.get('statusBarsInsetsPx'),
            'navigationBarsInsetsPx': sidecar.get('navigationBarsInsetsPx'),
            'contentRootPx': sidecar.get('contentRootPx'),
            'contentRootDp': sidecar.get('contentRootDp'),
            'capturePx': sidecar.get('capturePx'),
            'captureBoundsPx': sidecar.get('captureBoundsPx'),
            'componentGeometry': sidecar.get('componentGeometry'),
            'viewportSidecar': sidecar_path.name
        })
    (CAPTURES / 'inventory.json').write_text(json.dumps(entries, indent=2) + '\n')
    unavailable = sum(not item['systemInsetsAvailable'] for item in entries)
    print(f'{len(entries)} native captures validated against {FIXTURE_JSON["fixtureId"]}; '
          f'{unavailable} have unavailable system insets (not parity-acceptable).')


if __name__ == '__main__':
    main()
