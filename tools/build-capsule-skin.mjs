#!/usr/bin/env node
/* ==========================================================================================
   Inline the pure capsule engine into the runtime skin, and write the skin into the preview.

   The skin is a plain <script> in dynova-preview.html — it cannot import — so the five engine
   modules are concatenated here. The engine is written as ES modules for testability and as a
   single IIFE at runtime, from one source.

     node tools/build-capsule-skin.mjs           # write capsule/capsule-skin.js
     node tools/build-capsule-skin.mjs --preview # also replace the literal in dynova-preview.html
   ========================================================================================== */

import fs from 'node:fs';
import path from 'node:path';
import url from 'node:url';

const ROOT = path.resolve(path.dirname(url.fileURLToPath(import.meta.url)), '..');
const NEXT = path.join(ROOT, 'capsule', 'next');
const ENGINE_FILES = [
  // Order is load order: a module may only bind names from a module above it. optics.js must
  // come before layout.js, which imports it as a namespace — leaving it out of this list is
  // what silently shipped a build whose OPTICS.rimLight was undefined.
  'tokens.js', 'motion.js', 'geometry.js', 'content.js', 'depth.js',
  'instruments.js', 'optics.js', 'arbiter.js', 'bridge.js', 'chip.js', 'layout.js',
];

/** Turn an ES module into a block that declares its exports on one object. */
function inline(file) {
  const src = fs.readFileSync(path.join(NEXT, file), 'utf8');
  const names = [];
  const body = src
    // drop the import statements — everything is in one scope by now
    .replace(/^import\s[^;]*;$/gm, '')
    // export const X =  -> const X =      (and record X)
    .replace(/^export const ([A-Za-z_$][\w$]*)/gm, (_, n) => { names.push(n); return `const ${n}`; })
    // export function f (  -> function f (
    .replace(/^export function ([A-Za-z_$][\w$]*)/gm, (_, n) => { names.push(n); return `function ${n}`; })
    // export { a, b };  -> recorded, dropped
    .replace(/^export\s*\{([^}]*)\};?\s*$/gm, (_, list) => {
      list.split(',').map((s) => s.trim()).filter(Boolean).forEach((s) => {
        const name = s.split(/\s+as\s+/).pop().trim();
        if (name) names.push(name);
      });
      return '';
    })
    .replace(/^export\s+default\s+/gm, '');
  return { body: body.trim(), names };
}

const blocks = [];
const allNames = [];

/** The names a module imported from its siblings, so they can be re-bound from __engine. */
function declared_imports(file) {
  const src = fs.readFileSync(path.join(NEXT, file), 'utf8');
  const names = [];
  for (const m of src.matchAll(/^import\s*\{([^}]*)\}\s*from/gm)) {
    m[1].split(',').map((x) => x.trim()).filter(Boolean).forEach((x) => {
      names.push(x.split(/\s+as\s+/).pop().trim());
    });
  }
  return [...new Set(names)].join(', ');
}

/**
 * Namespace imports — `import * as X from './y.js'` — cannot be destructured because the
 * namespace is an object, not a binding. Each one becomes a frozen proxy over the shared
 * engine, restricted to the exports of the module it names, so `X.foo` resolves exactly as it
 * did under ESM and a typo throws instead of silently reading `undefined`.
 */
function namespace_imports(file) {
  const src = fs.readFileSync(path.join(NEXT, file), 'utf8');
  const out = [];
  for (const m of src.matchAll(/^import\s+\*\s+as\s+([A-Za-z_$][\w$]*)\s+from\s+'\.\/([\w.]+)'/gm)) {
    const [, alias, from] = m;
    const target = ENGINE_FILES.includes(from) ? from : null;
    const names = target ? inline(target).names : [];
    out.push({ alias, names });
  }
  return out;
}

/**
 * Each module gets its own scope so its private helpers (`esc`, `n`, `percent`) cannot collide
 * with another module's — the modules were written independently and each one is entitled to
 * its own short names. Only the exported bindings escape, into a shared object.
 */
const shared = [];
for (const f of ENGINE_FILES) {
  const { body, names } = inline(f);
  // A name is local to this module only if the module actually declares it. `layout.js`
  // re-exports `percent` from `content.js`, and a re-export has to come out of the shared
  // object rather than be referenced as a local binding that does not exist.
  const declared = (n) => new RegExp(`(?:^|\\n)\\s*(?:const|let|var|function)\\s+${n}\\b`).test(body);
  const locals = names.filter(declared);
  const reexports = names.filter((n) => !declared(n));
  const assign = [...locals, ...reexports.map((n) => `${n}: __engine.${n}`)];
  blocks.push(
    `/* ---- ${f} ${'-'.repeat(Math.max(0, 64 - f.length))} */\n`
    + `(function () {\n`
    // sibling bindings this module expects from the ESM imports it no longer has
    + `const { ${declared_imports(f)} } = __engine;\n`
    // namespace imports, as frozen views over the same shared engine
    + namespace_imports(f).map(({ alias, names }) =>
        `const ${alias} = Object.freeze({ ${names.map((x) => `${x}: __engine.${x}`).join(', ')} });\n`).join('')
    + `${body}\n\n`
    + `Object.assign(__engine, { ${assign.join(', ')} });\n`
    + `})();`
  );
  allNames.push(...names);
  shared.push({ f, names });
}

const unique = [...new Set(allNames)].sort();
const engine = `/* ==========================================================================================
   DYNOVA · capsule engine — pure, no DOM, no timers, no globals read.
   Generated by tools/build-capsule-skin.mjs from capsule/next/*.js — edit those, not this.

   The five modules share one flat object so that a module can call its siblings the way it
   did under ESM; each module body stays in its own function scope so private helpers stay
   private.
   ========================================================================================== */

(function (root) {
'use strict';

const __engine = {};

${blocks.join('\n\n')}

root.DYNOVA_CAPSULE_ENGINE = Object.freeze(__engine);
})(typeof window !== 'undefined' ? window : globalThis);
`;

const skinSrc = fs.readFileSync(path.join(ROOT, 'capsule', 'capsule-skin.next.js'), 'utf8');
if (!skinSrc.includes('/* @@ENGINE@@ */')) {
  console.error('capsule-skin.next.js is missing the @@ENGINE@@ placeholder');
  process.exit(1);
}
const out = skinSrc.replace('/* @@ENGINE@@ */', engine);

fs.writeFileSync(path.join(ROOT, 'capsule', 'capsule-skin.js'), out);
console.log(`capsule/capsule-skin.js  ${out.length.toLocaleString()} B  (${unique.length} engine exports)`);

if (process.argv.includes('--preview')) {
  const previewPath = path.join(ROOT, 'dynova-preview.html');
  const html = fs.readFileSync(previewPath, 'utf8');
  const marker = 'window.__DYNOVA_CAPSULE_SRC=';
  const at = html.indexOf(marker);
  if (at < 0) { console.error('preview literal not found'); process.exit(1); }
  const open = at + marker.length;
  if (html[open] !== '"') { console.error('preview literal is not a double-quoted string'); process.exit(1); }

  // walk the string to its closing quote, honouring backslash escapes
  let i = open + 1;
  while (i < html.length) {
    if (html[i] === '\\') { i += 2; continue; }
    if (html[i] === '"') break;
    i++;
  }
  const encoded = JSON.stringify(out).slice(1, -1);
  const next = html.slice(0, open + 1) + encoded + html.slice(i);
  fs.writeFileSync(previewPath, next);
  console.log(`dynova-preview.html      ${html.length.toLocaleString()} -> ${next.length.toLocaleString()} B`);
}
