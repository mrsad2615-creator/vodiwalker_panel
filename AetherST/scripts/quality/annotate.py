#!/usr/bin/env python3
"""Turns the quality reports into GitHub annotations (`::error title=...::file:line message`), so the findings are
readable through the REST API (check-runs/{id}/annotations) without opening the job log.

Usage: annotate.py --root <AetherST dir>
"""
import argparse
import html
import re
from pathlib import Path


def detekt(root: Path, limit: int = 30) -> int:
    x = root / "app/build/reports/detekt/detekt.xml"
    if not x.exists():
        return 0
    found = []
    for f in re.finditer(r'<file name="([^"]+)">(.*?)</file>', x.read_text(errors="replace"), re.S):
        name = f.group(1).split("/AetherST/")[-1]
        for e in re.finditer(r'<error line="(\d+)" column="\d+" severity="\w+" message="([^"]*)" source="detekt\.([^"]+)"', f.group(2)):
            rule = e.group(3).split(".")[-1]
            found.append((rule, f"{name}:{e.group(1)} {html.unescape(e.group(2))[:140]}"))
    if not found:
        return 0
    by_rule = {}
    for rule, text in found:
        by_rule[rule] = by_rule.get(rule, 0) + 1
    summary = ", ".join(f"{k}×{v}" for k, v in sorted(by_rule.items(), key=lambda kv: -kv[1]))
    print(f"::error title=detekt: {len(found)} issues ({summary})::" + " | ".join(t for _, t in found[:limit]).replace("%", "%25"))
    return len(found)


def lint(root: Path, limit: int = 30) -> int:
    x = root / "app/build/reports/lint-results-debug.xml"
    if not x.exists():
        return 0
    found = {"Error": [], "Warning": []}
    for m in re.finditer(r'<issue\s+id="([^"]+)"[^>]*severity="(Error|Warning)"[^>]*message="([^"]*)"[^>]*>\s*<location\s+file="([^"]+)"[^>]*line="(\d+)"', x.read_text(errors="replace")):
        found[m.group(2)].append(f"{m.group(4).split('/AetherST/')[-1]}:{m.group(5)} {m.group(1)}: {html.unescape(m.group(3))[:110]}")
    n = 0
    for sev, items in found.items():
        if not items:
            continue
        by_id = {}
        for it in items:
            by_id[it.split(" ", 2)[1]] = by_id.get(it.split(" ", 2)[1], 0) + 1
        summary = ", ".join(f"{k}×{v}" for k, v in sorted(by_id.items(), key=lambda kv: -kv[1])[:10])
        level = "error" if sev == "Error" else "warning"
        print(f"::{level} title=lint {sev}: {len(items)} ({summary})::" + " | ".join(items[:limit]).replace("%", "%25"))
        n += len(items)
    return n


def audit(root: Path, limit: int = 20) -> int:
    cands = sorted(root.glob("app/build/roborazzi-screens/audit*.txt"))
    if not cands:
        return 0
    found = []
    for line in cands[0].read_text(errors="replace").splitlines():
        m = re.match(r'\s*\[(\d+),(\d+)\.\.(\d+),(\d+)\]\s+(CLIPPED|OVERLAP|RENDER FAILED)\s+"(.*)"$', line)
        if not m:
            continue
        kind, y2 = m.group(5), int(m.group(4))
        if kind == "CLIPPED" and (y2 >= 755 or m.group(0).lstrip().startswith("[0,0..0,0]")):
            continue
        found.append(f"[{m.group(1)},{m.group(2)}..{m.group(3)},{m.group(4)}] {kind} \"{m.group(6)[:90]}\"")
    if found:
        print(f"::error title=layout audit: {len(found)} real finding(s)::" + " | ".join(found[:limit]))
    return len(found)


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
