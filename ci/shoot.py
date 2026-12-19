#!/usr/bin/env python3
"""Drive the real HADAF APK on an emulator and capture what it draws.

No mock-ups, no HTML: this script taps the installed application through
uiautomator (by Persian label, so it follows the UI rather than fixed pixels)
and writes adb screencaps. If a label is not found it logs every text node it
could see, so the failure is diagnosable from the job log alone.
"""
import os
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET
from pathlib import Path

OUT = Path("design-previews/app/shots")
PKG = "com.hadaf.app"
APK = os.environ.get("APK", "app/build/outputs/apk/debug/app-debug.apk")


def sh(cmd, timeout=120):
    return subprocess.run(cmd, shell=True, capture_output=True, text=True, timeout=timeout)


def log(msg):
    print(msg, flush=True)


def wait_boot():
    sh("adb wait-for-device", timeout=300)
    for _ in range(90):
        if "1" in sh("adb shell getprop sys.boot_completed").stdout:
            break
        time.sleep(2)
    sh("adb shell settings put global window_animation_scale 0")
    sh("adb shell settings put global transition_animation_scale 0")
    sh("adb shell settings put global animator_duration_scale 0")
    sh("adb shell wm dismiss-keyguard")
    time.sleep(2)
    log("boot ok: " + sh("adb shell getprop ro.build.version.release").stdout.strip())


def texts():
    """Every visible label, in reading order. Doubles as the debug dump."""
    sh("adb shell uiautomator dump /sdcard/ui.xml --compressed")
    raw = sh("adb shell cat /sdcard/ui.xml").stdout
    if "<hierarchy" not in raw:
        return []
    raw = raw[raw.index("<hierarchy"):]
    try:
        root = ET.fromstring(raw)
    except ET.ParseError:
        return []
    out = []
    for node in root.iter("node"):
        label = (node.get("text") or "").strip() or (node.get("content-desc") or "").strip()
        if not label:
            continue
        m = re.findall(r"\d+", node.get("bounds") or "")
        if len(m) != 4:
            continue
        x1, y1, x2, y2 = (int(v) for v in m)
        out.append((label, (x1 + x2) // 2, (y1 + y2) // 2))
    return out


def find(label, visible):
    for text, x, y in visible:
        if label == text:
            return x, y
    for text, x, y in visible:
        if label in text:
            return x, y
    return None


def tap(label, wait=1.6, visible=None):
    visible = visible or texts()
    point = find(label, visible)
    if not point:
        log("  ! tap miss: %r" % label)
        log("    visible: " + " | ".join(t for t, _, _ in visible)[:1200])
        return False
    sh("adb shell input tap %d %d" % point)
    time.sleep(wait)
    return True


def back(wait=1.2):
    sh("adb shell input keyevent 4")
    time.sleep(wait)


def shot(name):
    data = subprocess.run("adb exec-out screencap -p", shell=True, capture_output=True).stdout
    if len(data) < 10000:
        log("  ! empty screencap for " + name)
        return False
    OUT.mkdir(parents=True, exist_ok=True)
    (OUT / (name + ".png")).write_bytes(data)
    log("  + %s.png (%d B)" % (name, len(data)))
    return True


def main():
    OUT.mkdir(parents=True, exist_ok=True)
    for old in OUT.glob("*.png"):
        old.unlink()
    wait_boot()

    install = sh("adb install -r -g " + APK, timeout=300)
    if install.returncode != 0:
        log(install.stdout + install.stderr)
        return 1
    sh("adb shell pm clear " + PKG)
    sh("adb shell am start -W -n %s/.MainActivity" % PKG, timeout=120)
    time.sleep(8)

    shot("01-welcome")
    tap("ورود به آتلیه هدف", wait=6)
    shot("02-home")

    # each studio: overview -> first exercise briefing -> arena
    for studio, prefix in [("بینایی", "03-vision"), ("تایپ", "04-type"),
                           ("تندخوانی", "05-read"), ("تمرکز", "06-brain")]:
        if not tap(studio, wait=3):
            back(2)
            continue
        shot(prefix + "-lab")
        visible = texts()
        opened = False
        for label, _, _ in visible:
            if len(label) > 18 and "تمرین" not in label and "آزمایشگاه" not in label:
                if tap(label, wait=3):
                    opened = True
                    break
        if opened:
            shot(prefix + "-brief")
            if tap("شروع", wait=8):
                shot(prefix + "-arena")
                back(2)
            back(2)
        back(2)

    # dock destinations
    for label, name in [("پیشرفت", "07-analytics"), ("برنامه", "08-library"),
                        ("تنظیمات", "09-settings")]:
        if tap(label, wait=3):
            shot(name)
    tap("خانه", wait=3)
    shot("10-home-return")

    # the offline vault view is the deepest settings state
    tap("تنظیمات", wait=3)
    sh("adb shell input swipe 540 1800 540 700 320")
    time.sleep(1.5)
    shot("11-settings-vault")

    log("captured %d screenshots" % len(list(OUT.glob("*.png"))))
    return 0


if __name__ == "__main__":
    sys.exit(main())
