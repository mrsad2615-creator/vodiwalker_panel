#!/usr/bin/env python3
"""fetch-review-images.py OWNER/REPO COMMIT OUTDIR: rebuild the images publish-review-images.py attached."""
import base64
import json
import re
import subprocess
import sys
from pathlib import Path

repo, commit, out = sys.argv[1], sys.argv[2], Path(sys.argv[3])


def pages(path):
    """Every page of a listing. Older gh releases have no --slurp, so page explicitly."""
    number = 1
    while True:
        page = json.loads(subprocess.run(['gh', 'api', f'repos/{repo}/{path}?per_page=100&page={number}'],
                                         check=True, capture_output=True, text=True).stdout)
        items = page['check_runs'] if isinstance(page, dict) else page
        yield from items
        if len(items) < 100:
            return
        number += 1


runs = [run for run in pages(f'commits/{commit}/check-runs') if run['name'].startswith('Review images')]
if not runs:
    raise SystemExit(f'No review images on {commit}')
latest = {}
for run in runs:
    if run['id'] > latest.get(run['name'], {'id': 0})['id']:
        latest[run['name']] = run
for run in latest.values():
    images = {}
    for part in pages(f"check-runs/{run['id']}/annotations"):
        index, total = map(int, part['message'].rsplit(' ', 1)[1].split('/'))
        images.setdefault(part['title'], {})[index] = (total, part['raw_details'])
    folder = re.sub(r'[^a-z0-9]+', '-', run['name'].removeprefix('Review images: ').lower()).strip('-')
    destination = out / folder
    for name, chunks in sorted(images.items()):
        total = next(iter(chunks.values()))[0]
        if len(chunks) != total:
            raise SystemExit(f'{name}: {len(chunks)}/{total} parts')
        target = destination / f'{name}.webp'
        target.parent.mkdir(parents=True, exist_ok=True)
        target.write_bytes(base64.b64decode(''.join(chunks[i][1] for i in range(1, total + 1))))
    (destination / 'manifest.json').write_text(json.dumps({
        'check_run_id': run['id'], 'check_run_name': run['name'],
        'commit': commit, 'images': sorted(images)
    }, indent=2) + '\n')
    print(f"{run['name']}: {len(images)} images -> {destination}")
