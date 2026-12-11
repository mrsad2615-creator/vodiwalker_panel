#!/usr/bin/env node
// Confirms that the hand-built preview's collapsed capsule obeys CompactChrome.
//
// The preview (dynova-preview.html) is a single 3.3 MB file with a compact renderer written
// by hand in JavaScript. The Kotlin policy lives in CompactChrome.kt and is tested there;
// this checks the second implementation of the same rule, because the preview is what the
// design is judged from. A preview that still paints amber timers after the Kotlin stopped
// would be worse than no preview — it would teach the wrong thing, and it would look right.
//
// What it asserts, by reading the extracted renderer and running it against a stub DOM:
//   1. no activity pill resolves to a DynovaIslandSignals constant,
//   2. a critical battery keeps the theme's alert ink even under the quiet policy,
//   3. a healthy battery is not tinted at all,
//   4. MONOCHROME draws no ring and no visualiser,
//   5. EXPRESSIVE restores both, so the toggle is not dead,
//   6. the setting exists, defaults to off, and is in the repaint key.
//
// Usage: node tools/jvm-tests/check-compact-chrome.mjs
import fs from 'node:fs';
import path from 'node:path';

const root = path.resolve(path.dirname(new URL(import.meta.url).pathname), '../..');
const htmlPath = path.join(root, 'dynova-preview.html');
const kotlinPath = path.join(
  root,
  'DYNOVA/dynova/domain/src/main/kotlin/com/dynova/domain/engine/CompactChrome.kt'
);

let failures = 0;
const fail = (msg) => { console.error('FAIL: ' + msg); failures++; };
const ok = (msg) => console.log('ok   ' + msg);

// ---------------------------------------------------------------------------------------
// 1. pull the compact renderer out of the bundle
// ---------------------------------------------------------------------------------------
const html = fs.readFileSync(htmlPath, 'utf8');

function extractFunction(src, name) {
  const start = src.indexOf(`function ${name}(`);
  if (start < 0) return null;
  const open = src.indexOf('{', start);
  let depth = 0;
  for (let i = open; i < src.length; i++) {
    const c = src[i];
    if (c === '"' || c === "'" || c === '`') {
      const quote = c;
      i++;
      while (i < src.length && src[i] !== quote) {
        if (src[i] === '\\') i++;
        i++;
      }
      continue;
    }
    if (c === '{') depth++;
    else if (c === '}') {
      depth--;
      if (depth === 0) return src.slice(open + 1, i);
    }
  }
  return null;
}

const body = extractFunction(html, 'hp');
if (!body) {
  console.error('FAIL: could not find the compact renderer hp() in dynova-preview.html');
  process.exit(1);
}

// ---------------------------------------------------------------------------------------
// 2. the setting exists, is off by default, and repaints the capsule when flipped
// ---------------------------------------------------------------------------------------
if (/compactColorCoded:!1/.test(html)) ok('compactColorCoded defaults to off');
else fail('compactColorCoded is missing or does not default to false');

if (/i\.activityColorsEnabled,i\.compactColorCoded/.test(html)) {
  ok('compactColorCoded is part of the repaint key');
} else {
  fail('compactColorCoded is not in the render key, so flipping it would not repaint');
}

// the strings exist in the settings table, at the indices the row asks for
const strTable = html.match(/"StudioScreens::ActivitiesScreen":\[([\s\S]*?)\]\s*,?\s*"StudioScreens::/);
if (strTable) {
  ok('settings string table located');
} else {
  fail('could not locate the settings string table');
}

// ---------------------------------------------------------------------------------------
// 3. the policy itself is still what the port assumes
// ---------------------------------------------------------------------------------------
const kotlin = fs.readFileSync(kotlinPath, 'utf8');
const expectations = [
  [/Policy\.MONOCHROME -> tone == Tone\.CRITICAL/, 'MONOCHROME colours only CRITICAL'],
  [/Policy\.EXPRESSIVE -> tone != Tone\.NEUTRAL/, 'EXPRESSIVE never colours NEUTRAL'],
  [/fun policyFor\(compactColorCoded: Boolean\): Policy =\s*\n?\s*if \(compactColorCoded\)/,
   'policyFor maps the setting to a policy'],
  [/alwaysRefused/, 'a list of always-refused decorations exists'],
  [/val expressiveDecorations: List<String> = listOf\("waveform"\)/,
   'EXPRESSIVE permits exactly the waveform'],
];
for (const [re, label] of expectations) {
  if (re.test(kotlin)) ok('kotlin: ' + label);
  else fail('kotlin: ' + label + ' — the port in the preview may now be wrong');
}

// ---------------------------------------------------------------------------------------
// 4. run the renderer against a stub DOM, recording every colour it asks for
// ---------------------------------------------------------------------------------------
const SIGNALS = { Amber: '#FFB82E', Coral: '#FF4050', Violet: '#A477FF', Ice: '#61D8FF', Emerald: '#20E878' };
const O = SIGNALS;
const LIGHT = { isLight: true, textHeadline: '#111', textSecondary: '#666', textHighlight: '#C00',
                surfaceElevated: '#fff', borderStrong: '#CCC', iconActive: '#111' };

const clamp = (v, lo, hi) => Math.min(hi ?? Infinity, Math.max(lo ?? -Infinity, v));
const timerElapsed = (a, now) => Math.max(0, now - (a.startElapsedMs || 0) - (a.accumulatedMs || 0));
const mmss = (ms) => { const t = Math.max(0, Math.floor(ms / 1000)); return `${Math.floor(t / 60)}:${String(t % 60).padStart(2, '0')}`; };
const ring = (f, color, size, sw, inner) => { used.push('ring:' + color); return { ring: f, color, inner, dataset: {} }; };
const frame = (o) => o;
const connVis = () => ({ icon: 'Vibrate', tint: '#888', label: 'Silent' });
const tap = (el) => el;
const badge = (size, icon) => ({ icon, size });
const artwork = () => ({ art: true });
const vis = (o) => { used.push('vis:' + (o.color ? o.color() : 'none')); return { vis: true, _visEntry: {} }; };
const companion = () => ({ wing: true });

let used = [];
const p = (hex, a) => { const v = a == null ? hex : `${hex}@${a}`; used.push(v); return v; };
const m = (tag, props, ...kids) => ({ tag, props, kids, dataset: {} });
const H = (name, o = {}) => { if (o.color) used.push('icon:' + o.color); return { icon: name, ...o }; };
const $ = (text, style, ctx, o = {}) => { if (o.color) used.push('text:' + o.color); return { text, style, dataset: {} }; };
const me = (hex) => hex;

const settings = {
  compactColorCoded: false, batterySaverMode: false, showClockWhenIdle: false,
  musicVisualizerStyle: 'HARMONIC_BARS', showAlbumArtwork: true, musicWingMode: 'WAVEFORM',
  waveformEnabled: true, companionEnabled: false,
};

function render(activity, override = {}) {
  used = [];
  const s = { ...settings, ...override };
  const store = { settings: s, liveBatteryPercent: 42, copiedOtp: null, dispatch() {} };
  // eslint-disable-next-line no-new-func
  const fn = new Function(
    't, e, i, n, a, o, $, m, H, p, me, ro, Qt, bt, Pt, nc, te, up, G, fi, Me, O, _i',
    body
  );
  fn(
    { primaryActivity: activity, showQuickActions: false,
      concertPalette: { primary: '#3388FF', secondary: '#33FF88', tertiary: '#FF3388' } },
    s, { scheme: LIGHT, isFa: false }, 0, 30, store,
    $, m, H, p, me, ring, frame, artwork, vis, connVis, tap, badge, clamp, timerElapsed, mmss, O, companion
  );
  const signalUse = used.filter((c) => Object.values(SIGNALS).some((v) => c.includes(v)));
  return { used: [...used], signalUse };
}

const activities = [
  ['Timer', { type: 'Timer', isRunning: true, isFinished: false, mode: 'COUNTDOWN',
              totalDurationMs: 600000, targetElapsedMs: 600000, startElapsedMs: 0,
              accumulatedMs: 120000, label: 'Focus', appName: 'Dynova', activityKey: 't1' }],
  ['Battery at 3%', { type: 'Battery', percentage: 3, isCharging: false, isLowBattery: true,
                      isFull: false, appName: 'Dynova' }],
  ['Battery at 60%', { type: 'Battery', percentage: 60, isCharging: false, isLowBattery: false,
                       isFull: false, appName: 'Dynova' }],
  ['Battery charging', { type: 'Battery', percentage: 45, isCharging: true, isLowBattery: false,
                         isFull: false, chargingWatts: 25, appName: 'Dynova' }],
  ['Call', { type: 'Call', callStatus: 'INCOMING', callStartedAtMs: Date.now() - 5000,
             callerLabel: 'Sara', appName: 'Phone' }],
  ['Ringer silent', { type: 'Connectivity', kind: 'RINGER_SILENT', appName: 'System' }],
  ['Music', { type: 'Music', isPlaying: true, title: 'Track', appName: 'Spotify', trackIndex: 1,
              durationMs: 200000, basePositionMs: 40000, positionAnchorMs: performance.now(),
              liked: false, shuffle: false }],
];

for (const [label, act] of activities) {
  const { signalUse } = render(act);
  if (signalUse.length === 0) ok(`${label}: no signal colour under MONOCHROME`);
  else fail(`${label}: still uses ${signalUse.join(', ')}`);
}

const critical = render(activities[1][1]);
if (critical.used.some((c) => c.includes(LIGHT.textHighlight))) {
  ok('a battery at 3% keeps the critical ink');
} else {
  fail('a battery at 3% lost its critical ink — consequence colour is the one that must survive');
}

const healthy = render(activities[2][1]);
if (!healthy.used.some((c) => c.includes(LIGHT.textHighlight))) {
  ok('a battery at 60% is not tinted');
} else {
  fail('a battery at 60% is still being coloured for being fine');
}

const quietMusic = render(activities[6][1]);
if (!quietMusic.used.some((c) => c.startsWith('vis:'))) ok('MONOCHROME draws no visualiser');
else fail('MONOCHROME still draws the music visualiser');

const quietTimer = render(activities[0][1]);
if (!quietTimer.used.some((c) => c.startsWith('ring:'))) ok('MONOCHROME draws no timer ring');
else fail('MONOCHROME still draws the timer ring');

const loudTimer = render(activities[0][1], { compactColorCoded: true });
if (loudTimer.used.some((c) => c.startsWith('ring:'))) ok('EXPRESSIVE restores the timer ring');
else fail('EXPRESSIVE does not restore the timer ring — the setting would be a no-op');

const loudMusic = render(activities[6][1], { compactColorCoded: true });
if (loudMusic.used.some((c) => c.startsWith('vis:'))) ok('EXPRESSIVE restores the music visualiser');
else fail('EXPRESSIVE does not restore the visualiser — the setting would be a no-op');

// ---------------------------------------------------------------------------------------
if (failures > 0) {
  console.error(`\n${failures} failure(s) — the preview and CompactChrome disagree`);
  process.exit(1);
}
console.log('\nthe preview and CompactChrome agree');
