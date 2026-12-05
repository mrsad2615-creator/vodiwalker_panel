import test from 'node:test';
import assert from 'node:assert/strict';
import { scoreScreen } from './design-score.mjs';

const clearMetrics = { under44Count: 0, documentScrollWidth: 390, documentWidth: 390, fontUnder12: 0 };

test('scores a clean responsive screen at 100 and declares its non-compliance scope', () => {
  const score = scoreScreen(clearMetrics, { violations: [] });
  assert.equal(score.overall, 100);
  assert.match(score.rubric, /not a WCAG conformance score/i);
});

test('reports weaknesses across axe impact, touch targets, overflow, and small text', () => {
  const score = scoreScreen(
    { under44Count: 4, documentScrollWidth: 410, documentWidth: 390, fontUnder12: 10 },
    { violations: [{ impact: 'serious', nodes: [{}, {}] }, { impact: 'minor', nodes: [{}] }] }
  );
  assert.equal(score.accessibility, 74);
  assert.equal(score.touchTargets, 94);
  assert.equal(score.responsive, 60);
  assert.equal(score.legibility, 95);
  assert.ok(score.overall < 100);
});

test('clamps every dimension to zero for severe regressions', () => {
  const score = scoreScreen(
    { under44Count: 100, documentScrollWidth: 1000, documentWidth: 320, fontUnder12: 500 },
    { violations: Array.from({ length: 20 }, () => ({ impact: 'critical', nodes: Array.from({ length: 10 }) })) }
  );
  assert.deepEqual([score.accessibility, score.touchTargets, score.responsive, score.legibility], [0, 0, 0, 0]);
  assert.equal(score.overall, 0);
});
