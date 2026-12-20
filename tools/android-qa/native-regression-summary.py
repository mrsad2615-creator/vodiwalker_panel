#!/usr/bin/env python3
"""Summarize the actual Gradle results; fail if whole-app coverage did not execute."""
import os
from pathlib import Path
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[2]
results = ROOT / 'DYNOVA/dynova/testing/build/test-results/testDebugUnitTest'
classes = {
    'WebNativeRouteMatrixTests': 2,
    'SharedIslandPanelMatrixTests': 2,
    'HubTimerWorkflowTests': 3,
    'MonochromePanelInteractionTests': 3,
    'DynovaContextPanelTests': 1,
    'DynovaV604PermissionUiTests': 1,
    'LiveHomePreviewTests': 3,
}
passed = {}
failed = skipped = 0
for report in sorted(results.glob('TEST-*.xml')):
    for case in ET.parse(report).getroot().iter('testcase'):
        name = case.get('classname', '').split('.')[-1]
        if case.find('failure') is not None or case.find('error') is not None:
            failed += 1
        elif case.find('skipped') is not None:
            skipped += 1
        else:
            passed[name] = passed.get(name, 0) + 1
missing = [f'{name}: {passed.get(name, 0)}/{count}' for name, count in classes.items() if passed.get(name, 0) < count]
if failed or missing:
    raise SystemExit(f'Native coverage incomplete: {failed} failures; missing required passes: {missing}')
summary = f'{sum(passed.values())} native tests passed; {skipped} skipped. Bilingual route matrix, both island matrices, timer workflows, panel interactions, permissions and Home verified at test scope.'
print(summary)
if os.environ.get('GITHUB_STEP_SUMMARY'):
    with open(os.environ['GITHUB_STEP_SUMMARY'], 'a', encoding='utf-8') as out:
        out.write(f'### Android regression results\n\n{summary}\n')
