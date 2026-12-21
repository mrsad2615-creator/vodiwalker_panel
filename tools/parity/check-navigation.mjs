#!/usr/bin/env node
/**
 * Navigation completeness.
 *
 * `DynovaScreen` is an enum and `DynovaAppRoot` renders it through a `when (target)` expression.
 * Kotlin does not require that `when` to be exhaustive for a statement, so adding an enum constant
 * silently produces a screen the user can never reach — the back handler and nav rail would route
 * to it and nothing would draw.
 *
 * This check parses the enum and asserts every constant has a `DynovaScreen.X ->` branch. It runs in
 * CI so a new screen without a screen body fails the build rather than shipping as a dead tab.
 */
import fs from 'node:fs';
import path from 'node:path';

const root = process.argv[2] ?? process.cwd();
const file = path.join(root, 'DYNOVA/dynova/presentation/src/main/kotlin/com/dynova/presentation/DynovaAppRoot.kt');

if (!fs.existsSync(file)) {
  console.error(`check-navigation: cannot read ${file}`);
  process.exit(1);
}
const src = fs.readFileSync(file, 'utf8');

const enumMatch = src.match(/enum class DynovaScreen[^{]*\{([\s\S]*?)\n\}/);
if (!enumMatch) {
  console.error('check-navigation: DynovaScreen enum not found');
  process.exit(1);
}
const screens = [...enumMatch[1].matchAll(/^\s*([A-Z][A-Z_0-9]*)/gm)].map(m => m[1]);

const whenIdx = src.indexOf('when (target)');
if (whenIdx < 0) {
  console.error('check-navigation: render `when (target)` not found');
  process.exit(1);
}
const whenBody = src.slice(whenIdx);

const unrouted = screens.filter(s => !whenBody.includes(`DynovaScreen.${s} ->`));

console.log(`check-navigation: ${screens.length} screens, ${screens.length - unrouted.length} routed`);
if (unrouted.length) {
  console.error(`UNROUTED (user can navigate to these and see nothing): ${unrouted.join(', ')}`);
  process.exit(1);
}
process.exit(0);
