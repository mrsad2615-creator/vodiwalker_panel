import assert from 'node:assert/strict';
import { mkdtempSync, rmSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import test from 'node:test';
import { compareBuild, percentile, summarize, tapOf, TAP_THRESHOLD_MS } from './room-switch-compare.mjs';

test('percentile uses the nearest rank and ignores input order', () => {
  assert.equal(percentile([], 0.5), null);
  assert.equal(percentile([7], 0.9), 7);
  assert.equal(percentile([40, 10, 30, 20], 0.5), 20);
  assert.equal(percentile([1, 2, 3, 4, 5, 6, 7, 8, 9, 10], 0.9), 9);
  assert.equal(percentile([1, 2, 3, 4, 5, 6, 7, 8, 9, 10], 1), 10);
});

test('a tap without an Event Timing entry counts as the threshold and is flagged', () => {
  assert.deepEqual(tapOf({ event: null }), { ms: TAP_THRESHOLD_MS, under: true });
  assert.deepEqual(tapOf({ event: { dur: 120 } }), { ms: 120, under: false });
  const summary = summarize([{ readyMs: 100, event: null }, { readyMs: 300, event: { dur: 200 } }, { readyMs: 200, event: { dur: 40 } }]);
  assert.equal(summary.n, 3);
  assert.equal(summary.tapsUnderThreshold, 1);
  assert.equal(summary.tap.p50, 40);
  assert.equal(summary.ready.p50, 200);
  assert.equal(summary.ready.max, 300);
});

test('pools only complete runs and puts WebGL remounts in their own group', () => {
  const dir = mkdtempSync(join(tmpdir(), 'room-switch-'));
  try {
    const run = (switches, complete = true) => JSON.stringify({ boot: { homeReadyMs: 2000 }, switches, errors: [], ...(complete ? { endedAt: 'x' } : {}) });
    const remount = { phase: 'sheetRevisit', room: 'tasks', readyMs: 900, event: { dur: 80 }, trace: { contextsCreated: 1, syncGpu: 19 } };
    const reveal = { phase: 'dock', cycle: 2, room: 'tasks', readyMs: 300, event: null, trace: { contextsCreated: 0, syncGpu: 0 } };
    const light = { phase: 'light', cycle: 1, room: 'projects', readyMs: 200, event: { dur: 60 } };
    writeFileSync(join(dir, 'a-r1.json'), run([remount, reveal, light]));
    writeFileSync(join(dir, 'a-r2.json'), run([remount], false));
    writeFileSync(join(dir, 'ab-r1.json'), run([light]));
    const result = compareBuild(dir, 'a');
    assert.deepEqual(result.runs, ['a-r1']);
    assert.equal(result.groups['GL rooms: remount after eviction'].n, 1);
    assert.equal(result.groups['GL rooms: remount after eviction'].contextsCreated, 1);
    assert.equal(result.groups['GL rooms: remount after eviction'].syncGpu.sum, 19);
    assert.equal(result.groups['GL rooms: dock reveal'].n, 1);
    assert.equal(result.groups['light reveal (cycles 1+)'].n, 1);
    assert.equal(result.groups['non-GL switches (all phases)'].n, 1);
  } finally {
    rmSync(dir, { recursive: true, force: true });
  }
});
