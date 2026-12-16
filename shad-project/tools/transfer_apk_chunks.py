#!/usr/bin/env python3
"""Transfer public APK candidates via GitHub's Git blob API (not a branch commit).

The API is used only as a transport for files already obtained from public URLs.
No APK or chunk is added to a Git branch, release, or user data store.
"""
from __future__ import annotations

import argparse
import base64
import concurrent.futures
import hashlib
import json
import os
from pathlib import Path
import subprocess
import sys
import zipfile

CHUNK_SIZE = 4 * 1024 * 1024


def gh(args, data=None):
    proc = subprocess.run(["gh", "api", *args], input=data, stdout=subprocess.PIPE, stderr=subprocess.PIPE, check=False)
    if proc.returncode:
        raise RuntimeError(proc.stderr.decode("utf-8", "replace").strip()[:1000])
    return json.loads(proc.stdout)


def create_blob(repo, data):
    payload = json.dumps({"encoding": "base64", "content": base64.b64encode(data).decode("ascii")}).encode()
    return gh(["--method", "POST", f"repos/{repo}/git/blobs", "--input", "-"], payload)["sha"]


def get_blob(repo, sha):
    response = gh([f"repos/{repo}/git/blobs/{sha}"])
    if response.get("sha") != sha or response.get("encoding") != "base64":
        raise ValueError("unexpected blob response: " + sha)
    data = base64.b64decode(response["content"])
    if response.get("size") != len(data):
        raise ValueError("blob size mismatch: " + sha)
    return data


def git_blob_sha(data):
    return hashlib.sha1(b"blob " + str(len(data)).encode() + b"\0" + data).hexdigest()


def publish(repo, folder):
    report = json.loads((folder / "report.json").read_text(encoding="utf-8"))
    files = sorted(folder.glob("shad-*.apk"))
    if not files:
        raise ValueError("no public APK candidates found")
    manifest = {"version": 1, "chunk_size": CHUNK_SIZE, "candidates": [], "acquisition_report": report}
    html = folder / "yekmod-page.html"
    if html.exists():
        manifest["yekmod_html"] = html.read_text(encoding="utf-8", errors="replace")
    cache = {}
    for path in files:
        digest = hashlib.sha256()
        size = path.stat().st_size
        with path.open("rb") as handle:
            for chunk in iter(lambda: handle.read(CHUNK_SIZE), b""):
                digest.update(chunk)
        file_hash = digest.hexdigest()
        if file_hash not in cache:
            chunks = []
            with path.open("rb") as handle:
                index = 0
                while chunk := handle.read(CHUNK_SIZE):
                    sha = git_blob_sha(chunk)
                    if create_blob(repo, chunk) != sha:
                        raise ValueError("GitHub returned an unexpected blob ID")
                    chunks.append({"index": index, "size": len(chunk), "sha": sha, "sha256": hashlib.sha256(chunk).hexdigest()})
                    index += 1
            cache[file_hash] = chunks
        manifest["candidates"].append({"name": path.name, "size": size, "sha256": file_hash, "chunks": cache[file_hash]})
    data = json.dumps(manifest, ensure_ascii=False, indent=2).encode("utf-8")
    manifest_sha = create_blob(repo, data)
    (folder / "transfer-manifest.json").write_bytes(data)
    print("::notice title=SHAD transfer manifest::MANIFEST_SHA=" + manifest_sha)
    for candidate in manifest["candidates"]:
        print(f"::notice title=SHAD public candidate::{candidate['name']} {candidate['size']} {candidate['sha256']}")
    if os.environ.get("GITHUB_OUTPUT"):
        with open(os.environ["GITHUB_OUTPUT"], "a", encoding="utf-8") as handle:
            handle.write("manifest_sha=" + manifest_sha + "\n")
    print(json.dumps({"manifest_sha": manifest_sha, "candidates": [{"name": c["name"], "size": c["size"], "sha256": c["sha256"], "chunks": len(c["chunks"])} for c in manifest["candidates"]]}, indent=2))


def retrieve(repo, sha, folder):
    folder.mkdir(parents=True, exist_ok=True)
    manifest_data = get_blob(repo, sha)
    manifest = json.loads(manifest_data)
    if manifest.get("version") != 1:
        raise ValueError("unsupported manifest version")
    (folder / "transfer-manifest.json").write_bytes(manifest_data)
    (folder / "report.json").write_text(json.dumps(manifest["acquisition_report"], ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    if "yekmod_html" in manifest:
        (folder / "yekmod-page.html").write_text(manifest["yekmod_html"], encoding="utf-8")
    unique = {}
    for candidate in manifest["candidates"]:
        name = candidate["name"]
        if Path(name).name != name or not name.endswith(".apk"):
            raise ValueError("unsafe candidate name")
        unique.setdefault(candidate["sha256"], candidate)
    for candidate in unique.values():
        chunks = candidate["chunks"]
        target = folder / candidate["name"]
        def chunk_data(chunk):
            data = get_blob(repo, chunk["sha"])
            if len(data) != chunk["size"] or hashlib.sha256(data).hexdigest() != chunk["sha256"] or git_blob_sha(data) != chunk["sha"]:
                raise ValueError("chunk integrity mismatch: " + chunk["sha"])
            return data
        with concurrent.futures.ThreadPoolExecutor(max_workers=4) as pool:
            data = list(pool.map(chunk_data, chunks))
        with target.open("wb") as handle:
            for chunk in data:
                handle.write(chunk)
        with target.open("rb") as handle:
            digest = hashlib.file_digest(handle, "sha256").hexdigest()
        if target.stat().st_size != candidate["size"] or digest != candidate["sha256"]:
            raise ValueError("final APK integrity mismatch: " + name)
        with zipfile.ZipFile(target) as archive:
            if "AndroidManifest.xml" not in archive.namelist() or "classes.dex" not in archive.namelist():
                raise ValueError("APK manifest or DEX missing")
        print(json.dumps({"artifact": str(target), "size": target.stat().st_size, "sha256": digest}, indent=2))
    for candidate in manifest["candidates"]:
        source = unique[candidate["sha256"]]["name"]
        if candidate["name"] != source:
            target = folder / candidate["name"]
            if not target.exists():
                target.hardlink_to(folder / source)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    sub = parser.add_subparsers(dest="command", required=True)
    pub = sub.add_parser("publish")
    pub.add_argument("--repo", required=True)
    pub.add_argument("--input", type=Path, required=True)
    get = sub.add_parser("retrieve")
    get.add_argument("--repo", required=True)
    get.add_argument("--manifest-sha", required=True)
    get.add_argument("--output", type=Path, required=True)
    args = parser.parse_args()
    if args.command == "publish":
        publish(args.repo, args.input)
    else:
        retrieve(args.repo, args.manifest_sha, args.output)


if __name__ == "__main__":
    try:
        main()
    except (OSError, ValueError, RuntimeError, zipfile.BadZipFile) as exc:
        print(str(exc), file=sys.stderr)
        sys.exit(1)
