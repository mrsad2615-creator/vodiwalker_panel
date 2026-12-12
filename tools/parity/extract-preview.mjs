#!/usr/bin/env node
/**
 * Extracts the STRUCTURE of every screen from dynova-preview.html.
 *
 * The preview is the design reference. Its source is a 3.3 MB single HTML file with a
 * minified module script; reading it by hand is unreliable and comparing screenshots is
 * not possible in this sandbox (no browser). This script runs the real preview bundle in
 * jsdom, navigates to each screen through the preview's own store, and records the
 * rendered tree: component tags, visible text, aria labels and depth, in document order.
 *
 * Output: tools/parity/reference/<SCREEN>.json  (checked in — it is the contract)
 *
 * Deliberately NOT a pixel comparison. It proves which sections, rows, labels and
 * controls exist and in what order. It cannot prove colour, spacing or motion.
 *
 * Usage: node tools/parity/extract-preview.mjs
 * Requires: npm i jsdom (dev-only, not a build dependency of the APK)
 */
import fs from 'node:fs'
import path from 'node:path'
import { fileURLToPath } from 'node:url'
import { JSDOM } from 'jsdom'

const here = path.dirname(fileURLToPath(import.meta.url))
const repo = path.resolve(here, '..', '..')
const previewPath = path.join(repo, 'dynova-preview.html')
const outDir = path.join(here, 'reference')

const SCREENS = [
  'DASHBOARD', 'APPEARANCE', 'MUSIC', 'NOTIFICATIONS', 'ACTIVITIES', 'SETTINGS',
  'CUSTOMIZATION', 'TITANIUM', 'LEGACY_ADDITIONS', 'PROFILES', 'PERMISSIONS', 'DIAGNOSTICS'
]

const html = fs.readFileSync(previewPath, 'utf8')
const dom = new JSDOM(html, { runScripts: 'outside-only', url: 'http://localhost/' })
const { window } = dom

// The preview expects a browser. These four shims are enough for it to render its DOM;
// no canvas rasterisation is needed for a structural dump.
window.requestAnimationFrame = () => 0
window.cancelAnimationFrame = () => {}
window.matchMedia = q => ({
  matches: false, media: q,
  addEventListener () {}, removeEventListener () {}, addListener () {}, removeListener () {}
})
window.ResizeObserver = class { observe () {} unobserve () {} disconnect () {} }

const script = window.document.querySelector('script[type="module"]').textContent
  .replace(/import\.meta\.url/g, '"http://localhost/"')
window.eval(script)

const store = window.eval('L')
const document = window.document

function collect (element, depth, out) {
  for (const child of element.children) {
    const component = child.getAttribute('data-comp')
    let text = ''
    for (const node of child.childNodes) if (node.nodeType === 3) text += node.textContent
    text = text.replace(/\s+/g, ' ').trim()
    const aria = child.getAttribute('aria-label')
    const role = child.getAttribute('role')
    if (component || text || aria) out.push({ depth, component, text, aria, role })
    collect(child, depth + 1, out)
  }
  return out
}

fs.mkdirSync(outDir, { recursive: true })
const summary = []
for (const screen of SCREENS) {
  store.dispatch({ type: 'NAVIGATE', screen })
  const page = document.querySelector('.dyn-page') ||
    document.querySelector('[data-comp=DynovaPageColumn]') || document.body
  const nodes = collect(page, 0, [])
  fs.writeFileSync(path.join(outDir, `${screen}.json`), JSON.stringify(nodes, null, 1) + '\n')
  summary.push([screen, nodes.length])
}
for (const [screen, count] of summary) console.log(`${screen.padEnd(18)} ${String(count).padStart(4)} nodes`)
console.log(`\nwrote ${summary.length} reference files to ${path.relative(repo, outDir)}`)
