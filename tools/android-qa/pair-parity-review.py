#!/usr/bin/env python3
"""Pair original captures and emit strict, unscaled visual comparison evidence.

Metrics are descriptive only. This tool does not approve parity or change the acceptance gate.
"""
import argparse
import hashlib
import html
import json
from pathlib import Path
import shutil

from PIL import Image, ImageEnhance
from parity_metrics import common_canvas, pixel_metrics

p = argparse.ArgumentParser()
p.add_argument('web', type=Path)
p.add_argument('native', type=Path)
p.add_argument('out', type=Path)
a = p.parse_args()
fixture_path = Path('DYNOVA/dynova/testing/src/test/resources/parity-fixture.json')
fixture_bytes = fixture_path.read_bytes()
fixture = json.loads(fixture_bytes)
fixture_sha = hashlib.sha256(fixture_bytes).hexdigest()
web_inventory = json.loads((a.web / 'inventory.json').read_text())
native_inventory = json.loads((a.native / 'inventory.json').read_text())
web_entries = {entry['file']: entry for entry in web_inventory['images']}
native_entries = {entry['file']: entry for entry in native_inventory}
expected_count = len(fixture['routes']) * len(fixture['locales']) + len(fixture['panelModes']) * len(fixture['panelScenes'])
if set(web_entries) != set(native_entries) or len(web_entries) != expected_count:
    raise SystemExit(f'Expected {expected_count} balanced pairs; web-only={sorted(set(web_entries)-set(native_entries))}; native-only={sorted(set(native_entries)-set(web_entries))}')
if web_inventory.get('fixtureId') != fixture['fixtureId'] or web_inventory.get('fixtureSha256') != fixture_sha:
    raise SystemExit('Web capture fixture fingerprint does not match the checked-in fixture.')
if any(entry.get('fixtureId') != fixture['fixtureId'] or entry.get('fixtureSha256') != fixture_sha for entry in native_entries.values()):
    raise SystemExit('Native capture fixture fingerprint does not match the checked-in fixture.')


def timer_component_geometry(web_details, native_entry):
    """Compare measured Timer child bounds in CSS px vs native dp; never produces a verdict."""
    native_geometry = native_entry.get('componentGeometry') or {}
    web_components = web_details.get('components') or []
    web_matches = {
        'timer_datum_row': lambda node: node.get('component') == 'PanelDatumRow',
        'timer_console': lambda node: 'chrono-console' in (node.get('className') or '').split(),
        'timer_header': lambda node: 'chrono-header' in (node.get('className') or '').split(),
        'timer_gauge': lambda node: 'chrono-hero' in (node.get('className') or '').split(),
        'timer_time_readout': lambda node: 'chrono-digits' in (node.get('className') or '').split(),
        'timer_telemetry': lambda node: 'chrono-telemetry' in (node.get('className') or '').split(),
        'timer_progress_spine': lambda node: 'chrono-timeline' in (node.get('className') or '').split(),
        'timer_progress_track': lambda node: node.get('component') == 'TimerProgressSpine',
        'timer_actions': lambda node: 'chrono-actions' in (node.get('className') or '').split(),
        'timer_button_pause': lambda node: node.get('component') == 'TimerToggleButton',
        'timer_button_add_minute': lambda node: node.get('component') == 'TimerAddMinute',
    }
    comparisons = {}
    for native_tag, predicate in web_matches.items():
        native_bounds = native_geometry.get(native_tag)
        web_node = next((node for node in web_components if predicate(node)), None)
        if native_bounds is None or web_node is None:
            comparisons[native_tag] = {
                'available': False,
                'webMeasured': web_node is not None,
                'nativeMeasured': native_bounds is not None,
            }
            continue
        web_bounds = web_node.get('boundsCssPx') or {}
        native_dp = {
            key: native_bounds.get(source, 0) / native_entry['density']
            for key, source in (('x', 'xPx'), ('y', 'yPx'), ('width', 'widthPx'), ('height', 'heightPx'))
        }
        web_values = {key: web_bounds.get(key) for key in ('x', 'y', 'width', 'height')}
        comparisons[native_tag] = {
            'available': True,
            'webCssPx': web_values,
            'nativeDp': native_dp,
            'webMinusNativeDp': {
                key: web_values[key] - native_dp[key] if web_values[key] is not None else None
                for key in ('x', 'y', 'width', 'height')
            },
            'nativeViewportVisibility': {
                'insidePanel': native_bounds.get('visibleInsidePanel'),
                'insideScrollViewport': native_bounds.get('fullyInsideScrollViewport'),
                'intersectsScrollViewport': native_bounds.get('intersectsScrollViewport'),
            },
        }
    return {
        'source': 'measured Web DOM and Compose semantics bounds; CSS px compared to native px / measured density',
        'acceptance': 'descriptive only; no automatic tolerance or parity PASS',
        'nativeScroll': {
            key: native_geometry.get(key) for key in (
                'scrollViewportHeightPx', 'scrollViewportHeightDp', 'scrollContentHeightPx',
                'scrollContentHeightDp', 'scrollOffsetPx', 'scrollMaxPx', 'scrollRangeAvailable'
            )
        },
        'components': comparisons,
    }


report = {
    'schemaVersion': 1,
    'fixtureId': fixture['fixtureId'],
    'fixtureSha256': fixture_sha,
    'status': 'comparison evidence only; human visual review and explicit acceptance evidence required',
    'resizedOrRegistered': False,
    'pairCount': 0,
    'equalSizeDirectPixelPairCount': 0,
    'unscaledCommonAreaPairCount': 0,
    'pairs': [],
    'blockers': []
}
(a.out / 'web').mkdir(parents=True, exist_ok=True)
(a.out / 'native').mkdir(parents=True, exist_ok=True)
(a.out / 'overlays').mkdir(parents=True, exist_ok=True)
(a.out / 'heatmaps').mkdir(parents=True, exist_ok=True)

for name in sorted(web_entries):
    web_entry, native_entry = web_entries[name], native_entries[name]
    web_path, native_path = a.web / name, a.native / name
    for source, root in ((web_path, 'web'), (native_path, 'native')):
        target = a.out / root / name
        target.parent.mkdir(parents=True, exist_ok=True)
        shutil.copyfile(source, target)
    expected_state_id = hashlib.sha256(json.dumps(
        {'fixtureId': fixture['fixtureId'], **web_entry.get('state', {})},
        sort_keys=True, separators=(',', ':'), ensure_ascii=False
    ).encode('utf-8')).hexdigest()
    if web_entry.get('stateId') != expected_state_id:
        raise SystemExit(f'Web state fingerprint mismatch for {name}')
    if web_entry.get('fixtureSha256') != fixture_sha:
        raise SystemExit(f'Web image fixture fingerprint mismatch for {name}')
    if web_entry.get('state', {}).get('kind') == 'route':
        expected_size = fixture['native']['expectedCapturePx']
        if (web_entry.get('widthPx'), web_entry.get('heightPx')) != (expected_size['width'], expected_size['height']):
            raise SystemExit(f'Web route capture dimensions for {name} do not match the shared display fixture.')
    if web_entry.get('geometry', {}).get('dpr') != fixture['web']['deviceScaleFactor']:
        raise SystemExit(f'Web DPR differs from fixture for {name}')
    if web_entry.get('state', {}).get('kind') == 'panel':
        details = web_entry.get('geometry', {}).get('captureDetails') or {}
        if (not details.get('settledBoundsCssPx') or not details.get('parentBoundsCssPx') or
                not details.get('ancestors')):
            raise SystemExit(f'Panel capture {name} lacks target/parent/ancestor measurements for geometry diagnosis.')
    pair = {
        'file': name,
        'web': {'sha256': web_entry.get('sha256'), 'widthPx': web_entry.get('widthPx'), 'heightPx': web_entry.get('heightPx'), 'stateId': web_entry.get('stateId')},
        'native': {'sha256': native_entry.get('sha256'), 'widthPx': native_entry.get('width'), 'heightPx': native_entry.get('height')},
        'stateEqual': web_entry.get('state') == native_entry.get('state'),
        'fixtureEqual': web_entry.get('fixtureId') == native_entry.get('fixtureId') == fixture['fixtureId'],
        'captureGeometry': {
            'web': {
                'source': web_entry.get('geometry', {}).get('source'),
                'device': web_entry.get('geometry', {}).get('device'),
                'deviceScaleFactor': web_entry.get('geometry', {}).get('dpr'),
                'screenScale': web_entry.get('geometry', {}).get('screenScale'),
                'routeClipCssPx': web_entry.get('geometry', {}).get('routeClip'),
                'captureBoundsCssPx': web_entry.get('geometry', {}).get('captureBoundsCssPx'),
                'captureDetails': web_entry.get('geometry', {}).get('captureDetails'),
            },
            'native': {
                key: native_entry.get(key) for key in (
                    'source', 'apiLevel', 'density', 'densityDpi', 'fontScale',
                    'maxIslandWidthDp', 'contentRootPx', 'contentRootDp', 'capturePx', 'captureBoundsPx',
                    'componentGeometry', 'systemInsetsAvailable', 'systemBarsInsetsPx',
                    'statusBarsInsetsPx', 'navigationBarsInsetsPx',
                )
            },
        },
        'systemInsets': None,
        'visualVerdict': 'not accepted; review required'
    }
    if name.endswith('/TIMER.png'):
        pair['timerComponentGeometry'] = timer_component_geometry(
            web_entry.get('geometry', {}).get('captureDetails') or {}, native_entry
        )
    if not pair['stateEqual']:
        pair['blocker'] = 'web/native app state differs'
        report['blockers'].append(f'{name}: {pair["blocker"]}')
    # These references are captured as app-content/panel crops. System bars are not
    # present in either crop, so zero Robolectric insets here are not a viewport inset
    # failure. Live API 31 WindowInsets are verified separately by smoke.sh.
    pair['systemInsets'] = {
        'applicableToImageCrop': False,
        'captureScope': 'cropped app content or floating panel; system bars excluded',
        'nativeWindowInsetSidecar': native_entry.get('systemBarsInsetsPx'),
        'note': 'Not inferable from this image crop. See tools/android-qa/verify-window-insets.py and the live API 31 smoke probe.'
    }
    if web_entry.get('state', {}).get('kind') == 'panel':
        expected_safe_width = fixture['native']['maxIslandWidthDp']
        actual_safe_width = native_entry.get('maxIslandWidthDp')
        pair['safeWidthFixtureCheck'] = {
            'expectedDp': expected_safe_width,
            'actualDp': actual_safe_width,
            'matches': actual_safe_width is not None and abs(actual_safe_width - expected_safe_width) < 0.01,
            'source': fixture['native']['maxIslandWidthSource']
        }
        if not pair['safeWidthFixtureCheck']['matches']:
            report['blockers'].append(
                f'{name}: native max island width {actual_safe_width!r}dp does not match fixture {expected_safe_width}dp'
            )

    with Image.open(web_path) as web_source, Image.open(native_path) as native_source:
        web_image = web_source.convert('RGB')
        native_image = native_source.convert('RGB')
        pair['web']['widthPx'], pair['web']['heightPx'] = web_image.size
        pair['native']['widthPx'], pair['native']['heightPx'] = native_image.size
        pair['geometryComparison'] = {
            'webMinusNativePx': {'width': web_image.width - native_image.width,
                                 'height': web_image.height - native_image.height},
            'dimensionsEqual': web_image.size == native_image.size,
        }
        if pair.get('stateEqual') and pair.get('captureGeometry', {}).get('native', {}).get('density'):
            web_details = pair['captureGeometry']['web'].get('captureDetails') or {}
            web_target = web_details.get('settledBoundsCssPx')
            native_capture = pair['captureGeometry']['native']
            native_bounds = native_capture.get('captureBoundsPx')
            density = native_capture['density']
            if web_target and native_bounds:
                native_target_dp = {
                    'left': native_bounds['left'] / density,
                    'top': native_bounds['top'] / density,
                    'width': (native_bounds['right'] - native_bounds['left']) / density,
                    'height': (native_bounds['bottom'] - native_bounds['top']) / density,
                }
                pair['geometryComparison']['webCssVsNativeDp'] = {
                    'webTargetCssPx': web_target,
                    'webParentBoundsCssPx': web_details.get('parentBoundsCssPx'),
                    'nativeTargetDp': native_target_dp,
                    'webMinusNativeDp': {
                        'width': web_target['width'] - native_target_dp['width'],
                        'height': web_target['height'] - native_target_dp['height'],
                    },
                    'method': 'Web CSS px and native physical px converted by measured density; no image resize or inferred inset correction.',
                }
        if web_image.size == native_image.size:
            diff, pair['metrics'] = pixel_metrics(web_image, native_image)
            overlay = Image.blend(web_image.convert('RGBA'), native_image.convert('RGBA'), 0.5)
            heat = ImageEnhance.Contrast(diff.convert('RGB')).enhance(4.0)
            pair['pixelComparison'] = 'full image, same-size direct pixel coordinates; no resize or registration'
            report['equalSizeDirectPixelPairCount'] += 1
        else:
            web_canvas, native_canvas, alignment = common_canvas(web_image, native_image)
            pair['geometryComparison'].update(alignment)
            left, top, right, bottom = (alignment['overlapPx'][key] for key in ('left', 'top', 'right', 'bottom'))
            diff, pair['metrics'] = pixel_metrics(
                web_canvas.crop((left, top, right, bottom)),
                native_canvas.crop((left, top, right, bottom))
            )
            overlay = Image.blend(web_canvas, native_canvas, 0.5)
            heat = Image.new('RGB', web_canvas.size, (0, 0, 0))
            heat_region = ImageEnhance.Contrast(diff.convert('RGB')).enhance(4.0)
            heat.paste(heat_region, (left, top))
            pair['pixelComparison'] = 'common intersection only after top/center canvas placement; no resize; geometry remains a separate blocker'
            pair['blocker'] = f'geometry differs ({web_image.width}x{web_image.height} vs {native_image.width}x{native_image.height}); unscaled common-area image review emitted'
            report['blockers'].append(f'{name}: {pair["blocker"]}')
            report['unscaledCommonAreaPairCount'] += 1
        if name.endswith('/TIMER.png'):
            pair['dynamicContentRequiresHumanReview'] = True
            pair['dynamicContentNote'] = 'Timer labels/countdown and end-time vary between capture instants; no dynamic pixels were masked or treated as a pass.'
        overlay_path = a.out / 'overlays' / name
        heat_path = a.out / 'heatmaps' / name
        overlay_path.parent.mkdir(parents=True, exist_ok=True)
        heat_path.parent.mkdir(parents=True, exist_ok=True)
        overlay.save(overlay_path)
        heat.save(heat_path)
        pair['overlay'] = f'overlays/{name}'
        pair['differenceHeatmap'] = f'heatmaps/{name}'
    report['pairCount'] += 1
    report['pairs'].append(pair)

(a.out / 'comparison.json').write_text(json.dumps(report, indent=2) + '\n')
head = '''<!doctype html><html lang="en"><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>DYNOVA parity evidence</title><style>body{color:#eee;background:#151515;font:15px system-ui;margin:24px}section{margin:24px 0;border-top:1px solid #555}.pair{display:grid;grid-template-columns:repeat(2,minmax(0,1fr));gap:12px}img{display:block;width:100%;height:auto;image-rendering:auto}figure{margin:0;min-width:0}figcaption{margin:8px 0}pre{white-space:pre-wrap}</style>
<h1>DYNOVA Web / Native comparison evidence</h1><p>Descriptive only; no resizing, registration, or automatic acceptance. Each image is retained as captured. Native images are Robolectric renders, not physical-device captures.</p>'''
with (a.out / 'index.html').open('w', encoding='utf-8') as out:
    out.write(head)
    for pair in report['pairs']:
        safe = html.escape(pair['file'], quote=True)
        out.write(f'<section><h2>{safe}</h2><pre>{html.escape(json.dumps({k:v for k,v in pair.items() if k not in ("metrics",)}, indent=2))}\n{html.escape(json.dumps(pair.get("metrics", {}), indent=2))}</pre><div class="pair">')
        for label, folder in (('Web original', 'web'), ('Native original', 'native'), ('50/50 overlay', 'overlays'), ('Difference heatmap ×4', 'heatmaps')):
            link = pair.get('overlay') if folder == 'overlays' else pair.get('differenceHeatmap') if folder == 'heatmaps' else f'{folder}/{pair["file"]}'
            if link and (a.out / link).is_file():
                out.write(f'<figure><figcaption>{label}</figcaption><img loading="lazy" alt="{label} {safe}" src="{html.escape(link, quote=True)}"></figure>')
            else:
                out.write(f'<figure><figcaption>{label}</figcaption><p>No unscaled image was emitted; see geometry blocker in comparison.json.</p></figure>')
        out.write('</div></section>')
    out.write('</html>')
print(f'Wrote {report["pairCount"]}/{expected_count} direct visual comparisons to {a.out}; '
      f'{len(report["blockers"])} geometry/state/inset blockers; no acceptance verdict.')
