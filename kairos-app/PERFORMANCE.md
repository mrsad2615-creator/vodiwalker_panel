# KAIROS performance budgets and verification

This file says what "fast enough" means for KAIROS, how it is measured, and what has actually been verified. A budget
names its metric, scenario, build and device, percentile, target, warning threshold and the test that checks it. A
number without those is not a budget.

## Two kinds of evidence

- **Lab (headless Chromium).** `tools/room-switch-bench.cjs` drives a production build in headless Chromium with
  software GL (SwiftShader), CPU throttled 2× through the DevTools protocol, a reported memory of 4 GB and 8 cores,
  a 390 × 844 viewport at 2× pixel ratio, Persian locale, Tehran time zone, service workers blocked and the sample
  data. It is repeatable and good at comparing two builds on the same machine. Its absolute times are **not** phone
  times: software GL makes every GPU frame cost 100–600 ms, so GPU-bound numbers swing between runs and between
  machines.
- **Device (Android WebView).** Frame pacing, input latency, memory, battery and thermal behaviour on a real phone.
  None of the device budgets below has been measured yet: no device, Android SDK, Perfetto or Macrobenchmark setup
  was available in the sessions that produced this file. They stay **unverified** until someone runs them.

## How to run the lab bench

```bash
# one production build per port (compare two builds side by side)
npm run build
npx vite preview --port 4173 --strictPort &
# a run = onboarding with sample data, a cold reload (boot), then four phases of room switches
KAIROS_AUDIT_CHROME=/path/to/chromium KAIROS_BENCH_URL=http://127.0.0.1:4173/ TRACE=all \
  npm run bench:switch -- /tmp/bench a-r1
# compare: runs are named <build>-r<N>.json in one directory
npm run bench:compare -- /tmp/bench a b            # add --rooms for per-switch rows, --json <file> to keep the table
```

Rules that keep the numbers honest:

- **Interleave** runs of the builds you compare (a, b, b, a, a, b …), same machine, nothing else running. At least
  three runs per build before claiming a change; report medians and p90 with the sample count.
- Check that every run finished (`endedAt` set, `errors` empty) before reading it; the JSON is written as it goes.
- Read GPU-bound groups (WebGL rooms, dock reveals) as counts first — WebGL contexts created and destroyed,
  synchronous GPU round trips — and as times second. The counts are stable across runs; the times are not.
- `tap` is the Event Timing duration of the switch's tap. An empty entry means no entry over 16 ms; the comparison
  counts it as 16 ms and says how many there were.
- `TRACE=all` adds a Chrome trace per switch (main-thread groups, GPU-process busy time, raster jobs, synchronous
  GPU round trips, WebGL contexts). `SAVE_TRACE=1` keeps every raw trace; `SAVE_TRACE=habits,dock:tasks:2` keeps
  only those switches.

Phases of one run: **firstVisit** (the 11 rooms through the «بیشتر» tiles, Home through the dock), **sheetRevisit**
(the same rooms again; with 6 rooms kept alive most of these are remounts), **light** (Projects, Knowledge,
Motivation and Settings: one mounting pass, then reveal passes), **dock** (Home → Tasks → Home → Habits → Home per
cycle; cycle 1 remounts the WebGL rooms after the tours evicted them, later cycles reveal kept-alive rooms).

## Budgets

Lab budgets use the lab profile above with `TRACE=all`, `CYCLES=2`, all four phases, on a production build. Times are
compared with a reference build run interleaved on the same machine; the absolute targets are the values the R26
build met there.

| ID | Metric | Scenario | Build / device | Percentile | Target | Warning | Test |
|---|---|---|---|---|---|---|---|
| P-1 | WebGL contexts created | Tasks or Habits mounted again after its room was evicted | production, lab | every switch | 0 | ≥ 1 | bench group "GL rooms: remount after eviction"; `glKeeper.test.ts` (spare adoption), `glFieldAttach.test.tsx` |
| P-2 | WebGL contexts destroyed during a switch | any switch | production, lab | every switch | 0 | ≥ 1 | bench "contexts +/−"; `glKeeper.test.ts` (disposal waits for idle time) |
| P-3 | Synchronous GPU round trips | GL remount after eviction | production, lab | max per switch | 0 | > 0 | bench "sync round trips"; `glBuffer.test.ts` (no reallocation for an entrance transform or a 2 px rounding) |
| P-4 | Synchronous GPU round trips | first build of a WebGL room | production, lab | max per switch | ≤ 11 | > 11 | bench "GL rooms: first build" |
| P-5 | Room ready (tap → first frame showing only the target room, no loading frame, with its heading) | switches to rooms without WebGL, all phases | production, lab | p50 / p90 | ≤ 450 / ≤ 1,150 ms | p50 > 550 or p90 > 1,400 ms | bench "non-GL switches" |
| P-6 | Tap → next paint (Event Timing) | switches to rooms without WebGL | production, lab | p50 / p90 | ≤ 550 / ≤ 1,400 ms | p50 > 700 ms | bench "non-GL switches" |
| P-7 | Main-thread wait on the GPU | switches to rooms without WebGL (34 per run) | production, lab | sum per run, median of runs | ≤ 300 ms | any run > 1,000 ms | bench "GPU wait sum" |
| P-8 | Heading travel during an entrance | every switch | production, lab | max | ≤ 14 px | > 16 px | bench "heading travel"; `motionEngine.test.ts` (the heading block has no travel of its own) |
| P-9 | Boot | cold reload → Home ready | production, lab | median of runs | ≤ 2,500 ms, long tasks ≤ 1,000 ms | > 3,000 ms | bench "boot" |
| P-10 | Decorative loops during interaction | any tap, key, wheel, scroll or room change | any | — | paused during the interaction and for 1.6 s after | a listed loop runs during a hold | `ambientRest.test.ts` (controller and the CSS list) |
| P-11 | Main JS chunk | production build | — | — | ≤ 220 kB (gzip ≤ 72 kB) | > 225 kB | `npm run build` output |
| P-12 | Frame time | room switch, sheet open, list scroll | release build on a mid-range Android phone (60 Hz) | p95 | ≤ 16.7 ms | > 20 ms | JankStats / Perfetto — **not measured yet** |
| P-13 | Input to next frame | tap on a dock button | same phone | p95 | ≤ 100 ms | > 200 ms | Perfetto / Macrobenchmark — **not measured yet** |
| P-14 | GPU memory held by WebGL rooms | after visiting every room | same phone | max | ≤ 3 untrimmed drawing buffers besides the visible one | more | `glKeeper.test.ts` (MAX_PARKED); device check **not done** |

When a change misses a lab target, measure the reference build again interleaved before believing either number;
when it misses a device target, the lab cannot excuse it.

## Verification notes

The current lab results and their conditions are in the section for the latest round below. Earlier rounds measured
with other tools (`r24_perf`, `r25_style_trace`); their numbers are in the PR description and are not comparable with
this bench.

## R26 results (2026-12-26)

**Builds.** `r24` = `fb35ee71` (before Request 25), `a7` = `ea9577ec` (Request 25, the reference), `r26` = the Request 26
tree (commit 32). One `r26` run used a build of the same code with the previous version string.

**Conditions.** The lab profile above, `TRACE=all`, `CYCLES=2`, all four phases, 42 switches per run. Three runs per
build, interleaved on one machine with nothing else running: r26, a7, r24, a7, r24, r26, r24, r26, a7. All nine runs
finished with no errors. Times in ms; `n` counts switches over the three runs; GPU wait, round trips and contexts are
sums over the three runs. Headless Chromium 158 with SwiftShader: compare builds, not phones.

| Group | n | ready p50 / p90, a7 → r26 | tap p50 / p90, a7 → r26 | GPU wait (sum) | sync GPU round trips | contexts created / destroyed |
|---|---|---|---|---|---|---|
| First visits (all rooms) | 33 | 638 / 1,533 → 560 / 1,079 | 888 / 1,688 → 536 / 1,616 | 18,436 → 5,528 | 120 → 66 | 6/6 → 6/0 |
| Second visits (all rooms) | 33 | 477 / 953 → 347 / 969 | 712 / 2,136 → 368 / 1,552 | 47,980 → 14 | 120 → 0 | 6/6 → 0/0 |
| Light rooms, mount | 12 | 285 / 556 → 160 / 329 | 680 / 1,048 → 304 / 656 | 0 → 0 | 0 → 0 | 0 → 0 |
| Light rooms, reveal | 24 | 435 / 669 → 129 / 501 | 680 / 1,312 → 472 / 992 | 0 → 0 | 0 → 0 | 0 → 0 |
| Dock, cycle 1 | 12 | 604 / 779 → 467 / 1,078 | 608 / 2,360 → 296 / 552 | 31,650 → 24 | 114 → 0 | 6/0 → 0/0 |
| Dock, cycles 2+ | 12 | 388 / 697 → 419 / 821 | 128 / 1,408 → 464 / 1,624 | 20 → 31 | 0 → 0 | 0 → 0 |
| WebGL rooms, first build | 6 | 529 / 1,084 → 612 / 1,329 | 152 / 1,176 → 128 / 1,128 | 11,481 → 4,355 | 114 → 66 | 6/0 → 6/0 |
| WebGL rooms, remount after eviction | 12 | 630 / 869 → 577 / 1,500 | 648 / 2,128 → 528 / 1,552 | 75,155 → 19 | 228 → 0 | 12/0 → 0/0 |
| WebGL rooms, dock reveal | 6 | 345 / 697 → 460 / 564 | 120 / 656 → 464 / 1,520 | 7 → 20 | 0 → 0 | 0 → 0 |
| Rooms without WebGL (all phases) | 102 | 504 / 1,043 → 361 / 753 | 720 / 1,816 → 408 / 1,112 | 11,443 → 1,203 | 12 → 0 | 0/12 → 0/0 |

- Main thread during a WebGL remount after eviction: p50 5,847 → 680 ms, p90 11,933 → 953 ms. First build: p50 2,541 →
  1,631 ms; the round trips per build fall from 19 to 11.
- Per room, first visit, ready p50: Analytics 1,536 → 597, Settings 1,533 → 562, Tasks 484 → 541, Habits 1,007 → 1,160.
  Second visit to Tasks: main thread 11,933 → 663 ms.
- Heading travel, max over all switches: 30 → 14 px (r24: 10 px).
- Boot (cold reload → Home ready), median of three: 2,149 → 2,044 ms; long tasks 595 → 426 ms (r24: 2,350 ms and 396 ms).
- Main-thread GPU wait in switches to rooms without WebGL, per run: a7 3,663 / 4,304 / 3,476, r26 126 / 814 / 263, r24
  26,692 / 24,125 / 27,628.
- Against r24 (before Request 25), the same runs: rooms without WebGL ready p50 / p90 341 / 820 → 361 / 753, tap p50 776 →
  408; second visits ready p50 297 → 347, p90 1,628 → 969.

**Worse or not fixed (r26 against a7 unless named):**

- Dock reveals of kept-alive rooms (cycles 2+): tap p50 128 → 464 ms, ready p50 388 → 419 ms; WebGL dock reveals tap
  p50 120 → 464 ms, p90 656 → 1,520 ms. GPU-process busy time per switch rises with them (p50 1,230 → 2,126 ms); no
  synchronous round trip or context change is involved. A dock-only run without the room tours (`expA`) showed the two
  builds level, so this is queued software-GL work after the tours. The cause is not proven and the lab cannot say whether
  a phone GPU shows it.
- WebGL first build ready p50 529 → 612 ms and remount ready p90 869 → 1,500 ms, although main-thread time fell.
- Against r24: second-visit ready p50 297 → 347 ms, light mount ready p50 112 → 160 ms, heading travel max 10 → 14 px,
  boot long tasks 396 → 426 ms.
- An Activity reveal still re-styles about 1,800 elements.

**Tried and dropped:** trimming a spare scene's buffer as soon as it parks (8 synchronous round trips each time it is
taken back); a frame pacer that skipped WebGL draws while a fence was unsignalled (dock reveals got worse: one tap took
10.8 s). Neither is in the code.

**Budgets on r26:** P-1, P-2, P-3, P-4, P-5 (361 / 753), P-6 (408 / 1,112), P-7 (median 263; one run 814), P-8 (14 px),
P-9 (2,044 ms; long tasks 426 ms), P-10 and P-11 (217.67 kB, gzip 70.54 kB) met in the lab. P-12, P-13 and P-14 (device)
not measured.
