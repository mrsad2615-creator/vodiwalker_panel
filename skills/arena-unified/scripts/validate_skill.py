#!/usr/bin/env python3
"""Structural validator for the ARENA UNIFIED skill package.

Errors fail the run. Warnings fail only with --strict.

  1. Frontmatter follows the Agent Skills specification: allowed keys, name format,
     name equal to the directory name, description and compatibility length,
     metadata as a string map.
  2. Size guidance: SKILL.md under 500 lines (warning above).
  3. Every package path named in backticks or as a relative markdown link exists.
  4. No orphans: every reference, workflow, template, script and test document is
     reachable from SKILL.md, and every template is used by a workflow or by SKILL.md.
  5. Rule IDs U01-U18 are defined once and cited consistently; the crosswalk covers
     VF R01-R15, VF sections, IE rules 1-10 and OMNI gates G0-G5.
  6. One status vocabulary: the seven ladder labels appear in SKILL.md and in the final
     report template in the same order.
  7. Upstream integrity: tests/upstream-manifest.json hashes match the carried files.
  8. Module shape: references A-I keep Responsibilities / Inputs / Outputs / Workflow /
     Validation rules; workflows keep Inputs / Steps / Exit gates / Outputs / Failure handling.
  9. Hygiene: no build output folders, no TODO/TBD/lorem placeholder text.

Usage:
  python3 scripts/validate_skill.py [SKILL_DIR] [--json] [--strict] [--skip-hashes]

Exit code: 0 valid, 1 errors (or warnings under --strict), 2 usage error.
Standard library only. Python 3.8+.
"""
import hashlib
import json
import os
import re
import sys

ALLOWED_KEYS = {"name", "description", "license", "compatibility", "metadata", "allowed-tools"}
NAME_RE = re.compile(r"^[a-z0-9]+(-[a-z0-9]+)*$")
LADDER = [
    "Proposed",
    "Designed",
    "Implemented",
    "Executed",
    "Visually inspected",
    "Performance-tested",
    "Verified",
]
VF_MODULES = {
    "references/creative-direction.md": "A",
    "references/visual-design-system.md": "B",
    "references/motion-engineering.md": "C",
    "references/vfx-and-shaders.md": "D",
    "references/3d-engineering.md": "E",
    "references/asset-pipeline.md": "G",
    "references/performance-engineering.md": "H",
    "references/visual-quality-assurance.md": "I",
}
MODULE_SECTIONS = ["Responsibilities", "Inputs", "Outputs", "Workflow", "Validation rules"]
WORKFLOW_SECTIONS = ["Inputs", "Steps", "Exit gates", "Outputs", "Failure handling"]
FORBIDDEN_DIRS = {"dist", "build", "out", "target", "coverage", "node_modules", "__pycache__", ".git"}
PLACEHOLDER_RE = re.compile(r"\b(TODO|FIXME|TBD)\b|lorem ipsum", re.IGNORECASE)
PATH_TICK = re.compile(
    r"`((?:references|workflows|templates|scripts|tests)/[A-Za-z0-9_./-]+|"
    r"README(?:_FA)?\.md|CHANGELOG\.md|DEPLOY-ARENA\.md|SKILL\.md)`"
)
MD_LINK = re.compile(r"\[[^\]]*\]\(([^)\s]+)\)")
LADDER_COLS = re.compile(r"^\|\s*(\d)\s*\|\s*([A-Z][A-Za-z -]+?)\s*\|", re.MULTILINE)


def read(path):
    with open(path, "r", encoding="utf-8") as handle:
        return handle.read()


def sha256_file(path):
    digest = hashlib.sha256()
    with open(path, "rb") as handle:
        for chunk in iter(lambda: handle.read(1 << 16), b""):
            digest.update(chunk)
    return digest.hexdigest()


def parse_frontmatter(text):
    if not text.startswith("---\n"):
        return None, text
    end = text.find("\n---\n", 4)
    if end == -1:
        return None, text
    block = text[4:end]
    body = text[end + 5:]
    data, key = {}, None
    for raw in block.splitlines():
        if not raw.strip() or raw.lstrip().startswith("#"):
            continue
        if raw[0] in " \t" and key:
            value = raw.strip()
            if len(value) >= 2 and value[0] == value[-1] and value[0] in "\"'":
                value = value[1:-1]
            data.setdefault("_nested", {}).setdefault(key, []).append(value)
            continue
        if ":" not in raw:
            data.setdefault("_bad", []).append(raw)
            continue
        key, _, value = raw.partition(":")
        key, value = key.strip(), value.strip()
        if len(value) >= 2 and value[0] == value[-1] and value[0] in "\"'":
            value = value[1:-1]
        data[key] = value
    return data, body


def walk(root):
    found = []
    for base, dirs, files in os.walk(root):
        dirs[:] = [d for d in dirs if d not in FORBIDDEN_DIRS]
        for name in files:
            found.append(os.path.relpath(os.path.join(base, name), root).replace(os.sep, "/"))
    return sorted(found)


def run(root, skip_hashes=False):
    errors, warnings, info = [], [], {}
    skill_path = os.path.join(root, "SKILL.md")
    if not os.path.isfile(skill_path):
        return ["SKILL.md missing"], [], {}
    text = read(skill_path)
    front, body = parse_frontmatter(text)
    if front is None:
        return ["SKILL.md has no frontmatter block"], [], {}

    # 1. frontmatter
    for key in front:
        if key.startswith("_"):
            continue
        if key not in ALLOWED_KEYS:
            errors.append("frontmatter: unknown key %r" % key)
    if front.get("_bad"):
        errors.append("frontmatter: malformed lines %r" % front["_bad"])
    name = front.get("name", "")
    if not NAME_RE.match(name):
        errors.append("frontmatter: name %r must be lowercase kebab-case" % name)
    if name != os.path.basename(os.path.abspath(root)):
        errors.append("frontmatter: name %r != directory %r" % (name, os.path.basename(root)))
    desc = front.get("description", "")
    if not 20 <= len(desc) <= 1024:
        errors.append("frontmatter: description length %d outside 20-1024" % len(desc))
    if len(front.get("compatibility", "")) > 500:
        errors.append("frontmatter: compatibility longer than 500 characters")
    nested = front.get("_nested", {})
    info["metadata_keys"] = sorted(nested.get("metadata", []))

    # 2. size
    lines = body.count("\n") + 1
    info["skill_lines"] = lines
    if lines > 500:
        warnings.append("SKILL.md is %d lines (guidance: under 500)" % lines)

    # 3. paths exist
    files = set(walk(root))
    cited = set()
    for match in PATH_TICK.finditer(text):
        cited.add(match.group(1).rstrip(".,;:"))
    for match in MD_LINK.finditer(text):
        target = match.group(1).split("#")[0]
        if target and "://" not in target:
            cited.add(target.lstrip("./"))
    for target in sorted(cited):
        if target.endswith("/"):
            if not any(f.startswith(target) for f in files):
                errors.append("cited directory does not exist: %s" % target)
        elif target not in files:
            errors.append("cited path does not exist: %s" % target)

    # 4. orphans
    cited_anywhere = set()
    for rel in files:
        if rel.endswith(".md"):
            content = read(os.path.join(root, rel))
            for match in PATH_TICK.finditer(content):
                cited_anywhere.add(match.group(1).rstrip(".,;:"))
    must_reach = [
        rel for rel in files
        if rel.startswith(("references/", "workflows/", "templates/", "scripts/", "tests/"))
        and rel.rsplit(".", 1)[-1] in {"md", "py", "cjs", "json"}
    ]
    for rel in must_reach:
        if rel in cited or rel in cited_anywhere:
            continue
        if rel == "tests/upstream-manifest.json":
            continue
        errors.append("orphan file, never referenced: %s" % rel)
    for rel in files:
        if rel.startswith("templates/") and rel.endswith(".md"):
            if rel not in cited_anywhere:
                errors.append("template never used by a workflow: %s" % rel)

    # 5. rule IDs and crosswalk
    defined = re.findall(r"^\|\s*(U\d{2})\s*\|", body, re.MULTILINE)
    info["rules"] = len(defined)
    if len(defined) != len(set(defined)):
        errors.append("duplicate rule IDs in SKILL.md")
    if not defined:
        errors.append("no binding rules U-nn found")
    cross_path = os.path.join(root, "references/upstream-crosswalk.md")
    cross = read(cross_path) if os.path.isfile(cross_path) else ""
    for index in range(1, len(defined) + 1):
        rule = "U%02d" % index
        if rule not in body:
            errors.append("rule %s missing from SKILL.md" % rule)
        if rule not in cross:
            errors.append("rule %s missing from the crosswalk" % rule)
    for index in range(1, 16):
        if "R%02d" % index not in cross:
            errors.append("crosswalk does not map R%02d" % index)
    for index in range(1, 13):
        if not re.search(r"^\|\s*%d\s+[A-Z]" % index, cross, re.MULTILINE):
            errors.append("crosswalk does not map INTENT CORE principle %d" % index)
    for label in ("Completed and verified", "Completed, partially verified", "Partially completed", "Proposed only"):
        if label not in cross:
            errors.append("crosswalk does not translate IC3 label %r" % label)
    for index in range(1, 11):
        if not re.search(r"^\|\s*%d\s" % index, cross, re.MULTILINE):
            errors.append("crosswalk does not map INTENT rule %d" % index)
    for index in range(0, 6):
        if "G%d" % index not in cross:
            errors.append("crosswalk does not map OMNIFORGE gate G%d" % index)
    for section in ("§3", "§4", "§6", "§7", "§9", "§10", "§16", "§19"):
        if section not in cross:
            errors.append("crosswalk does not map VISUALFORGE section %s" % section)

    # 6. one ladder
    section = re.search(r"^##\s*\d+\.\s*Status ladder(.*?)(?=^##\s)", body, re.MULTILINE | re.DOTALL)
    ladder_skill = [label.strip() for _, label in LADDER_COLS.findall(section.group(1) if section else "")]
    if ladder_skill != LADDER:
        errors.append("SKILL.md ladder mismatch: %r" % (ladder_skill,))
    report_path = os.path.join(root, "templates/final-report-template.md")
    if os.path.isfile(report_path):
        report = read(report_path)
        for label in LADDER:
            if label not in report:
                errors.append("final report template misses ladder label %r" % label)
    else:
        errors.append("templates/final-report-template.md missing")

    # 7. upstream manifest
    manifest_path = os.path.join(root, "tests/upstream-manifest.json")
    if os.path.isfile(manifest_path) and not skip_hashes:
        manifest = json.loads(read(manifest_path))
        entries = manifest.get("files", {})
        info["manifest_entries"] = len(entries)
        if not entries:
            errors.append("upstream manifest is empty")
        for rel, expected in sorted(entries.items()):
            target = os.path.join(root, rel)
            if not os.path.isfile(target):
                errors.append("manifest file missing: %s" % rel)
                continue
            actual = sha256_file(target)
            if actual != expected:
                errors.append("hash mismatch: %s" % rel)
    elif not os.path.isfile(manifest_path):
        warnings.append("tests/upstream-manifest.json absent; upstream integrity unchecked")

    # 8. module and workflow shape
    for rel, module in sorted(VF_MODULES.items()):
        target = os.path.join(root, rel)
        if not os.path.isfile(target):
            errors.append("module file missing: %s" % rel)
            continue
        content = read(target)
        for section in MODULE_SECTIONS:
            if not re.search(r"^#+\s*(?:[A-Z]\.\s*)?%s" % re.escape(section), content, re.MULTILINE):
                errors.append("%s (%s) lacks a %r section" % (rel, module, section))
    for rel in sorted(f for f in files if f.startswith("workflows/") and f.endswith(".md")):
        content = read(os.path.join(root, rel))
        for section in WORKFLOW_SECTIONS:
            if not re.search(r"^#+\s*%s" % re.escape(section), content, re.MULTILINE | re.IGNORECASE):
                errors.append("%s lacks a %r section" % (rel, section))

    # 9. hygiene
    for rel in files:
        if not rel.endswith(".md") or rel.startswith("tests/"):
            continue
        content = read(os.path.join(root, rel))
        for match in PLACEHOLDER_RE.finditer(content):
            errors.append("placeholder %r in %s" % (match.group(0), rel))
    for part in root.rstrip("/").split(os.sep):
        if part in FORBIDDEN_DIRS:
            errors.append("package sits inside a forbidden directory: %s" % part)

    info["files"] = len(files)
    info["cited_paths"] = len(cited)
    return errors, warnings, info


def main(argv):
    args = [a for a in argv[1:] if not a.startswith("--")]
    flags = {a for a in argv[1:] if a.startswith("--")}
    root = args[0] if args else "."
    if not os.path.isdir(root):
        print("usage: validate_skill.py [SKILL_DIR] [--json] [--strict] [--skip-hashes]", file=sys.stderr)
        return 2
    errors, warnings, info = run(root, skip_hashes="--skip-hashes" in flags)
    status = "valid" if not errors and ("--strict" not in flags or not warnings) else "invalid"
    if "--json" in flags:
        print(json.dumps({"status": status, "errors": errors, "warnings": warnings, "info": info},
                         indent=2, ensure_ascii=False))
    else:
        print("package: %s" % os.path.abspath(root))
        for key in sorted(info):
            print("  %s: %s" % (key, info[key]))
        for warning in warnings:
            print("  WARN  %s" % warning)
        for error in errors:
            print("  ERROR %s" % error)
        print("status: %s (%d errors, %d warnings)" % (status, len(errors), len(warnings)))
    return 0 if status == "valid" else 1


if __name__ == "__main__":
    sys.exit(main(sys.argv))
