#!/usr/bin/env bash
# Exploratory capture only; this is not a widget placement or accessibility test.
set -euo pipefail
mkdir -p widget-captures
adb install -r android/app/build/outputs/apk/debug/app-debug.apk
adb shell am start -n app.kairos.productivity/.MainActivity
sleep 25
adb shell input keyevent KEYCODE_HOME
sleep 4
adb exec-out screencap -p > widget-captures/home.png
# Use an empty area of the home screen to open the launcher context menu.
size=$(adb shell wm size | tail -1 | tr -d '\r' | sed 's/.*: //')
w=${size%x*}; h=${size#*x}
adb shell input swipe "$((w / 2))" "$((h / 3))" "$((w / 2))" "$((h / 3))" 1500
sleep 3
adb shell uiautomator dump /sdcard/kairos-window.xml >/dev/null
adb shell cat /sdcard/kairos-window.xml > widget-captures/launcher-menu.xml
adb exec-out screencap -p > widget-captures/launcher-menu.png
# Find a launcher menu item, not an app screen or fabricated mock-up.
coords=$(python3 - <<'PY'
import xml.etree.ElementTree as ET, re
r=ET.parse('widget-captures/launcher-menu.xml').getroot()
for n in r.iter('node'):
    text=(n.get('text','')+' '+n.get('content-desc','')).lower()
    if 'widgets' not in text and 'ویجت' not in text:
        continue
    b=re.findall(r'\d+',n.get('bounds',''))
    if len(b)==4:
        a,b_,c,d=map(int,b); print((a+c)//2,(b_+d)//2); break
PY
)
if [ -n "$coords" ]; then
    adb shell input tap $coords
    sleep 5
    adb shell uiautomator dump /sdcard/kairos-picker.xml >/dev/null
    adb shell cat /sdcard/kairos-picker.xml > widget-captures/widget-picker.xml
    adb exec-out screencap -p > widget-captures/widget-picker.png
else
    echo 'Launcher widgets menu was not found; inspect captured screenshots.' >&2
    exit 1
fi
