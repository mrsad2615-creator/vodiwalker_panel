#!/usr/bin/env python3
"""Require evidence-backed acceptance for every route, panel, and policy record."""
import json
import re
from pathlib import Path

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
