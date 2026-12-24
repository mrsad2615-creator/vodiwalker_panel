#!/usr/bin/env python3
"""Generate the 126-field engineering traceability ledger from the authoritative matrix."""
import json
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
MANIFEST = ROOT / 'docs/android-parity-status.json'
OUTPUT = ROOT / 'docs/android-parity-traceability.json'
CATEGORIES = ('implementation', 'interaction', 'visual')
ROUTE_RENDER_IDS = {'ACTIVITY_LIBRARY': 'ACTIVITY_HUB'}
CROSS_CUTTING = {
    'home_movie_independence': (
        'The home Movie mode must hide only the overlay, remain independent of its master switch, '
        'expire or stop reliably, and leave real calls and notifications available.',
        'Add matched web/native start, home-stop, expiry, master-toggle, incoming-call, and notification tests.'),
    'titanium_movie_two_second_hold': (
        'Titanium reveals its Movie action only after one uninterrupted two-second hold; early release, '
        'movement, multi-touch, and cancellation must not activate it.',
        'Add deterministic down/up timing, cancellation, movement, multi-touch, and reveal tests.'),
    'live_vs_simulated_state': (
        'Simulated preview scenarios must be visibly disclosed and must never be reported as live device state.',
        'Add paired live/simulated state, provenance-label, and control-isolation tests.'),
    'persistence_and_upgrade': (
        'User settings must survive process recreation and supported schema upgrades without losing newer writes.',
        'Add disk-backed restart, migration, rollback/unknown-field, corruption-recovery, and matched state tests.'),
    'permission_denial_and_resume': (
        'Permission denial, system-settings return, revocation, and recovery must update UI and service state safely.',
        'Add per-permission deny/return/revoke/regrant and lifecycle recovery tests.'),
    'reduced_motion_and_battery': (
        'Reduced motion and battery saver must suppress ambient work while preserving essential state and interaction.',
        'Add normal/reduced-motion and saver-on/off motion, lifecycle, frame-work, and visual tests.'),
    'rtl_and_accessibility': (
        'Persian RTL, TalkBack semantics/focus, IME navigation, and large font scales must remain operable without clipping.',
        'Add control-by-control RTL traversal, accessibility actions, IME/back, and font-scale boundary tests.'),
    'physical_device_integrations': (
        'Overlay, notification, call, Bluetooth, flashlight, OEM permission, cutout, and insets behavior must work on real hardware.',
        'Run and retain API 31 emulator plus physical-device scenario evidence; emulator evidence cannot substitute for handset/OEM checks.'),
    'startup_frame_pacing_and_background_work': (
        'Cold launch, animation frame pacing, lifecycle stop/resume, and background/battery work must meet documented budgets.',
        'Add reproducible startup/frame/background measurements and regression budgets on API 31 and supported hardware.'),
}


def source_refs(field):
    return field.get('evidence', {}).get('sourceRefs', [])


def test_refs(field):
    return field.get('evidence', {}).get('testRefs', [])


def classification(group, category, record, field):
    blockers = ' '.join(field.get('blockers', []))
    if group == 'routes':
        return {
            'implementation': 'ROUTE_IS_WIRED; FEATURE_LEVEL_WEB_TO_NATIVE_AUDIT_NOT_COMPLETED',
            'interaction': 'ROUTE_REACHABILITY_EXISTS; CONTROL_OUTCOMES_AND_FAILURE_PATH_COVERAGE_MISSING',
            'visual': 'FULL_RESOLUTION_ROUTE_BY_ROUTE_VISUAL_ACCEPTANCE_NOT_RECORDED'
        }[category]
    if group == 'panels':
        if category == 'implementation':
            return 'PANEL_RENDERER_EXISTS; CONTROL_LEVEL_FEATURE_AUDIT_INCOMPLETE; WIDTH_POLICY_DIVERGENCE_CONFIRMED'
        if category == 'interaction':
            return 'SCENARIO_RENDER_TEST_EXISTS; CONTROL_OUTCOME_AND_ERROR_PATH_COVERAGE_MISSING'
        return 'MEASURED_GEOMETRY_MISMATCH; VISUAL_ACCEPTANCE_NOT_ESTABLISHED'
    if record == 'physical_device_integrations':
        return 'BLOCKED_NO_PHYSICAL_HANDSET_VALIDATION'
    if 'not present' in blockers or 'missing' in blockers or 'not verified' in blockers:
        return 'MISSING_OR_INSUFFICIENT_TARGETED_TEST_AND_CAPTURE_EVIDENCE'
    return 'PARTIAL_IMPLEMENTATION_EXISTS; BROADER_POLICY_NOT_VERIFIED'


def functionality(group, record, category):
    if group == 'routes':
        route = ROUTE_RENDER_IDS.get(record, record)
        return f'Complete {route} screen behavior, content, controls, state, and accessibility as defined by its Web reference.'
    if group == 'panels':
        mode, panel = record.split('/', 1)
        return f'Real {mode} expanded {panel} content, state, control outcomes, semantics, and responsive layout.'
    return CROSS_CUTTING[record][0]


def expected_behavior(group, record, category):
    if category == 'implementation':
        return 'The native component must implement the mapped product behavior; a routed screen or rendered node alone is insufficient.'
    if category == 'interaction':
        return 'User actions must cause the corresponding state/result, with denial, cancellation, back, lifecycle, and error behavior verified where applicable.'
    return 'A controlled state must be compared from preserved, full-resolution sources; meaningful differences require correction or tested technical equivalence.'


def correction(group, record, category):
    if group == 'routes':
        action = {
            'implementation': 'Audit each Web control/content section against the named native route; implement confirmed omissions and map platform-specific equivalents.',
            'interaction': 'Add route-specific Compose interaction tests that assert state/output, negative paths, back behavior, dialogs, and IME where relevant.',
            'visual': 'Capture the exact route in both locales at fixture geometry and record full-resolution human findings; fix confirmed visual defects.'
        }[category]
        return action
    if group == 'panels':
        return {
            'implementation': 'Compare the panel renderer, width/height policy, content, and every action against the Web panel; add/fix only demonstrated gaps.',
            'interaction': 'Exercise every visible panel control and action outcome, including cancellation, unsupported action, and error/refusal behavior.',
            'visual': 'Re-capture both engines at the shared viewport, density, font scale, theme, and frozen timer state; resolve measured layout defects and review preserved originals.'
        }[category]
    return CROSS_CUTTING[record][1]


def required_evidence(category):
    return {
        'implementation': 'Source-level mapping plus executable regression test whose assertions cover the required feature, not merely route/render reachability.',
        'interaction': 'Deterministic reproduction and test proving action, resulting state, and relevant cancellation/error/denial path.',
        'visual': 'Original full-resolution Web/native captures with source commit, run/check provenance, SHA-256, controlled geometry/state, and named reviewer findings.'
    }[category]


def build():
    manifest = json.loads(MANIFEST.read_text())
    rows = []
    for group in ('routes', 'panels', 'cross_cutting'):
        for record, fields in manifest[group].items():
            for category in CATEGORIES:
                field = fields[category]
                refs = source_refs(field)
                tests = test_refs(field)
                web_symbol = ROUTE_RENDER_IDS.get(record, record.split('/', 1)[-1] if group == 'panels' else record)
                web_path = 'dynova-preview-legacy.html'
                if group == 'routes':
                    reference_name = ROUTE_RENDER_IDS.get(record, record)
                    web_inventory = f'tools/parity/reference/{reference_name}.json'
                elif group == 'panels':
                    web_inventory = 'tools/android-qa/web-parity-captures.cjs'
                else:
                    web_inventory = 'DYNOVA/dynova/testing/src/test/resources/parity-fixture.json'
                rows.append({
                    'id': f'{group}/{record}/{category}',
                    'group': group,
                    'record': record,
                    'category': category,
                    'requiredFunctionality': functionality(group, record, category),
                    'webImplementation': {'path': web_path, 'symbolOrScenario': web_symbol, 'inventory': web_inventory},
                    'currentAndroidImplementation': [r for r in refs if r.get('path', '').startswith('DYNOVA/')],
                    'currentTestReferences': tests,
                    'expectedBehavior': expected_behavior(group, record, category),
                    'actualDeficiency': field.get('blockers', []),
                    'rootCauseClassification': classification(group, category, record, field),
                    'requiredCorrection': correction(group, record, category),
                    'requiredRegressionTest': tests if tests else [],
                    'additionalTestWork': correction(group, record, category),
                    'requiredEvidence': required_evidence(category),
                    'finalVerificationStatus': 'NOT VERIFIED',
                    'acceptanceStatus': field.get('status', 'BLOCKED')
                })
    return {
        'schemaVersion': 1,
        'manifest': 'docs/android-parity-status.json',
        'generatedBy': 'tools/android-qa/build-parity-traceability.py',
        'summary': {
            'routes': len(manifest['routes']),
            'panels': len(manifest['panels']),
            'crossCutting': len(manifest['cross_cutting']),
            'fields': len(rows),
            'notVerified': sum(row['finalVerificationStatus'] == 'NOT VERIFIED' for row in rows)
        },
        'fields': rows
    }


if __name__ == '__main__':
    OUTPUT.write_text(json.dumps(build(), ensure_ascii=False, indent=2) + '\n')
    print(f'Wrote {OUTPUT.relative_to(ROOT)} with 126 individually identified fields; all remain NOT VERIFIED until evidence closes them.')
