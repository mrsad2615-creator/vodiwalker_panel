#!/usr/bin/env python3
"""Fail before Gradle while any part of the agreed web scope lacks evidence."""
import json
import re
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
WEB = ROOT / 'dynova-preview-legacy.html'
MATRIX = ROOT / 'docs/android-parity-status.json'
REQUIRED = {'implementation', 'interaction', 'visual'}


def main():
    status = json.loads(MATRIX.read_text())
    match = re.search(r'\bYo=\{([^}]+)\}', WEB.read_text())
    if not match:
        raise SystemExit('Web route registry changed; reconcile the Android parity inventory.')
    routes = set(re.findall(r'\b([A-Z][A-Z_]+):', match[1]))
    missing = routes - status['routes'].keys()
    if missing:
        raise SystemExit('Missing web route entries: ' + ', '.join(sorted(missing)))
    groups = ('routes', 'panels', 'cross_cutting')
    outstanding = []
    for group in groups:
        if not status[group]:
            raise SystemExit(f'Missing inventory for {group}')
        for feature, acceptance in status[group].items():
            absent = REQUIRED - {key for key, value in acceptance.items() if isinstance(value, str) and value.strip()}
            if absent:
                outstanding.append(f'{group}/{feature}: {", ".join(sorted(absent))}')
    if outstanding:
        print('Android APK build blocked; acceptance evidence is still missing:')
        print('\n'.join(f'  - {item}' for item in outstanding))
        return 1
    print('Android parity inventory has evidence for every acceptance field.')
    return 0


if __name__ == '__main__':
    raise SystemExit(main())
