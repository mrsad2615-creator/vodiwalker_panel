#!/usr/bin/env python3
"""Schema and fail-closed acceptance tests for the evidence matrix gate."""
import base64
import importlib.util
from pathlib import Path
import unittest

ROOT = Path(__file__).resolve().parents[2]
SPEC = importlib.util.spec_from_file_location('parity_gate', ROOT / 'tools/android-qa/parity-gate.py')
gate = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(gate)

ROOT_SOURCE = 'DYNOVA/dynova/presentation/src/main/kotlin/com/dynova/presentation/DynovaAppRoot.kt'
TEST_PATH = 'DYNOVA/dynova/testing/src/test/kotlin/com/dynova/testing/WebNativeRouteMatrixTests.kt'
TEST_ID = 'everyWebRouteOpensFromItsNativeEntryInEnglish'


def field(status='PASS', category='implementation'):
    evidence = {
        'observation': 'Verified that the route is dispatched to its native screen implementation under the shared route root.',
        'sourceRefs': [{'path': ROOT_SOURCE, 'symbol': 'DynovaAppRoot'}],
        'testRefs': [{'path': TEST_PATH, 'identifier': TEST_ID}],
    }
    if category == 'interaction':
        evidence['reproduction'] = 'Launch the app in English and open every registered web route from its native entry.'
    if category == 'visual':
        evidence['captures'] = [{
            'runId': '51507137486', 'checkRunId': '159181497065',
            'commitSha': 'c38258c278c90efd13d26b108eb68a1ba3f61c16',
            'file': 'paired-web-reference/routes-en/DASHBOARD.webp', 'sha256': 'a' * 64,
            'geometry': {'widthPx': 786, 'heightPx': 1634, 'density': 2.0,
                         'fontScale': 1.0, 'theme': 'NOIR_GLASS', 'stateId': 'fixture-state-id'},
        }]
        evidence['visualReview'] = {
            'reviewer': 'automated-test-fixture', 'method': 'test schema fixture only',
            'finding': 'Schema validation test record; not product visual acceptance.',
        }
    obj = {'status': status, 'evidence': evidence}
    if status in ('BLOCKED', 'FAIL'):
        obj['blockers'] = ['The fixture record is explicitly not accepted by the gate test.']
    return obj


def sample_matrix():
    expected = {'routes': {'DASHBOARD'}, 'panels': set(), 'cross_cutting': set()}
    matrix = {'schemaVersion': gate.SCHEMA_VERSION, 'routes': {'DASHBOARD': {
        'implementation': field('PASS', 'implementation'),
        'interaction': field('PASS', 'interaction'),
        'visual': field('PASS', 'visual'),
    }}, 'panels': {}, 'cross_cutting': {}}
    return matrix, expected


class ParityGateTests(unittest.TestCase):
    def test_all_three_well_formed_evidence_categories_can_be_accepted(self):
        matrix, expected = sample_matrix()
        issues, unaccepted = gate.validate_matrix(matrix, expected, ROOT)
        self.assertEqual(issues, [])
        self.assertEqual(unaccepted, [])

    def test_empty_records_and_free_text_cannot_satisfy_gate(self):
        matrix, expected = sample_matrix()
        matrix['routes']['DASHBOARD']['implementation'] = 'Implemented in source.'
        issues, unaccepted = gate.validate_matrix(matrix, expected, ROOT)
        self.assertTrue(any('structured status object' in item for item in issues))
        self.assertIn('routes/DASHBOARD/implementation', unaccepted)

    def test_missing_all_matrix_fields_remains_126_field_blocker(self):
        expected = {'routes': {'DASHBOARD'}, 'panels': set(), 'cross_cutting': set()}
        matrix = {'schemaVersion': gate.SCHEMA_VERSION, 'routes': {'DASHBOARD': {}}, 'panels': {}, 'cross_cutting': {}}
        issues, unaccepted = gate.validate_matrix(matrix, expected, ROOT)
        self.assertEqual(len(unaccepted), 3)
        self.assertEqual(len(issues), 3)

    def test_missing_test_identifier_fails_source_traceability(self):
        matrix, expected = sample_matrix()
        matrix['routes']['DASHBOARD']['interaction']['evidence']['testRefs'][0]['identifier'] = 'testThatDoesNotExist'
        issues, _ = gate.validate_matrix(matrix, expected, ROOT)
        self.assertTrue(any('test identifier not found' in item for item in issues))

    def test_missing_source_symbol_fails_implementation_traceability(self):
        matrix, expected = sample_matrix()
        matrix['routes']['DASHBOARD']['implementation']['evidence']['sourceRefs'][0]['symbol'] = 'notARealComposable'
        issues, _ = gate.validate_matrix(matrix, expected, ROOT)
        self.assertTrue(any('source symbol not found' in item for item in issues))

    def test_blocked_record_requires_concrete_blocker_and_remains_unaccepted(self):
        matrix, expected = sample_matrix()
        blocked = field('BLOCKED', 'implementation')
        blocked['blockers'] = []
        matrix['routes']['DASHBOARD']['implementation'] = blocked
        issues, unaccepted = gate.validate_matrix(matrix, expected, ROOT)
        self.assertTrue(any('BLOCKED/FAIL must state' in item for item in issues))
        self.assertIn('routes/DASHBOARD/implementation', unaccepted)

    def test_visual_acceptance_requires_hashed_screenshot_and_review_record(self):
        matrix, expected = sample_matrix()
        visual = matrix['routes']['DASHBOARD']['visual']
        visual['evidence']['captures'][0]['sha256'] = 'not-a-hash'
        issues, unaccepted = gate.validate_matrix(matrix, expected, ROOT)
        self.assertTrue(any('image path and SHA-256' in item for item in issues))
        self.assertIn('routes/DASHBOARD/visual', unaccepted)

    def test_visual_capture_requires_a_real_source_commit_reference(self):
        matrix, expected = sample_matrix()
        del matrix['routes']['DASHBOARD']['visual']['evidence']['captures'][0]['commitSha']
        issues, unaccepted = gate.validate_matrix(matrix, expected, ROOT)
        self.assertTrue(any('exact 40-character source commit SHA' in item for item in issues))
        self.assertIn('routes/DASHBOARD/visual', unaccepted)

    def test_check_image_chunks_reassemble_to_exact_attachment_bytes(self):
        data = b'actual-webp-review-image-bytes'
        cut = 12
        chunks = (data[:cut], data[cut:])
        annotations = [
            {'title': 'routes-en/DASHBOARD', 'message': f'routes-en/DASHBOARD {i}/2',
             'raw_details': base64.b64encode(chunk).decode()}
            for i, chunk in enumerate(chunks, start=1)
        ]
        self.assertEqual(gate.decode_check_image(annotations, 'routes-en/DASHBOARD'), data)
        with self.assertRaises(ValueError):
            gate.decode_check_image(annotations[:1], 'routes-en/DASHBOARD')


if __name__ == '__main__':
    unittest.main()
