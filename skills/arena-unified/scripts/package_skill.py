#!/usr/bin/env python3
"""Package the skill into a distributable ZIP.

The archive root is the directory `arena-unified/`, which matches the frontmatter
`name`, so hosts that implement the Agent Skills specification can read it as-is.

Usage: python3 scripts/package_skill.py [SKILL_DIR] [--out PATH]
Exit code: 0 ok, 1 validation failure, 2 usage.
"""
import argparse
import os
import sys
import zipfile

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import validate_skill  # noqa: E402


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("skill", nargs="?", default=".")
    parser.add_argument("--out", default=None)
    args = parser.parse_args()

    root = os.path.abspath(args.skill)
    if not os.path.isdir(root):
        print("usage: package_skill.py [SKILL_DIR] [--out PATH]", file=sys.stderr)
        return 2
    errors, warnings, _ = validate_skill.run(root)
    if errors:
        for error in errors:
            print("ERROR %s" % error)
        print("refusing to package an invalid skill")
        return 1
    for warning in warnings:
        print("WARN %s" % warning)

    name = os.path.basename(root)
    out = args.out or os.path.join(os.path.dirname(root), name + ".zip")
    skip = {".git", "__pycache__", "dist", "build", "out", "coverage", "node_modules"}
    with zipfile.ZipFile(out, "w", zipfile.ZIP_DEFLATED) as archive:
        for base, dirs, files in os.walk(root):
            dirs[:] = sorted(d for d in dirs if d not in skip)
            for filename in sorted(files):
                absolute = os.path.join(base, filename)
                relative = os.path.relpath(absolute, root).replace(os.sep, "/")
                archive.write(absolute, "%s/%s" % (name, relative))
    size = os.path.getsize(out)
    print("packaged %s (%d bytes)" % (out, size))
    return 0


if __name__ == "__main__":
    sys.exit(main())
