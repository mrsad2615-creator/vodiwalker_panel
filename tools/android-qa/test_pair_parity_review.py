#!/usr/bin/env python3
"""End-to-end smoke tests for paired-capture geometry and inset scoping."""
import hashlib
import json
from pathlib import Path
import subprocess
import sys
import tempfile

from PIL import Image

ROOT = Path(__file__).resolve().parents[2]
FIXTURE_PATH = ROOT / 'DYNOVA/dynova/testing/src/test/resources/parity-fixture.json'
SCRIPT = ROOT / 'tools/android-qa/pair-parity-review.py'


def stable(value):
    return json.dumps(value, sort_keys=True, separators=(',', ':'), ensure_ascii=False)


def sha(value):
    return hashlib.sha256(value).hexdigest()


def write_image(root, name, size, color):
    path = root / name
    path.parent.mkdir(parents=True, exist_ok=True)
    Image.new('RGB', size, color).save(path)


def main():
    fixture_bytes = FIXTURE_PATH.read_bytes()
    fixture = json.loads(fixture_bytes)
    fixture_sha = sha(fixture_bytes)
    with tempfile.TemporaryDirectory(prefix='dynova-pair-review-') as temp:
        work = Path(temp)
        web, native, output = work / 'web', work / 'native', work / 'out'
        web.mkdir(); native.mkdir()
        web_images, native_images = [], []
        for locale in fixture['locales']:
            for route in fixture['routes']:
                web_route = 'ACTIVITY_HUB' if route == 'ACTIVITY_LIBRARY' else route
                name = f'routes-{locale}/{web_route}.png'
                state = {'kind': 'route', 'locale': locale, 'route': web_route,
                         'theme': fixture['app']['theme'], 'panelMode': None,
                         'scenario': None, 'size': None}
                state_id = sha(stable({'fixtureId': fixture['fixtureId'], **state}).encode())
                size = (fixture['native']['expectedCapturePx']['width'],
                        fixture['native']['expectedCapturePx']['height'])
                write_image(web, name, size, (20, 20, 20))
                write_image(native, name, size, (24, 24, 24))
                web_images.append({'file': name, 'widthPx': size[0], 'heightPx': size[1],
                    'sha256': 'test-web', 'fixtureId': fixture['fixtureId'],
                    'fixtureSha256': fixture_sha, 'stateId': state_id, 'state': state,
                    'geometry': {'dpr': fixture['web']['deviceScaleFactor']}})
                native_images.append({'file': name, 'width': size[0], 'height': size[1],
                    'fixtureId': fixture['fixtureId'], 'fixtureSha256': fixture_sha,
                    'state': state, 'source': 'synthetic test image', 'apiLevel': 31,
                    'density': fixture['screen']['density'], 'densityDpi': 320,
                    'fontScale': fixture['app']['fontScale'],
                    'maxIslandWidthDp': fixture['native']['maxIslandWidthDp'], 'contentRootPx': size,
                    'contentRootDp': {'width': 393, 'height': 817},
                    'capturePx': {'width': size[0], 'height': size[1]},
                    'captureBoundsPx': {'left': 0, 'top': 0, 'right': size[0], 'bottom': size[1]},
                    'systemInsetsAvailable': True,
                    'systemBarsInsetsPx': {'left': 0, 'top': 0, 'right': 0, 'bottom': 0}})
        for mode in fixture['panelModes']:
            for scene in fixture['panelScenes']:
                name = f'panels-{mode}/{scene}.png'
                state = {'kind': 'panel', 'locale': 'en', 'route': None,
                         'theme': fixture['app']['theme'], 'panelMode': mode,
                         'scenario': scene, 'size': 'LARGE'}
                state_id = sha(stable({'fixtureId': fixture['fixtureId'], **state}).encode())
                # Different intrinsic dimensions intentionally exercise non-resizing geometry review.
                web_size = (8, 10)
                native_size = (10, 7) if scene == 'TIMER' else web_size
                write_image(web, name, web_size, (40, 40, 40))
                write_image(native, name, native_size, (48, 48, 48))
                web_images.append({'file': name, 'widthPx': web_size[0], 'heightPx': web_size[1],
                    'sha256': 'test-web', 'fixtureId': fixture['fixtureId'],
                    'fixtureSha256': fixture_sha, 'stateId': state_id, 'state': state,
                    'geometry': {'dpr': fixture['web']['deviceScaleFactor'],
                        'captureDetails': {'settledBoundsCssPx': {'x': 0, 'y': 0, 'width': web_size[0], 'height': web_size[1]},
                                           'parentBoundsCssPx': {'x': 0, 'y': 0, 'width': 12, 'height': 14},
                                           'ancestors': [{'component': 'test-parent'}],
                                           'components': ([
                                               {'component': 'PanelDatumRow', 'boundsCssPx': {'x': 1, 'y': 0, 'width': 6, 'height': 2}},
                                               {'className': 'chrono-console', 'boundsCssPx': {'x': 1, 'y': 2, 'width': 6, 'height': 7}},
                                               {'className': 'chrono-header', 'boundsCssPx': {'x': 1, 'y': 2, 'width': 6, 'height': 1}},
                                               {'className': 'chrono-hero chrono-fold-stage', 'boundsCssPx': {'x': 1, 'y': 3, 'width': 6, 'height': 2}},
                                               {'className': 'chrono-reading', 'boundsCssPx': {'x': 2, 'y': 3, 'width': 4, 'height': 1}},
                                               {'className': 'chrono-telemetry', 'boundsCssPx': {'x': 1, 'y': 5, 'width': 6, 'height': 1}},
                                               {'className': 'chrono-timeline', 'boundsCssPx': {'x': 1, 'y': 6, 'width': 6, 'height': 2}},
                                               {'component': 'TimerProgressSpine', 'boundsCssPx': {'x': 1, 'y': 7, 'width': 6, 'height': 1}},
                                               {'className': 'chrono-actions', 'boundsCssPx': {'x': 1, 'y': 9, 'width': 6, 'height': 1}},
                                               {'component': 'TimerToggleButton', 'boundsCssPx': {'x': 1, 'y': 9, 'width': 3, 'height': 1}},
                                               {'component': 'TimerAddMinute', 'boundsCssPx': {'x': 4, 'y': 9, 'width': 2, 'height': 1}},
                                           ] if scene == 'TIMER' else [])}}})
                native_images.append({'file': name, 'width': native_size[0], 'height': native_size[1],
                    'fixtureId': fixture['fixtureId'], 'fixtureSha256': fixture_sha,
                    'state': state, 'source': 'synthetic test image', 'apiLevel': 31,
                    'density': fixture['screen']['density'], 'densityDpi': 320,
                    'fontScale': fixture['app']['fontScale'],
                    'maxIslandWidthDp': fixture['native']['maxIslandWidthDp'],
                    'contentRootPx': {'width': 786, 'height': 1634},
                    'contentRootDp': {'width': 393, 'height': 817},
                    'capturePx': {'width': native_size[0], 'height': native_size[1]},
                    'captureBoundsPx': {'left': 0, 'top': 0, 'right': native_size[0], 'bottom': native_size[1]},
                    'componentGeometry': ({
                        'timer_datum_row': {'xPx': 1, 'yPx': 0, 'widthPx': 12, 'heightPx': 4},
                        'timer_console': {'xPx': 1, 'yPx': 2, 'widthPx': 12, 'heightPx': 14},
                        'timer_header': {'xPx': 1, 'yPx': 2, 'widthPx': 12, 'heightPx': 2},
                        'timer_gauge': {'xPx': 1, 'yPx': 3, 'widthPx': 12, 'heightPx': 4},
                        'timer_time_readout': {'xPx': 2, 'yPx': 3, 'widthPx': 8, 'heightPx': 2},
                        'timer_telemetry': {'xPx': 1, 'yPx': 5, 'widthPx': 12, 'heightPx': 2},
                        'timer_progress_spine': {'xPx': 1, 'yPx': 6, 'widthPx': 12, 'heightPx': 4},
                        'timer_progress_track': {'xPx': 3, 'yPx': 7, 'widthPx': 8, 'heightPx': 2},
                        'timer_actions': {'xPx': 1, 'yPx': 9, 'widthPx': 12, 'heightPx': 2,
                            'visibleInsidePanel': True, 'fullyInsideScrollViewport': False,
                            'intersectsScrollViewport': True},
                        'timer_button_pause': {'xPx': 1, 'yPx': 9, 'widthPx': 6, 'heightPx': 2},
                        'timer_button_add_minute': {'xPx': 7, 'yPx': 9, 'widthPx': 4, 'heightPx': 2},
                        'scrollViewportHeightPx': 8, 'scrollViewportHeightDp': 4,
                        'scrollContentHeightPx': 10, 'scrollContentHeightDp': 5,
                        'scrollOffsetPx': 0, 'scrollMaxPx': 2, 'scrollRangeAvailable': True
                    } if scene == 'TIMER' else None),
                    'systemInsetsAvailable': True,
                    'systemBarsInsetsPx': {'left': 0, 'top': 0, 'right': 0, 'bottom': 0}})
        (web / 'inventory.json').write_text(json.dumps({
            'fixtureId': fixture['fixtureId'], 'fixtureSha256': fixture_sha,
            'images': web_images}, indent=2))
        (native / 'inventory.json').write_text(json.dumps(native_images, indent=2))
        result = subprocess.run([sys.executable, str(SCRIPT), str(web), str(native), str(output)],
                                cwd=ROOT, capture_output=True, text=True)
        if result.returncode:
            raise AssertionError(f'pair review failed:\n{result.stdout}\n{result.stderr}')
        report = json.loads((output / 'comparison.json').read_text())
        assert report['pairCount'] == 46, report
        assert report['equalSizeDirectPixelPairCount'] == 44, report['equalSizeDirectPixelPairCount']
        assert report['unscaledCommonAreaPairCount'] == 2, report['unscaledCommonAreaPairCount']
        assert len(report['blockers']) == 2, report['blockers']
        assert all(not pair['systemInsets']['applicableToImageCrop'] for pair in report['pairs'])
        assert not any('inset' in item.lower() for item in report['blockers'])
        panel_pairs = [pair for pair in report['pairs'] if pair['file'].startswith('panels-')]
        assert all(pair['safeWidthFixtureCheck']['matches'] for pair in panel_pairs)
        timer = next(pair for pair in report['pairs'] if pair['file'] == 'panels-standard/TIMER.png')
        assert timer['dynamicContentRequiresHumanReview'] is True
        timer_geometry = timer['timerComponentGeometry']
        assert timer_geometry['components']['timer_datum_row']['available'] is True
        assert timer_geometry['components']['timer_datum_row']['webMinusNativeDp']['height'] == 0
        assert timer_geometry['components']['timer_gauge']['available'] is True
        assert timer_geometry['components']['timer_gauge']['webMinusNativeDp']['height'] == 0
        assert timer_geometry['components']['timer_progress_spine']['available'] is True
        assert timer_geometry['components']['timer_progress_track']['available'] is True
        assert timer_geometry['components']['timer_button_pause']['available'] is True
        assert timer_geometry['components']['timer_actions']['nativeViewportVisibility'] == {
            'insidePanel': True, 'insideScrollViewport': False, 'intersectsScrollViewport': True}
        assert timer_geometry['nativeScroll']['scrollMaxPx'] == 2
        units = timer['geometryComparison']['webCssVsNativeDp']
        assert units['webMinusNativeDp']['width'] == 3
        assert units['webParentBoundsCssPx']['width'] == 12
        assert (output / timer['overlay']).is_file()
        assert (output / timer['differenceHeatmap']).is_file()
        assert (output / 'web/panels-standard/TIMER.png').is_file()
        assert (output / 'native/panels-standard/TIMER.png').is_file()

        # A stale/fixed 360dp capture cap must not silently masquerade as the 369dp fixture.
        bad_native = json.loads((native / 'inventory.json').read_text())
        bad_timer = next(entry for entry in bad_native if entry['file'] == 'panels-standard/TIMER.png')
        bad_timer['maxIslandWidthDp'] -= 9
        (native / 'inventory.json').write_text(json.dumps(bad_native, indent=2))
        bad_output = work / 'bad-safe-width'
        bad_result = subprocess.run([sys.executable, str(SCRIPT), str(web), str(native), str(bad_output)],
                                    cwd=ROOT, capture_output=True, text=True)
        if bad_result.returncode:
            raise AssertionError(f'pair review rejected diagnostic input unexpectedly:\n{bad_result.stdout}\n{bad_result.stderr}')
        bad_report = json.loads((bad_output / 'comparison.json').read_text())
        assert any('max island width 360dp does not match fixture 369dp' in item for item in bad_report['blockers'])
        print('PASS: 46 pairs retained; crop insets are N/A; safe-width drift is detected; Timer geometry remains blocked.')


if __name__ == '__main__':
    main()
