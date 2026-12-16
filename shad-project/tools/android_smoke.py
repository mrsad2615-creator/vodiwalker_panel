#!/usr/bin/env python3
"""Install and launch a SHAD APK on an Android emulator without live credentials.

This script is intentionally offline: it disables Wi-Fi/mobile data before launch.
It captures package state, foreground activity, UI hierarchy, screenshots and logcat.
It does not log in, send messages, or claim live server compatibility.
"""
from __future__ import annotations

import argparse
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import sys
import time

PACKAGE = "ir.medu.shad"
ACTIVITY = "org.rbmain.ui.LaunchActivity"


def adb_path() -> str:
    found = shutil.which("adb")
    if found:
        return found
    home = os.environ.get("ANDROID_HOME") or os.environ.get("ANDROID_SDK_ROOT")
    if home and (Path(home) / "platform-tools/adb").exists():
        return str(Path(home) / "platform-tools/adb")
    raise RuntimeError("adb not found; set ANDROID_HOME or add platform-tools to PATH")


class Device:
    def __init__(self, serial: str | None):
        self.base = [adb_path()]
        if serial:
            self.base += ["-s", serial]

    def run(self, *args: str, check: bool = False, timeout: int = 60) -> subprocess.CompletedProcess:
        result = subprocess.run(self.base + list(args), stdout=subprocess.PIPE, stderr=subprocess.STDOUT, timeout=timeout, check=False)
        if check and result.returncode:
            raise RuntimeError(f"adb {' '.join(args)} failed ({result.returncode}): {result.stdout.decode('utf-8', 'replace')[-4000:]}")
        return result

    def text(self, *args: str, check: bool = False, timeout: int = 60) -> str:
        return self.run(*args, check=check, timeout=timeout).stdout.decode("utf-8", "replace")


def write(path: Path, data: str | bytes) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_bytes(data.encode("utf-8", "replace") if isinstance(data, str) else data)


def foreground(device: Device) -> tuple[bool, str]:
    output = device.text("shell", "dumpsys", "activity", "activities")
    focused = [line.strip() for line in output.splitlines() if re.search(r"mResumedActivity|topResumedActivity|mFocusedActivity|mCurrentFocus", line, re.I)]
    return any(PACKAGE in line for line in focused), "\n".join(focused)


def wait_foreground(device: Device, seconds: int = 45) -> tuple[bool, str]:
    deadline = time.monotonic() + seconds
    last = ""
    while time.monotonic() < deadline:
        ok, last = foreground(device)
        if ok:
            return True, last
        time.sleep(2)
    return False, last


def process(device: Device) -> str:
    output = device.text("shell", "pidof", PACKAGE)
    if output.strip().isdigit():
        return output.strip()
    for line in device.text("shell", "ps", "-A").splitlines():
        if line.strip().endswith(PACKAGE):
            return line.strip()
    return ""


def capture(device: Device, output: Path, label: str) -> dict:
    activity = device.text("shell", "dumpsys", "activity", "activities")
    window = device.text("shell", "dumpsys", "window")
    write(output / f"{label}-activity.txt", activity)
    write(output / f"{label}-window.txt", window)
    dump = device.text("shell", "uiautomator", "dump", f"/sdcard/shad-{label}.xml")
    write(output / f"{label}-uiautomator.txt", dump)
    ui = device.run("shell", "cat", f"/sdcard/shad-{label}.xml")
    if ui.returncode == 0 and b"<hierarchy" in ui.stdout:
        write(output / f"{label}-ui.xml", ui.stdout)
    screenshot = device.run("exec-out", "screencap", "-p", timeout=30)
    if screenshot.returncode == 0 and screenshot.stdout.startswith(b"\x89PNG"):
        write(output / f"{label}.png", screenshot.stdout)
    return {"foreground": foreground(device)[0], "process": process(device), "ui_hierarchy": (output / f"{label}-ui.xml").exists(), "screenshot": (output / f"{label}.png").exists()}


def fatal(log: str) -> list[str]:
    lines = log.splitlines()
    result = []
    for i, line in enumerate(lines):
        if "FATAL EXCEPTION" in line and any(PACKAGE in candidate for candidate in lines[i:i + 8]):
            result.append("\n".join(lines[i:i + 12]))
    return result


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--apk", type=Path, required=True)
    parser.add_argument("--out", type=Path, required=True)
    parser.add_argument("--serial")
    args = parser.parse_args()
    if not args.apk.exists():
        raise RuntimeError(f"APK not found: {args.apk}")
    args.out.mkdir(parents=True, exist_ok=True)
    device = Device(args.serial)
    summary = {"package": PACKAGE, "activity": ACTIVITY, "apk": args.apk.name, "offline": True, "passed": False}
    try:
        device.run("wait-for-device", check=True, timeout=120)
        summary["api"] = device.text("shell", "getprop", "ro.build.version.sdk", check=True).strip()
        summary["abi"] = device.text("shell", "getprop", "ro.product.cpu.abi", check=True).strip()
        summary["device"] = device.text("shell", "getprop", "ro.product.model", check=True).strip()
        device.run("shell", "svc", "wifi", "disable")
        device.run("shell", "svc", "data", "disable")
        device.run("shell", "settings", "put", "global", "airplane_mode_on", "1")
        device.run("shell", "am", "broadcast", "-a", "android.intent.action.AIRPLANE_MODE", "--ez", "state", "true")
        summary["airplane_mode"] = device.text("shell", "settings", "get", "global", "airplane_mode_on").strip()
        summary["offline"] = summary["airplane_mode"] == "1"
        install = device.text("install", "-r", "-g", str(args.apk.resolve()), check=True, timeout=180)
        write(args.out / "install.txt", install)
        summary["install"] = "Success" in install
        if not summary["install"]:
            raise RuntimeError("adb install did not report Success")
        summary["package_path"] = device.text("shell", "pm", "path", PACKAGE, check=True).strip()
        package_info = device.text("shell", "dumpsys", "package", PACKAGE)
        write(args.out / "package.txt", package_info)
        device.run("logcat", "-c")
        launch = device.text("shell", "am", "start", "-W", "-n", f"{PACKAGE}/{ACTIVITY}", check=True, timeout=60)
        write(args.out / "launch.txt", launch)
        summary["launch"] = launch.strip()
        summary["foreground_first"], summary["foreground_line"] = wait_foreground(device)
        time.sleep(8)
        summary["first"] = capture(device, args.out, "first")
        device.run("shell", "am", "force-stop", PACKAGE, check=True)
        relaunch = device.text("shell", "am", "start", "-W", "-n", f"{PACKAGE}/{ACTIVITY}", check=True, timeout=60)
        write(args.out / "relaunch.txt", relaunch)
        summary["foreground_second"], summary["foreground_second_line"] = wait_foreground(device)
        time.sleep(8)
        summary["second"] = capture(device, args.out, "second")
        log = device.text("logcat", "-d", "-v", "threadtime", timeout=60)
        write(args.out / "logcat.txt", log)
        summary["fatal"] = fatal(log)
        summary["passed"] = bool(summary["offline"] and summary["install"] and summary["foreground_first"] and summary["foreground_second"] and summary["first"]["process"] and summary["second"]["process"] and not summary["fatal"])
    except (OSError, RuntimeError, subprocess.TimeoutExpired) as exc:
        summary["error"] = str(exc)
        try:
            write(args.out / "logcat.txt", device.text("logcat", "-d", "-v", "threadtime", timeout=60))
        except (OSError, RuntimeError, subprocess.TimeoutExpired):
            pass
    finally:
        write(args.out / "summary.json", json.dumps(summary, indent=2, ensure_ascii=False) + "\n")
    print(json.dumps(summary, indent=2, ensure_ascii=False))
    return 0 if summary["passed"] else 1


if __name__ == "__main__":
    try:
        sys.exit(main())
    except (OSError, RuntimeError) as exc:
        print(f"android_smoke: {exc}", file=sys.stderr)
        sys.exit(1)
