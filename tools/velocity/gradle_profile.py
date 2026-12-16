#!/usr/bin/env python3
"""Parse Gradle --profile HTML reports (and raw task logs) into ranked slowest-task JSON."""
from __future__ import annotations

import json
import re
import sys
from pathlib import Path

ROW_RE = re.compile(
    r"<td[^>]*>(:[^<]+)</td>\s*<td[^>]*>([^<]*)</td>\s*<td[^>]*class=\"numeric\"[^>]*>([0-9:.]+s?)</td>",
    re.S,
)
GENERIC_TD_RE = re.compile(r"<tr[^>]*>\s*((?:<td[^>]*>.*?</td>\s*)+)</tr>", re.S)
TD_RE = re.compile(r"<td[^>]*>(.*?)</td>", re.S)
TAG_RE = re.compile(r"<[^>]+>")


def parse_duration_sec(raw: str) -> float:
    s = raw.strip()
    if ":" in s:
        parts = s.replace("s", "").split(":")
        try:
            nums = [float(x) for x in parts]
            total = 0.0
            for n in nums:
                total = total * 60 + n
            return round(total, 3)
        except ValueError:
            return 0.0
    if s.endswith("ms"):
        try:
            return round(float(s[:-2]) / 1000.0, 4)
        except ValueError:
            return 0.0
    if s.endswith("s"):
        try:
            return round(float(s[:-1]), 3)
        except ValueError:
            return 0.0
    return 0.0


def extract_from_html(html: str) -> list[dict]:
    tasks = []
    for row in GENERIC_TD_RE.findall(html):
        cells = [TAG_RE.sub("", c).strip() for c in TD_RE.findall(row)]
        if len(cells) >= 3 and cells[0].startswith(":"):
            dur = parse_duration_sec(cells[-1])
            if dur > 0:
                tasks.append({"task": cells[0], "outcome": cells[1], "seconds": dur})
    return tasks


def main() -> int:
    search_root = Path(sys.argv[1] if len(sys.argv) > 1 else "DYNOVA/dynova")
    out = Path(sys.argv[2]) if len(sys.argv) > 2 else None
    tasks: dict[str, dict] = {}
    total_build_sec = None
    for report in search_root.glob("**/build/reports/profile/*.html"):
        html = report.read_text(encoding="utf-8", errors="replace")
        m = re.search(r"Total [Bb]uild [Tt]ime[^0-9]*([0-9:.]+m?s?)", TAG_RE.sub(" ", html))
        if m:
            total_build_sec = parse_duration_sec(m.group(1).replace(" ", ""))
        for t in extract_from_html(html):
            key = t["task"]
            if key not in tasks or t["seconds"] > tasks[key]["seconds"]:
                tasks[key] = t
    ranked = sorted(tasks.values(), key=lambda x: x["seconds"], reverse=True)
    data = {
        "totalBuildSec": total_build_sec or round(sum(t["seconds"] for t in ranked), 2),
        "taskCount": len(ranked),
        "slowestTasks": ranked[:15],
    }
    text = json.dumps(data, indent=2)
    if out:
        out.parent.mkdir(parents=True, exist_ok=True)
        out.write_text(text + "\n", encoding="utf-8")
        print(f"Parsed {len(ranked)} Gradle tasks; total={data['totalBuildSec']}s")
    else:
        print(text)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
