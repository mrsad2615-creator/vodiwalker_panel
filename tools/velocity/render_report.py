#!/usr/bin/env python3
"""Render DYNOVA Velocity & Performance report (Markdown for GitHub + standalone HTML dashboard).

Inputs (all optional except repo metrics):
  --repo repo_metrics.json      output of repo_metrics.py
  --baseline baseline.json      previous metrics for delta comparison
  --gradle gradle.json          output of gradle_profile.py
  --web-dir .bench              bundle.json / micro.json / cdp.json when private preview is available
Outputs:
  --md VELOCITY_REPORT.md
  --html velocity-dashboard.html
  --json velocity-summary.json
"""
from __future__ import annotations

import argparse
import datetime as dt
import html
import json
import os
from pathlib import Path


def load_json(p: Path | None):
    if not p or not p.exists():
        return None
    try:
        return json.loads(p.read_text(encoding="utf-8"))
    except Exception:
        return None


def delta_str(cur, prev, unit="", invert=False):
    if cur is None or prev is None:
        return "—"
    if prev == 0:
        return f"0{unit}" if cur == 0 else f"⚪ +{cur}{unit}"
    d = cur - prev
    if abs(d) < 1e-6:
        return f"0{unit}"
    pct = 100.0 * d / prev if prev else 0.0
    sign = "+" if d > 0 else ""
    # For time/cost metrics lower is better
    good = (d < 0) if invert else (d > 0)
    icon = "🟢" if good else ("🔴" if abs(pct) >= 2 else "⚪")
    return f"{icon} {sign}{d:,.2f}{unit} ({sign}{pct:.1f}%)"


def svg_bars(items: list[tuple[str, float]], color: str = "#7c5cff", width: int = 560, row_h: int = 26) -> str:
    if not items:
        return ""
    max_v = max((v for _, v in items), default=1) or 1
    h = len(items) * row_h + 8
    label_w = 210
    bar_max = width - label_w - 80
    parts = [f'<svg viewBox="0 0 {width} {h}" width="100%" height="{h}" xmlns="http://www.w3.org/2000/svg" role="img">']
    for i, (label, val) in enumerate(items):
        y = i * row_h + 6
        bw = max(2, round(bar_max * val / max_v, 1))
        short = label if len(label) <= 32 else label[:30] + "…"
        parts.append(f'<text x="0" y="{y + 13}" fill="#c8c4dc" font-size="11" font-family="monospace">{html.escape(short)}</text>')
        parts.append(f'<rect x="{label_w}" y="{y + 2}" width="{bw}" height="15" rx="4" fill="{color}" opacity="0.88"/>')
        parts.append(f'<text x="{label_w + bw + 6}" y="{y + 13}" fill="#f2efff" font-size="11" font-family="monospace">{val:,.1f}</text>')
    parts.append("</svg>")
    return "".join(parts)


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--repo", type=Path, required=True)
    ap.add_argument("--baseline", type=Path)
    ap.add_argument("--gradle", type=Path)
    ap.add_argument("--web-dir", type=Path)
    ap.add_argument("--md", type=Path, required=True)
    ap.add_argument("--html", type=Path, required=True)
    ap.add_argument("--json", type=Path, required=True)
    args = ap.parse_args()

    repo = load_json(args.repo)
    if not repo:
        raise SystemExit("Missing repo metrics JSON")
    base = load_json(args.baseline) or {}
    gradle = load_json(args.gradle)
    bundle = load_json(args.web_dir / "bundle.json") if args.web_dir else None
    micro = load_json(args.web_dir / "micro.json") if args.web_dir else None
    cdp = load_json(args.web_dir / "cdp.json") if args.web_dir else None

    k = repo["kotlin"]
    bk = (base.get("kotlin") or {})
    sha = os.environ.get("GITHUB_SHA", "local")[:10]
    now = dt.datetime.now(dt.timezone.utc).strftime("%Y-%m-%d %H:%M UTC")

    summary = {
        "sha": sha,
        "generatedAt": now,
        "kotlin": k,
        "xmlInvalid": len(repo["xml"]["invalidFiles"]),
        "scanMs": repo["scanMs"],
        "gradleTotalSec": (gradle or {}).get("totalBuildSec"),
        "web": {
            "jsGzipKB": (bundle or {}).get("jsGzipKB"),
            "buildMs": (bundle or {}).get("buildMs"),
            "musicExpandedScriptMs": next(
                (s["scriptMsPerFrame"] for s in (cdp or {}).get("scenarios", []) if s["label"] == "MUSIC_EXPANDED_COMPANION"),
                None,
            ),
        },
    }

    md = []
    md.append("<!-- dynova-velocity-report -->")
    md.append(f"## ⚡ DYNOVA Velocity & Performance Report · `{sha}`")
    md.append(f"_Generated {now}_\n")

    md.append("### 1. Design & Code Inventory (Kotlin / Compose)")
    md.append("| Metric | Current | Δ vs baseline |")
    md.append("|---|---:|---:|")
    rows = [
        ("Kotlin files", k["files"], bk.get("files"), ""),
        ("Code LOC (excl. comments)", k["codeLoc"], bk.get("codeLoc"), ""),
        ("@Composable functions", k["composables"], bk.get("composables"), ""),
        ("Total functions", k["functions"], bk.get("functions"), ""),
        ("Unit/UI @Test methods", k["testMethods"], bk.get("testMethods"), ""),
        ("Test density (tests / kLOC)", k["testsPerKLoc"], bk.get("testsPerKLoc"), ""),
        ("Tech-debt markers (TODO/FIXME)", k["debtMarkers"], bk.get("debtMarkers"), ""),
        ("Invalid Android XML resources", len(repo["xml"]["invalidFiles"]), base.get("xmlInvalid"), ""),
        ("Metrics scan time", repo["scanMs"], base.get("scanMs"), " ms"),
    ]
    for label, cur, prev, unit in rows:
        invert = label.startswith(("Tech-debt", "Invalid", "Metrics scan"))
        md.append(f"| {label} | **{cur:,}{unit}** | {delta_str(cur, prev, unit, invert=invert)} |")

    md.append("\n#### Module breakdown")
    md.append("| Module | Files | Code LOC | @Composable | @Test |")
    md.append("|---|---:|---:|---:|---:|")
    for mod, m in list(repo["modules"].items())[:12]:
        md.append(f"| `{mod}` | {m['files']} | {m['codeLoc']:,} | {m['composables']} | {m['tests']} |")

    md.append("\n### 2. Localization & Resource Health")
    parity = repo["xml"].get("localeParity", {})
    if parity:
        md.append("| Locale | Translatable coverage | Missing keys | Extra keys |")
        md.append("|---|---:|---:|---:|")
        for loc, p in parity.items():
            md.append(f"| `{loc}` | {p['coveragePct']}% | {p['missingTranslatable']} | {p['extraKeys']} |")
    else:
        md.append("No secondary-locale `strings.xml` files found outside base `values/`.")
    md.append(f"- Android resource XML files parsed: **{repo['xml']['resourceFiles']}** · invalid: **{len(repo['xml']['invalidFiles'])}**")

    sec_no = 3
    if gradle:
        md.append(f"\n### {sec_no}. Android Gradle Build Profile")
        sec_no += 1
        g_prev = base.get("gradleTotalSec")
        md.append(f"- Total build time: **{gradle['totalBuildSec']}s** ({delta_str(gradle['totalBuildSec'], g_prev, 's', invert=True)}) across {gradle['taskCount']} tasks")
        md.append("\n| Slowest Gradle tasks | Outcome | Duration (s) |")
        md.append("|---|---|---:|")
        for t in gradle["slowestTasks"][:10]:
            md.append(f"| `{t['task']}` | {t['outcome']} | {t['seconds']} |")

    if bundle or micro or cdp:
        md.append(f"\n### {sec_no}. Web Preview Speed (Private Toolchain)")
        if bundle:
            md.append(
                f"- esbuild bundle: **{bundle['buildMs']} ms** · JS gzip **{bundle['jsGzipKB']} KB** · "
                f"CSS gzip **{bundle['cssGzipKB']} KB** · assets **{bundle['assetsTotalKB']} KB**"
            )
        if micro:
            md.append("\n| Microbenchmark | p50 (µs) | p95 (µs) | p99 (µs) | ops/s |")
            md.append("|---|---:|---:|---:|---:|")
            for r in micro["results"]:
                md.append(f"| `{r['name']}` | {r['p50_us']} | {r['p95_us']} | {r['p99_us']} | {r['ops_per_sec']:,} |")
        if cdp:
            md.append(f"\n- Browser boot: **{cdp['bootMs']} ms** · console errors: **{len(cdp['errors'])}**")
            bw = (base.get("web") or {})
            for sc_label, bk_key in [("MUSIC_EXPANDED_COMPANION", "musicExpandedScriptMs"), ("MUSIC_EXPANDED_COMPANION_OFF", "musicExpandedOffScriptMs"), ("MUSIC_COMPACT", "musicCompactScriptMs")]:
                cur_s = next((s["scriptMsPerFrame"] for s in cdp.get("scenarios", []) if s["label"] == sc_label), None)
                if cur_s is not None and bw.get(bk_key):
                    speedup = bw[bk_key] / max(0.001, cur_s)
                    md.append(f"- `{sc_label}` JS/frame: **{bw[bk_key]} ms → {cur_s} ms** ({speedup:.1f}× faster)")
            md.append("\n| CDP steady-state scenario | JS ms/frame | Style ms | Layout ms | Task ms/frame |")
            md.append("|---|---:|---:|---:|---:|")
            for s in cdp["scenarios"]:
                md.append(
                    f"| `{s['label']}` | {s['scriptMsPerFrame']} | {s['styleMsPerFrame']} | "
                    f"{s['layoutMsPerFrame']} | {s['taskMsPerFrame']} |"
                )

    md.append("\n<details><summary>Largest Kotlin hotspots (top 10 by code LOC)</summary>\n")
    md.append("| File | Code LOC | Functions | @Composable |")
    md.append("|---|---:|---:|---:|")
    for hitem in repo["hotspots"]:
        md.append(f"| `{hitem['file']}` | {hitem['codeLoc']} | {hitem['functions']} | {hitem['composables']} |")
    md.append("\n</details>")

    args.md.parent.mkdir(parents=True, exist_ok=True)
    args.md.write_text("\n".join(md) + "\n", encoding="utf-8")
    args.json.parent.mkdir(parents=True, exist_ok=True)
    args.json.write_text(json.dumps(summary, indent=2) + "\n", encoding="utf-8")

    # Self-contained HTML dashboard (zero external requests)
    mod_svg = svg_bars([(m, v["codeLoc"]) for m, v in list(repo["modules"].items())[:8]], "#7c5cff")
    hot_svg = svg_bars([(h["file"].split("/")[-1], h["codeLoc"]) for h in repo["hotspots"][:8]], "#38bdf8")
    gradle_svg = svg_bars([(t["task"], t["seconds"]) for t in (gradle or {}).get("slowestTasks", [])[:10]], "#f59e0b") if gradle else ""
    cdp_svg = svg_bars([(s["label"], s["scriptMsPerFrame"]) for s in (cdp or {}).get("scenarios", [])], "#34d399") if cdp else ""

    cards = [
        ("Code LOC", f"{k['codeLoc']:,}", delta_str(k["codeLoc"], bk.get("codeLoc"))),
        ("@Composable", f"{k['composables']:,}", delta_str(k["composables"], bk.get("composables"))),
        ("@Test methods", f"{k['testMethods']:,}", delta_str(k["testMethods"], bk.get("testMethods"))),
        ("Scan time", f"{repo['scanMs']} ms", delta_str(repo["scanMs"], base.get("scanMs"), invert=True)),
    ]
    if gradle:
        cards.append(("Gradle build", f"{gradle['totalBuildSec']} s", delta_str(gradle["totalBuildSec"], base.get("gradleTotalSec"), invert=True)))
    if cdp:
        ms = summary["web"]["musicExpandedScriptMs"]
        if ms is not None:
            cards.append(("Music stage JS/frame", f"{ms} ms", "CDP steady-state"))

    card_html = "".join(
        f'<div class="card"><div class="k">{html.escape(title)}</div><div class="v">{html.escape(val)}</div><div class="d">{html.escape(d)}</div></div>'
        for title, val, d in cards
    )
    sections = [
        f'<section><h2>Code LOC by module</h2>{mod_svg}</section>',
        f'<section><h2>Largest Kotlin hotspots</h2>{hot_svg}</section>',
    ]
    if gradle_svg:
        sections.append(f'<section><h2>Slowest Gradle tasks (seconds)</h2>{gradle_svg}</section>')
    if cdp_svg:
        sections.append(f'<section><h2>Web preview JS cost per frame (ms, software GL)</h2>{cdp_svg}</section>')

    page = f"""<!doctype html>
<html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>DYNOVA Velocity Dashboard · {html.escape(sha)}</title>
<style>
  body{{margin:0;background:#0b0a14;color:#f2efff;font:14px/1.5 system-ui,-apple-system,Segoe UI,sans-serif;padding:28px;}}
  h1{{margin:0 0 4px;font-size:24px;letter-spacing:-0.02em;}} .sub{{color:#9b96b5;margin-bottom:22px;font-size:13px;}}
  .grid{{display:grid;grid-template-columns:repeat(auto-fit,minmax(170px,1fr));gap:12px;margin-bottom:22px;}}
  .card{{background:#151324;border:1px solid #28243d;border-radius:16px;padding:16px;}}
  .k{{color:#9b96b5;font-size:12px;text-transform:uppercase;letter-spacing:.06em;}}
  .v{{font-size:26px;font-weight:700;margin:6px 0;}} .d{{font-size:12px;color:#b9b3d4;}}
  section{{background:#12101e;border:1px solid #242035;border-radius:16px;padding:18px;margin-bottom:16px;overflow-x:auto;}}
  h2{{font-size:15px;margin:0 0 12px;color:#dcd7f5;}}
  pre{{white-space:pre-wrap;background:#0d0c16;padding:14px;border-radius:12px;color:#bdb8d6;font-size:12px;}}
</style></head><body>
<h1>⚡ DYNOVA Velocity & Performance</h1>
<div class="sub">Commit <code>{html.escape(sha)}</code> · {html.escape(now)} · zero external dependencies</div>
<div class="grid">{card_html}</div>
{''.join(sections)}
<section><h2>Full Markdown report</h2><pre>{html.escape(chr(10).join(md))}</pre></section>
</body></html>"""
    args.html.write_text(page, encoding="utf-8")
    print(f"Rendered {args.md}, {args.html}, {args.json}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
