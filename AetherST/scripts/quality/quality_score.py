#!/usr/bin/env python3
"""Quality score of the AetherST Kotlin/Compose code base — one number, with the reasons.

Reads what the Gradle tasks wrote (compose compiler reports, detekt, Android Lint, the Roborazzi layout
audit) and what the sources say (animation budget), and prints a score out of 100 plus a Markdown summary.
Exit code 1 under the threshold, so the CI job fails and the loop «measure -> fix -> measure» continues.

Usage: quality_score.py --root <AetherST dir> [--threshold 90] [--out ci/quality]
"""
import argparse
import json
import os
import re
import sys
from pathlib import Path

KOTLIN_DIRS = ["app/src/main/java", "composeApp/src/commonMain/kotlin", "composeApp/src/androidMain/kotlin"]


def read(p: Path) -> str:
    try:
        return p.read_text(encoding="utf-8", errors="replace")
    except Exception:
        return ""


# --------------------------------------------------------------------------- compose compiler report
def compose_score(root: Path, out: Path) -> dict:
    """Stability of the composables, from the Compose compiler report (`*-composables.txt`).

    With strong skipping (default since Kotlin 2.0.20) every restartable composable is skippable, value-returning
    ones excepted — so "not skippable" is not the signal. The signal is an `unstable` parameter: it is compared
    by instance, so the composable recomposes whenever the caller passes a new instance (a fresh list, a new
    data object); stable parameters are compared by value. Scored: share of restartable composables that carry
    no unstable parameter (target >= 80 %), with the offending types listed so the fix is visible."""
    files = []
    for rep in (root / "composeApp/build/compose_compiler", root / "app/build/compose_compiler"):
        if rep.exists():
            files += list(rep.glob("*-composables.txt"))
    r = {"found": bool(files), "total": 0, "with_unstable": 0, "value_returning": 0, "unstable_params": 0, "unstable_types": {}, "offenders": []}
    for f in files:
        txt = read(f)
        for b in re.split(r"\n(?=restartable)", txt):
            m = re.match(r"restartable( skippable)? scheme\(\"[^\"]*\"\) fun ([\w.]+)", b)
            if not m:
                continue
            r["total"] += 1
            unstable = re.findall(r"\bunstable (\w+): ([^\n=]+)", b)
            if not m.group(1) and not unstable:
                r["value_returning"] += 1
            if unstable:
                r["with_unstable"] += 1
                r["unstable_params"] += len(unstable)
                if len(r["offenders"]) < 12:
                    r["offenders"].append({"name": m.group(2), "unstable": [f"{n}: {t.strip()[:40]}" for n, t in unstable[:4]]})
                for _, t in unstable:
                    key = re.split(r"[<=]", t.strip())[0].strip()
                    r["unstable_types"][key] = r["unstable_types"].get(key, 0) + 1
    r["clean_share"] = ((r["total"] - r["with_unstable"]) / r["total"]) if r["total"] else 1.0
    (out / "compose.json").write_text(json.dumps(r, indent=2))
    return r


# --------------------------------------------------------------------------- detekt
def detekt_score(root: Path, out: Path) -> dict:
    """detekt findings from its XML (Checkstyle-like) report, parsed as XML so attribute order cannot matter."""
    import xml.etree.ElementTree as ET
    xml = root / "app/build/reports/detekt/detekt.xml"
    r = {"found": xml.exists(), "issues": 0, "by_rule": {}, "files": {}}
    if xml.exists():
        try:
            for fel in ET.parse(xml).getroot().iter("file"):
                name = (fel.get("name") or "?").split("/AetherST/")[-1]
                for e in fel.iter("error"):
                    rule = (e.get("source") or "detekt.?").split(".")[-1]
                    r["issues"] += 1
                    r["by_rule"][rule] = r["by_rule"].get(rule, 0) + 1
                    r["files"][name] = r["files"].get(name, 0) + 1
        except ET.ParseError as ex:
            r["error"] = str(ex)
    (out / "detekt.json").write_text(json.dumps(r, indent=2))
    return r


# --------------------------------------------------------------------------- android lint
def lint_score(root: Path, out: Path) -> dict:
    """Android Lint: counts errors and warnings by issue id, parsed from the XML tree (attribute order varies
    between lint versions; a regex on `<issue id=... severity=...` silently matched nothing in CI)."""
    import xml.etree.ElementTree as ET
    xml = root / "app/build/reports/lint-results-debug.xml"
    r = {"found": xml.exists(), "errors": 0, "warnings": 0, "by_id": {}}
    if xml.exists():
        try:
            for issue in ET.parse(xml).getroot().iter("issue"):
                iid = issue.get("id") or "?"
                sev = issue.get("severity") or "Warning"
                r["by_id"][iid] = r["by_id"].get(iid, 0) + 1
                if sev in ("Error", "Fatal"):
                    r["errors"] += 1
                else:
                    r["warnings"] += 1
        except ET.ParseError as e:
            r["error"] = str(e)
    (out / "lint.json").write_text(json.dumps(r, indent=2))
    return r


# --------------------------------------------------------------------------- layout audit (Roborazzi)
def audit_score(root: Path, out: Path) -> dict:
    """The Roborazzi layout audit: `[x1,y1..x2,y2] CLIPPED "text"` / `OVERLAP` / `RENDER FAILED` lines per frame.
    Frames are 360x760dp: a node whose bottom edge reaches the frame bottom (y2 >= 755) is cut by the screen
    edge — it scrolls in, it is not a bug — and `[0,0..0,0]` is a hidden tab label (measured, not drawn)."""
    cands = sorted(root.glob("app/build/roborazzi-screens/audit*.txt")) + sorted(root.glob("app/build/outputs/roborazzi/**/audit*.txt")) + sorted(root.glob("ci/**/audit*.txt"))
    r = {"found": bool(cands), "file": str(cands[0]) if cands else "", "frames": 0, "overlap": 0, "render_failed": 0, "clipped": 0, "clipped_fold": 0, "offenders": []}
    for f in cands[:1]:
        txt = read(f)
        r["frames"] = len(re.findall(r"^=== ", txt, re.M))
        for line in txt.splitlines():
            m = re.match(r"\s*\[(\d+),(\d+)\.\.(\d+),(\d+)\]\s+(CLIPPED|OVERLAP|RENDER FAILED)\s+\"(.*)\"$", line)
            if not m:
                if "OVERLAP" in line and "overlapping pairs" not in line:
                    r["overlap"] += 1
                    r["offenders"].append(line[:160])
                continue
            kind = m.group(5)
            y2 = int(m.group(4))
            if kind == "OVERLAP":
                r["overlap"] += 1
                r["offenders"].append(line.strip()[:160])
            elif kind == "RENDER FAILED":
                r["render_failed"] += 1
                r["offenders"].append(line.strip()[:160])
            else:
                if y2 >= 755 or m.group(0).lstrip().startswith("[0,0..0,0]"):
                    r["clipped_fold"] += 1
                else:
                    r["clipped"] += 1
                    if len(r["offenders"]) < 40:
                        r["offenders"].append(line.strip()[:160])
        # The per-frame summary lines carry the authoritative counts: "overlapping pairs: N, clipped nodes: N".
        pairs = sum(int(x) for x in re.findall(r"overlapping pairs: (\d+)", txt))
        r["overlap"] = max(r["overlap"], pairs)
    (out / "audit.json").write_text(json.dumps(r, indent=2))
    return r


# --------------------------------------------------------------------------- animation budget (static)
STIFFNESS_LOW = re.compile(r"StiffnessLow\b")
SPRING_TARGET_INFINITE = re.compile(r"animate\w+AsState\(\s*targetValue\s*=\s*[^,]*(?:breath|pulse|glow|halo|shimmer|aurora|flow)\w*", re.S)
LONG_TWEEN = re.compile(r"tween\(\s*(\d{4,})")
INFINITE_CALL = re.compile(r"rememberInfiniteTransition")


def animation_budget(root: Path, out: Path) -> dict:
    """Static rules of the motion system (ui/components/Motion.kt is the vocabulary):
    - no `StiffnessLow` spring (settles in ~1 s, reads as «stuck»);
    - a one-shot `tween(n)` with n > 1000 ms is too slow for a UI state change;
    - a loop (`infiniteRepeatable`) must use a `Motion.PERIOD_*` token, so everything that breathes shares one period;
    - an infinite transition's value must never be a spring's target (restarts the spring every frame).
    Comment lines are ignored."""
    r = {"stiffness_low": [], "infinite_as_spring_target": [], "one_shot_tween_over_1s": [], "untokenized_loop": [], "infinite_transitions": 0}
    for d in KOTLIN_DIRS:
        for f in (root / d).rglob("*.kt"):
            if f.name == "Motion.kt":
                continue
            txt = read(f)
            rel = str(f.relative_to(root))
            lines = txt.splitlines()
            r["infinite_transitions"] += len(INFINITE_CALL.findall(txt))
            for i, line in enumerate(lines, 1):
                st = line.strip()
                if st.startswith("//") or st.startswith("*") or st.startswith("/*"):
                    continue
                if STIFFNESS_LOW.search(line):
                    r["stiffness_low"].append(f"{rel}:{i}")
                if "animateFloatAsState" in line and SPRING_TARGET_INFINITE.search(txt[max(0, txt.find(line) - 200): txt.find(line) + len(line) + 10]):
                    r["infinite_as_spring_target"].append(f"{rel}:{i}")
                ctx = " ".join(lines[max(0, i - 3): i + 1])
                is_loop = "infiniteRepeatable" in ctx
                for m in re.finditer(r"tween\(\s*(\d+)", line):
                    ms = int(m.group(1))
                    if is_loop:
                        r["untokenized_loop"].append(f"{rel}:{i} tween({ms})")
                    elif ms > 1000:
                        r["one_shot_tween_over_1s"].append(f"{rel}:{i} tween({ms})")
    (out / "animation.json").write_text(json.dumps(r, indent=2))
    return r


# --------------------------------------------------------------------------- scoring
def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--root", required=True)
    ap.add_argument("--threshold", type=int, default=90)
    ap.add_argument("--out", default="ci/quality")
    ap.add_argument("--clipped-budget", type=int, default=0)
    a = ap.parse_args()
    root = Path(a.root).resolve()
    out = Path(a.out)
    out.mkdir(parents=True, exist_ok=True)

    comp = compose_score(root, out)
    det = detekt_score(root, out)
    lin = lint_score(root, out)
    aud = audit_score(root, out)
    anim = animation_budget(root, out)

    score = 100.0
    notes = []

    # A report that was not produced (compile failed, task skipped) scores nothing for its section: a missing
    # measurement is never a pass.
    # 1) Compose: 30 points. Target >= 80 % of restartable composables without an unstable parameter; each point
    #    under costs 1.5.
    comp_pts = max(0.0, 30 - max(0.0, (0.80 - comp["clean_share"]) * 100) * 1.5) if comp["found"] else 0.0
    score -= 30 - comp_pts
    top_types = ", ".join(f"{k} x{v}" for k, v in sorted(comp["unstable_types"].items(), key=lambda kv: -kv[1])[:6])
    notes.append(f"compose: {comp['with_unstable']}/{comp['total']} composables carry an unstable parameter ({comp['clean_share']*100:.0f} % clean, target 80; types: {top_types or 'none'}) -> -{30-comp_pts:.1f}")

    # 2) detekt: 25 points, 0 issues = full. Each issue costs 1 (cap 25).
    det_pts = max(0.0, 25 - det["issues"]) if det["found"] else 0.0
    score -= 25 - det_pts
    notes.append(f"detekt: {det['issues']} issues → −{25-det_pts:.1f}")

    # 3) lint: 15 points. Errors (correctness) cost 3 each; warnings cost 0.1 each but never more than 5 in all.
    lint_pts = max(0.0, 15 - lin["errors"] * 3 - min(5.0, lin["warnings"] * 0.1)) if lin["found"] else 0.0
    score -= 15 - lint_pts
    notes.append(f"lint: {lin['errors']} errors, {lin['warnings']} warnings → −{15-lint_pts:.1f}")

    # 4) layout audit: 20 points. OVERLAP / RENDER FAILED = hard fail (all 20), CLIPPED beyond the fold budget 1 each.
    aud_pts = 20.0
    if not aud["found"]:
        aud_pts = 0.0
    elif aud["overlap"] or aud["render_failed"]:
        aud_pts = 0.0
    else:
        aud_pts = max(0.0, 20 - max(0, aud["clipped"] - a.clipped_budget) * 1.0)
    score -= 20 - aud_pts
    notes.append(f"layout: {aud['frames']} frames, {aud['overlap']} overlap, {aud['render_failed']} render-failed, {aud['clipped']} clipped (fold {aud['clipped_fold']}) → −{20-aud_pts:.1f}")

    # 5) animation budget: 10 points. StiffnessLow 1 each, infinite-value-as-spring-target 3 each, tween>1 s 0.5 each.
    anim_pts = max(0.0, 10 - len(anim["stiffness_low"]) * 1.0 - len(anim["infinite_as_spring_target"]) * 3.0 - len(anim["one_shot_tween_over_1s"]) * 0.5 - len(anim["untokenized_loop"]) * 0.5)
    score -= 10 - anim_pts
    notes.append(f"motion: {len(anim['stiffness_low'])} StiffnessLow, {len(anim['infinite_as_spring_target'])} infinite→spring, {len(anim['one_shot_tween_over_1s'])} one-shot tween>1s, {len(anim['untokenized_loop'])} untokenized loops, {anim['infinite_transitions']} infinite transitions → −{10-anim_pts:.1f}")

    score = round(max(0.0, min(100.0, score)), 1)
    passed = score >= a.threshold

    md = [f"# Quality score: {score}/100 — {'PASS' if passed else 'FAIL'} (threshold {a.threshold})", ""]
    md += [f"- {n}" for n in notes]
    md += ["", "## Compose: composables with unstable parameters (restartable, recompose on every parent pass)"]
    if comp["offenders"]:
        md += [f"- `{o['name']}` — unstable: {', '.join(o['unstable']) or '?'}" for o in comp["offenders"]]
    else:
        md += ["- none"]
    md += ["", "## detekt by rule"]
    md += [f"- {k}: {v}" for k, v in sorted(det["by_rule"].items(), key=lambda kv: -kv[1])] or ["- none"]
    md += ["", "## Layout audit offenders"]
    md += [f"- {o}" for o in aud["offenders"]] or ["- none"]
    md += ["", "## Animation budget"]
    md += [f"- StiffnessLow: {', '.join(anim['stiffness_low']) or 'none'}"]
    md += [f"- infinite value as spring target: {', '.join(anim['infinite_as_spring_target']) or 'none'}"]
    md += [f"- one-shot tween > 1 s: {', '.join(anim['one_shot_tween_over_1s']) or 'none'}"]
    md += [f"- loops without a Motion.PERIOD_* token: {', '.join(anim['untokenized_loop']) or 'none'}"]
    (out / "SCORE.md").write_text("\n".join(md) + "\n", encoding="utf-8")
    (out / "score.json").write_text(json.dumps({"score": score, "passed": passed, "threshold": a.threshold, "notes": notes}, indent=2))

    print("\n".join(md))
    if "GITHUB_OUTPUT" in os.environ:
        with open(os.environ["GITHUB_OUTPUT"], "a") as fh:
            fh.write(f"score={score}\npassed={'true' if passed else 'false'}\n")
    # The job log is not readable from outside; the score travels as an annotation instead.
    if os.environ.get("GITHUB_ACTIONS") == "true":
        top = [o["name"] + " (" + ", ".join(o["unstable"]) + ")" for o in comp["offenders"][:6]]
        rules = [f"{k}×{v}" for k, v in sorted(det["by_rule"].items(), key=lambda kv: -kv[1])[:8]]
        detail = " | ".join(notes) + (" || unskippable: " + "; ".join(top) if top else "") + (" || detekt: " + ", ".join(rules) if rules else "")
        detail = detail.replace("%", "%25").replace("\n", " ")
        level = "notice" if passed else "error"
        print(f"::{level} title=Quality score {score}/100 ({'pass' if passed else 'below ' + str(a.threshold)})::{detail[:1500]}")
        # The complete detekt table (rule x count), chunked: the first run only showed the top 8.
        table = [f"{k} x{v}" for k, v in sorted(det["by_rule"].items(), key=lambda kv: -kv[1])]
        if len(table) > 8:
            chunks, cur = [], ""
            for t in table:
                if cur and len(cur) + len(t) + 3 > 3000:
                    chunks.append(cur)
                    cur = ""
                cur = (cur + " | " + t) if cur else t
            if cur:
                chunks.append(cur)
            for n, c in enumerate(chunks, 1):
                print(f"::notice title=detekt rules [{n}/{len(chunks)}]::{c.replace('%', '%25')}")
    return 0 if passed else 1


if __name__ == "__main__":
    sys.exit(main())
