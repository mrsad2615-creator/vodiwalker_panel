import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
const html = readFileSync(new URL('../../dynova-preview.html', import.meta.url), 'utf8');
const start = html.indexOf('let sweepT=(i-this.arrivalStart)/660;');
const end = html.indexOf('if(s.activityColorsEnabled&&M>.01)', start);
assert.ok(start >= 0 && end > start);
const profileStart = html.indexOf('function dynovaCompactArrivalFrame(');
const profileEnd = html.indexOf('var dynovaSweepSequence=', profileStart);
assert.ok(profileStart >= 0 && profileEnd > profileStart);
const profileSource = html.slice(profileStart, profileEnd);
const frame = new Function(`${profileSource};return dynovaCompactArrivalFrame;`)();
const run = new Function('s', 'us', 'l', 'i', 'M', 'window', 'P', 'gi', 'ei', 'p',
  `${profileSource};let Yi='';${html.slice(start, end)};return Yi;`);
const settings = { activityColorsEnabled: true, edgeGlowEnabled: true, batterySaverMode: false };
const paint = (time, config = {}) => run.call({ arrivalStart: 100, compactSweepId: 'sweep-test' },
  { ...settings, ...config.settings }, config.accent === undefined ? '#00ff88' : config.accent,
  config.activity === false ? null : {}, time, config.morph ?? 0,
  { matchMedia: () => ({ matches: !!config.reduced }) }, 204, .375, .75,
  (color, alpha) => `${color}:${alpha}`);
assert.match(paint(430), /url\(#sweep-test\)/);
assert.match(paint(430), /#00ff88:0\.3444/);
for (const type of ['Music','Call','Notification','Battery','Timer','Connectivity']) {
  assert.equal(frame(type, 0).alpha, 0);
  assert.ok(frame(type, 1).alpha < 1e-12);
  for (let t = 0; t <= 1; t += .01) {
    const v = frame(type, t);
    assert.ok(v.center >= .11999 && v.center <= .88001 && v.alpha >= 0 && v.alpha <= .421);
  }
}
assert.ok(frame('Call', .2).center < frame('Call', .8).center);
assert.ok(frame('Timer', .2).center > frame('Timer', .8).center);
assert.notEqual(frame('Music', .25).spread, frame('Notification', .25).spread);
assert.match(html, /se=!reduceMotion&&J>/);
assert.equal(paint(100), '');
assert.equal(paint(760), '');
assert.equal(paint(430, { reduced: true }), '');
assert.equal(paint(430, { settings: { batterySaverMode: true } }), '');
assert.equal(paint(430, { settings: { edgeGlowEnabled: false } }), '');
assert.equal(paint(430, { settings: { activityColorsEnabled: false } }), '');
assert.equal(paint(430, { accent: null }), '');
assert.equal(paint(430, { activity: false }), '');
assert.equal(paint(430, { morph: 1 }), '');
const android = readFileSync(new URL('../../DYNOVA/dynova/overlay/src/main/kotlin/com/dynova/overlay/DynovaIslandCapsule.kt', import.meta.url), 'utf8');
assert.match(android, /compactSweepEnabled = canAnimateAmbient && activityLightEnabled && settings\.activityColorsEnabled/);
console.log('Compact arrival sweep: 12 checks passed');
