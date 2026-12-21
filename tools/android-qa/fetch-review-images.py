#!/usr/bin/env python3
"""fetch-review-images.py OWNER/REPO COMMIT OUTDIR: rebuild the images publish-review-images.py attached."""
import base64
import json
import subprocess
import sys
from pathlib import Path

repo, commit, out = sys.argv[1], sys.argv[2], Path(sys.argv[3])


def api(path):
    pages = subprocess.run(['gh', 'api', '--paginate', '--slurp', f'repos/{repo}/{path}'],
                           check=True, capture_output=True, text=True).stdout
    return json.loads(pages)


runs = [run for page in api(f'commits/{commit}/check-runs?per_page=100') for run in page['check_runs']
        if run['name'].startswith('Review images')]
if not runs:
    raise SystemExit(f'No review images on {commit}')
latest = {}
for run in runs:
    if run['id'] > latest.get(run['name'], {'id': 0})['id']:
        latest[run['name']] = run
for run in latest.values():
    images = {}
    for page in api(f"check-runs/{run['id']}/annotations?per_page=100"):
        for part in page:
            index, total = map(int, part['message'].rsplit(' ', 1)[1].split('/'))
            images.setdefault(part['title'], {})[index] = (total, part['raw_details'])
    for name, chunks in sorted(images.items()):
        total = next(iter(chunks.values()))[0]
        if len(chunks) != total:
            raise SystemExit(f'{name}: {len(chunks)}/{total} parts')
        target = out / f'{name}.webp'
        target.parent.mkdir(parents=True, exist_ok=True)
        target.write_bytes(base64.b64decode(''.join(chunks[i][1] for i in range(1, total + 1))))
    print(f"{run['name']}: {len(images)} images")
