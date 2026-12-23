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

from PIL import Image, ImageChops, ImageEnhance, ImageStat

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


def pixel_metrics(left, right):
    """Compute metrics without spatial registration, resampling, or image alignment."""
    rgb_left = left.convert('RGB')
    rgb_right = right.convert('RGB')
    diff = ImageChops.difference(rgb_left, rgb_right)
    histogram = diff.histogram()
    pixels = rgb_left.width * rgb_left.height
    absolute_sum = sum(value * count for value, count in enumerate(histogram))
    channel_count = pixels * 3
    mae = absolute_sum / channel_count
    changed = sum(1 for pixel in diff.getdata() if max(pixel) > 16)
    mse = sum(value * value * count for value, count in enumerate(histogram)) / channel_count
    psnr = None if mse == 0 else 20 * __import__('math').log10(255 / (mse ** 0.5))
    stat_a, stat_b = ImageStat.Stat(rgb_left.convert('L')), ImageStat.Stat(rgb_right.convert('L'))
    mean_a, mean_b = stat_a.mean[0], stat_b.mean[0]
    var_a, var_b = stat_a.var[0], stat_b.var[0]
    covariance = sum((x - mean_a) * (y - mean_b) for x, y in zip(rgb_left.convert('L').getdata(), rgb_right.convert('L').getdata())) / pixels
    c1, c2 = (0.01 * 255) ** 2, (0.03 * 255) ** 2
    global_ssim = ((2 * mean_a * mean_b + c1) * (2 * covariance + c2)) / ((mean_a ** 2 + mean_b ** 2 + c1) * (var_a + var_b + c2))
    return diff, {
        'mae_rgb_0_255': round(mae, 6),
        'changed_pixel_fraction_gt16': round(changed / pixels, 8),
        'psnr_db': None if psnr is None else round(psnr, 6),
        'global_luma_ssim': round(global_ssim, 8),
        'metric_note': 'Global grayscale SSIM is a descriptive statistic; no threshold or visual verdict is applied.'
    }


def native_insets_compatible(native):
    if not native.get('systemInsetsAvailable'):
        return False, 'native WindowInsets unavailable'
    details = native.get('systemBarsInsetsPx')
    if not details:
        return False, 'native system-bar insets missing from sidecar'
    density = fixture['screen']['density']
    expected = fixture['web']['systemInsetsDp']
    actual_top = details.get('top', 0) / density
    actual_bottom = details.get('bottom', 0) / density
    if abs(actual_top - expected['top']) > 0.5 or abs(actual_bottom - expected['bottom']) > 0.5:
        return False, f'native insets {actual_top:g}/{actual_bottom:g}dp differ from fixture {expected["top"]}/{expected["bottom"]}dp'
    return True, 'system insets match fixture'


report = {
    'schemaVersion': 1,
    'fixtureId': fixture['fixtureId'],
    'fixtureSha256': fixture_sha,
    'status': 'comparison evidence only; human visual review and explicit acceptance evidence required',
    'resizedOrRegistered': False,
    'pairCount': 0,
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
    pair = {
        'file': name,
        'web': {'sha256': web_entry.get('sha256'), 'widthPx': web_entry.get('widthPx'), 'heightPx': web_entry.get('heightPx'), 'stateId': web_entry.get('stateId')},
        'native': {'sha256': native_entry.get('sha256'), 'widthPx': native_entry.get('width'), 'heightPx': native_entry.get('height')},
        'stateEqual': web_entry.get('state') == native_entry.get('state'),
        'fixtureEqual': web_entry.get('fixtureId') == native_entry.get('fixtureId') == fixture['fixtureId'],
        'systemInsets': None,
        'visualVerdict': 'not accepted; review required'
    }
    if not pair['stateEqual']:
        pair['blocker'] = 'web/native app state differs'
        report['blockers'].append(f'{name}: {pair["blocker"]}')
    insets_ok, inset_note = native_insets_compatible(native_entry)
    pair['systemInsets'] = {'compatible': insets_ok, 'note': inset_note}
    if not insets_ok:
        report['blockers'].append(f'{name}: {inset_note}')

    with Image.open(web_path) as web_image, Image.open(native_path) as native_image:
        pair['web']['widthPx'], pair['web']['heightPx'] = web_image.size
        pair['native']['widthPx'], pair['native']['heightPx'] = native_image.size
        if web_image.size != native_image.size:
            pair['blocker'] = f'geometry differs ({web_image.width}x{web_image.height} vs {native_image.width}x{native_image.height}); no resize performed'
            report['blockers'].append(f'{name}: {pair["blocker"]}')
            report['pairs'].append(pair)
            continue
        diff, pair['metrics'] = pixel_metrics(web_image, native_image)
        overlay = Image.blend(web_image.convert('RGBA'), native_image.convert('RGBA'), 0.5)
        heat = ImageEnhance.Contrast(diff.convert('RGB')).enhance(4.0)
        heat = ImageChops.offset(heat, 0, 0)
        overlay_path = a.out / 'overlays' / name
        heat_path = a.out / 'heatmaps' / name
        overlay_path.parent.mkdir(parents=True, exist_ok=True)
        heat_path.parent.mkdir(parents=True, exist_ok=True)
        overlay.save(overlay_path)
        heat.save(heat_path)
        pair['overlay'] = f'overlays/{name}'
        pair['differenceHeatmap'] = f'heatmaps/{name}'
        pair['pixelComparison'] = 'same-size direct pixel coordinates; no resize or registration'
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
