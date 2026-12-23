#!/usr/bin/env python3
"""Validate and retain actual API 31 WindowInsets emitted by the launched debug app."""
import json
import re
import sys
from pathlib import Path

log_path = Path(sys.argv[1]) if len(sys.argv) > 1 else Path('qa-output/android/logcat.txt')
out_path = Path(sys.argv[2]) if len(sys.argv) > 2 else Path('qa-output/android/window-insets.json')
log = log_path.read_text(encoding='utf-8', errors='replace')
records = []
for line in log.splitlines():
    marker = line.find('DYNOVA_INSETS')
    if marker < 0:
        continue
    brace = line.find('{', marker)
    if brace >= 0:
        try:
            records.append(json.loads(line[brace:]))
        except json.JSONDecodeError:
            continue
if not records:
    raise SystemExit('No parseable DYNOVA_INSETS platform measurement in logcat; device inset evidence absent.')
measurement = records[-1]
if measurement.get('source') != 'ViewCompat.getRootWindowInsets':
    raise SystemExit(f"Unexpected inset source: {measurement.get('source')!r}")
if measurement.get('apiLevel') != 31:
    raise SystemExit(f"Expected actual API 31 measurement, got API {measurement.get('apiLevel')}")
density = measurement.get('density')
if not isinstance(density, (int, float)) or density <= 0:
    raise SystemExit(f'Invalid device density in measurement: {density!r}')
window = measurement.get('windowBoundsPx') or {}
if window.get('width', 0) <= 0 or window.get('height', 0) <= 0:
    raise SystemExit(f'Invalid platform WindowMetrics bounds: {window}')
status = measurement.get('statusBarsPx') or {}
navigation = measurement.get('navigationBarsPx') or {}
system = measurement.get('systemBarsPx') or {}
status_dp = status.get('top', 0) / density
navigation_dp = navigation.get('bottom', 0) / density
if not 0 < status_dp <= 100:
    raise SystemExit(f'Platform status-bar top inset is absent or implausible: {status_dp:.2f}dp ({status})')
if not 0 < navigation_dp <= 120:
    raise SystemExit(f'Platform navigation-bar bottom inset is absent or implausible: {navigation_dp:.2f}dp ({navigation})')
if system.get('top', 0) < status.get('top', 0) or system.get('bottom', 0) < navigation.get('bottom', 0):
    raise SystemExit(f'Combined system-bar insets do not contain their status/navigation sources: {system}')
visible = measurement.get('visible') or {}
if visible.get('statusBars') is not True or visible.get('navigationBars') is not True:
    raise SystemExit(f'Status/navigation bars must be visible during the device probe: {visible}')
cutout = measurement.get('displayCutout') or {}
rects = cutout.get('boundingRectsPx') or []
for rect in rects:
    if not (0 <= rect.get('left', -1) < rect.get('right', 0) <= window['width'] and
            0 <= rect.get('top', -1) < rect.get('bottom', 0) <= window['height']):
        raise SystemExit(f'Display-cutout bounds fall outside the measured window: {rect} / {window}')

result = {
    **measurement,
    'validation': {
        'statusBarTopDp': round(status_dp, 3),
        'navigationBarBottomDp': round(navigation_dp, 3),
        'statusAndNavigationInsetsNonZero': True,
        'cutout': 'measured' if rects else 'not present on this emulator; not fabricated',
        'result': 'PASS: live API 31 platform WindowInsets measurement',
    },
}
out_path.parent.mkdir(parents=True, exist_ok=True)
out_path.write_text(json.dumps(result, indent=2) + '\n', encoding='utf-8')
summary = (
    f"API 31 WindowInsets from {result['source']}: status top {status_dp:.2f}dp, "
    f"navigation bottom {navigation_dp:.2f}dp, cutout {'present' if rects else 'not present'}; "
    f"window {window['width']}×{window['height']}px, density {density}."
)
print(summary)
print(json.dumps(result, separators=(',', ':')))
print(f"::notice title=Live Android system insets::{summary}")
