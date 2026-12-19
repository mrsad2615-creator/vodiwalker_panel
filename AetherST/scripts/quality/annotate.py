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
    """detekt findings from the XML report, parsed as XML (attribute order cannot matter), packed per rule."""
    import xml.etree.ElementTree as ET
    x = root / "app/build/reports/detekt/detekt.xml"
    if not x.exists():
        return 0
    try:
        tree = ET.parse(x)
    except ET.ParseError as e:
        print(f"::notice title=detekt: report unreadable::{e}")
        return 0
    found = []
    for fel in tree.getroot().iter("file"):
        name = (fel.get("name") or "?").split("/AetherST/")[-1]
        for e in fel.iter("error"):
            rule = (e.get("source") or "detekt.?").split(".")[-1]
            found.append((rule, f"{name}:{e.get('line') or '?'} {rule}: {html.unescape(e.get('message') or '')[:140]}"))
    if not found:
        return 0
    by_rule: dict = {}
    for rule, _ in found:
        by_rule[rule] = by_rule.get(rule, 0) + 1
    summary = ", ".join(f"{k} x{v}" for k, v in sorted(by_rule.items(), key=lambda kv: -kv[1]))
    # Show the biggest rules first but keep a few examples of every rule, so a 2-issue rule is not hidden
    # behind a 200-issue one when the list is capped.
    per_rule: dict = {}
    for rule, text in found:
        per_rule.setdefault(rule, []).append(text)
    picked = []
    for rule in sorted(per_rule, key=lambda r: -len(per_rule[r])):
        picked += per_rule[rule][:6 if len(per_rule[rule]) > 6 else len(per_rule[rule])]
    emit("error", f"detekt: {len(found)} issues ({summary})", picked, max(limit, len(picked)))
    return len(found)


def lint(root: Path, limit: int = 30) -> int:
    """Android Lint findings, packed into runner annotations. Uses the XML tree, so attribute order and
    self-closing <location/> tags are handled by the parser, not by a regex."""
    import xml.etree.ElementTree as ET
    x = root / "app/build/reports/lint-results-debug.xml"
    if not x.exists():
        print(f"::notice title=lint: report not found::{x}")
        return 0
    try:
        tree = ET.parse(x)
    except ET.ParseError as e:
        echo = f"::notice title=lint: report unreadable::{e}"
        print(echo)
        return 0
    found = {"Error": [], "Warning": []}
    for issue in tree.getroot().iter("issue"):
        sev = issue.get("severity") or "Warning"
        bucket = "Error" if sev in ("Error", "Fatal") else "Warning"
        loc = issue.find("location")
        f = (loc.get("file") or "?") if loc is not None else "?"
        line = (loc.get("line") or "") if loc is not None else ""
        msg = html.unescape(issue.get("message") or "")
        found[bucket].append(f"{f.split('/AetherST/')[-1]}:{line} {issue.get('id')}: {msg[:110]}")
    n = 0
    for sev in ("Error", "Warning"):
        items = found[sev]
        if not items:
            continue
        by_id: dict = {}
        for it in items:
            k = it.split(" ", 2)[1]
            by_id[k] = by_id.get(k, 0) + 1
        summary = ", ".join(f"{k} x{v}" for k, v in sorted(by_id.items(), key=lambda kv: -kv[1])[:10])
        emit("error" if sev == "Error" else "warning", f"lint {sev}: {len(items)} ({summary})", items, limit)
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
        emit("error", f"layout audit: {len(found)} real finding(s)", found, limit)
    return len(found)


def emit(level: str, title: str, items: list, limit: int = 30, chunk: int = 3400) -> None:
    """One annotation per ~3400 characters of findings: the runner silently drops an over-long annotation."""
    items = [i.replace("%", "%25").replace("\n", " ") for i in items[:limit]]
    parts, cur = [], ""
    for it in items:
        if cur and len(cur) + len(it) + 3 > chunk:
            parts.append(cur)
            cur = ""
        cur = (cur + " | " + it) if cur else it
    if cur:
        parts.append(cur)
    for n, part in enumerate(parts, 1):
        t = title if len(parts) == 1 else f"{title} [{n}/{len(parts)}]"
        print(f"::{level} title={t}::{part}")


def unit_tests(root: Path, limit: int = 30) -> int:
    """JUnit failures from unit/Robolectric XML, surfaced as check-run annotations."""
    report_dir = root / "app/build/test-results/testDebugUnitTest"
    if not report_dir.exists():
        return 0
    import xml.etree.ElementTree as ET
    found = []
    for report in sorted(report_dir.rglob("TEST-*.xml")):
        try:
            suite = ET.parse(report).getroot()
        except ET.ParseError as e:
            print(f"::notice title=JUnit report unreadable::{report.name}: {e}")
            continue
        for case in suite.iter("testcase"):
            test_class = case.get("classname") or suite.get("name") or report.stem
            test_name = case.get("name") or "<unnamed>"
            for result in (*case.findall("failure"), *case.findall("error")):
                message = " ".join((result.get("message") or result.text or "failure without details").split())
                found.append(f"{test_class}#{test_name}: {message[:1200]}")
    if found:
        emit("error", f"unit/Robolectric tests: {len(found)} failed", found, max(limit, len(found)))
    return len(found)


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--root", required=True)
    a = ap.parse_args()
    root = Path(a.root).resolve()
    n = detekt(root) + lint(root) + audit(root) + unit_tests(root)
    print(f"annotated {n} finding(s)")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
