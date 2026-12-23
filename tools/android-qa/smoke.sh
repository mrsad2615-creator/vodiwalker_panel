#!/usr/bin/env bash
# Runs only against a fresh CI emulator, never against a user's device.
set -euo pipefail
package=com.dynova.island.motion202612c
apk=DYNOVA/dynova/app/build/outputs/apk/debug/app-debug.apk
mkdir -p qa-output/android
adb wait-for-device
# Preserve diagnostics even when a tap, accessibility assertion, or live-inset validation fails.
# The upload step runs with `if: always()`, so this keeps independent failure evidence available.
collect_failure_evidence() {
  set +e
  adb get-state >/dev/null 2>&1 || return 0
  adb logcat -d -v threadtime > qa-output/android/logcat.txt 2>&1
  adb shell dumpsys activity activities > qa-output/android/activity-state.txt 2>&1
  adb shell dumpsys window windows > qa-output/android/window-state.txt 2>&1
  adb exec-out screencap -p > qa-output/android/failure.png 2>/dev/null
}
trap collect_failure_evidence EXIT
# The headless API 31 AVD reported a zero navigation-bar inset in its default mode. Configure
# Android's real three-button SystemUI overlay so the test measures that mode's platform inset;
# never synthesize inset values.
adb shell cmd overlay enable-exclusive --user 0 --category com.android.internal.systemui.navbar.threebutton
adb shell settings put secure navigation_mode 0
printf 'API 31 navigation mode: %s\n' "$(adb shell settings get secure navigation_mode | tr -d '\r')"
adb shell cmd overlay list --user 0 | grep -A 8 -B 2 'com.android.internal.systemui.navbar' || true
adb shell settings put global window_animation_scale 1
adb shell settings put global transition_animation_scale 1
adb shell settings put global animator_duration_scale 1
adb install -r "$apk"
adb logcat -c
adb shell am start -W -n "$package/com.dynova.island.MainActivity" | tee qa-output/android/startup.txt
sleep 12
pid=$(adb shell pidof "$package" | tr -d '\r')
if [[ -z "$pid" ]]; then
  adb logcat -d > qa-output/android/logcat.txt
  echo '::error::App exited during initial launch'
  exit 1
fi
adb shell uiautomator dump /sdcard/window.xml >/dev/null
adb pull /sdcard/window.xml qa-output/android/home.xml >/dev/null
# The two shortcut rows can straddle the fold on a short emulator viewport.
# Keep the original XML for shortcut taps and inspect the scrolled viewport as well.
adb exec-out screencap -p > qa-output/android/home.png
read -r width height < <(adb shell wm size | tr -d '\r' | tail -1 | sed -E 's/.* ([0-9]+)x([0-9]+)/\1 \2/')
adb shell input swipe "$((width / 2))" "$((height * 73 / 100))" "$((width / 2))" "$((height * 45 / 100))" 350
sleep 1
adb shell uiautomator dump /sdcard/home-scrolled.xml >/dev/null
adb pull /sdcard/home-scrolled.xml qa-output/android/home-scrolled.xml >/dev/null
python3 - <<'PYTEST'
import xml.etree.ElementTree as ET
labels = ' '.join(n.get('text', '') + ' ' + n.get('content-desc', '')
                  for view in ('home', 'home-scrolled')
                  for n in ET.parse(f'qa-output/android/{view}.xml').iter())
for fa, en in [('فعالیت', 'Activities'), ('تنظیمات', 'Settings'), ('دسترسی', 'Access'), ('عیب', 'Diagnostics')]:
    if fa not in labels and en not in labels:
        raise SystemExit(f'Missing accessible home shortcut after scrolling: {en}')
print('Home shortcuts are present in the accessibility tree')
PYTEST
adb shell input swipe "$((width / 2))" "$((height * 40 / 100))" "$((width / 2))" "$((height * 80 / 100))" 350
sleep 1
adb shell uiautomator dump /sdcard/window.xml >/dev/null
adb pull /sdcard/window.xml qa-output/android/home.xml >/dev/null
# Open the actual settings screen through its accessible Home shortcut.
coords=$(python3 - <<'PYTEST'
import re, xml.etree.ElementTree as ET
root = ET.parse('qa-output/android/home.xml').getroot()
for node in root.iter():
    label = node.get('content-desc', '') or node.get('text', '')
    if label.strip() in ('تنظیمات', 'Settings'):
        bounds = re.fullmatch(r'\[(\d+),(\d+)\]\[(\d+),(\d+)\]', node.get('bounds', ''))
        if bounds:
            x1, y1, x2, y2 = map(int, bounds.groups())
            if x2 > x1 and y2 > y1:
                print((x1 + x2) // 2, (y1 + y2) // 2)
                break
else:
    raise SystemExit('Settings shortcut bounds not found')
PYTEST
)
adb shell input tap $coords
sleep 4
adb shell uiautomator dump /sdcard/settings.xml >/dev/null
adb pull /sdcard/settings.xml qa-output/android/settings.xml >/dev/null
python3 - <<'PYTEST'
import xml.etree.ElementTree as ET
root = ET.parse('qa-output/android/settings.xml').getroot()
labels = ' '.join((n.get('text', '') + ' ' + n.get('content-desc', '')) for n in root.iter())
for fa, en in [('تم', 'Theme'), ('صدا', 'Sound'), ('زبان', 'Language')]:
    if fa not in labels and en not in labels:
        raise SystemExit(f'Missing live settings summary: {en}')
print('Settings summary and navigation checks passed')
PYTEST
adb exec-out screencap -p > qa-output/android/settings.png
adb shell input keyevent KEYCODE_BACK
sleep 2
# Navigate to the actual activity screen and capture its native profile controls.
adb shell uiautomator dump /sdcard/home-again.xml >/dev/null
adb pull /sdcard/home-again.xml qa-output/android/home-again.xml >/dev/null
coords=$(python3 - <<'PYTEST'
import re, xml.etree.ElementTree as ET
root = ET.parse('qa-output/android/home-again.xml').getroot()
for node in root.iter():
    label = node.get('content-desc', '') or node.get('text', '')
    if label.strip() in ('فعالیت‌ها', 'Activities'):
        bounds = re.fullmatch(r'\[(\d+),(\d+)\]\[(\d+),(\d+)\]', node.get('bounds', ''))
        if bounds:
            x1, y1, x2, y2 = map(int, bounds.groups())
            if x2 > x1 and y2 > y1:
                print((x1 + x2) // 2, (y1 + y2) // 2)
                break
else:
    raise SystemExit('Activities shortcut bounds not found')
PYTEST
)
adb shell input tap $coords
sleep 4
adb shell uiautomator dump /sdcard/activities.xml >/dev/null
adb pull /sdcard/activities.xml qa-output/android/activities.xml >/dev/null
python3 - <<'PYTEST'
import xml.etree.ElementTree as ET
root = ET.parse('qa-output/android/activities.xml').getroot()
labels = ' '.join((n.get('text', '') + ' ' + n.get('content-desc', '')) for n in root.iter())
if 'شخصی‌سازی مستقل فعالیت‌ها' not in labels and 'INDIVIDUAL ACTIVITY STYLES' not in labels:
    raise SystemExit('Activity profile screen did not open')
print('Native activity profile screen opened')
PYTEST
adb exec-out screencap -p > qa-output/android/activities.png
adb shell input keyevent KEYCODE_BACK
sleep 2
# Exercise scrolling and the back/resume lifecycle on a clean emulator.
adb shell input swipe 500 1700 500 650 450
sleep 3
adb exec-out screencap -p > qa-output/android/scrolled.png
adb shell input keyevent KEYCODE_HOME
sleep 2
adb shell am start -W -n "$package/com.dynova.island.MainActivity" > qa-output/android/resume.txt
sleep 6
if ! adb shell pidof "$package" >/dev/null; then
  adb logcat -d > qa-output/android/logcat.txt
  echo '::error::App exited after background and resume'
  exit 1
fi
adb shell dumpsys gfxinfo "$package" framestats > qa-output/android/gfxinfo.txt
grep -E 'Total frames rendered:|Janky frames:|50th percentile:|90th percentile:|95th percentile:|99th percentile:' qa-output/android/gfxinfo.txt | head -n 6 || true
adb logcat -d -v brief > qa-output/android/logcat.txt
python3 tools/android-qa/verify-window-insets.py qa-output/android/logcat.txt qa-output/android/window-insets.json
if grep -A 8 'FATAL EXCEPTION' qa-output/android/logcat.txt | grep -Fq "Process: $package"; then
  echo '::error::Fatal exception in app during smoke test'
  exit 1
fi
if ! grep -qi 'DYNOVA' qa-output/android/home.xml; then
  echo '::error::Home UI does not contain the expected app label'
  exit 1
fi
echo 'Android launch, scroll and resume smoke checks passed'
