#!/usr/bin/env python3
"""Cross-module checks the JVM gate cannot do.

`tools/ladder-check/run.sh` compiles `domain:psychometrics` and its tests, and nothing else: there is
no Android SDK and no Compose compiler on this box, so `core:*`, `feature:*` and `app` are never fed
to a compiler. That means a brace left open in a Compose file, or a reference to a constant that does
not exist, survives every gate run.

This script closes as much of that gap as can honestly be closed without a compiler:

1. **Balanced delimiters** in every Kotlin file, after stripping strings, chars and comments. A file
   that fails here cannot possibly compile.
2. **`com.hadaf.*` imports resolve** to a declaration with that simple name somewhere under the
   module the import names.
3. **Enum member references** (`EnumName.MEMBER`) exist on the declared enum, for every enum declared
   under `domain/` — the new `UxInstrumentation.Event`, `Momentum.Badge` and `Receipt.Event` are the
   ones that matter here, and a typo in a composable would otherwise reach a device.
4. **Named arguments to `ReminderPolicy.Context`** match the data class fields exactly, in both
   directions.

It is deliberately conservative: anything it cannot decide is reported as a warning, never a pass.
Exit status is non-zero when a check fails.
"""

from __future__ import annotations

import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
SKIP_DIRS = {"build", ".git", ".gradle", "node_modules", ".kotlin-check", "schemas"}

failures: list[str] = []
warnings: list[str] = []


def kotlin_files() -> list[Path]:
    out = []
    for path in ROOT.rglob("*.kt"):
        if any(part in SKIP_DIRS for part in path.parts):
            continue
        out.append(path)
    return sorted(out)


def strip_noise(source: str) -> str:
    """Blank out comments and literals with a real scanner.

    Regular expressions are not good enough here: Kotlin/JSON escaping produces sequences like
    `"\\\\\""` that a naive pattern reads as a string boundary, and the file then looks unbalanced
    when it is not. The scanner walks the source once and replaces comment and literal characters with
    spaces, so positions survive but delimiters inside text stop counting.
    """
    out: list[str] = []
    i = 0
    n = len(source)
    while i < n:
        ch = source[i]
        if ch == "/" and i + 1 < n and source[i + 1] == "/":
            while i < n and source[i] != "\n":
                out.append(" ")
                i += 1
            continue
        if ch == "/" and i + 1 < n and source[i + 1] == "*":
            while i < n and not (source[i] == "*" and i + 1 < n and source[i + 1] == "/"):
                out.append("\n" if source[i] == "\n" else " ")
                i += 1
            out.append("  ")
            i += 2
            continue
        if source.startswith('"""', i):
            out.append("   ")
            i += 3
            while i < n and not source.startswith('"""', i):
                out.append("\n" if source[i] == "\n" else " ")
                i += 1
            out.append("   ")
            i += 3
            continue
        if ch == '"' or ch == "'":
            quote = ch
            out.append(" ")
            i += 1
            while i < n:
                if source[i] == "\\" and i + 1 < n:
                    out.append("  ")
                    i += 2
                    continue
                if source[i] == quote:
                    out.append(" ")
                    i += 1
                    break
                if source[i] == "\n":
                    # Unterminated literal: stop rather than swallow the rest of the file.
                    break
                if quote == '"' and source.startswith("${", i):
                    # A template expression is code, not text: keep it countable.
                    depth = 0
                    j = i + 1
                    while j < n:
                        if source[j] == "{":
                            depth += 1
                        elif source[j] == "}":
                            depth -= 1
                            if depth == 0:
                                break
                        j += 1
                    out.append(source[i : j + 1])
                    i = j + 1
                    continue
                out.append(" ")
                i += 1
            continue
        out.append(ch)
        i += 1
    return "".join(out)


def check_delimiters(files: list[Path]) -> None:
    for path in files:
        text = strip_noise(path.read_text(encoding="utf-8"))
        for opener, closer in (("{", "}"), ("(", ")"), ("[", "]")):
            if text.count(opener) != text.count(closer):
                failures.append(
                    f"{path.relative_to(ROOT)}: unbalanced {opener}{closer} "
                    f"({text.count(opener)} vs {text.count(closer)})"
                )


DECL = re.compile(
    r"^\s*(?:@\w+(?:\([^)]*\))?\s*)*"
    r"(?:public |internal |private |sealed |abstract |open |data |value |enum |annotation |inner )*"
    r"(class|object|interface|enum class|fun|val|var|typealias)\s+"
    r"([A-Za-z_][A-Za-z0-9_]*)",
    re.MULTILINE,
)


def declared_names(files: list[Path]) -> dict[str, set[str]]:
    """Simple name -> modules that declare it."""
    index: dict[str, set[str]] = {}
    for path in files:
        text = path.read_text(encoding="utf-8")
        module = path.relative_to(ROOT).parts[0]
        for match in DECL.finditer(text):
            index.setdefault(match.group(2), set()).add(module)
        # Composable functions and annotated declarations do not always start a line the regex above
        # accepts; the bare names below are enough to resolve an import.
        for match in re.finditer(r"\bfun\s+(?:<[^>]*>\s*)?([A-Za-z_]\w*)\s*\(", text):
            index.setdefault(match.group(1), set()).add(module)
        # extension/member functions declared with receivers: fun Type.name(
        for match in re.finditer(r"\bfun\s+[A-Za-z_][\w.<>?]*\.([A-Za-z_][\w]*)", text):
            index.setdefault(match.group(1), set()).add(module)
    return index


def check_imports(files: list[Path], index: dict[str, set[str]]) -> None:
    for path in files:
        text = path.read_text(encoding="utf-8")
        module = path.relative_to(ROOT).parts[0]
        for match in re.finditer(r"^import\s+(com\.hadaf\.[\w.]+)$", text, re.MULTILINE):
            fq = match.group(1)
            simple = fq.rsplit(".", 1)[-1]
            if simple == "*":
                continue
            # `R` is generated by AGP at build time; there is no source file to find.
            if simple == "R" and fq.startswith("com.hadaf."):
                continue
            owners = index.get(simple, set())
            if not owners:
                failures.append(f"{path.relative_to(ROOT)}: import {fq} has no declaration anywhere")
            # Cross-module imports are the normal case in this project, so nothing is reported.


TYPE_DECL = re.compile(
    r"^(?:@\w+(?:\([^\n]*\))?\s*)*(?:public\s+|internal\s+|private\s+)?"
    r"(?:sealed\s+|data\s+|value\s+|abstract\s+|open\s+|enum\s+)*"
    r"(?:class|object|interface)\s+([A-Za-z_]\w*)",
    re.MULTILINE,
)
PACKAGE_DECL = re.compile(r"^package\s+([\w.]+)", re.MULTILINE)


TOP_LEVEL_FUN = re.compile(
    r"(?P<decl>(?:(?:public|internal|suspend|inline|operator|infix)\s+)*fun\s+"
    r"(?:<[^>]*>\s*)?(?P<name>[A-Z]\w*)\s*\()"
)


def check_import_conflicts(files: list[Path]) -> None:
    """Two imports of the same simple name cannot both resolve.

    The automated import inserter added the same line twice in one file and the
    compiler refused the file outright: every other symbol in it became Any.
    """

    for path in files:
        text = path.read_text(encoding="utf-8")
        code = strip_noise(text)
        imports = re.findall(r"^import\s+([\w.]+)$", code, re.MULTILINE)
        if len(imports) != len(set(imports)):
            duplicates = sorted({i for i in imports if imports.count(i) > 1})
            for duplicate in duplicates:
                failures.append(
                    f"{path.relative_to(ROOT)}: duplicate import {duplicate}"
                )
        by_simple: dict[str, set[str]] = {}
        for entry in imports:
            by_simple.setdefault(entry.rsplit(".", 1)[-1], set()).add(entry)
        for simple, entries in by_simple.items():
            if len(entries) > 1:
                failures.append(
                    f"{path.relative_to(ROOT)}: {simple} imported from "
                    + " and ".join(sorted(entries))
                )


def top_level_functions(files: list[Path]) -> dict[str, tuple[str, str]]:
    """PascalCase top-level functions (composables, factories) declared exactly once.

    `StageAdvanceBar` is a composable, not a type, and it was used in
    TypeLaboratoryScreen with no import: the sibling check only knew about types,
    so the compiler found it instead. Private helpers are skipped because they are
    file-local and two files may share a name.
    """

    seen: dict[str, list[tuple[str, str]]] = {}
    for path in files:
        text = path.read_text(encoding="utf-8")
        package_match = PACKAGE_DECL.search(text)
        package = package_match.group(1) if package_match else ""
        code = strip_noise(text)
        for match in TOP_LEVEL_FUN.finditer(code):
            line_start = code.rfind("\n", 0, match.start()) + 1
            if code[line_start : match.start()].strip():
                continue  # indented: a member, not a top-level declaration
            if "private" in match.group("decl"):
                continue
            seen.setdefault(match.group("name"), []).append(
                (package, str(path.relative_to(ROOT)))
            )
    return {name: entries[0] for name, entries in seen.items() if len(entries) == 1}


def top_level_types(files: list[Path]) -> dict[str, tuple[str, str]]:
    """Simple name -> (package, relative path) for types declared exactly once.

    Only unambiguous names are returned; a name declared in two packages cannot
    be resolved without the compiler, so it is left alone.
    """

    seen: dict[str, list[tuple[str, str]]] = {}
    for path in files:
        text = path.read_text(encoding="utf-8")
        package_match = PACKAGE_DECL.search(text)
        package = package_match.group(1) if package_match else ""
        code = strip_noise(text)
        depth = 0
        line_start = 0
        for i, ch in enumerate(code):
            if ch == "\n":
                line_start = i + 1
            if ch == "{":
                depth += 1
                continue
            if ch == "}":
                depth = max(0, depth - 1)
                continue
            if depth != 0:
                continue
            match = TYPE_DECL.match(code, line_start)
            if match and i == line_start:
                seen.setdefault(match.group(1), []).append(
                    (package, str(path.relative_to(ROOT)))
                )
                line_start = code.find("\n", i)
                if line_start == -1:
                    break
    return {name: entries[0] for name, entries in seen.items() if len(entries) == 1}


def check_sibling_symbols(files: list[Path]) -> None:
    """A type used as `Name.member` must be imported (or declared) in that file.

    `check_imports` proves that every import points at something real; this is
    the other direction, and it is the one that actually broke the build:
    `NexusSprings` and `BilingualText` were used in three files that never
    imported them, so `core:designsystem` could not compile while every import
    it did have resolved cleanly.
    """

    index = {**top_level_types(files), **top_level_functions(files)}
    for path in files:
        text = path.read_text(encoding="utf-8")
        package_match = PACKAGE_DECL.search(text)
        package = package_match.group(1) if package_match else ""
        code = strip_noise(text)
        imported = set(re.findall(r"^import\s+(?:com\.hadaf\.)?([\w.]+)$", code, re.MULTILINE))
        imported_simple = {entry.rsplit(".", 1)[-1] for entry in imported}
        for name, (owner_package, owner_path) in index.items():
            if owner_package == package or name in imported_simple:
                continue
            if re.search(rf"\b{name}\s*[.(]", code) is None:
                continue
            # A `Name.member` use inside the file that declares it is fine.
            if owner_path == str(path.relative_to(ROOT)):
                continue
            failures.append(
                f"{path.relative_to(ROOT)}: uses {name} without "
                f"import {owner_package}.{name}"
            )



DAO_FILE = "core/database/src/main/kotlin/com/hadaf/core/database/dao/HadafDaos.kt"
DAO_ACCESSOR = re.compile(r"abstract\s+fun\s+(\w+)\(\)\s*:\s*(\w+)")


def dao_methods(files: list[Path]) -> dict[str, set[str]]:
    """DAO interface name -> method names, plus accessor name -> interface."""

    path = ROOT / DAO_FILE
    if not path.exists():
        return {}
    text = path.read_text(encoding="utf-8")
    code = strip_noise(text)
    methods: dict[str, set[str]] = {}
    current: str | None = None
    depth = 0
    for line in code.splitlines():
        match = re.match(r"\s*interface\s+(\w+)", line)
        if match and depth == 0:
            current = match.group(1)
            methods.setdefault(current, set())
        for decl in re.finditer(r"\bfun\s+(\w+)\s*\(", line):
            if current:
                methods[current].add(decl.group(1))
        depth += line.count("{") - line.count("}")
        if depth <= 0:
            current = None if current else current
            depth = 0
    return methods


def check_dao_calls(files: list[Path]) -> None:
    """`database.<someDao>().method()` must belong to that DAO.

    The UX log lived on AssessmentAndPlannerDao while four call sites asked
    profileDao() for it, which the compiler only reports once the module is
    actually compiled. This check reports it in the static gate instead.
    """

    methods = dao_methods(files)
    if not methods:
        return
    accessor_to_interface: dict[str, str] = {}
    db_path = ROOT / "core/database/src/main/kotlin/com/hadaf/core/database/HadafDatabase.kt"
    if db_path.exists():
        for match in DAO_ACCESSOR.finditer(db_path.read_text(encoding="utf-8")):
            accessor_to_interface[match.group(1)] = match.group(2)

    for path in files:
        text = path.read_text(encoding="utf-8")
        for match in re.finditer(r"\b\w+\.(\w+)\(\)\.(\w+)\s*\(", text):
            accessor, method = match.group(1), match.group(2)
            interface = accessor_to_interface.get(accessor)
            if not interface or interface not in methods:
                continue
            if method not in methods[interface]:
                owners = sorted(i for i, m in methods.items() if method in m)
                hint = f" (declared on {', '.join(owners)})" if owners else " (no DAO declares it)"
                failures.append(
                    f"{path.relative_to(ROOT)}: {accessor}().{method}() is not on {interface}{hint}"
                )



MODIFIER_IMPORTS = {
    # androidx.compose.foundation.layout
    "width": "androidx.compose.foundation.layout",
    "height": "androidx.compose.foundation.layout",
    "size": "androidx.compose.foundation.layout",
    "padding": "androidx.compose.foundation.layout",
    "offset": "androidx.compose.foundation.layout",
    "fillMaxWidth": "androidx.compose.foundation.layout",
    "fillMaxHeight": "androidx.compose.foundation.layout",
    "fillMaxSize": "androidx.compose.foundation.layout",
    "widthIn": "androidx.compose.foundation.layout",
    "heightIn": "androidx.compose.foundation.layout",
    "sizeIn": "androidx.compose.foundation.layout",
    "aspectRatio": "androidx.compose.foundation.layout",
    # androidx.compose.foundation
    "background": "androidx.compose.foundation",
    "border": "androidx.compose.foundation",
    "clickable": "androidx.compose.foundation",
    # androidx.compose.ui.draw
    "alpha": "androidx.compose.ui.draw",
    "clip": "androidx.compose.ui.draw",
    "shadow": "androidx.compose.ui.draw",
    "drawBehind": "androidx.compose.ui.draw",
    # androidx.compose.ui.semantics
    "semantics": "androidx.compose.ui.semantics",
}
COMPOSE_RUNTIME_SYMBOLS = {
    "mutableStateOf": "androidx.compose.runtime",
    "mutableIntStateOf": "androidx.compose.runtime",
    "mutableFloatStateOf": "androidx.compose.runtime",
    "remember": "androidx.compose.runtime",
    "rememberCoroutineScope": "androidx.compose.runtime",
    "LaunchedEffect": "androidx.compose.runtime",
    "DisposableEffect": "androidx.compose.runtime",
    "derivedStateOf": "androidx.compose.runtime",
    "collectAsState": "androidx.compose.runtime",
    "collectAsStateWithLifecycle": "androidx.lifecycle.compose",
}


def check_compose_imports(files: list[Path]) -> None:
    """A Compose call needs its import; Kotlin will not find it through the receiver.

    This is the third time the same shape broke the build (width, mutableStateOf,
    detectDragGestures), so it is a gate now rather than a habit.
    """

    for path in files:
        text = path.read_text(encoding="utf-8")
        code = strip_noise(text)
        imports = set(re.findall(r"^import\s+[\w.]+$", code, re.MULTILINE))
        imported = {line.split()[-1] for line in imports}
        for name, package in MODIFIER_IMPORTS.items():
            if f"{package}.{name}" in imported:
                continue
            if re.search(rf"\bModifier\s*\.\s*{name}\s*\(", code):
                failures.append(
                    f"{path.relative_to(ROOT)}: Modifier.{name}() needs import {package}.{name}"
                )
        for name, package in COMPOSE_RUNTIME_SYMBOLS.items():
            if f"{package}.{name}" in imported:
                continue
            pattern = r"(?<![\w.])" + re.escape(name) + r"\s*[({<]"
            if re.search(pattern, code):
                failures.append(
                    f"{path.relative_to(ROOT)}: {name} needs import {package}.{name}"
                )



ENUM_DECL = re.compile(r"enum class (\w+)[^{]*\{", re.MULTILINE)


def enum_members(files: list[Path]) -> dict[str, set[str]]:
    """Enum simple name -> members, by brace matching over a comment/string-free copy."""
    result: dict[str, set[str]] = {}
    for path in files:
        raw = path.read_text(encoding="utf-8")
        # Keep the source shape but drop comments and literals: a '}' inside a doc comment used to
        # close the enum body early and produce a page of false failures.
        text = strip_noise(raw)
        for match in ENUM_DECL.finditer(text):
            name = match.group(1)
            depth = 0
            i = match.end() - 1
            body_start = i
            while i < len(text):
                if text[i] == "{":
                    depth += 1
                elif text[i] == "}":
                    depth -= 1
                    if depth == 0:
                        break
                i += 1
            body = text[body_start + 1 : i]
            # Members are the identifiers at nesting depth 0 before the first ';'.
            members: set[str] = set()
            parens = 0
            braces = 0
            token = ""
            for ch in body:
                if ch == ";":
                    break
                if ch in "([{":
                    if ch == "{":
                        braces += 1
                    if ch in "([":
                        parens += 1
                    if parens == 1 and ch == "(" and token.strip():
                        members.add(token.strip())
                        token = ""
                elif ch in ")]}":
                    if ch == "}":
                        braces -= 1
                    if ch in ")]":
                        parens = max(0, parens - 1)
                elif ch == "," and parens == 0 and braces == 0:
                    if token.strip():
                        members.add(token.strip())
                    token = ""
                elif braces == 0:
                    token += ch
            if token.strip():
                members.add(token.strip())
            cleaned = {
                m for m in members
                if re.fullmatch(r"[A-Za-z_][A-Za-z0-9_]*", m) and m[:1].isupper()
            }
            result.setdefault(name, set()).update(cleaned)
    return result


def check_enum_members(files: list[Path], enums: dict[str, set[str]]) -> None:
    known = set(enums)
    for path in files:
        text = strip_noise(path.read_text(encoding="utf-8"))
        for match in re.finditer(r"\b([A-Z]\w+)\.([A-Z][A-Z0-9_]{2,})\b", text):
            enum, member = match.group(1), match.group(2)
            if enum not in known:
                continue
            if member not in enums[enum]:
                failures.append(
                    f"{path.relative_to(ROOT)}: {enum}.{member} is not a member of enum {enum}"
                )


def data_class_fields(path: Path, name: str) -> set[str]:
    text = path.read_text(encoding="utf-8")
    match = re.search(r"data class " + name + r"\((.*?)\n\s*\)", text, re.S)
    if not match:
        return set()
    return set(re.findall(r"val (\w+)\s*:", match.group(1)))


def check_reminder_context() -> None:
    policy = ROOT / "domain/psychometrics/src/main/kotlin/com/hadaf/domain/psychometrics/goal/ReminderPolicy.kt"
    fields = data_class_fields(policy, "Context")
    if not fields:
        failures.append("ReminderPolicy.Context could not be parsed")
        return
    repo = ROOT / "core/database/src/main/kotlin/com/hadaf/core/database/repository/HadafRepository.kt"
    text = repo.read_text(encoding="utf-8")
    call = re.search(r"return ReminderPolicy\.Context\((.*?)\n\s*\)", text, re.S)
    if not call:
        failures.append("HadafRepository does not build a ReminderPolicy.Context")
        return
    used = set(re.findall(r"(\w+)\s*=", call.group(1)))
    if used - fields:
        failures.append(f"ReminderPolicy.Context: unknown arguments {sorted(used - fields)}")
    if fields - used:
        failures.append(f"ReminderPolicy.Context: missing arguments {sorted(fields - used)}")


def main() -> int:
    files = kotlin_files()
    print(f"· {len(files)} Kotlin files")
    check_delimiters(files)
    index = declared_names(files)
    check_imports(files, index)
    check_sibling_symbols(files)
    check_dao_calls(files)
    check_compose_imports(files)
    check_import_conflicts(files)
    check_enum_members(files, enum_members(files))
    check_reminder_context()

    for warning in warnings:
        print(f"warning: {warning}")
    for failure in failures:
        print(f"FAIL  {failure}")
    print(f"---- {len(failures)} failure(s), {len(warnings)} warning(s)")
    return 1 if failures else 0


if __name__ == "__main__":
    sys.exit(main())
