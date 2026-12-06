#!/usr/bin/env python3
"""Turns the quality reports into GitHub annotations (`::error title=...::file:line message`), so the findings are
readable through the REST API (check-runs/{id}/annotations) without opening the job log.

Usage: annotate.py --root <AetherST dir>
"""
import argparse
import html
import re
from pathlib import Path


def detekt(root: Path, limit: int = 40) -> int:
    x = root / "app/build/reports/detekt/detekt.xml"
    if not x.exists():
        return 0
    n = 0
    for f in re.finditer(r'<file name="([^"]+)">(.*?)</file>', x.read_text(errors="replace"), re.S):
        name = f.group(1).split("/AetherST/")[-1]
        for e in re.finditer(r'<error line="(\d+)" column="\d+" severity="\w+" message="([^"]*)" source="detekt\.([^"]+)"', f.group(2)):
            rule = e.group(3).split(".")[-1]
            print(f"::error title=detekt {rule}::{name}:{e.group(1)} {html.unescape(e.group(2))[:300]}")
            n += 1
            if n >= limit:
                return n
    return n


def lint(root: Path, limit: int = 20) -> int:
    x = root / "app/build/reports/lint-results-debug.xml"
    if not x.exists():
        return 0
    n = 0
    for m in re.finditer(r'<issue\s+id="([^"]+)"[^>]*severity="Error"[^>]*message="([^"]*)"[^>]*>\s*<location\s+file="([^"]+)"[^>]*line="(\d+)"', x.read_text(errors="replace")):
        print(f"::error title=lint {m.group(1)}::{m.group(3).split('/AetherST/')[-1]}:{m.group(4)} {html.unescape(m.group(2))[:300]}")
        n += 1
        if n >= limit:
            break
    return n


def audit(root: Path, limit: int = 20) -> int:
    cands = sorted(root.glob("app/build/roborazzi-screens/audit*.txt"))
    if not cands:
        return 0
    n = 0
    for line in cands[0].read_text(errors="replace").splitlines():
        m = re.match(r'\s*\[(\d+),(\d+)\.\.(\d+),(\d+)\]\s+(CLIPPED|OVERLAP|RENDER FAILED)\s+"(.*)"$', line)
        if not m:
            continue
        kind, y2 = m.group(5), int(m.group(4))
        if kind == "CLIPPED" and (y2 >= 755 or m.group(0).lstrip().startswith("[0,0..0,0]")):
            continue
        print(f"::error title=layout {kind}::audit [{m.group(1)},{m.group(2)}..{m.group(3)},{m.group(4)}] \"{m.group(6)[:120]}\"")
        n += 1
        if n >= limit:
            break
    return n


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--root", required=True)
    a = ap.parse_args()
    root = Path(a.root).resolve()
    n = detekt(root) + lint(root) + audit(root)
    print(f"annotated {n} finding(s)")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
