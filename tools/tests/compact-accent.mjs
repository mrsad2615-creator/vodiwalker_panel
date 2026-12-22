import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';

const html = readFileSync(new URL('../../dynova-preview.html', import.meta.url), 'utf8');
const start = html.indexOf('if(s.activityColorsEnabled&&us&&(Z.isLight?.12:.18)*(1-M)>.001)');
const end = html.indexOf('let sweepT=', start);
assert.ok(start >= 0 && end > start, 'compact accent exists in preview');
const paint = new Function('s', 'us', 'M', 'Z', 'gi', 'P', 'ei', '_', 'z', 'p',
  `let Yi = ''; ${html.slice(start, end)}; return Yi;`);
const render = (enabled, accent, morph, light = false) => paint(
  { activityColorsEnabled: enabled }, accent, morph, { isLight: light },
  0.375, 204, 0.75, 36, 18, (color, alpha) => `${color}:${alpha}`
);
assert.match(render(true, 'emerald', 0), /emerald:0\.18/);
assert.match(render(true, 'violet', 0.5), /violet:0\.09/);
assert.match(render(true, 'amber', 0, true), /amber:0\.12/);
assert.equal(render(false, 'emerald', 0), '');
assert.equal(render(true, null, 0), '');
assert.equal(render(true, 'emerald', 1), '');
assert.match(render(true, 'emerald', 0), /width="203.25" height="35.25"/);

const android = readFileSync(new URL('../../DYNOVA/dynova/overlay/src/main/kotlin/com/dynova/overlay/IslandMorphSurface.kt', import.meta.url), 'utf8');
assert.match(android, /0\.12f else 0\.18f\) \* \(1f - m\)/);
assert.match(android, /style\.activityColorsEnabled && compactAccent != null && compactAccentAlpha > 0\.001f/);
assert.ok(!html.includes('bootCapsuleSkin'), 'legacy skin does not replace activity contents');
console.log('Compact accent: 10 checks passed');
