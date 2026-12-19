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
import unicodedata
import xml.etree.ElementTree as ET
from pathlib import Path

OUT = Path("design-previews/app/shots")
PKG = "com.hadaf.app"
APK = os.environ.get("APK", "app/build/outputs/apk/debug/app-debug.apk")
MIN_SHOTS = int(os.environ.get("MIN_SHOTS", "16"))

ANR_HINTS = ("isn't responding", "is not responding", "پاسخ نمی‌دهد", "باز نمی‌شود")


def sh(cmd, timeout=150):
    return subprocess.run(cmd, shell=True, capture_output=True, text=True, timeout=timeout)


def log(msg):
    print(msg, flush=True)


def norm(text):
    """Persian labels differ by ZWNJ, Arabic/Persian yeh and kaf, and spacing."""
    text = unicodedata.normalize("NFC", text or "")
    text = text.replace("\u200c", "").replace("\u200f", "").replace("\u200e", "")
    text = text.replace("ي", "ی").replace("ك", "ک").replace("ۀ", "ه")
    return re.sub(r"\s+", " ", text).strip()


def wait_boot():
    sh("adb wait-for-device", timeout=300)
    for _ in range(90):
        if "1" in sh("adb shell getprop sys.boot_completed").stdout:
            break
        time.sleep(2)
    for setting in ("window_animation_scale", "transition_animation_scale", "animator_duration_scale"):
        sh("adb shell settings put global %s 0" % setting)
    # the launcher ANRs on swiftshader and its dialog swallows every tap
    sh("adb shell pm disable-user --user 0 com.google.android.apps.nexuslauncher")
    sh("adb shell am force-stop com.google.android.apps.nexuslauncher")
    sh("adb shell wm dismiss-keyguard")
    sh("adb shell settings put secure show_ime_with_hard_keyboard 0")
    time.sleep(2)
    log("boot ok: android " + sh("adb shell getprop ro.build.version.release").stdout.strip())


def texts():
    """Every visible label with its tap point; also the debug dump."""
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


def dismiss_dialogs(visible=None):
    """Close any 'app isn't responding' sheet so it cannot eat the next tap."""
    for _ in range(3):
        visible = visible or texts()
        hit = [v for v in visible if any(h in v[0] for h in ANR_HINTS)]
        if not hit:
            return visible
        log("  ! dismissing system dialog: %r" % hit[0][0][:60])
        sh("adb shell input keyevent 4")
        time.sleep(1.2)
        for label in ("Wait", "انتظار", "Close app", "بستن برنامه"):
            point = find(label, visible)
            if point:
                sh("adb shell input tap %d %d" % point)
                time.sleep(1.2)
                break
        visible = None
    return texts()


def find(label, visible):
    target = norm(label)
    for text, x, y in visible:
        if norm(text) == target:
            return x, y
    for text, x, y in visible:
        if target in norm(text):
            return x, y
    return None


def tap(label, wait=1.6, visible=None):
    visible = dismiss_dialogs(visible)
    point = find(label, visible)
    if not point:
        log("  ! tap miss: %r" % label)
        log("    visible: " + " | ".join(t for t, _, _ in visible)[:1400])
        return False
    sh("adb shell input tap %d %d" % point)
    time.sleep(wait)
    return True


def back(wait=1.1):
    sh("adb shell input keyevent 4")
    time.sleep(wait)


LAST = {"hash": None, "name": None}


def shot(name):
    dismiss_dialogs()
    data = subprocess.run("adb exec-out screencap -p", shell=True, capture_output=True).stdout
    if len(data) < 10000:
        log("  ! empty screencap for " + name)
        return False
    import hashlib
    digest = hashlib.sha256(data).hexdigest()
    if digest == LAST["hash"]:
        log("  = %s.png identical to %s — skipped" % (name, LAST["name"]))
        return False
    LAST["hash"], LAST["name"] = digest, name
    OUT.mkdir(parents=True, exist_ok=True)
    (OUT / (name + ".png")).write_bytes(data)
    log("  + %s.png (%d B)" % (name, len(data)))
    return True


def go_home():
    """Back out until the dock is on screen (studios are immersive)."""
    for _ in range(5):
        visible = dismiss_dialogs()
        if find("پیشرفت", visible) and find("خانه", visible):
            break
        back(1.4)
    # a retained scroll position is why the next studio tap missed: reset it
    for _ in range(3):
        sh("adb shell input swipe 540 700 540 1900 260")
        time.sleep(0.6)
    return True


def on_screen(label, visible):
    point = find(label, visible)
    if not point:
        return False
    # a node below the fold cannot be tapped
    return 120 < point[1] < 2150


def scroll_to(label, tries=4):
    """Studio cards and exercise lists start below the fold."""
    for _ in range(tries):
        visible = dismiss_dialogs()
        if on_screen(label, visible):
            return True
        sh("adb shell input swipe 540 1650 540 950 320")
        time.sleep(1.3)
    return on_screen(label, dismiss_dialogs())


def open_studio(studio, prefix, exercise):
    scroll_to(studio)
    if not tap(studio, wait=3):
        go_home()
        return
    shot(prefix + "-lab")
    scroll_to(exercise)
    if not tap(exercise, wait=3):
        go_home()
        return
    shot(prefix + "-brief")
    if tap("شروع", wait=9):
        shot(prefix + "-arena")
    go_home()


def main():
    OUT.mkdir(parents=True, exist_ok=True)
    for old in OUT.glob("*.png"):
        old.unlink()
    wait_boot()

    install = sh("adb install -r -g " + APK, timeout=400)
    if install.returncode != 0:
        log(install.stdout + install.stderr)
        return 1
    sh("adb shell pm clear " + PKG)
    sh("adb shell am start -W -n %s/.MainActivity" % PKG, timeout=150)
    time.sleep(10)

    # --- onboarding, both palettes -------------------------------------------
    shot("01-welcome-light")
    if tap("شب مخملی گرم", wait=2.5):
        shot("02-welcome-dark")
        tap("کتان خام لطیف", wait=2.5)
    tap("ورود به آتلیه هدف", wait=7)
    shot("03-home-empty")

    # --- each studio: list, briefing, arena ---------------------------------
    plan = [
        ("بینایی", "04-vision", "جستجوی دیداری"),
        ("تایپ", "05-type", "اسپرینت زمان‌سنجی"),
        ("تندخوانی", "06-read", "ارائه سریالی"),
        ("تمرکز", "07-brain", "حافظه کاری"),
    ]
    for studio, prefix, exercise in plan:
        scroll_to(studio)
        if not tap(studio, wait=3):
            go_home()
            continue
        shot(prefix + "-list")
        opened = False
        if scroll_to(exercise) and tap(exercise, wait=3.5):
            opened = True
        elif tap("شروع", wait=3.5):
            # the card's own action is enough to reach the arena
            opened = True
        if not opened:
            go_home()
            continue
        shot(prefix + "-brief")
        tap("شروع تمرین اصلی", wait=3)
        if tap("شروع", wait=11):
            shot(prefix + "-arena")
            # finish whatever the arena offers so the report screen is reachable
            for label in ("پایان نوبت", "ثبت و پایان", "ثبت توالی", "بررسی پاسخ", "پایان تمرین",
                          "ثبت", "پایان", "ادامه", "رد شدن", "بازگشت به فهرست"):
                if tap(label, wait=4):
                    break
            else:
                go_home()
                continue
            shot(prefix + "-report")
        go_home()

    # --- a finished session changes the home screen --------------------------
    shot("08-home-with-history")

    # --- analytics and the assessment battery --------------------------------
    if tap("پیشرفت", wait=4):
        shot("09-analytics")
        sh("adb shell input swipe 540 1750 540 800 300")
        time.sleep(1.5)
        shot("10-analytics-lower")
        if tap("آزمون جامع", wait=7) or tap("شروع", wait=7):
            shot("11-assessment")
        go_home()

    # --- library tabs --------------------------------------------------------
    if tap("برنامه", wait=4):
        shot("12-library-evidence")
        for label, name in (("برنامه‌ساز", "13-library-planner"), ("نقاط عطف", "14-library-milestones")):
            if tap(label, wait=3):
                shot(name)
        go_home()

    # --- settings, including the vault and both palettes ---------------------
    if tap("تنظیمات", wait=4):
        shot("15-settings-top")
        sh("adb shell input swipe 540 1900 540 750 300")
        time.sleep(1.5)
        shot("16-settings-vault")
        sh("adb shell input swipe 540 1900 540 700 300")
        time.sleep(1.5)
        shot("17-settings-danger")
        if tap("شب مخملی گرم", wait=3):
            shot("18-settings-dark")
            go_home()
            shot("19-home-dark")
            tap("تنظیمات", wait=3)
            tap("کتان خام لطیف", wait=3)
        go_home()

    captured = sorted(p.name for p in OUT.glob("*.png"))
    log("captured %d: %s" % (len(captured), ", ".join(captured)))
    if len(captured) < MIN_SHOTS:
        log("!! fewer screens than expected (%d < %d)" % (len(captured), MIN_SHOTS))
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
