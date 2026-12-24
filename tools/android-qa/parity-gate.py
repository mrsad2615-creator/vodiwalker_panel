#!/usr/bin/env python3
"""Require evidence-backed acceptance for every route, panel, and policy record."""
import base64
import hashlib
import json
import os
import re
from pathlib import Path
import urllib.error
import urllib.request

ROOT = Path(__file__).resolve().parents[2]
WEB = ROOT / 'dynova-preview-legacy.html'
MATRIX = ROOT / 'docs/android-parity-status.json'
SCHEMA_VERSION = 2
REQUIRED_FIELDS = ('implementation', 'interaction', 'visual')
STATUSES = {'PASS', 'FAIL', 'BLOCKED', 'JUSTIFIED DIFFERENCE'}
ACCEPTED = {'PASS', 'JUSTIFIED DIFFERENCE'}
SCENES = set('MUSIC INCOMING_CALL NOTIFICATION TIMER CHARGING HEADPHONES VOLUME_HUD FOCUS_DND RINGER_SILENT FLASHLIGHT'.split())
POLICIES = set('home_movie_independence titanium_movie_two_second_hold live_vs_simulated_state persistence_and_upgrade permission_denial_and_resume reduced_motion_and_battery rtl_and_accessibility physical_device_integrations startup_frame_pacing_and_background_work'.split())


def _nonempty_string(value):
    return isinstance(value, str) and bool(value.strip())


def decode_check_image(annotations, image_name):
    """Reassemble the exact image bytes attached by publish-review-images.py."""
    chunks = {}
    total_expected = None
    for annotation in annotations:
        if annotation.get('title') != image_name:
            continue
        message = annotation.get('message', '')
        if not message.startswith(image_name + ' '):
            continue
        try:
            index, total = map(int, message.rsplit(' ', 1)[1].split('/'))
            payload = base64.b64decode(annotation['raw_details'], validate=True)
        except (KeyError, ValueError, TypeError) as error:
            raise ValueError(f'Malformed review-image annotation for {image_name}: {error}') from error
        if total_expected not in (None, total) or index in chunks or not 1 <= index <= total:
            raise ValueError(f'Inconsistent image chunk inventory for {image_name}')
        total_expected = total
        chunks[index] = payload
    if total_expected is None or set(chunks) != set(range(1, total_expected + 1)):
        raise ValueError(f'Image attachment is incomplete for {image_name}')
    return b''.join(chunks[index] for index in range(1, total_expected + 1))


def _github_json(url, token):
    request = urllib.request.Request(url, headers={
        'Authorization': f'Bearer {token}',
        'Accept': 'application/vnd.github+json',
        'X-GitHub-Api-Version': '2022-11-28',
    })
    with urllib.request.urlopen(request, timeout=20) as response:
        return json.load(response)


def verify_remote_visual_capture(capture, repository, api_url, token, cache):
    """Verify run/check-run provenance and the image SHA against GitHub's annotation bytes."""
    run_id = str(capture['runId'])
    check_id = str(capture['checkRunId'])
    commit = capture['commitSha']
    for kind, identifier in (('run', run_id), ('check', check_id)):
        key = (kind, identifier)
        if key not in cache:
            endpoint = f'{api_url}/repos/{repository}/actions/runs/{identifier}' if kind == 'run' else f'{api_url}/repos/{repository}/check-runs/{identifier}'
            cache[key] = _github_json(endpoint, token)
        if cache[key].get('head_sha') != commit:
            raise ValueError(f'{kind} {identifier} head SHA does not match capture commit {commit}')
    annotation_key = ('annotations', check_id)
    if annotation_key not in cache:
        entries = []
        page = 1
        while True:
            batch = _github_json(f'{api_url}/repos/{repository}/check-runs/{check_id}/annotations?per_page=100&page={page}', token)
            entries.extend(batch)
            if len(batch) < 100:
                break
            page += 1
        cache[annotation_key] = entries
    parts = Path(capture['file']).parts
    if len(parts) < 2:
        raise ValueError(f'Invalid visual artifact path: {capture["file"]}')
    image_name = '/'.join(parts[1:])
    image_name = str(Path(image_name).with_suffix(''))
    image_bytes = decode_check_image(cache[annotation_key], image_name)
    actual_sha = hashlib.sha256(image_bytes).hexdigest()
    if actual_sha != capture['sha256']:
        raise ValueError(f'Attached image SHA-256 mismatch for {capture["file"]}')


def _validate_source_refs(refs, prefix, root):
    issues = []
    if not isinstance(refs, list) or not refs:
        return [f'{prefix}: evidence.sourceRefs must identify source paths and actual component/function symbols']
    for source in refs:
        if not isinstance(source, dict) or not _nonempty_string(source.get('path')) or not _nonempty_string(source.get('symbol')):
            issues.append(f'{prefix}: each sourceRefs entry needs path and symbol')
            continue
        path = Path(source['path'])
        if path.is_absolute() or '..' in path.parts or not (root / path).is_file():
            issues.append(f'{prefix}: source path does not exist: {source["path"]}')
        elif source['symbol'] not in (root / path).read_text(encoding='utf-8', errors='replace'):
            issues.append(f'{prefix}: source symbol not found in {source["path"]}: {source["symbol"]}')
    return issues


def _validate_test_refs(refs, prefix, label, root):
    issues = []
    if not isinstance(refs, list) or not refs:
        return [f'{prefix}: {label} must identify an executable test and test case']
    for test in refs:
        if not isinstance(test, dict) or not _nonempty_string(test.get('path')) or not _nonempty_string(test.get('identifier')):
            issues.append(f'{prefix}: each {label} entry needs path and identifier')
            continue
        path = Path(test['path'])
        if path.is_absolute() or '..' in path.parts or not (root / path).is_file():
            issues.append(f'{prefix}: test reference path does not exist: {test["path"]}')
        elif test['identifier'] not in (root / path).read_text(encoding='utf-8', errors='replace'):
            issues.append(f'{prefix}: test identifier not found in {test["path"]}: {test["identifier"]}')
    return issues


def _validate_field(group, record, field, value, root):
    issues = []
    prefix = f'{group}/{record}/{field}'
    if not isinstance(value, dict):
        return [f'{prefix}: expected a structured status object, not a string or empty value']
    status = value.get('status')
    if status not in STATUSES:
        issues.append(f'{prefix}: status must be one of {", ".join(sorted(STATUSES))}')
    evidence = value.get('evidence')
    if not isinstance(evidence, dict):
        return issues + [f'{prefix}: evidence object is missing']

    observation = evidence.get('observation')
    if not _nonempty_string(observation) or len(observation.strip()) < 40:
        issues.append(f'{prefix}: evidence.observation must state a specific, reproducible finding (40+ characters)')
    issues.extend(_validate_source_refs(evidence.get('sourceRefs'), prefix, root))

    if field in ('implementation', 'interaction'):
        issues.extend(_validate_test_refs(evidence.get('testRefs'), prefix, 'evidence.testRefs', root))

    if field == 'interaction' and not _nonempty_string(evidence.get('reproduction')):
        issues.append(f'{prefix}: interaction evidence needs a reproducible action sequence')
    if field == 'visual':
        captures = evidence.get('captures')
        if not isinstance(captures, list) or not captures:
            issues.append(f'{prefix}: visual evidence needs screenshot artifact references')
        else:
            for capture in captures:
                if not isinstance(capture, dict) or not re.fullmatch(r'[0-9]{8,}', str(capture.get('runId', ''))):
                    issues.append(f'{prefix}: each capture needs a real GitHub Actions runId')
                    continue
                if not re.fullmatch(r'[0-9]{8,}', str(capture.get('checkRunId', ''))):
                    issues.append(f'{prefix}: each capture needs the GitHub check-run ID that holds its image bytes')
                if not re.fullmatch(r'[0-9a-f]{40}', str(capture.get('commitSha', ''))):
                    issues.append(f'{prefix}: each capture needs the exact 40-character source commit SHA')
                if not _nonempty_string(capture.get('file')) or not re.fullmatch(r'[0-9a-f]{64}', str(capture.get('sha256', ''))):
                    issues.append(f'{prefix}: each capture needs its image path and SHA-256')
                geometry = capture.get('geometry')
                required_geometry = ('widthPx', 'heightPx', 'density', 'fontScale', 'theme', 'stateId')
                if not isinstance(geometry, dict) or not all(key in geometry for key in required_geometry):
                    issues.append(f'{prefix}: capture geometry must record pixels, density, font scale, theme, and stateId')
                elif (not isinstance(geometry['widthPx'], int) or geometry['widthPx'] <= 0 or
                      not isinstance(geometry['heightPx'], int) or geometry['heightPx'] <= 0 or
                      not isinstance(geometry['density'], (int, float)) or geometry['density'] <= 0 or
                      not isinstance(geometry['fontScale'], (int, float)) or geometry['fontScale'] <= 0 or
                      not _nonempty_string(geometry['theme']) or not _nonempty_string(geometry['stateId'])):
                    issues.append(f'{prefix}: capture geometry values must be positive and state/theme must be specific')
        review = evidence.get('visualReview')
        if not isinstance(review, dict) or not all(_nonempty_string(review.get(key)) for key in ('reviewer', 'method', 'finding')):
            issues.append(f'{prefix}: visual evidence needs an identified reviewer, inspection method, and finding')

    blockers = value.get('blockers')
    if status in ('BLOCKED', 'FAIL') and (not isinstance(blockers, list) or not blockers or
                                           any(not _nonempty_string(item) for item in blockers)):
        issues.append(f'{prefix}: BLOCKED/FAIL must state at least one concrete blocker or defect')
    if status == 'JUSTIFIED DIFFERENCE':
        justification = value.get('justification')
        equivalence = value.get('equivalenceTestRefs')
        if not _nonempty_string(justification) or len(justification.strip()) < 40:
            issues.append(f'{prefix}: JUSTIFIED DIFFERENCE needs a technical justification')
        issues.extend(_validate_test_refs(equivalence, prefix, 'equivalenceTestRefs', root))
    if status in ACCEPTED and value.get('blockers'):
        issues.append(f'{prefix}: an accepted status may not retain unresolved blockers')
    return issues


def validate_matrix(status, expected, root=ROOT):
    issues, unaccepted = [], []
    if status.get('schemaVersion') != SCHEMA_VERSION:
        issues.append(f'Parity matrix schemaVersion must be {SCHEMA_VERSION}')
    for group, expected_ids in expected.items():
        records = status.get(group)
        if not isinstance(records, dict):
            issues.append(f'Missing or malformed inventory for {group}')
            continue
        missing = expected_ids - records.keys()
        extra = records.keys() - expected_ids
        if missing:
            issues.append(f'Missing {group} entries: ' + ', '.join(sorted(missing)))
        if extra:
            issues.append(f'Unexpected {group} entries: ' + ', '.join(sorted(extra)))
        for record, fields in records.items():
            if not isinstance(fields, dict):
                issues.append(f'{group}/{record}: record must be an object')
                unaccepted.append(f'{group}/{record}')
                continue
            for field in REQUIRED_FIELDS:
                if field not in fields:
                    issues.append(f'{group}/{record}: missing {field} evidence')
                    unaccepted.append(f'{group}/{record}/{field}')
                    continue
                field_issues = _validate_field(group, record, field, fields[field], root)
                issues.extend(field_issues)
                evidence = fields[field] if isinstance(fields[field], dict) else {}
                if evidence.get('status') not in ACCEPTED or field_issues:
                    unaccepted.append(f'{group}/{record}/{field}')
    return issues, unaccepted


def expected_inventory(web_path=WEB):
    match = re.search(r'\bYo=\{([^}]+)\}', web_path.read_text(encoding='utf-8'))
    if not match:
        raise SystemExit('Web route registry changed; reconcile the Android parity inventory.')
    routes = set(re.findall(r'\b([A-Z][A-Z_]+):', match[1]))
    return {
        'routes': routes,
        'panels': {f'{mode}/{scene}' for mode in ('standard', 'titanium') for scene in SCENES},
        'cross_cutting': POLICIES,
    }


def main():
    status = json.loads(MATRIX.read_text(encoding='utf-8'))
    expected = expected_inventory()
    issues, unaccepted = validate_matrix(status, expected)
    token = os.environ.get('GITHUB_TOKEN')
    repository = os.environ.get('GITHUB_REPOSITORY')
    api_url = os.environ.get('GITHUB_API_URL', 'https://api.github.com').rstrip('/')
    remote_cache = {}
    for group in ('routes', 'panels', 'cross_cutting'):
        for record, fields in status.get(group, {}).items():
            visual = fields.get('visual', {}) if isinstance(fields, dict) else {}
            if not isinstance(visual, dict) or visual.get('status') not in ACCEPTED:
                continue
            if not token or not repository:
                issues.append(f'{group}/{record}/visual: accepted visual evidence requires GitHub API credentials in CI for byte/provenance verification')
                unaccepted.append(f'{group}/{record}/visual')
                continue
            for capture in visual.get('evidence', {}).get('captures', []):
                try:
                    verify_remote_visual_capture(capture, repository, api_url, token, remote_cache)
                except (KeyError, ValueError, urllib.error.URLError, TimeoutError) as error:
                    issues.append(f'{group}/{record}/visual: remote screenshot verification failed: {error}')
                    unaccepted.append(f'{group}/{record}/visual')
    for issue in issues:
        print(f'::error::{issue}')
    if unaccepted:
        unique = set(unaccepted)
        counts = {field: sum(item.endswith('/' + field) for item in unique) for field in REQUIRED_FIELDS}
        status_counts = {status: 0 for status in STATUSES}
        for group in ('routes', 'panels', 'cross_cutting'):
            for fields in status.get(group, {}).values():
                if isinstance(fields, dict):
                    for value in fields.values():
                        if isinstance(value, dict) and value.get('status') in status_counts:
                            status_counts[value['status']] += 1
        print(f'Parity acceptance blocked: {len(unique)} unaccepted fields; ' + ', '.join(f'{key}={value}' for key, value in status_counts.items()) + '.')
        print('Unaccepted fields by category: ' + ', '.join(f'{key}={value}' for key, value in counts.items()))
        print('Only evidence-backed PASS or technically justified differences with testable equivalence satisfy the build gate.')
        return 1
    if issues:
        return 1
    print('All parity records have validated, evidence-backed acceptance statuses.')
    return 0


if __name__ == '__main__':
    raise SystemExit(main())
