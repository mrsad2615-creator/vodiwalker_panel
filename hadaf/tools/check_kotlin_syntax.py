#!/usr/bin/env python3
"""
HADAF — Kotlin syntax gate.

The CI sandbox used to build this project has no Kotlin compiler, so this script cannot
type-check. What it does check is real: every .kt file is parsed with the official
tree-sitter-kotlin grammar (the same grammar GitHub uses for syntax highlighting), and any
ERROR or MISSING node is reported with a line and column.

Exit code 0 means "every file is a syntactically valid Kotlin file".
Exit code 1 means at least one file is not.

Usage:
    python3 tools/check_kotlin_syntax.py [root]
"""
from __future__ import annotations

import sys
from pathlib import Path

try:
    import tree_sitter
    import tree_sitter_kotlin
except ImportError:  # pragma: no cover
    print("tree-sitter or tree-sitter-kotlin missing: pip install tree-sitter tree-sitter-kotlin")
    raise SystemExit(2)


def build_parser():
    try:
        language = tree_sitter.Language(tree_sitter_kotlin.language())
        return tree_sitter.Parser(language)
    except AttributeError:  # tree-sitter < 0.22
        return tree_sitter.Parser()


def collect(root: Path):
    return sorted(p for p in root.rglob("*.kt") if "build" not in p.parts)


def walk_errors(node):
    if node.type in {"ERROR", "MISSING"} or node.is_missing:
        yield node
    for child in node.children:
        yield from walk_errors(child)


def main(argv):
    root = Path(argv[1]) if len(argv) > 1 else Path(__file__).resolve().parent.parent
    parser = build_parser()
    files = collect(root)
    if not files:
        print(f"no .kt files under {root}")
        return 1

    failures = 0
    total_bytes = 0
    for path in files:
        source = path.read_bytes()
        total_bytes += len(source)
        tree = parser.parse(source)
        errors = list(walk_errors(tree.root_node))
        if errors or tree.root_node.has_error:
            failures += 1
            print(f"\nFAIL {path.relative_to(root)}")
            for node in errors[:12]:
                line, column = node.start_point
                snippet = source.splitlines()[line][:120].decode("utf-8", "replace")
                print(f"  {node.type} at line {line + 1}, col {column + 1}: {snippet}")
            if not errors:
                print("  parser reported has_error without an ERROR node")
    print(
        f"\n{len(files)} Kotlin files parsed, {total_bytes / 1024:.1f} KB, "
        f"{failures} file(s) with syntax errors"
    )
    return 1 if failures else 0


if __name__ == "__main__":
    raise SystemExit(main(sys.argv))
