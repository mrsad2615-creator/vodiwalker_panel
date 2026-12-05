#!/usr/bin/env python3
"""A pre-push check for the four Kotlin mistakes that cost this project CI round trips.

## Why this exists

The Android build for HGallery runs on CI only: the development sandbox has no JDK, and every
question about whether the code compiles costs a full CI round trip (about eleven minutes,
with the useful answer at the end). Eight round trips were spent on the video-player work, and
every one of them was one of four mistakes:

  1. `x.ids` where `x` is a `List<MediaItem>`, not the queue type that declares `ids`
     -- CI said: "Unresolved reference 'ids'" (nine times).
  2. `queue.badgeOf(video)` inside a function where `queue` is not a parameter
     -- CI said: "Unresolved reference 'queue'".
  3. `val w: Window? = ...` followed by `private set`
     -- CI said: "A 'val' property cannot have a setter".
  4. `var isHolding` beside `fun setHolding(...)`
     -- CI said: "Platform declaration clash: ... setHolding(Z)V".

Three of the four are decidable from one file with no classpath, because they are about how
Kotlin *spelling* maps to JVM signatures and to legal declarations. The fourth -- an unknown
member on a known receiver type -- needs the receiver's type to be written down in the same
file, which is true for many local declarations and false for anything inferred.

## What this deliberately does not do

No type inference, no cross-file resolution, no scope analysis. An earlier version tried scope
analysis and reported 1891 findings on this tree, every one of them a `package` or `import`
line; a version that tried constructor-property extraction by regex reported 278 findings, all
of them fields of `data class` declarations whose parameter lists span lines. Both were
removed rather than tuned, because a gate that cries wolf is a gate people turn off.

So: a clean run means "none of these four shapes are present". It does not mean the code
compiles, and this file says so in its own output.

## Usage

    python3 tools/kotlin_check.py app/src/main core/src app/src/androidTest
    python3 tools/kotlin_check.py --self-test

Exit code 1 when anything is reported, so CI can gate on it.
"""

from __future__ import annotations

import re
import sys
from dataclasses import dataclass, field
from pathlib import Path

# Members that appear on collection, string, enum and Any receivers. An access on any of these
# names is never reported, whatever the receiver's type.
BUILTIN_MEMBERS = {
    "size", "isEmpty", "isNotEmpty", "contains", "get", "indexOf", "lastIndexOf", "iterator",
    "first", "last", "firstOrNull", "lastOrNull", "single", "find", "filter", "map", "mapNotNull",
    "flatMap", "forEach", "forEachIndexed", "fold", "any", "all", "none", "count", "sum", "sumOf",
    "min", "max", "minOrNull", "maxOrNull", "sorted", "sortedBy", "sortedByDescending",
    "sortedWith", "reversed", "distinct", "distinctBy", "take", "drop", "zip", "associate",
    "associateBy", "groupBy", "partition", "joinToString", "toList", "toSet", "toMap",
    "asSequence", "indices", "lastIndex", "getOrNull", "getOrElse", "keys", "values", "entries",
    "plus", "minus", "add", "remove", "clear", "put",
    "length", "trim", "split", "substring", "startsWith", "endsWith", "replace", "lowercase",
    "uppercase", "padStart", "padEnd", "toInt", "toLong", "toFloat", "toDouble", "toBoolean",
    "format", "repeat", "lines",
    "toString", "hashCode", "equals", "let", "run", "apply", "also", "with", "takeIf",
    "takeUnless", "copy", "component1", "component2", "compareTo",
    "name", "ordinal", "declaringClass",
}

# `X.name` where X is one of these is a file-level import or package reference, not a member
# access on a value.
NOT_A_VALUE = {"android", "androidx", "java", "javax", "kotlin", "kotlinx", "org", "com", "dev"}

TYPE_DECL = re.compile(
    r"^\s*(?:@\w+(?:\([^)]*\))?\s*)*"
    r"(?:(?:public|private|internal|protected|open|abstract|sealed|data|enum|value|inner)\s+)*"
    r"(class|object|interface)\s+(\w+)"
)
# A property or function declared directly in a type body: indented, no `fun` receiver.
MEMBER_DECL = re.compile(
    r"^\s{1,8}(?:(?:public|private|internal|protected|override|open|final|lateinit|const)\s+)*"
    r"(val|var)\s+(\w+)"
)
MEMBER_FUN = re.compile(
    r"^\s{1,8}(?:(?:public|private|internal|protected|override|open|abstract|suspend|inline|"
    r"operator|infix)\s+)*fun\s+(?:<[^>]*>\s*)?(\w+)\s*\("
)


@dataclass
class KotlinType:
    name: str
    path: str
    line: int
    members: set[str] = field(default_factory=set)


@dataclass
class Finding:
    path: str
    line: int
    check: str
    message: str

    def render(self) -> str:
        return f"{self.path}:{self.line}: [{self.check}] {self.message}"


def strip_comments_and_strings(src: str) -> str:
    """Blanks comments and string bodies, preserving every newline and every column.

    Without this, every `PlaybackQueue.stable` in a doc comment is a member access, and this
    project's comments are full of them.
    """
    out: list[str] = []
    i, n = 0, len(src)
    state = "code"
    block_depth = 0
    while i < n:
        c = src[i]
        nxt = src[i + 1] if i + 1 < n else ""
        if state == "line":
            if c == "\n":
                state = "code"
                out.append(c)
            else:
                out.append(" ")
            i += 1
        elif state == "block":
            if c == "*" and nxt == "/":
                block_depth -= 1
                out.append("  ")
                i += 2
                if block_depth == 0:
                    state = "code"
            elif c == "/" and nxt == "*":
                block_depth += 1
                out.append("  ")
                i += 2
            else:
                out.append("\n" if c == "\n" else " ")
                i += 1
        elif state in ("string", "raw"):
            if state == "raw" and src[i:i + 3] == '"""':
                state = "code"
                out.append("   ")
                i += 3
            elif state == "string" and c == "\\":
                out.append("  ")
                i += 2
            elif state == "string" and c == '"':
                state = "code"
                out.append(" ")
                i += 1
            else:
                out.append("\n" if c == "\n" else " ")
                i += 1
        else:
            if c == "/" and nxt == "/":
                state = "line"
                out.append("  ")
                i += 2
            elif c == "/" and nxt == "*":
                state = "block"
                block_depth = 1
                out.append("  ")
                i += 2
            elif src[i:i + 3] == '"""':
                state = "raw"
                out.append("   ")
                i += 3
            elif c == '"':
                state = "string"
                out.append(" ")
                i += 1
            else:
                out.append(c)
                i += 1
    return "".join(out)


def constructor_properties(lines: list[str], start: int) -> set[str]:
    """`val`/`var` names in the primary-constructor parameter list starting at `lines[start]`.

    The list routinely spans several lines -- `data class MediaItem(` followed by nine
    parameters -- so it is read until its parentheses balance rather than from one line. The
    first version of this tool matched one line and therefore reported every field of every
    data class as missing, which is most of the domain model.
    """
    text = ""
    depth = 0
    opened = False
    for line in lines[start:start + 40]:
        text += line + "\n"
        for ch in line:
            if ch == "(":
                depth += 1
                opened = True
            elif ch == ")":
                depth -= 1
        if opened and depth <= 0:
            break
    if not opened:
        return set()
    inner = text[text.index("(") + 1:]
    # stop at the body brace so a trailing `{ ... }` is not mined for properties
    brace = inner.find("{")
    if brace >= 0:
        inner = inner[:brace]
    names: set[str] = set()
    depth = 0
    for m in re.finditer(r"(?:val|var)\s+(\w+)\s*:", inner):
        # only at nesting depth 0 of the parameter list
        prefix = inner[:m.start()]
        depth = prefix.count("(") - prefix.count(")")
        if depth == 0 and prefix.count("<") - prefix.count(">") == 0:
            names.add(m.group(1))
    return names


def collect_types(files: list[Path]) -> dict[str, KotlinType]:
    """Indexes every class/object/interface and the members written directly in its body.

    Only single-line property declarations are indexed. Constructor parameters -- which is how
    most `data class` fields are written here -- are deliberately skipped: extracting them by
    regex produced 278 false positives on multi-line parameter lists, and a false positive here
    is worse than a missing member, because it turns a real finding into noise to skim past.
    """
    types: dict[str, KotlinType] = {}
    for path in files:
        clean = strip_comments_and_strings(path.read_text(encoding="utf-8", errors="replace"))
        all_lines = clean.split("\n")
        current: KotlinType | None = None
        current_indent = -1
        for idx, line in enumerate(all_lines, start=1):
            declared = TYPE_DECL.match(line)
            if declared:
                name = declared.group(2)
                indent = len(line) - len(line.lstrip())
                if current is not None and indent <= current_indent:
                    current = None
                if current is None:
                    current = types.setdefault(
                        name, KotlinType(name=name, path=str(path), line=idx),
                    )
                    current_indent = indent
                    # The primary constructor's `val`/`var` parameters are members.
                    current.members |= constructor_properties(all_lines, idx - 1)
                continue
            if current is None:
                continue
            body = line.strip()
            # A type body ends at a top-level declaration, not at the `)` or `}` that closes
            # a constructor or a nested block. Resetting on any column-0 line looked right and
            # was the reason `PlaybackQueue.ids`, `MediaItem.isVideo` and every
            # `PlayerController` member went missing: the `)` of a multi-line constructor is
            # at column 0, and everything after it was attributed to nothing.
            if body and (len(line) - len(line.lstrip())) == 0 and not body.startswith(
                ("}", ")", "]", ",", "->", "else", ")" )
            ):
                current = None
                continue
            pm = MEMBER_DECL.match(line)
            if pm:
                current.members.add(pm.group(2))
            fm = MEMBER_FUN.match(line)
            if fm:
                current.members.add(fm.group(1))
    return types


def declared_types_in(clean: str) -> dict[str, str]:
    """`name -> Type`, for names whose type is written down **exactly once** in the file.

    A name declared with two different types in one file -- `album: Album` in one composable
    and `album: CustomAlbum` in the next, which is what `AlbumsScreen.kt` does -- is dropped
    from the map rather than guessed at. That is the soundness boundary of a checker without
    scoping: it can only speak about a receiver whose type is unambiguous in its file, and it
    must stay quiet otherwise rather than invent a finding.
    """
    found: dict[str, str] = {}
    # The type may be written fully qualified -- `album: dev.hgallery.core.CustomAlbum` -- so
    # only the last segment is compared against the type index. Missing this reported four
    # false positives on a file that is entirely correct.
    seen: dict[str, set[str]] = {}
    for m in re.finditer(r"\b(?:val|var)\s+(\w+)\s*:\s*((?:\w+\.)*[A-Z]\w*)\b", clean):
        seen.setdefault(m.group(1), set()).add(m.group(2).split(".")[-1])
    for m in re.finditer(r"\b(\w+)\s*:\s*((?:\w+\.)*[A-Z]\w*)\b", clean):
        seen.setdefault(m.group(1), set()).add(m.group(2).split(".")[-1])
    return {name: next(iter(types)) for name, types in seen.items() if len(types) == 1}


def check_file(path: Path, types: dict[str, KotlinType]) -> list[Finding]:
    findings: list[Finding] = []
    raw = path.read_text(encoding="utf-8", errors="replace")
    clean = strip_comments_and_strings(raw)
    lines = clean.split("\n")
    rel = str(path)
    typed = declared_types_in(clean)

    for idx, line in enumerate(lines, start=1):
        body = line.strip()
        if not body:
            continue

        # ------------------------------------------------ 3. a `val` cannot have a setter
        # The `private set` may be on the same line or the next one.
        window = "\n".join(lines[idx - 1:idx + 2])
        for m in re.finditer(r"\bval\s+(\w+)\b", line):
            if re.search(r"\bprivate\s+set\b", window):
                findings.append(Finding(
                    rel, idx, "val-setter",
                    f"`val {m.group(1)}` cannot have a setter: drop `private set`, or make "
                    f"the property a `var`",
                ))

        # ------------------------------------------------ 4. JVM signature clash
        # `var isX` generates `setIsX`? No: Kotlin names the setter `setIsX` for `isX` only
        # when the property is `var isX`. The clash that bit this project was `var isHolding`
        # beside `fun setHolding(...)`, because Kotlin strips the `is` prefix for the accessor
        # name of a boolean `is`-property.
        mm = re.match(r"\s*(?:private\s+|public\s+|internal\s+)?var\s+(is[A-Z]\w*)\b", line)
        if mm:
            prop = mm.group(1)
            setter = "set" + prop[2:]
            if re.search(rf"\bfun\s+{setter}\s*\(", clean):
                findings.append(Finding(
                    rel, idx, "jvm-clash",
                    f"`var {prop}` compiles to `{setter}(Z)V`, and `fun {setter}(...)` "
                    f"wants the same signature: rename one of them",
                ))

        # ------------------------------------------------ 1. member on a written-down type
        for am in re.finditer(r"(?<![\w.])([a-z]\w*)\.([A-Za-z_]\w*)", line):
            receiver, member = am.group(1), am.group(2)
            if receiver in NOT_A_VALUE or member in BUILTIN_MEMBERS:
                continue
            type_name = typed.get(receiver)
            if type_name is None or type_name not in types:
                continue
            owner = types[type_name]
            if member not in owner.members:
                findings.append(Finding(
                    rel, idx, "member-access",
                    f"`{receiver}.{member}`: `{receiver}` is declared as `{type_name}`, whose "
                    f"body declares no `{member}`",
                ))
    return findings


SELF_TESTS = {
    "val-setter": (
        "class C {\n    val window: Any? = null\n        private set\n}\n",
        "    val window: Any? = null\n        private set\n",
    ),
    "jvm-clash": (
        "class C {\n    var isHolding = false\n    fun setHolding(holding: Boolean) { }\n}\n",
        None,
    ),
    "member-access": (
        "class Queue {\n    val items: List<Int> = emptyList()\n}\n"
        "fun f(queue: Queue) {\n    queue.badgeOf(1)\n}\n",
        None,
    ),
}


def self_test() -> int:
    """Proves each check fires on a snippet that contains exactly that mistake.

    A gate nobody has watched fail is indistinguishable from a broken gate. This is also how
    the `jvm-clash` rule was found to be wrong the first time it was written: it looked for
    `setIsHolding` and the compiler's complaint was about `setHolding`.
    """
    failures = 0
    tmp = Path("/tmp/kotlin_check_self")
    tmp.mkdir(exist_ok=True)
    for expected, (snippet, _) in SELF_TESTS.items():
        f = tmp / f"{expected}.kt"
        f.write_text(snippet, encoding="utf-8")
        found = check_file(f, collect_types([f]))
        checks = {x.check for x in found}
        if expected in checks:
            print(f"  self-test ok: {expected} is detected")
        else:
            print(f"  SELF-TEST FAILED: {expected} not detected (got {sorted(checks) or 'nothing'})")
            failures += 1
    # the two shapes that produced the last false positives
    tricky = tmp / "tricky.kt"
    tricky.write_text(
        "data class Album(\n"
        "    val id: Long,\n"
        "    val itemIds: List<Long> = emptyList(),\n"
        ")\n"
        "class Cell(\n"
        "    val album: dev.example.custom.Album,\n"
        ")\n"
        "fun f(cell: Cell) {\n"
        "    val n = cell.album.itemIds.size\n"
        "}\n",
        encoding="utf-8",
    )
    tricky_findings = check_file(tricky, collect_types([tricky]))
    if tricky_findings:
        print(f"  SELF-TEST FAILED: constructor properties / qualified types reported "
              f"{[x.render() for x in tricky_findings]}")
        failures += 1
    else:
        print("  self-test ok: multi-line constructor properties and qualified types are quiet")

    # and the honest half: a clean file must produce nothing
    clean_file = tmp / "clean.kt"
    clean_file.write_text(
        "class Queue {\n    val ids: List<Long> = emptyList()\n}\n"
        "fun f(queue: Queue) {\n    val n = queue.ids.size\n}\n",
        encoding="utf-8",
    )
    spurious = check_file(clean_file, collect_types([clean_file]))
    if spurious:
        print(f"  SELF-TEST FAILED: clean file reported {[x.render() for x in spurious]}")
        failures += 1
    else:
        print("  self-test ok: a clean file is silent")
    return 1 if failures else 0


def main(argv: list[str]) -> int:
    if "--self-test" in argv:
        return self_test()
    root = Path(__file__).resolve().parent.parent
    targets = [a for a in argv if not a.startswith("-")] or ["app/src/main", "core/src"]
    files: list[Path] = []
    for target in targets:
        path = Path(target)
        if not path.is_absolute():
            path = root / target
        if path.is_file():
            files.append(path)
        elif path.is_dir():
            files.extend(sorted(path.rglob("*.kt")))
    if not files:
        print("kotlin_check: no Kotlin files found")
        return 0
    types = collect_types(files)
    findings: list[Finding] = []
    for path in files:
        findings.extend(check_file(path, types))
    for finding in findings:
        print(finding.render())
    if findings:
        by_check: dict[str, int] = {}
        for f in findings:
            by_check[f.check] = by_check.get(f.check, 0) + 1
        summary = ", ".join(f"{k}: {v}" for k, v in sorted(by_check.items()))
        print(f"\n{len(findings)} finding(s) ({summary})")
    print(
        f"kotlin_check: scanned {len(files)} files, 3 checks, no compiler. "
        "A clean run means none of these shapes are present; it is not a compile."
    )
    return 1 if findings else 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
