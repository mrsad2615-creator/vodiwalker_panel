#!/usr/bin/env python3
"""Expose the paired-comparison JSON through GitHub check annotations.

The full artifact remains the source of image evidence. This small API copy keeps each pair's
unmodified, descriptive metrics available when the Actions artifact CDN is unreachable. It never
assigns a parity verdict or turns a metric into an acceptance threshold.
"""
import json
import os
import sys
import urllib.request
from pathlib import Path

report_path = Path(sys.argv[1]) if len(sys.argv) > 1 else Path('qa-output/parity-review/comparison.json')
report = json.loads(report_path.read_text(encoding='utf-8'))
repository = os.environ['GITHUB_REPOSITORY']
api = f"{os.environ['GITHUB_API_URL']}/repos/{repository}/check-runs"
headers = {
    'Authorization': f"Bearer {os.environ['GITHUB_TOKEN']}",
    'Accept': 'application/vnd.github+json',
}

def call(method, url, body):
    request = urllib.request.Request(
        url,
        json.dumps(body, separators=(',', ':')).encode('utf-8'),
        method=method,
        headers=headers,
    )
    with urllib.request.urlopen(request) as response:
        return json.load(response)

pairs = report.get('pairs', [])
summary = (
    f"{report.get('pairCount', len(pairs))} original pairs; "
    f"{report.get('equalSizeDirectPixelPairCount', 0)} full-frame same-size comparisons; "
    f"{report.get('unscaledCommonAreaPairCount', 0)} unscaled common-area reviews for geometry-mismatched crops; "
    f"{len(report.get('blockers', []))} state/geometry blockers. Crop insets are marked not applicable and checked separately at runtime. "
    "Metrics are descriptive only; no visual acceptance verdict."
)
run = call('POST', api, {
    'name': 'Review metrics: paired parity comparison',
    'head_sha': os.environ['GITHUB_SHA'],
    'status': 'in_progress',
    'output': {
        'title': 'Paired parity metrics (descriptive only)',
        'summary': summary,
    },
})
annotations = []
for pair in pairs:
    name = pair.get('file', 'unknown pair')
    annotations.append({
        'path': 'qa-output/parity-review/comparison.json',
        'start_line': 1,
        'end_line': 1,
        'annotation_level': 'notice',
        'title': f"{name}: descriptive metrics",
        'message': 'No metric threshold or parity verdict is applied.',
        'raw_details': json.dumps(pair, ensure_ascii=False, separators=(',', ':')),
    })
for start in range(0, len(annotations), 40):
    call('PATCH', f"{api}/{run['id']}", {
        'output': {
            'title': 'Paired parity metrics (descriptive only)',
            'summary': summary,
            'annotations': annotations[start:start + 40],
        },
    })
call('PATCH', f"{api}/{run['id']}", {
    'status': 'completed',
    'conclusion': 'neutral',
    'output': {
        'title': 'Paired parity metrics (descriptive only)',
        'summary': summary,
    },
})
print(f"Published {len(annotations)} descriptive pair records in check run {run['id']}; no acceptance verdict.")
