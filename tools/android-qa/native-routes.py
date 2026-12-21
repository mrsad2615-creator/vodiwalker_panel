#!/usr/bin/env python3
"""Exercise real settings routes on a fresh CI emulator; save evidence for comparison.

Navigation and screenshots do not prove visual parity or exercise every control. Never
runs on a user's device. No permissions or settings are changed by this script.
"""
import re
import subprocess
import time
import xml.etree.ElementTree as ET
from pathlib import Path

OUT = Path('qa-output/android/routes')
OUT.mkdir(parents=True, exist_ok=True)
PACKAGE = 'com.dynova.island.motion202612c'


def adb(*args, binary=False):
    result = subprocess.run(['adb', *args], check=True, stdout=subprocess.PIPE, stderr=subprocess.PIPE)
    return result.stdout if binary else result.stdout.decode('utf-8', errors='replace')


def dump(name):
    adb('shell', 'uiautomator', 'dump', '/sdcard/dynova-routes.xml')
    data = adb('exec-out', 'cat', '/sdcard/dynova-routes.xml', binary=True)
    (OUT / f'{name}.xml').write_bytes(data)
    return ET.fromstring(data)


def bounds(node):
    found = re.fullmatch(r'\[(\d+),(\d+)\]\[(\d+),(\d+)\]', node.get('bounds', ''))
    return tuple(map(int, found.groups())) if found else (0, 0, 0, 0)


def find(root, labels):
    candidates = []
    for node in root.iter():
        if node.get('text', '').strip() in labels or node.get('content-desc', '').strip() in labels:
            x1, y1, x2, y2 = bounds(node)
            if x2 > x1 and y2 > y1 and y2 < HEIGHT - 150:
                candidates.append(((x1 + x2) // 2, (y1 + y2) // 2))
    return candidates[0] if candidates else None


def tap(xy):
    adb('shell', 'input', 'tap', str(xy[0]), str(xy[1]))
    time.sleep(2)


def seek(labels, name):
    for attempt in range(7):
        root = dump(f'{name}-seek-{attempt}')
        pos = find(root, labels)
        if pos:
            return pos
        adb('shell', 'input', 'swipe', str(WIDTH // 2), str(int(HEIGHT * .72)),
            str(WIDTH // 2), str(int(HEIGHT * .32)), '400')
        time.sleep(1)
    raise RuntimeError(f'Could not find route {name}: {labels}')


size = adb('shell', 'wm', 'size')
match = re.search(r'(\d+)x(\d+)', size)
if not match:
    raise RuntimeError(f'Cannot detect screen size: {size}')
WIDTH, HEIGHT = map(int, match.groups())
adb('shell', 'am', 'force-stop', PACKAGE)
adb('shell', 'am', 'start', '-W', '-n', f'{PACKAGE}/com.dynova.island.MainActivity')
time.sleep(8)
# Choose the Home shortcut (above the floating dock).
tap(seek(('تنظیمات', 'Settings'), 'settings-shortcut'))

routes = [
    ('titanium', ('جزیرهٔ تیتانیوم', 'Titanium Island'), ('حالت مستقل، درون DYNOVA', 'A separate mode inside DYNOVA')),
    ('legacy', ('امکانات تازهٔ جزیرهٔ قبلی', 'Original island additions'), ('امکانات جزیرهٔ قبلی', 'Additions without removing the original design')),
    ('profiles', ('نمایه‌های ذخیره‌شده', 'Saved island profiles'), ('نمایه‌های جزیره', 'Island profiles')),
    ('appearance', ('ظاهر و زبان', 'Appearance & language'), ('ظاهر و شیشه مایع', 'Appearance & Liquid Glass')),
    ('music', ('موسیقی', 'Music'), ('موتور موسیقی DYNOVA', 'DYNOVA Music Engine')),
    ('notifications', ('اعلان‌ها', 'Notifications'), ('مدیریت اعلان‌ها و حریم خصوصی', 'Notifications & Privacy')),
    ('customization', ('جایگاه و ژست‌ها', 'Position & gestures'), ('موتورها و شخصی‌سازی کپسول', 'Engines & Customization')),
    ('permissions', ('دسترسی‌ها', 'Permissions'), ('فقط دسترسی‌های موردنیاز را فعال کنید', 'Enable only the access you need')),
    ('diagnostics', ('عیب‌یابی', 'Diagnostics'), ('عیب‌یابی و سلامت موتور', 'Engine Diagnostics')),
]
for name, entry, title in routes:
    tap(seek(entry, name))
    root = dump(name)
    found = ' '.join(n.get('text', '') + ' ' + n.get('content-desc', '') for n in root.iter())
    if not any(label in found for label in title):
        raise RuntimeError(f'Route {name} did not show expected heading: {found[:1400]}')
    (OUT / f'{name}.png').write_bytes(adb('exec-out', 'screencap', '-p', binary=True))
    print(f'Native route opened: {name}', flush=True)
    adb('shell', 'input', 'keyevent', 'KEYCODE_BACK')
    time.sleep(2)
print('All settings routes opened. Visual and interaction parity remain separate checks.', flush=True)
