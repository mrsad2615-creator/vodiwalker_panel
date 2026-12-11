#!/usr/bin/env python3
"""Fast, zero-dependency design & code velocity metrics for the DYNOVA repository.

Scans Kotlin/Compose sources, Android XML resources (with real XML parse validation),
test density, string-locale parity, technical-debt markers and complexity hotspots.
Runs in <1s on the full repo so it can gate every push without waiting for Gradle.
"""
from __future__ import annotations

import json
import os
import re
import sys
import time
import xml.etree.ElementTree as ET
from collections import defaultdict
from pathlib import Path

EXCLUDE_DIRS = {"build", ".gradle", ".git", ".idea", ".kotlin", "node_modules", ".dynova-preview", "captures"}
COMPOSABLE_RE = re.compile(r"@Composable\b")
FUN_RE = re.compile(r"\bfun\s+[A-Za-z0-9_`<>.]+")
TEST_RE = re.compile(r"@Test\b")
DEBT_RE = re.compile(r"\b(TODO|FIXME|HACK|XXX)\b")


def is_excluded(path: Path) -> bool:
    return any(part in EXCLUDE_DIRS for part in path.parts)


def count_code_lines(text: str) -> tuple[int, int]:
    """Return (non_blank_lines, code_lines_excluding_comments) with block-comment stripping."""
    non_blank = sum(1 for line in text.splitlines() if line.strip())
    stripped = re.sub(r"/\*.*?\*/", "", text, flags=re.S)
    code = sum(1 for line in stripped.splitlines() if line.strip() and not line.lstrip().startswith("//"))
    return non_blank, code


def scan_repo(root: Path) -> dict:
    t0 = time.perf_counter()
    kotlin_files = 0
    kotlin_loc = 0
    kotlin_code_loc = 0
    composables = 0
    functions = 0
    test_files = 0
    test_methods = 0
    debt_markers = 0
    by_module: dict[str, dict] = defaultdict(lambda: {"files": 0, "loc": 0, "codeLoc": 0, "composables": 0, "tests": 0})
    hotspots: list[dict] = []

    xml_total = 0
    xml_invalid: list[str] = []
    strings_by_locale: dict[str, dict[str, int]] = defaultdict(lambda: {"total": 0, "translatable": 0})
    string_keys: dict[str, set[str]] = defaultdict(set)

    for dirpath, dirnames, filenames in os.walk(root):
        rel_dir = Path(dirpath).relative_to(root)
        dirnames[:] = [d for d in dirnames if d not in EXCLUDE_DIRS]
        if is_excluded(rel_dir):
            continue
        for fn in filenames:
            p = Path(dirpath) / fn
            rel = str(p.relative_to(root))
            if fn.endswith((".kt", ".kts")):
                try:
                    text = p.read_text(encoding="utf-8", errors="replace")
                except OSError:
                    continue
                non_blank, code = count_code_lines(text)
                n_comp = len(COMPOSABLE_RE.findall(text))
                n_fun = len(FUN_RE.findall(text))
                n_test = len(TEST_RE.findall(text))
                n_debt = len(DEBT_RE.findall(text))
                is_test = "/test/" in rel.replace("\\", "/") or "/androidTest/" in rel.replace("\\", "/")
                kotlin_files += 1
                kotlin_loc += non_blank
                kotlin_code_loc += code
                composables += n_comp
                functions += n_fun
                debt_markers += n_debt
                if is_test:
                    test_files += 1
                    test_methods += n_test

                parts = Path(rel).parts
                if parts[0] == "DYNOVA" and len(parts) >= 3:
                    module = f"DYNOVA/{parts[1]}" if parts[1] != "dynova" else f"dynova/{parts[2]}"
                else:
                    module = parts[0]
                m = by_module[module]
                m["files"] += 1
                m["loc"] += non_blank
                m["codeLoc"] += code
                m["composables"] += n_comp
                m["tests"] += n_test
                if n_fun >= 8 or code >= 200:
                    hotspots.append({"file": rel, "codeLoc": code, "functions": n_fun, "composables": n_comp})

            elif fn.endswith(".xml") and "/res/" in rel.replace("\\", "/"):
                xml_total += 1
                try:
                    tree = ET.parse(p)
                    r = tree.getroot()
                    if r.tag == "resources":
                        locale = p.parent.name  # values, values-fa, values-night, ...
                        if fn.startswith("strings"):
                            for child in r:
                                if child.tag in ("string", "plurals", "string-array"):
                                    strings_by_locale[locale]["total"] += 1
                                    if child.attrib.get("translatable", "true") != "false":
                                        strings_by_locale[locale]["translatable"] += 1
                                    if child.tag == "string" and child.attrib.get("name"):
                                        string_keys[locale].add(child.attrib["name"])
                except ET.ParseError as exc:
                    xml_invalid.append({"file": rel, "error": str(exc)})

    # Locale parity against base values/ string names
    base_keys = string_keys.get("values", set())
    base_translatable = set()
    for p in root.glob("DYNOVA/**/res/values/strings*.xml"):
        if is_excluded(p.relative_to(root)):
            continue
        try:
            for child in ET.parse(p).getroot():
                if child.tag == "string" and child.attrib.get("translatable", "true") != "false" and child.attrib.get("name"):
                    base_translatable.add(child.attrib["name"])
        except ET.ParseError:
            pass
    locale_parity = {}
    for locale, keys in sorted(string_keys.items()):
        if locale == "values" or not base_translatable:
            continue
        missing = sorted(base_translatable - keys)
        extra = sorted(keys - base_keys)
        locale_parity[locale] = {
            "definedStrings": len(keys),
            "missingTranslatable": len(missing),
            "extraKeys": len(extra),
            "coveragePct": round(100.0 * (len(base_translatable) - len(missing)) / max(1, len(base_translatable)), 2),
            "sampleMissing": missing[:8],
        }

    scan_ms = round((time.perf_counter() - t0) * 1000, 2)
    return {
        "scanMs": scan_ms,
        "kotlin": {
            "files": kotlin_files,
            "loc": kotlin_loc,
            "codeLoc": kotlin_code_loc,
            "composables": composables,
            "functions": functions,
            "testFiles": test_files,
            "testMethods": test_methods,
            "testsPerKLoc": round(1000.0 * test_methods / max(1, kotlin_code_loc), 2),
            "debtMarkers": debt_markers,
        },
        "modules": dict(sorted(by_module.items(), key=lambda kv: kv[1]["codeLoc"], reverse=True)),
        "xml": {
            "resourceFiles": xml_total,
            "invalidFiles": xml_invalid,
            "stringsByLocale": dict(strings_by_locale),
            "baseTranslatableStrings": len(base_translatable),
            "localeParity": locale_parity,
        },
        "hotspots": sorted(hotspots, key=lambda h: h["codeLoc"], reverse=True)[:10],
    }


def main() -> int:
    root = Path(sys.argv[1] if len(sys.argv) > 1 else ".").resolve()
    out = Path(sys.argv[2]) if len(sys.argv) > 2 else None
    data = scan_repo(root)
    text = json.dumps(data, indent=2, ensure_ascii=False)
    if out:
        out.parent.mkdir(parents=True, exist_ok=True)
        out.write_text(text + "\n", encoding="utf-8")
        k = data["kotlin"]
        print(
            f"Scanned in {data['scanMs']}ms: {k['files']} Kotlin files, {k['codeLoc']} code LOC, "
            f"{k['composables']} @Composable, {k['testMethods']} @Test, "
            f"XML invalid={len(data['xml']['invalidFiles'])}, debt={k['debtMarkers']}"
        )
    else:
        print(text)
    return 1 if data["xml"]["invalidFiles"] else 0


if __name__ == "__main__":
    raise SystemExit(main())
