#!/usr/bin/env python3
"""Install official and standalone together and capture a synthetic offline probe."""
from __future__ import annotations

import argparse
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import sys
import xml.etree.ElementTree as ET

OFFICIAL = 'ir.medu.shad'
PACKAGE = 'ir.medu.shad.graphics'
PROBE = 'ir.medu.shad.graphics.test/ir.medu.shad.graphics.test.RuntimeProbe'


def write(path: Path, data: bytes) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_bytes(data)


def command(args: list[str], timeout: int = 60) -> subprocess.CompletedProcess:
    print('+ ' + ' '.join(args), flush=True)
    try:
        return subprocess.run(args, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, timeout=timeout, check=False)
    except subprocess.TimeoutExpired as exc:
        return subprocess.CompletedProcess(args, 124, exc.stdout or b'command timed out\n')


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--official', type=Path, required=True)
    parser.add_argument('--standalone', type=Path, required=True)
    parser.add_argument('--probe', type=Path, required=True)
    parser.add_argument('--out', type=Path, required=True)
    args = parser.parse_args()
    args.out.mkdir(parents=True, exist_ok=True)
    adb = shutil.which('adb') or str(Path(os.environ.get('ANDROID_HOME', '/usr/local/lib/android/sdk')) / 'platform-tools/adb')
    summary = {'passed': False, 'official_package': OFFICIAL, 'standalone_package': PACKAGE, 'mode': 'offline synthetic post-auth; no credentials or live service calls'}

    def run(name: str, *adb_args: str, timeout: int = 60, check: bool = False, binary: bool = False) -> subprocess.CompletedProcess:
        proc = command([adb, *adb_args], timeout)
        write(args.out / (name + ('.png' if binary else '.txt')), proc.stdout)
        if not binary:
            print(proc.stdout.decode('utf-8', 'replace'), end='', flush=True)
        summary[name + '_exit'] = proc.returncode
        if check and proc.returncode:
            raise RuntimeError(f'{name}: adb exit {proc.returncode}: {proc.stdout.decode("utf-8", "replace")[-1600:]}')
        return proc

    def package(name: str, package: str) -> str:
        output = run(name, 'shell', 'pm', 'path', package).stdout.decode('utf-8', 'replace').strip()
        return output

    try:
        run('wait', 'wait-for-device', timeout=120, check=True)
        for name in ('official', 'standalone', 'probe'):
            path = getattr(args, name).resolve()
            if not path.is_file():
                raise RuntimeError(f'{name} APK not found: {path}')
            install = run('install-' + name, 'install', '-r', *(['-g'] if name != 'probe' else []), str(path), timeout=240, check=True)
            if b'Success' not in install.stdout:
                raise RuntimeError(f'{name} installation did not report Success')
            if name == 'official':
                summary['official_path'] = package('official-path', OFFICIAL)
            if name == 'standalone':
                summary['standalone_path'] = package('standalone-path', PACKAGE)
        for key, value in (('official', OFFICIAL), ('standalone', PACKAGE)):
            path = summary.get(key + '_path', '')
            if 'package:/data/app/' not in path:
                raise RuntimeError(f'{key} package missing after installation: {path}')
        run('wifi', 'shell', 'svc', 'wifi', 'disable')
        run('data', 'shell', 'svc', 'data', 'disable')
        run('airplane-setting', 'shell', 'settings', 'put', 'global', 'airplane_mode_on', '1')
        run('airplane-broadcast', 'shell', 'am', 'broadcast', '-a', 'android.intent.action.AIRPLANE_MODE', '--ez', 'state', 'true')
        airplane = run('airplane', 'shell', 'settings', 'get', 'global', 'airplane_mode_on').stdout.decode().strip()
        summary['airplane_mode'] = airplane
        if airplane != '1':
            raise RuntimeError(f'airplane mode is not enabled: {airplane!r}')
        run('logcat-clear', 'logcat', '-c')
        probe = run('instrumentation', 'shell', 'am', 'instrument', '-w', '-r', PROBE, timeout=180)
        text = probe.stdout.decode('utf-8', 'replace')
        summary['instrumentation'] = text
        summary['passed'] = bool(probe.returncode == 0 and 'INSTRUMENTATION_RESULT: passed=true' in text and 'INSTRUMENTATION_CODE: -1' in text)
        if not summary['passed']:
            summary['error'] = text[-4000:] or f'instrumentation exited {probe.returncode} without output'
        for key, value in (('official', OFFICIAL), ('standalone', PACKAGE)):
            current = package(key + '-after', value)
            summary[key + '_after'] = current
            if current != summary.get(key + '_path'):
                summary['passed'] = False
                summary['error'] = f'{key} package changed after probe: {current!r}'
    except (OSError, RuntimeError) as exc:
        summary['error'] = str(exc)
    finally:
        activity = run('activity', 'shell', 'dumpsys', 'activity', 'activities')
        run('uiautomator', 'shell', 'uiautomator', 'dump', '/sdcard/shad-standalone.xml')
        ui = run('ui', 'shell', 'cat', '/sdcard/shad-standalone.xml')
        run('screenshot', 'exec-out', 'screencap', '-p', timeout=30, binary=True)
        for state in ('changelog', 'focus', 'home', 'touch', 'messenger'):
            for extension in ('png', 'xml'):
                name = 'probe-' + state + '-' + extension
                result = run(name, 'exec-out' if extension == 'png' else 'shell', 'cat',
                             '/sdcard/shad-standalone-probe-' + state + '.' + extension,
                             binary=extension == 'png')
                if not result.stdout or b'No such file' in result.stdout or b'Permission denied' in result.stdout:
                    (args.out / (name + ('.png' if extension == 'png' else '.txt'))).unlink(missing_ok=True)
        log = run('logcat', 'logcat', '-d', '-v', 'threadtime', timeout=60)
        diagnostics = {}
        focused = [line.strip() for line in activity.stdout.decode('utf-8', 'replace').splitlines() if re.search(r'mResumedActivity|topResumedActivity|mFocusedActivity|mCurrentFocus', line, re.I)]
        diagnostics['foreground'] = focused[:12]
        try:
            root = ET.fromstring(ui.stdout)
            labels = []
            for node in root.iter('node'):
                for attr in ('text', 'content-desc'):
                    value = node.attrib.get(attr, '').strip()
                    if value and value not in labels:
                        labels.append(value)
            diagnostics['ui_texts'] = labels[:25]
        except ET.ParseError:
            diagnostics['ui_texts'] = []
        lines = log.stdout.decode('utf-8', 'replace').splitlines()
        fatal_index = next((i for i, line in enumerate(lines) if 'FATAL EXCEPTION' in line), None)
        selected = []
        if fatal_index is not None:
            selected.extend(lines[fatal_index:fatal_index + 22])
            selected.extend(line for line in lines[fatal_index + 22:] if re.search(r'Caused by:|Resources\$NotFoundException|org\.rbmain|ir\.resaneh1|ir\.appp', line))
        else:
            selected.extend(line for line in lines if 'SHAD_STANDALONE_PROBE' in line)
        diagnostics['fatal'] = [line[:420] for line in dict.fromkeys(selected)][:30]
        summary['diagnostics'] = diagnostics
        write(args.out / 'summary.json', (json.dumps(summary, indent=2, ensure_ascii=False) + '\n').encode())
    print(json.dumps(summary, indent=2, ensure_ascii=False), flush=True)
    return 0 if summary['passed'] else 1


if __name__ == '__main__':
    sys.exit(main())
