#!/usr/bin/env python3
"""Build the single-file HADAF preview from its sources.

The multi-file build in design-previews/app/ needs a server and a directory of
siblings. The single-file build is the artifact that can be handed to a person:
one HTML file, no external requests, works from a file:// URL or any viewer.

Inputs (all in design-previews/app/):
  index.html, live.css, data.js, live.js, vazirmatn_wght.ttf

Output:
  design-previews/app/hadaf-live.html

The output is deterministic: identical inputs produce a byte-identical file, so a
stale artifact can be detected by comparing hashes instead of trusting a date.

Usage:
  python3 ci/build_single_file.py            # write the artifact
  python3 ci/build_single_file.py --check    # compare, do not write; exit 1 if stale
"""
import base64
import hashlib
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
APP = ROOT / "design-previews" / "app"
TARGET = APP / "hadaf-live.html"
FONT = APP / "vazirmatn_wght.ttf"


def read(name):
    path = APP / name
    if not path.is_file():
        raise SystemExit("missing input: %s" % path)
    return path.read_text(encoding="utf-8")


def inline_css(css):
    """Replace the font URL with a data URI so the file needs no siblings."""
    if not FONT.is_file():
        raise SystemExit("missing font: %s" % FONT)
    payload = base64.b64encode(FONT.read_bytes()).decode("ascii")
    data_uri = "data:font/ttf;base64," + payload

    def swap(match):
        quote, url = match.group(1), match.group(2)
        if url.startswith(("data:", "http:", "https:")):
            return match.group(0)
        return 'url(%s%s%s)' % (quote, data_uri, quote)

    return re.sub(r"url\(([\"']?)([^)\"']+)\1\)", swap, css)


def build():
    html = read("index.html")
    css = inline_css(read("live.css"))
    data_js = read("data.js")
    app_js = read("live.js")

    # Drop the external stylesheet link; the sheet becomes an inline block.
    stylesheet = re.search(r'[ \t]*<link rel="stylesheet"[^>]*>\n', html)
    if not stylesheet:
        raise SystemExit("index.html has no stylesheet link to replace")
    html = html[:stylesheet.start()] + "\n<style>\n" + css.rstrip() + "\n</style>\n" + html[stylesheet.end():]

    # A favicon that 404s in a single-file delivery is noise, not an asset.
    html = re.sub(r'[ \t]*<link rel="icon"[^>]*>\n', "", html)

    for name, payload in (("data.js", data_js), ("live.js", app_js)):
        pattern = re.compile(r'[ \t]*<script src="%s[^"]*"></script>\n' % re.escape(name))
        if not pattern.search(html):
            raise SystemExit("index.html has no script tag for %s" % name)
        block = "<script>\n" + payload.rstrip() + "\n</script>\n"
        html = pattern.sub(lambda _m, block=block: block, html, count=1)

    # Final guard: nothing may point outside the file.
    leftovers = re.findall(r'(?:src|href)="(?!data:|#)([^"]+)"', html)
    if leftovers:
        raise SystemExit("build still references external files: %s" % sorted(set(leftovers)))
    return html


def main(argv):
    html = build()
    encoded = html.encode("utf-8")
    digest = hashlib.sha256(encoded).hexdigest()
    if "--check" in argv[1:]:
        if not TARGET.is_file():
            print("stale: artifact absent")
            return 1
        current = hashlib.sha256(TARGET.read_bytes()).hexdigest()
        if current != digest:
            print("stale: %s != %s" % (current[:16], digest[:16]))
            return 1
        print("fresh: %s (%d bytes)" % (digest[:16], len(encoded)))
        return 0
    TARGET.write_bytes(encoded)
    print("wrote %s" % TARGET.relative_to(ROOT))
    print("  bytes  %d" % len(encoded))
    print("  sha256 %s" % digest)
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
