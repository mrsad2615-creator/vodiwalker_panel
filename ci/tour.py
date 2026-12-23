#!/usr/bin/env python3
"""Record the installed APK doing a short, real tour — no mock-ups.

The screenshot walk stops at stills; a still cannot show that a card expands,
a trial starts or a chart draws. This records the device screen while the same
uiautomator taps drive the app, then pulls the MP4 into the preview so the real
application can be watched in a browser without installing anything.
"""
import subprocess
import sys
import time
from pathlib import Path

import shoot
from shoot import back, go_home, log, scroll_to, sh, tap, texts, dismiss_dialogs, find

DEVICE_FILE = "/sdcard/hadaf-tour.mp4"
OUT = Path("design-previews/app/captures/hadaf-tour.mp4")
LIMIT = 75           # enough for the whole tour, small enough to commit
SIZE = "480x1040"    # same aspect as 1080x2340; both sides divide by 16


def start_recording():
    sh("adb shell rm -f %s" % DEVICE_FILE)
    proc = subprocess.Popen(
        "adb shell screenrecord --time-limit %d --bit-rate 1200000 --size %s %s"
        % (LIMIT, SIZE, DEVICE_FILE),
        shell=True,
    )
    time.sleep(3)
    log("recording started")
    return proc


def stop_recording(proc):
    sh("adb shell pkill -INT screenrecord")
    try:
        proc.wait(timeout=25)
    except subprocess.TimeoutExpired:
        proc.kill()
    time.sleep(2)
    pulled = sh("adb pull %s /tmp/hadaf-tour.mp4" % DEVICE_FILE, timeout=120)
    log(pulled.stdout.strip() or pulled.stderr.strip())
    src = Path("/tmp/hadaf-tour.mp4")
    if not src.exists() or src.stat().st_size < 200_000:
        log("! no usable recording")
        return False
    OUT.parent.mkdir(parents=True, exist_ok=True)
    OUT.write_bytes(src.read_bytes())
    log("+ %s (%.1f MB)" % (OUT, OUT.stat().st_size / 1e6))
    return True


def tour():
    shoot.wait_boot()
    sh("adb shell am force-stop %s" % shoot.PKG)
    sh("adb shell monkey -p %s -c android.intent.category.LAUNCHER 1" % shoot.PKG)
    time.sleep(9)
    dismiss_dialogs()

    go_home()
    time.sleep(2)                      # home, hero, streak row
    scroll_to("بینایی")
    time.sleep(1.2)
    tap("بینایی", wait=3.5)            # studio opens
    time.sleep(1.5)
    scroll_to("تشخیص پیرامونی (UFOV)")
    tap("تشخیص پیرامونی (UFOV)", wait=3.5)
    time.sleep(1.5)
    tap("شروع", wait=8)                # the arena counts down and runs
    # actually play a little: probe the arena so the recording shows a trial
    for x, y in ((540, 800), (300, 1000), (780, 1000)):
        sh("adb shell input tap %d %d" % (x, y))
        time.sleep(2.2)
    go_home()
    time.sleep(1.2)
    tap("پیشرفت", wait=4)              # analytics draws with the recorded sessions
    time.sleep(2.5)
    sh("adb shell input swipe 540 1750 540 900 380")
    time.sleep(1.8)
    go_home()
    time.sleep(1)
    tap("کتابخانه", wait=4)
    time.sleep(2)
    go_home()
    time.sleep(1)
    tap("تنظیمات", wait=4)
    time.sleep(2.5)
    back()
    time.sleep(1)


def main():
    proc = start_recording()
    ok = False
    try:
        tour()
        ok = True
    except Exception as exc:          # a failed tap must not lose the recording
        log("! tour error: %s" % exc)
    finally:
        saved = stop_recording(proc)
    # a partly failed walk still yields usable footage; only a missing file fails
    return 0 if saved else 1


if __name__ == "__main__":
    sys.exit(main())
