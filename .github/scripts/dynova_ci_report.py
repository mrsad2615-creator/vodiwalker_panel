#!/usr/bin/env python3
"""Summarize DYNOVA JUnit XML, Android Lint XML and debug APK hashes for CI logs/summary.

Read-only: never modifies build outputs. Exits 0 regardless of test/lint outcome so the
workflow preserves the real Gradle step conclusions.
"""
from __future__ import annotations

import glob
import hashlib
import html
import os
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

ROOT = Path(sys.argv[1] if len(sys.argv) > 1 else "DYNOVA/dynova")


def junit_section() -> list[str]:
    lines = ["## Unit tests (`:testing:testDebugUnitTest`)"]
    files = sorted(ROOT.glob("testing/build/test-results/testDebugUnitTest/TEST-*.xml"))
    if not files:
        return lines + ["", "_No JUnit XML reports found (tests did not run or failed before execution)._", ""]
    tests = failures = errors = skipped = 0
    suites_with_failures = 0
    failed_cases: list[tuple[str, str, str, str]] = []
    for f in files:
        suite = ET.parse(f).getroot()
        t = int(suite.attrib.get("tests", 0))
        fl = int(suite.attrib.get("failures", 0))
        er = int(suite.attrib.get("errors", 0))
        sk = int(suite.attrib.get("skipped", 0))
        tests += t
        failures += fl
        errors += er
        skipped += sk
        if fl or er:
            suites_with_failures += 1
        for tc in suite.findall("testcase"):
            for kind in ("failure", "error"):
                el = tc.find(kind)
                if el is not None:
                    detail = (el.text or el.attrib.get("message", "")).strip()
                    # Keep first meaningful lines without giant Robolectric/Compose dumps.
                    short = "\n".join(detail.splitlines()[:8])
                    failed_cases.append((suite.attrib.get("name", f.stem), tc.attrib.get("name", "?"), kind, short))
    status = "PASS" if (failures == 0 and errors == 0) else "FAIL"
    lines += [
        "",
        f"**Result: {status}** — suites: {len(files)} ({suites_with_failures} failing), "
        f"tests: {tests}, passed: {tests - failures - errors - skipped}, "
        f"failures: {failures}, errors: {errors}, skipped: {skipped}",
        "",
    ]
    for cls, name, kind, short in failed_cases[:40]:
        lines += [
            f"### {kind.upper()}: `{cls}` → `{name}`",
            "```text",
            short[:1800],
            "```",
            "",
        ]
    if len(failed_cases) > 40:
        lines.append(f"_...and {len(failed_cases) - 40} more failing cases (see full XML artifact)._")
        lines.append("")
    return lines


def lint_section() -> list[str]:
    lines = ["## Android Lint (`:app:lintDebug`)"]
    candidates = sorted(ROOT.glob("app/build/reports/lint-results-debug.xml")) + sorted(
        ROOT.glob("app/build/outputs/lint-results-debug.xml")
    )
    if not candidates:
        return lines + ["", "_No lint XML report found._", ""]
    root = ET.parse(candidates[0]).getroot()
    issues = root.findall("issue")
    counts: dict[str, int] = {}
    by_id: dict[str, int] = {}
    samples: list[str] = []
    for issue in issues:
        sev = issue.attrib.get("severity", "Unknown")
        iid = issue.attrib.get("id", "?")
        counts[sev] = counts.get(sev, 0) + 1
        if sev in ("Error", "Fatal", "Warning"):
            by_id[iid] = by_id.get(iid, 0) + 1
        if sev in ("Error", "Fatal") and len(samples) < 15:
            loc = issue.find("location")
            where = f"{loc.attrib.get('file', '?')}:{loc.attrib.get('line', '?')}" if loc is not None else "?"
            samples.append(f"- `{iid}` {html.unescape(issue.attrib.get('message', ''))} ({where})")
    summary = ", ".join(f"{k}: {v}" for k, v in sorted(counts.items())) or "0 issues"
    lines += ["", f"**Totals:** {summary}", ""]
    if by_id:
        top = sorted(by_id.items(), key=lambda kv: (-kv[1], kv[0]))[:15]
        lines.append("Top warnings/errors: " + ", ".join(f"`{k}` ({v})" for k, v in top))
        lines.append("")
    if samples:
        lines += ["Errors/Fatals:", *samples, ""]
    return lines


def apk_section() -> list[str]:
    lines = ["## Debug APK (unsigned debug build — NOT a release APK)"]
    apks = sorted(ROOT.glob("app/build/outputs/apk/debug/*.apk"))
    if not apks:
        return lines + ["", "_No debug APK produced._", ""]
    lines += ["", "| File | Size (bytes) | SHA-256 |", "|---|---:|---|"]
    for apk in apks:
        h = hashlib.sha256()
        with apk.open("rb") as fh:
            for chunk in iter(lambda: fh.read(1 << 20), b""):
                h.update(chunk)
        lines.append(f"| `{apk.name}` | {apk.stat().st_size} | `{h.hexdigest()}` |")
    lines.append("")
    return lines


ERROR_HINT = (
    "e: ", "FAILURE:", "What went wrong", "Execution failed", "error:",
    "Exception", "Caused by:", "FAILED", "VerifyError", "OutOfMemoryError"
)


def diagnostics_section() -> list[str]:
    steps = [
        ("assemble", "ASSEMBLE_OUTCOME", "assemble.log"),
        ("unit_tests", "UNIT_TESTS_OUTCOME", "unit_tests.log"),
        ("lint", "LINT_OUTCOME", "lint.log"),
    ]
    outcomes = [(name, os.environ.get(env, "unknown"), fname) for name, env, fname in steps]
    lines = [
        "## Step outcomes",
        "",
        "| Step | Outcome |",
        "|---|---|",
        *[f"| `{name}` | **{outcome}** |" for name, outcome, _ in outcomes],
        "",
    ]
    tmp = Path(os.environ.get("RUNNER_TEMP", "/tmp"))
    failed = [(name, fname) for name, outcome, fname in outcomes if outcome not in ("success", "skipped")]
    if not failed:
        return lines
    lines += ["## Failed step console diagnostics", ""]
    for name, fname in failed:
        log = tmp / fname
        lines.append(f"### `{name}`")
        if not log.exists():
            lines += ["_No console log captured._", ""]
            continue
        raw = log.read_text(errors="replace").splitlines()
        interesting = [l for l in raw if any(h in l for h in ERROR_HINT)]
        selected = interesting[-70:]
        tail = raw[-25:]
        merged: list[str] = []
        for l in selected + ["--- last 25 lines ---"] + tail:
            if l not in merged[-30:]:
                merged.append(l)
        snippet = "\n".join(merged)[-5500:]
        lines += ["```text", snippet, "```", ""]
    return lines


def main() -> None:
    sha = os.environ.get("GITHUB_SHA", "local")
    run_id = os.environ.get("GITHUB_RUN_ID", "")
    repo = os.environ.get("GITHUB_REPOSITORY", "")
    header = [
        "<!-- dynova-ci-report -->",
        f"### DYNOVA CI Report — `{sha[:10]}`",
    ]
    if repo and run_id:
        header.append(f"[Workflow run #{run_id}](https://github.com/{repo}/actions/runs/{run_id}) — debug build, unverified on physical POCO/API 31 hardware.")
    header.append("")
    body = header + diagnostics_section() + junit_section() + lint_section() + apk_section()
    report = "\n".join(body)
    # GitHub comment limit is 65536 chars.
    if len(report) > 60000:
        report = report[:59000] + "\n\n_...truncated to fit GitHub comment limit; see artifacts for full reports._\n"
    print(report)


if __name__ == "__main__":
    main()
