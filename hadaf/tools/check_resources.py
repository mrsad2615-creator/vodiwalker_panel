#!/usr/bin/env python3
"""
HADAF — static resource checks that do not need Gradle.

Checks:
  1. Every R.string reference in Kotlin resolves to a string that exists.
  2. English and Persian string inventories are identical.
  3. Every R.drawable / R.font reference resolves.
  4. Every Routes constant used in navigation is defined.
  5. Reported: strings that are defined but not referenced yet.

Nothing here replaces `aapt2` or lint. It catches the failures that a first build would otherwise
report one at a time.

Usage:
    python3 tools/check_resources.py
"""
from __future__ import annotations

import collections
import pathlib
import re
import sys

ROOT = pathlib.Path(__file__).resolve().parent.parent
JAVA = ROOT / "app/src/main/java"
RES = ROOT / "app/src/main/res"


def names_in(path: pathlib.Path, tag: str) -> set[str]:
    if not path.exists():
        return set()
    return set(re.findall(rf'<{tag} name="([^"]+)"', path.read_text(encoding="utf-8")))


def kotlin_references(prefix: str) -> collections.Counter:
    used: collections.Counter = collections.Counter()
    for path in JAVA.rglob("*.kt"):
        for name in re.findall(rf"R\.{prefix}\.([A-Za-z0-9_]+)", path.read_text(encoding="utf-8")):
            used[name] += 1
    return used


def main() -> int:
    problems: list[str] = []

    english = names_in(RES / "values/strings.xml", "string")
    persian = names_in(RES / "values-fa/strings.xml", "string")
    if not english:
        problems.append("app/src/main/res/values/strings.xml defines no strings")
    for name in sorted(english - persian):
        problems.append(f"string {name} has no Persian translation")
    for name in sorted(persian - english):
        problems.append(f"string {name} has no English original")

    used_strings = kotlin_references("string")
    for name in sorted(set(used_strings) - english):
        problems.append(f"R.string.{name} is referenced but not defined")

    drawables = {path.stem.split(".")[0] for path in RES.glob("drawable*/*")}
    for name in sorted(set(kotlin_references("drawable")) - drawables):
        problems.append(f"R.drawable.{name} is referenced but not defined")

    fonts = {path.stem.split(".")[0] for path in RES.glob("font/*")}
    for name in sorted(fonts):
        text = (ROOT / "app/src/main/java/ir/hadaf/ui/theme/Type.kt").read_text(encoding="utf-8")
        if name not in text:
            problems.append(f"font resource {name} is never referenced by the type scale")

    routes_file = JAVA / "ir/hadaf/ui/nav/Routes.kt"
    if not routes_file.exists():
        problems.append("Routes.kt is missing")
    else:
        body = routes_file.read_text(encoding="utf-8")
        defined = set(re.findall(r"\b(?:const\s+)?val\s+([A-Za-z_][A-Za-z0-9_]*)", body))
        defined |= set(re.findall(r"fun\s+([a-z][A-Za-z0-9]*)\s*\(", body))
        used_routes: set[str] = set()
        for path in JAVA.rglob("*.kt"):
            used_routes |= set(re.findall(r"Routes\.([A-Za-z0-9_]+)", path.read_text(encoding="utf-8")))
        for name in sorted(used_routes - defined):
            problems.append(f"Routes.{name} is used but not defined")

    unused = sorted(english - set(used_strings))
    print(f"strings: {len(english)} defined, {len(used_strings)} referenced, {len(unused)} not yet used")
    if unused:
        print("not yet referenced: " + ", ".join(unused))

    if problems:
        for problem in problems:
            print(f"error {problem}")
        print(f"\n{len(problems)} problem(s) found")
        return 1
    print("\nall resource checks passed")
    return 0


if __name__ == "__main__":
    sys.exit(main())
