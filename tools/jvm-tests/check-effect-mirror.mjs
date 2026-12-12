#!/usr/bin/env node
// Confirms that capsule/lab/effects.html mirrors IslandEffects.kt.
//
// The lab is only worth having if it cannot drift: a preview that disagrees with the
// Kotlin is worse than no preview, because it teaches the wrong thing. This checks the
// function set and the shared constants, and that the script parses at all.
//
// Usage: node tools/jvm-tests/check-effect-mirror.mjs
import fs from 'node:fs';
import path from 'node:path';

const root = path.resolve(path.dirname(new URL(import.meta.url).pathname), '../..');
const htmlPath = path.join(root, 'capsule/lab/effects.html');
const kotlinPath = path.join(
  root,
  'DYNOVA/dynova/domain/src/main/kotlin/com/dynova/domain/engine/IslandEffects.kt'
);

const html = fs.readFileSync(htmlPath, 'utf8');
const kotlin = fs.readFileSync(kotlinPath, 'utf8');

const script = html.match(/<script>([\s\S]*?)<\/script>/);
if (!script) {
  console.error('FAIL: no <script> block in effects.html');
  process.exit(1);
}
const js = script[1];

let failures = 0;
const fail = (msg) => { console.error('FAIL: ' + msg); failures++; };

try {
  new Function(js);
} catch (e) {
  fail('the lab script does not parse: ' + e.message);
}

// Every effect the Kotlin exposes must exist in the mirror.
const functions = [
  'sweep', 'waveform', 'lightAngle', 'breathe', 'haze',
  'bloom', 'ripple', 'presence', 'isAllowed', 'phaseOf', 'hazeAmplitudeFor'
];
for (const fn of functions) {
  if (!js.includes('function ' + fn)) fail(`effect function "${fn}" is missing from the lab`);
  if (!kotlin.includes('fun ' + fn)) fail(`effect function "${fn}" is missing from the Kotlin`);
}

// The shared constants must agree exactly.
const constants = [
  ['SWEEP_PERIOD_MS', '5_600', '5600'],
  ['BREATHE_PERIOD_MS', '4_200', '4200'],
  ['BREATHE_PEAK_SCALE', '1.018', '1.018'],
  ['WAVE_CYCLE_MS', '200', '200'],
  ['HAZE_START_TENTHS', '400', '40.0'],
  ['HAZE_FULL_TENTHS', '520', '52.0']
];
for (const [name, kotlinValue, jsValue] of constants) {
  if (!kotlin.includes(name + ' = ' + kotlinValue)) fail(`${name} is not ${kotlinValue} in the Kotlin`);
  if (!js.includes(jsValue)) fail(`${name} is not ${jsValue} in the lab`);
}

if (failures === 0) {
  console.log(`OK: ${functions.length} effect functions and ${constants.length} constants agree`);
}
process.exit(failures === 0 ? 0 : 1);
