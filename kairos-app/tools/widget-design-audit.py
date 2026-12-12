#!/usr/bin/env python3
"""Focused static quality audit for native Android widget variants and their preview.

This complements (does not replace) the browser/axe app audit. It reports five
explicit widget-specific dimensions, each scored from verifiable requirements.
"""
from pathlib import Path
import re
import sys
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[1]
RES = ROOT / "android/app/src/main/res"
JAVA = ROOT / "android/app/src/main/java/app/kairos/productivity"
LAYOUTS = {p.stem: p for p in (RES / "layout").glob("*.xml")}
checks = {name: [] for name in ("Structure", "Legibility & targets", "Accessibility", "Motion", "Monochrome palette")}

def add(group, condition, label):
    checks[group].append((bool(condition), label))

def parse_layout(stem):
    path = LAYOUTS.get(stem)
    if not path:
        return None
    try:
        return ET.parse(path).getroot()
    except ET.ParseError:
        return None

def attr(node, name, default=""):
    return node.attrib.get(f"{{http://schemas.android.com/apk/res/android}}{name}", default)

def view(root, ident):
    if root is None:
        return None
    return next((e for e in root.iter() if attr(e, "id").endswith("/" + ident)), None)

def dp(value):
    m = re.fullmatch(r"([0-9.]+)dp", value or "")
    return float(m.group(1)) if m else 0

# XML validity / required tiers / hierarchy and control targets.
xml_files = list((RES / "layout").glob("*.xml")) + list((RES / "drawable").glob("widget_*.xml")) + list((RES / "drawable").glob("kw_ic_*.xml")) + list((RES / "anim").glob("widget_*.xml"))
xml_valid = True
for path in xml_files:
    try: ET.parse(path)
    except ET.ParseError as exc:
        xml_valid = False
        print(f"XML ERROR {path.relative_to(ROOT)}: {exc}")
add("Structure", xml_valid, f"XML well-formedness ({len(xml_files)} widget resources)")

required = {
    "daily_widget": ("daily_root", "daily_title", "daily_summary", "daily_progress", "daily_add"),
    "daily_widget_compact": ("daily_root", "daily_title", "daily_summary", "daily_progress", "daily_add"),
    "daily_widget_medium": ("daily_root", "daily_title", "daily_summary", "daily_progress", "daily_add", "daily_hero", "daily_done_count", "daily_completion_percent"),
    "daily_widget_large": ("daily_root", "daily_title", "daily_summary", "daily_progress", "daily_add", "daily_hero", "daily_done_count", "daily_completion_percent"),
    "annual_widget": ("annual_root", "annual_summary", "annual_graph", "annual_labels"),
    "annual_widget_compact": ("annual_root", "annual_summary", "annual_graph", "annual_labels"),
    "annual_widget_medium": ("annual_root", "annual_summary", "annual_graph", "annual_labels"),
    "annual_widget_large": ("annual_root", "annual_summary", "annual_graph", "annual_labels"),
    "chrono_widget": ("widget_root", "widget_time", "widget_progress_ring", "widget_meta"),
    "chrono_widget_compact": ("widget_root", "widget_time", "widget_progress_ring", "widget_meta"),
    "chrono_widget_medium": ("widget_root", "widget_time", "widget_progress_ring", "widget_meta"),
    "chrono_widget_large": ("widget_root", "widget_time", "widget_progress_ring", "widget_meta"),
}
structure_ok = True
for stem, ids in required.items():
    root = parse_layout(stem)
    missing = [ident for ident in ids if view(root, ident) is None]
    ok = root is not None and not missing
    structure_ok &= ok
    if not ok: print(f"STRUCTURE {stem}: missing {', '.join(missing) if missing else 'layout'}")
add("Structure", structure_ok, f"Daily / annual / focus tiers retain their essential information hierarchy ({len(required)} variants)")

# References to local drawable and animation resources must resolve.
refs_ok = True
for path in xml_files:
    text = path.read_text(encoding="utf-8")
    for kind, name in re.findall(r"@(drawable|anim)/([A-Za-z0-9_]+)", text):
        folder = RES / kind
        if not (folder / f"{name}.xml").exists():
            refs_ok = False
            print(f"MISSING @{kind}/{name} referenced by {path.relative_to(ROOT)}")
add("Structure", refs_ok, "All widget drawable and animation references resolve")

# 48dp add action and 44dp task rows are measurable native targets.
targets_ok = True
for stem in ("daily_widget", "daily_widget_compact", "daily_widget_medium", "daily_widget_large"):
    root = parse_layout(stem)
    add_view = view(root, "daily_add")
    ok = add_view is not None and min(dp(attr(add_view, "layout_width")), dp(attr(add_view, "layout_height"))) >= 44
    if not ok: print(f"TARGET {stem}: add action is below 44dp")
    targets_ok &= ok
    for i in range(1, 4):
        row = view(root, f"daily_row_{i}")
        if row is not None and dp(attr(row, "layout_height")) < 44:
            targets_ok = False
            print(f"TARGET {stem}: task row {i} is below 44dp")
add("Legibility & targets", targets_ok, "Daily add and task hit areas meet the 44dp interaction proxy")

font_ok = True
for stem in required:
    if not stem.startswith("daily_widget"):
        continue
    root = parse_layout(stem)
    for ident, floor in (("daily_title", 14), ("daily_summary", 12)):
        item = view(root, ident)
        size = float(attr(item, "textSize", "0sp").removesuffix("sp")) if item is not None else 0
        if size < floor:
            font_ok = False
            print(f"TYPE {stem}/{ident}: {size:g}sp < {floor}sp")
add("Legibility & targets", font_ok, "Primary daily title and summary meet readable type floors")

# Runtime descriptions and reliable actions for RemoteViews.
section_java = (JAVA / "SectionWidget.java").read_text(encoding="utf-8")
chrono_java = (JAVA / "ChronoWidget.java").read_text(encoding="utf-8")
a11y_checks = [
    ("daily add has a Persian action label", all(attr(view(parse_layout(s), "daily_add"), "contentDescription") for s in ("daily_widget", "daily_widget_compact", "daily_widget_medium", "daily_widget_large"))),
    ("dynamic task rows expose status and task text", "setContentDescription(ROWS[i], state + \"، باز کردن وظیفه: \" + text)" in section_java),
    ("annual chart exposes month values", "setContentDescription(R.id.annual_graph, accessible.toString())" in section_java),
    ("focus ring carries progress / ready state", "setContentDescription(R.id.widget_progress_ring" in chrono_java),
    ("focus widget root describes current session", "setContentDescription(R.id.widget_root" in chrono_java),
]
for label, ok in a11y_checks: add("Accessibility", ok, label)

# Motion must be built into each actual Android widget tier (not just CSS).
motion_ok = True
for stem in ("daily_widget", "daily_widget_compact", "daily_widget_medium", "daily_widget_large"):
    root = parse_layout(stem)
    flippers = [e for e in root.iter() if e.tag.endswith("ViewFlipper")] if root is not None else []
    ok = any(attr(e, "autoStart") == "true" and int(attr(e, "flipInterval", "0")) >= 1800 for e in flippers)
    motion_ok &= ok
    if not ok: print(f"MOTION {stem}: no slow, launcher-native ViewFlipper")
for stem in ("chrono_widget", "chrono_widget_compact", "chrono_widget_medium", "chrono_widget_large"):
    root = parse_layout(stem)
    flipper = view(root, "widget_progress_ring")
    ok = flipper is not None and flipper.tag.endswith("ViewFlipper") and attr(flipper, "autoStart") == "true"
    motion_ok &= ok
    if not ok: print(f"MOTION {stem}: animated focus ring missing")
for anim in ("widget_soft_in.xml", "widget_soft_out.xml"):
    p = RES / "anim" / anim
    ok = p.exists()
    motion_ok &= ok
    if not ok: print(f"MOTION missing res/anim/{anim}")
add("Motion", motion_ok, "Daily icon and focus progress use restrained in-widget animation in every size tier")

preview_ok = all("prefers-reduced-motion" in p.read_text(encoding="utf-8") and "@keyframes" in p.read_text(encoding="utf-8") for p in (ROOT / "widget-preview.html", ROOT / "widget-preview/index.html"))
add("Motion", preview_ok, "Both web preview files honor reduced-motion preferences")

# Android hex colors use AARRGGBB; only RGB channels are compared.
palette_ok = True
for path in xml_files:
    text = path.read_text(encoding="utf-8")
    for color in re.findall(r"#[0-9A-Fa-f]{6}(?:[0-9A-Fa-f]{2})?\b", text):
        rgb = color[1:][-6:]
        if rgb[0:2].lower() != rgb[2:4].lower() or rgb[2:4].lower() != rgb[4:6].lower():
            palette_ok = False
            print(f"PALETTE {path.relative_to(ROOT)}: {color} is not grayscale")
for path in (JAVA / "SectionWidget.java", JAVA / "ChronoWidget.java"):
    text = path.read_text(encoding="utf-8")
    for call in re.findall(r"Color\.(?:rgb|argb)\(([^)]*)\)", text):
        vals = re.findall(r"(?<![A-Za-z])\d+", call)
        if len(vals) >= 3 and len(set(vals[-3:])) != 1:
            palette_ok = False
            print(f"PALETTE {path.name}: Color call ({call}) is not grayscale")
for path in (ROOT / "widget-preview.html", ROOT / "widget-preview/index.html"):
    text = path.read_text(encoding="utf-8")
    for token in re.findall(r"#[0-9A-Fa-f]{3,8}\b", text):
        h = token[1:]
        rgb = [h[i] * 2 for i in range(3)] if len(h) in (3, 4) else [h[i:i + 2] for i in (0, 2, 4)]
        if len(set(v.lower() for v in rgb)) != 1:
            palette_ok = False
            print(f"PALETTE {path.name}: {token} is not grayscale")
    for call in re.findall(r"rgba?\(([^)]*)\)", text, flags=re.I):
        vals = re.findall(r"(?<![A-Za-z])\d+(?:\.\d+)?", call)
        if len(vals) >= 3 and len(set(vals[:3])) != 1:
            palette_ok = False
            print(f"PALETTE {path.name}: rgb({call}) is not grayscale")
for name in ("widget_preview_daily.png", "widget_preview_annual.png", "widget_preview_focus.png"):
    image = RES / "drawable-nodpi" / name
    try:
        header = image.read_bytes()[:26]
        ok = header[:8] == bytes([137, 80, 78, 71, 13, 10, 26, 10]) and header[25] in (0, 4)
    except OSError:
        ok = False
    if not ok:
        palette_ok = False
        print(f"PALETTE {image.relative_to(ROOT)}: preview must be encoded as grayscale PNG")
add("Monochrome palette", palette_ok, "Android surfaces, charts, web preview and launcher artwork use grayscale only")

# report score for all group dimensions; a binary failure cannot be hidden by averaging.
all_pass = True
for group, rows in checks.items():
    passed = sum(ok for ok, _ in rows)
    score = round(100 * passed / len(rows)) if rows else 0
    print(f"{group}: {score}/100 ({passed}/{len(rows)} checks)")
    for ok, label in rows: print(f"  {'PASS' if ok else 'FAIL'}  {label}")
    all_pass &= passed == len(rows)
print(f"WIDGET QUALITY: {'100/100 — all audited checks pass' if all_pass else 'FOLLOW-UP REQUIRED'}")
if not all_pass: sys.exit(1)
