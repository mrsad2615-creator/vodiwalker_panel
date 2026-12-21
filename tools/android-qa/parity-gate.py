#!/usr/bin/env python3
"""Fail before Gradle while any part of the agreed web scope lacks evidence."""
import json
import re
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
WEB = ROOT / 'dynova-preview-legacy.html'
MATRIX = ROOT / 'docs/android-parity-status.json'
REQUIRED = {'implementation', 'interaction', 'visual'}
SCENES = set('MUSIC INCOMING_CALL NOTIFICATION TIMER CHARGING HEADPHONES VOLUME_HUD FOCUS_DND RINGER_SILENT FLASHLIGHT'.split())
POLICIES = set('home_movie_independence titanium_movie_two_second_hold live_vs_simulated_state persistence_and_upgrade permission_denial_and_resume reduced_motion_and_battery rtl_and_accessibility physical_device_integrations startup_frame_pacing_and_background_work'.split())


def main():
    status = json.loads(MATRIX.read_text())
    match = re.search(r'\bYo=\{([^}]+)\}', WEB.read_text())
    if not match:
        raise SystemExit('Web route registry changed; reconcile the Android parity inventory.')
    routes = set(re.findall(r'\b([A-Z][A-Z_]+):', match[1]))
    expected = {
        'routes': routes,
        'panels': {f'{mode}/{scene}' for mode in ('standard', 'titanium') for scene in SCENES},
        'cross_cutting': POLICIES,
    }
    for group, expected_ids in expected.items():
        absent = expected_ids - status.get(group, {}).keys()
        if absent:
            raise SystemExit(f'Missing {group} entries: ' + ', '.join(sorted(absent)))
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
