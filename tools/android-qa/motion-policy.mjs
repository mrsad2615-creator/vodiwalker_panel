import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
const overlay = readFileSync(new URL('../../DYNOVA/dynova/overlay/src/main/kotlin/com/dynova/overlay/DynovaIslandCapsule.kt', import.meta.url), 'utf8');
const tokens = readFileSync(new URL('../../DYNOVA/dynova/designsystem/src/main/kotlin/com/dynova/designsystem/DynovaTokens.kt', import.meta.url), 'utf8');
assert.match(overlay, /val isReducedMotion = motion\.batterySaverActive \|\| motion\.animationsSuppressed/);
assert.match(overlay, /val canAnimateAmbient = screenInteractive && !isReducedMotion/);
assert.match(tokens, /allowAmbientAnimations: Boolean get\(\) = ambientEnabled && !batterySaverActive && !reducedMotion/);
console.log('Motion policy wiring: 3 source-level checks passed');
