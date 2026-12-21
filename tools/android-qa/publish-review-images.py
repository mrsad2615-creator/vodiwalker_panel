#!/usr/bin/env python3
"""Attach review images to a check run on this commit.

The full PNG evidence stays in the workflow artifact. This copy exists for reviewers who can reach
the GitHub API but not the artifact CDN. fetch-review-images.py turns it back into files.
"""
import base64
import io
import json
import os
import sys
import urllib.request
from pathlib import Path
from PIL import Image

CHUNK = 60_000      # raw_details holds 64 KB
PER_REQUEST = 40    # the API accepts 50 annotations per call
title, root, scale = sys.argv[1], Path(sys.argv[2]), float(sys.argv[3])

parts = []
for path in sorted(root.rglob('*.png')):
    with Image.open(path) as source:
        image = source.convert('RGB')
    image = image.resize((round(image.width * scale), round(image.height * scale)), Image.Resampling.LANCZOS)
    data = io.BytesIO()
    image.save(data, 'WEBP', quality=62, method=5)
    text = base64.b64encode(data.getvalue()).decode('ascii')
    chunks = [text[i:i + CHUNK] for i in range(0, len(text), CHUNK)]
    name = path.relative_to(root).with_suffix('').as_posix()
    parts += [dict(path=f'review/{name}', start_line=1, end_line=1, annotation_level='notice',
                   title=name, message=f'{name} {n + 1}/{len(chunks)}', raw_details=chunk)
              for n, chunk in enumerate(chunks)]
if not parts:
    raise SystemExit(f'No images under {root}')

api = f"{os.environ['GITHUB_API_URL']}/repos/{os.environ['GITHUB_REPOSITORY']}/check-runs"


def call(method, url, body):
    request = urllib.request.Request(url, json.dumps(body).encode(), method=method, headers={
        'Authorization': f"Bearer {os.environ['GITHUB_TOKEN']}", 'Accept': 'application/vnd.github+json'})
    with urllib.request.urlopen(request) as response:
        return json.load(response)


output = dict(title=title, summary=f'{len({p["title"] for p in parts})} review renders. Not a parity verdict.')
run = call('POST', api, dict(name=title, head_sha=os.environ['GITHUB_SHA'], status='in_progress', output=output))
for start in range(0, len(parts), PER_REQUEST):
    call('PATCH', f"{api}/{run['id']}", dict(output=dict(output, annotations=parts[start:start + PER_REQUEST])))
call('PATCH', f"{api}/{run['id']}", dict(status='completed', conclusion='neutral', output=output))
print(f"{title}: check run {run['id']}, {len(parts)} parts")
