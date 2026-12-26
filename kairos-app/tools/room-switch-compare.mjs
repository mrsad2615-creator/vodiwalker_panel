#!/usr/bin/env node
/**
 * Compares two builds measured by tools/room-switch-bench.cjs (R26).
 *
 *   node tools/room-switch-compare.mjs <dir> <buildA> <buildB> [--rooms] [--json out.json]
 *
 * Reads <dir>/<build>-r<N>.json (complete runs only), pools the switches of all
 * runs per group, and prints n, p50, p90 and max (nearest rank) of the ready
 * time, the tap's Event Timing duration, main-thread and GPU-process busy time,
 * synchronous GPU round trips and WebGL contexts created. A tap with no Event
 * Timing entry was under the 16 ms threshold: it counts as 16 (an upper bound)
 * and the number of such taps is shown. Interleave the runs of the two builds
 * (A B B A A B) on one machine: lab numbers are only comparable with each other.
 */
import { readFileSync, readdirSync, writeFileSync } from 'node:fs';
import { basename, join } from 'node:path';
import { fileURLToPath } from 'node:url';

export const TAP_THRESHOLD_MS = 16;
const GL_ROOMS = new Set(['tasks', 'habits']);

/** Nearest-rank percentile (q in 0..1) of a list of numbers; null for an empty list. */
export function percentile(values, q) {
  if (!values.length) return null;
  const sorted = [...values].sort((a, b) => a - b);
  const rank = Math.ceil(q * sorted.length);
  return sorted[Math.min(sorted.length - 1, Math.max(0, rank - 1))];
}

/** The tap duration of a switch, and whether it was under the Event Timing threshold. */
export function tapOf(record) {
  const duration = record.event?.dur;
  return duration == null ? { ms: TAP_THRESHOLD_MS, under: true } : { ms: duration, under: false };
}

export const GROUPS = [
  ['firstVisit (all rooms)', (s) => s.phase === 'firstVisit'],
  ['sheetRevisit (all rooms)', (s) => s.phase === 'sheetRevisit'],
  ['light mount (cycle 0)', (s) => s.phase === 'light' && (s.cycle ?? 0) === 0],
  ['light reveal (cycles 1+)', (s) => s.phase === 'light' && (s.cycle ?? 0) >= 1],
  ['dock cycle 1', (s) => s.phase === 'dock' && (s.cycle ?? 1) === 1],
  ['dock cycles 2+', (s) => s.phase === 'dock' && (s.cycle ?? 1) >= 2],
  ['GL rooms: first build', (s) => s.phase === 'firstVisit' && GL_ROOMS.has(s.room)],
  ['GL rooms: remount after eviction', (s) => GL_ROOMS.has(s.room) && (s.phase === 'sheetRevisit' || (s.phase === 'dock' && s.cycle === 1))],
  ['GL rooms: dock reveal', (s) => GL_ROOMS.has(s.room) && s.phase === 'dock' && (s.cycle ?? 1) >= 2],
  ['non-GL switches (all phases)', (s) => !GL_ROOMS.has(s.room)],
];

const stats = (values) => ({
  p50: percentile(values, 0.5),
  p90: percentile(values, 0.9),
  max: values.length ? Math.max(...values) : null,
  sum: values.reduce((total, value) => total + value, 0),
});

export function summarize(records) {
  const pick = (read) => records.map(read).filter((value) => typeof value === 'number');
  const traces = records.map((record) => record.trace ?? {});
  const fromTrace = (read) => traces.map(read).filter((value) => typeof value === 'number');
  const taps = records.map(tapOf);
  return {
    n: records.length,
    ready: stats(pick((s) => s.readyMs)),
    tap: stats(taps.map((tap) => tap.ms)),
    tapsUnderThreshold: taps.filter((tap) => tap.under).length,
    main: stats(fromTrace((t) => t.mainBusyMs)),
    gpu: stats(fromTrace((t) => t.gpuMainBusyMs)),
    gpuWait: stats(fromTrace((t) => t.groupsMs?.gpuWait)),
    syncGpu: stats(fromTrace((t) => t.syncGpu)),
    syncGpuMs: stats(fromTrace((t) => t.syncGpuMs)),
    rasterJobs: stats(fromTrace((t) => t.rasterJobs)),
    contextsCreated: fromTrace((t) => t.contextsCreated).reduce((a, b) => a + b, 0),
    contextsDestroyed: fromTrace((t) => t.contextsDestroyed).reduce((a, b) => a + b, 0),
    longTaskMs: stats(pick((s) => s.longTaskMs)),
    headingTravel: stats(pick((s) => s.headingTravelPx)),
    headingLayoutMax: stats(pick((s) => s.headingLayoutPx)).max,
    layoutShiftMax: stats(pick((s) => s.shiftLayout)).max,
  };
}

export function loadRuns(dir, build) {
  const pattern = new RegExp(`^${build.replace(/[.*+?^${}()|[\]\\]/g, '\\$&')}-r(\\d+)\\.json$`);
  return readdirSync(dir)
    .map((file) => [file, pattern.exec(file)])
    .filter(([, match]) => match)
    .sort((a, b) => Number(a[1][1]) - Number(b[1][1]))
    .map(([file]) => {
      try {
        return { name: basename(file, '.json'), data: JSON.parse(readFileSync(join(dir, file), 'utf8')) };
      } catch {
        return null;
      }
    })
    .filter((run) => run && run.data.endedAt);
}

export function compareBuild(dir, build, { rooms = false } = {}) {
  const runs = loadRuns(dir, build);
  const switches = runs.flatMap((run) => run.data.switches);
  const result = {
    runs: runs.map((run) => run.name),
    errors: runs.flatMap((run) => run.data.errors ?? []),
    boot: runs.map((run) => run.data.boot).filter(Boolean),
    groups: Object.fromEntries(GROUPS.map(([name, match]) => [name, summarize(switches.filter(match))])),
  };
  if (rooms) {
    const perSwitch = new Map();
    for (const s of switches) {
      const key = `${s.phase}${s.cycle == null ? '' : `:${s.cycle}`}:${s.room}`;
      perSwitch.set(key, [...(perSwitch.get(key) ?? []), s]);
    }
    result.rooms = Object.fromEntries([...perSwitch].map(([key, list]) => [key, summarize(list)]));
  }
  return result;
}

const show = (value) => (value == null ? '-' : String(Math.round(value)));
const triple = (s) => `${show(s.p50)}/${show(s.p90)}/${show(s.max)}`;

function main(argv) {
  const positional = argv.filter((arg, index) => !arg.startsWith('--') && argv[index - 1] !== '--json');
  const [dir, a, b] = positional;
  if (!dir || !a || !b) {
    console.error('usage: node tools/room-switch-compare.mjs <dir> <buildA> <buildB> [--rooms] [--json out.json]');
    process.exit(2);
  }
  const rooms = argv.includes('--rooms');
  const jsonAt = argv.indexOf('--json');
  const builds = { [a]: compareBuild(dir, a, { rooms }), [b]: compareBuild(dir, b, { rooms }) };
  for (const [name, info] of Object.entries(builds)) {
    const boot = (key) => info.boot.map((entry) => entry[key]).filter((value) => value != null).sort((x, y) => x - y);
    console.log(`== ${name}: runs ${info.runs.join(', ') || 'none'}; errors ${info.errors.length}`);
    console.log(`   boot home-ready ${boot('homeReadyMs').join(', ')} | FCP ${boot('fcp').join(', ')} | long-task ms ${boot('longTaskMs').join(', ')}`);
  }
  console.log('\ngroup | build | n | ready p50/p90/max | tap p50/p90/max (<=16) | main p50/p90/max | GPU p50/p90/max | GPU wait sum | sync round trips (sum) | sync ms (sum) | contexts +/- | heading travel p50/max');
  for (const [group] of GROUPS) {
    for (const [name, info] of Object.entries(builds)) {
      const g = info.groups[group];
      if (!g.n) continue;
      console.log([group, name, g.n, triple(g.ready), `${triple(g.tap)} (${g.tapsUnderThreshold})`, triple(g.main), triple(g.gpu), show(g.gpuWait.sum), show(g.syncGpu.sum), show(g.syncGpuMs.sum), `${g.contextsCreated}/${g.contextsDestroyed}`, `${show(g.headingTravel.p50)}/${show(g.headingTravel.max)}`].join(' | '));
    }
  }
  if (rooms) {
    const order = ['firstVisit', 'sheetRevisit', 'light', 'dock'];
    const keys = [...new Set([...Object.keys(builds[a].rooms), ...Object.keys(builds[b].rooms)])]
      .sort((x, y) => order.indexOf(x.split(':')[0]) - order.indexOf(y.split(':')[0]) || x.localeCompare(y));
    console.log('\nswitch | build | n | ready p50 | tap p50 | main p50 | GPU p50 | sync sum | contexts | heading travel p50');
    for (const key of keys) {
      for (const [name, info] of Object.entries(builds)) {
        const r = info.rooms[key];
        if (!r) continue;
        console.log([key, name, r.n, show(r.ready.p50), show(r.tap.p50), show(r.main.p50), show(r.gpu.p50), show(r.syncGpu.sum), r.contextsCreated, show(r.headingTravel.p50)].join(' | '));
      }
    }
  }
  if (jsonAt >= 0 && argv[jsonAt + 1]) writeFileSync(argv[jsonAt + 1], JSON.stringify({ dir, builds }, null, 1));
}

if (process.argv[1] && fileURLToPath(import.meta.url) === process.argv[1]) main(process.argv.slice(2));
