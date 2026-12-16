#!/usr/bin/env python3
"""Fetch public SHAD APK candidates without executing them (standard library only).

This is an acquisition aid, not a publisher-provenance or signature verifier.
It never sends credentials, user data, or repository contents to a public site.
"""
from __future__ import annotations

import concurrent.futures
import hashlib
import html.parser
import json
import os
from pathlib import Path
import re
import sys
import time
import urllib.error
import urllib.parse
import urllib.request
import zipfile

SOURCES = {
    "farsroid": ("https://www.dl.farsroid.com/ap/Shad-app-4.0.1%28www.farsroid.com%29.apk", "https://www.farsroid.com/shad-app/"),
    "androidha": ("https://dl.androidha.com/ir.medu.shad/Shad-AndroidHa.apk", "https://www.androidha.com/578737-shad/"),
    "official": ("https://shad.ir/static/apk/Shad_v4_0_1.apk", "https://shad.ir/"),
    "myket": ("https://myket.ir/dl?packageName=ir.medu.shad", "https://myket.ir/app/ir.medu.shad"),
}
PAGE = "https://www.yekmod.com/download/shad-137/1/"
UA = "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
MAX_BYTES = 140 * 1024 * 1024
MIN_BYTES = 40 * 1024 * 1024


class PublicLinks(html.parser.HTMLParser):
    def __init__(self):
        super().__init__(convert_charrefs=True)
        self.links = []

    def handle_starttag(self, tag, attrs):
        attrs = dict(attrs)
        if tag not in {"a", "script", "iframe", "form", "button"}:
            return
        for key in ("href", "src", "action", "data-href", "data-url", "data-link", "data-download", "data-file"):
            value = attrs.get(key)
            if value and ("download" in value.lower() or ".apk" in value.lower() or ".js" in value.lower()):
                self.links.append({"tag": tag, "key": key, "value": value})


def request(url, referer):
    return urllib.request.Request(url, headers={"User-Agent": UA, "Accept": "*/*", "Accept-Language": "fa,en;q=0.8", "Referer": referer})


def inspect(path):
    with zipfile.ZipFile(path) as archive:
        names = archive.namelist()
        if "AndroidManifest.xml" not in names or "classes.dex" not in names:
            raise ValueError("ZIP does not contain AndroidManifest.xml and classes.dex")
        return {"entries": len(names), "dex": [n for n in names if re.fullmatch(r"classes(?:\d+)?\.dex", n)], "meta_inf": [n for n in names if n.startswith("META-INF/")][:25]}


def fetch(name, url, referer, output):
    result = {"name": name, "url": url, "referer": referer, "status": "not_started"}
    temp = output / (name + ".part")
    for attempt in range(1, 3):
        try:
            result["attempt"] = attempt
            with urllib.request.urlopen(request(url, referer), timeout=60) as response:
                result.update({"http_status": response.status, "final_url": response.geturl(), "content_type": response.headers.get("Content-Type"), "content_length": response.headers.get("Content-Length")})
                size_header = response.headers.get("Content-Length")
                if size_header and size_header.isdigit() and int(size_header) > MAX_BYTES:
                    raise ValueError("response exceeds safety limit")
                digest = hashlib.sha256()
                total = 0
                head = b""
                with temp.open("wb") as out:
                    while True:
                        chunk = response.read(1024 * 1024)
                        if not chunk:
                            break
                        if not head:
                            head = chunk[:512]
                        total += len(chunk)
                        if total > MAX_BYTES:
                            raise ValueError("response exceeds safety limit")
                        digest.update(chunk)
                        out.write(chunk)
                result.update({"size": total, "sha256": digest.hexdigest(), "prefix": head[:48].hex()})
                if not head.startswith(b"PK\x03\x04") or total < MIN_BYTES:
                    if head.startswith(b"<!") or b"<html" in head.lower() or b"{" in head[:4]:
                        result["body_excerpt"] = head.decode("utf-8", "replace")[:400]
                    raise ValueError("not a complete-size Android APK")
                result["zip"] = inspect(temp)
                target = output / ("shad-" + name + ".apk")
                temp.replace(target)
                result.update({"status": "candidate", "artifact": target.name})
                return result
        except (OSError, urllib.error.URLError, ValueError, zipfile.BadZipFile) as exc:
            result.update({"status": "failed", "error": str(exc)})
            if temp.exists():
                temp.unlink()
            if attempt < 2:
                time.sleep(2)
    return result


def probe_page(output):
    result = {"name": "yekmod-page", "url": PAGE}
    try:
        with urllib.request.urlopen(request(PAGE, "https://www.yekmod.com/shad/"), timeout=30) as response:
            data = response.read(2 * 1024 * 1024)
            result.update({"http_status": response.status, "final_url": response.geturl(), "content_type": response.headers.get("Content-Type"), "size": len(data)})
        text = data.decode("utf-8", "replace")
        parser = PublicLinks()
        parser.feed(text)
        result["links"] = parser.links
        result["inline_download_markers"] = [line.strip()[:400] for line in text.splitlines() if re.search(r"download|\.apk|atob|base64", line, re.I) and len(line) < 1500][:25]
        (output / "yekmod-page.html").write_text(text, encoding="utf-8")
        result["status"] = "page_fetched"
    except (OSError, urllib.error.URLError, ValueError) as exc:
        result.update({"status": "failed", "error": str(exc)})
    return result


def main():
    import argparse
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--output-dir", type=Path, required=True)
    args = parser.parse_args()
    output = args.output_dir.resolve()
    output.mkdir(parents=True, exist_ok=True)
    with concurrent.futures.ThreadPoolExecutor(max_workers=5) as pool:
        futures = [pool.submit(fetch, name, url, referer, output) for name, (url, referer) in SOURCES.items()]
        futures.append(pool.submit(probe_page, output))
        results = [f.result() for f in futures]
    found = any(r["status"] == "candidate" for r in results)
    (output / "report.json").write_text(json.dumps({"found": found, "results": results}, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(json.dumps({"found": found, "results": [{k: v for k, v in r.items() if k not in {"inline_download_markers", "links"}} for r in results]}, ensure_ascii=False, indent=2))
    if os.environ.get("GITHUB_OUTPUT"):
        with open(os.environ["GITHUB_OUTPUT"], "a", encoding="utf-8") as handle:
            handle.write("found=" + str(found).lower() + "\n")
    return 0 if found else 2


if __name__ == "__main__":
    sys.exit(main())
