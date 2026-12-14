#!/usr/bin/env node
/**
 * Parity gate: compares the Android screens against the preview reference.
 *
 * INPUTS
 *   tools/parity/reference/<SCREEN>.json   structure extracted from dynova-preview.html
 *                                          (tools/parity/extract-preview.mjs)
 *   DYNOVA/dynova/presentation/...         the Compose screens
 *
 * WHAT IT CHECKS
 *   1. COVERAGE  — every visible label in the reference appears somewhere in the Kotlin
 *                  presentation sources (after normalising Persian ZWNJ and bidi marks).
 *                  A missing label means a row, section or control was never ported.
 *   2. DENSITY   — for the controls the preview counts (setting rows, toggles, sliders,
 *                  segmented controls, section headers), Android must provide at least
 *                  the reference count. Fewer means a section was dropped.
 *
 * Ceilings in tools/parity/baseline.json record what the port has actually reached. They
 * only move UP as gaps are closed; the gate fails if any screen gets worse than its recorded
 * ceiling, and `--update` refuses to write a number that fell unless the change is explicitly
 * declared as a measurement fix. That makes regressions visible instead of silent.
 *
 * The label matcher understands Kotlin string interpolation: a literal such as
 * `"پیش‌نمایش ${label(x)}"` matches the reference line "پیش‌نمایش موسیقی". Placeholders are
 * length-bounded and a literal that is nothing but placeholders is not used as a pattern, so
 * this cannot degrade into matching arbitrary text.
 *
 * WHAT IT DOES NOT PROVE
 *   Colour, spacing, typography, animation, or that a control is wired to real behaviour.
 *   "Label present" is not "feature complete". See docs/preview-android-parity-fa.md.
 *
 * The density requirement is min(recorded ceiling, preview count). A port that is richer than the
 * preview may converge onto it without tripping the gate, and every control above the preview is
 * listed so the divergence stays visible rather than being quietly normalised away.
 *
 * Usage:
 *   node tools/parity/check-parity.mjs            # check
 *   node tools/parity/check-parity.mjs --json     # machine-readable, for CI
 *   node tools/parity/check-parity.mjs --update   # rewrite ceilings from current state
 *   ... --update --accept-regression              # ... after a deliberate change to the
 *                                                 #     MEASUREMENT (not to the app)
 */
import fs from 'node:fs'
import path from 'node:path'
import { fileURLToPath } from 'node:url'

const here = path.dirname(fileURLToPath(import.meta.url))
const repo = path.resolve(here, '..', '..')
const referenceDir = path.join(here, 'reference')
const baselinePath = path.join(here, 'baseline.json')
// Two source roots. The preview shows island *surfaces* (the command hub, the expanded panel,
// the capsule) alongside the settings pages, and in the app those surfaces live in the overlay
// module while the pages live in presentation. Scanning only one of them reported "missing"
// for labels that are really rendered — a false negative that would hide true negatives too.
const sourceDirs = [
  path.join(repo, 'DYNOVA/dynova/presentation/src/main/kotlin/com/dynova/presentation'),
  path.join(repo, 'DYNOVA/dynova/overlay/src/main/kotlin/com/dynova/overlay')
]

const SCREENS = {
  // The dashboard's live identity hero and its Command Hub panel are overlay surfaces, listed
// here by the composables that draw them.
  DASHBOARD: ['SimpleHomeScreen', 'DynovaLiveIdentity', 'ExpandedQuickActionsContent'],
  SETTINGS: ['SimpleSettingsScreen'],
  APPEARANCE: ['AppearanceScreen'],
  MUSIC: ['MusicSettingsScreen'],
  NOTIFICATIONS: ['NotificationsSettingsScreen'],
  ACTIVITIES: ['ActivitiesScreen'],
  CUSTOMIZATION: ['CustomizationScreen'],
  TITANIUM: ['TitaniumSettingsScreen'],
  LEGACY_ADDITIONS: ['LegacyAdditionsScreen'],
  PROFILES: ['SavedProfilesScreen'],
  PERMISSIONS: ['PermissionsScreen'],
  DIAGNOSTICS: ['DiagnosticsScreen']
}

const wantJson = process.argv.includes('--json')
const update = process.argv.includes('--update')

const FA_DIGITS = '۰۱۲۳۴۵۶۷۸۹'

/**
 * Kotlin has two interpolation forms: `${expr}` and the bare `$name`. Both are placeholders in a
 * UI string, and treating the bare form as literal text made rows such as
 * `"$enabledCount / ${flags.size} فعال"` look absent from the source.
 */
const KOTLIN_PLACEHOLDER = /\$\{[^}]*\}|\$[A-Za-z_][A-Za-z0-9_]*/g

/**
 * Strips bidi isolates, zero-width joiners and quotes so Persian text compares, and maps
 * Persian digits to ASCII so "${'$'}{n} ثانیه" and "۶ ثانیه" describe the same label.
 */
function normalise (text) {
  return String(text)
    .replace(/[\u200b-\u200f\u2066-\u2069\u202a-\u202e]/g, '')
    .replace(/[\u2018\u2019\u2032]/g, "'")
    .replace(/\u00a0/g, ' ')
    .replace(/[۰-۹]/g, d => String(FA_DIGITS.indexOf(d)))
    .replace(/\s+/g, ' ')
    .trim()
}

/**
 * Kotlin sources interpolate runtime values into strings. Collapsing every "${...}" to the
 * digit 0 lets those templates match a reference label such as "نمایه‌ها (0/۱۲)".
 */
function flattenTemplates (text) {
  return text.replace(KOTLIN_PLACEHOLDER, '0')
}

/**
 * A reference label whose numbers come from runtime is matched with those numbers wildcarded,
 * so "۱۳/۱۵ بررسی موفق" also matches a template that renders a different pair of counts.
 */
function labelPattern (label) {
  const escaped = label.replace(/[.*+?^${}()|[\]\\]/g, '\\$&')
  return new RegExp(escaped.replace(/\d+/g, '\\d+'))
}

/**
 * Regexes built from the Kotlin *string literals*, with each `${...}` interpolation turned into
 * a wildcard.
 *
 * Why: a screen that composes a sentence — "پیش‌نمایش ${label(selectedVisual)}" — is the same row
 * the preview shows as "پیش‌نمایش موسیقی", but the interpolated text never appears literally.
 * Matching against the whole file with interpolation collapsed to "0" cannot bridge that gap;
 * matching each literal with an explicit wildcard can. Placeholders are limited in length so a
 * wildcard cannot swallow an entire paragraph and match anything.
 */
function literalPatterns (sourceFiles) {
  const patterns = []
  for (const [, text] of sourceFiles) {
    for (const body of kotlinStringLiterals(text)) {
      const pattern = literalPattern(body)
      if (pattern) patterns.push(pattern)
    }
  }
  return patterns
}

/**
 * Turns one Kotlin string literal into a regex that matches the text it can render.
 *
 * A placeholder is not just "some value": `"${if (isFa) "مرحله" else "steps"}"` renders one of
 * those two words, and `"${done} / ${steps.size} مرحله"` is the row the preview shows as
 * "6 / 6 مرحله". So each `${expr}` becomes an alternation of the literals nested inside it plus a
 * catch-all, and the fixed text around the placeholders is kept verbatim.
 *
 * A literal whose fixed text is too short to be distinctive returns null: otherwise
 * `"${a}${b}"` would match every short string and inflate coverage.
 */
function literalPattern (body) {
  const parts = []
  let fixed = ''
  let i = 0
  while (i < body.length) {
    if (body[i] === '$' && body[i + 1] === '{') {
      let depth = 0
      let k = i + 1
      for (; k < body.length; k++) {
        if (body[k] === '{') depth++
        else if (body[k] === '}') { depth--; if (depth === 0) break }
      }
      const expr = body.slice(i + 2, k)
      const nested = kotlinStringLiterals(expr).map(normalise).filter(Boolean)
      parts.push({ text: fixed, flexible: false }); fixed = ''
      parts.push({ text: nested, flexible: true })
      i = k + 1
      continue
    }
    fixed += body[i]
    i++
  }
  parts.push({ text: fixed, flexible: false })

  // Distinctiveness is measured on letters only: "تایمر ${n} دقیقه" is a real row even though its
  // fixed text is short, whereas "${a}/${b}" has no letters at all and would match anything.
  const anchor = parts
    .map(part => (Array.isArray(part.text) ? part.text.join('') : part.text))
    .join('')
  if ((anchor.match(/[\p{L}\p{N}]/gu) || []).length < 3) return null

  let pattern = ''
  for (let index = 0; index < parts.length; index++) {
    const part = parts[index]
    if (!part.flexible) {
      pattern += escapeRegex(normalise(part.text))
      continue
    }
    const options = part.text.map(escapeRegex)
    pattern += options.length ? `(?:${options.join('|')}|.{0,24})` : '.{0,24}'
  }
  // Leading/trailing wildcards are only allowed where the literal itself starts or ends with one,
  // otherwise the match must cover the whole label.
  const startsOpen = body.trimStart().startsWith('${')
  const endsOpen = body.trimEnd().endsWith('}')
  return new RegExp((startsOpen ? '' : '^') + pattern + (endsOpen ? '' : '$'))
}

function escapeRegex (text) {
  return text.replace(/[.*+?^${}()|[\]\\]/g, '\\$&')
}

/**
 * Every Kotlin string literal in `source`, with the expression inside `${...}` skipped when
 * looking for the closing quote.
 *
 * A plain `/"..."()` scanner fails on `"${if (isFa) "مرحله" else "steps"}"` because it stops at
 * the quote that belongs to the nested literal. Walking the `${` .. matching `}` range first
 * keeps the whole template in one piece.
 */
function kotlinStringLiterals (source) {
  const out = []
  for (let i = 0; i < source.length; i++) {
    if (source[i] !== '"') continue
    // Skip a triple-quoted string as a unit; its interior is not a UI label we can match.
    if (source.startsWith('"""', i)) {
      const end = source.indexOf('"""', i + 3)
      i = end < 0 ? source.length : end + 2
      continue
    }
    let body = ''
    let j = i + 1
    for (; j < source.length; j++) {
      const ch = source[j]
      if (ch === '\\') { body += ch + (source[j + 1] ?? ''); j++; continue }
      if (ch === '"') break
      if (ch === '$' && source[j + 1] === '{') {
        let depth = 0
        let k = j + 1
        for (; k < source.length; k++) {
          if (source[k] === '{') depth++
          else if (source[k] === '}') { depth--; if (depth === 0) break }
        }
        body += source.slice(j, k + 1)
        j = k
        continue
      }
      body += ch
    }
    out.push(body)
    i = j
  }
  return out
}

/**
 * Labels that carry values only the running app can produce (measured dp, demo track titles,
 * live counts rendered as prose). They cannot be matched against source text at all, so they
 * are excluded from the coverage score and listed separately. Each entry is a claim that the
 * number has a real source in the app; it is not a claim that the row exists.
 */
const DYNAMIC_LABEL_PATTERNS = [
  /^[\d.,]+\s*(dp|px|ms|s|%|items?|BPM)?$/i,   // bare measurements: "204 dp", "112 BPM", "94%"
  /^[\d.,]+\s*[×x]\s*[\d.,]+\s*dp/i,        // "199×44dp"
  /^[●○\s]*OK$/i,                              // preview-only health glyph legend
  /^[●○—\s]+$/,                                // the same legend's empty variant
  /^—$/,
  /^#[0-9A-F]{6}/i,                             // "#000000 · 1.00 α"
  /^A A B A$/,                                  // demo section map of the sample track
  /^DYNOVA · \d+$/                              // demo artwork badge
]

function readSources () {
  const map = new Map()
  let joined = ''
  for (const dir of sourceDirs) {
    for (const file of fs.readdirSync(dir).filter(f => f.endsWith('.kt'))) {
      const text = fs.readFileSync(path.join(dir, file), 'utf8')
      map.set(file, text)
      joined += '\n' + text
    }
  }
  return {
    map,
    interpolated: normalise(flattenTemplates(joined)),
    literal: normalise(joined),
    literalPatterns: literalPatterns(map)
  }
}

/** Body text of a top-level composable, so counts are not polluted by its siblings. */
function functionBody (source, name) {
  const start = source.search(new RegExp(`fun\\s+${name}\\s*\\(`))
  if (start < 0) return ''
  let i = source.indexOf('(', start)
  let depth = 0
  for (; i < source.length; i++) {
    if (source[i] === '(') depth++
    else if (source[i] === ')') { depth--; if (depth === 0) { i++; break } }
  }
  const open = source.indexOf('{', i)
  if (open < 0) return ''
  depth = 0
  for (let j = open; j < source.length; j++) {
    if (source[j] === '{') depth++
    else if (source[j] === '}') { depth--; if (depth === 0) return source.slice(open, j + 1) }
  }
  return source.slice(open)
}

const CONTROLS = ['DynovaSettingRow', 'DynovaToggle', 'DynovaSlider', 'DynovaSegmentedControl', 'DynovaSectionHeader']

/**
 * Sections the product owner has explicitly put OUT of scope.
 *
 * These are not "not done yet" — they are "decided not to build". TrackScore analyses the local
 * PCM to derive BPM, beat phase, meter, quantisation and latency trim; that is a signal-processing
 * product on its own. The instruction was to keep simple transport controls (previous, next,
 * volume) plus the dancing companion, so the analysis sections stay unimplemented on purpose.
 *
 * Every label here is excluded from the coverage score and listed separately, so the numbers do
 * not drift when the preview changes and nobody mistakes deliberate scope for unfinished work.
 * Removing an entry here is how the decision gets reopened.
 */
const OUT_OF_SCOPE = {
  MUSIC: [
    'تحلیل کورِ BPM، فاز ضرب، میزان‌آغازین، گام و ساختار فقط روی PCM محلی و در Worker انجام می‌شود؛ بدون شبکه و بدون هاردکد متادیتا.',
    'فعال‌سازی TrackScore',
    'وقتی خاموش است، آرایش و BPM متادیتا بدون تغییر استفاده می‌شود',
    'تحلیل خودکار تراک‌های محلی',
    'رندر بی‌صدا با همان گراف زندهٔ synth در OfflineAudioContext ← Worker',
    'در حالت LOCKED روی میزان و در GUIDED طبق کوانتیز انتخابی',
    'کوانتیز اسکراب و نقاط A–B',
    'میزان',
    'جبران تأخیر خروجی (±۱۵۰ms)',
    'تپ روی ضرب',
    'تأخیر مسیر',
    'صفر',
    'اعمال خودکار تپ پایدار (R ≥ ۰٫۷۲)',
    'تحلیل دوباره',
    'خروجی JSON',
    'ورود سایدکار',
    'پاک‌سازی کش',
    'LRU 0/6 · worker idle · offlineAudio no · coalesced 0 · render 0ms · DSP 0ms · network 0',
    'میان‌برهای پنل باز موسیقی: D دراپ (Shift قبلی) · A/B نقاط لوپ · L فعال/موقتی (Shift حذف) · Q کوانتیز · T تپ تأخیر · [ ] گام ۲ms',
    'METADATA · Midnight Horizon',
    'بدون شبکه: متادیتا/PCM محلی/سایدکار؛ تحلیل سنگین فقط در Worker',
    '— BPM',
    'AABA'
  ]
}

/** Reference labels that are declared out of scope for a screen. */
function outOfScope (screen) {
  return new Set((OUT_OF_SCOPE[screen] ?? []).map(normalise))
}


/**
 * Appends the body of every composable called from `body` that is defined outside it.
 *
 * The scan is deliberately shallow about *what* it follows: only identifiers called as
 * `Name(` that have a top-level `fun Name(` definition somewhere in the presentation sources.
 * A visited set stops recursion, and each helper body is appended at most once, so a helper
 * called twice (with different arguments) still contributes its controls once per call site
 * only via countRendered's own wrapper logic — here it contributes once, which is the
 * conservative reading of "this screen renders these controls".
 */
function expandHelperBodies (body, rawMap) {
  const visited = new Set()
  let out = body
  let changed = true
  while (changed) {
    changed = false
    const names = new Set()
    for (const m of out.matchAll(/(?<![\w.])([A-Z][A-Za-z0-9_]*)\s*\(/g)) names.add(m[1])
    for (const name of names) {
      if (visited.has(name)) continue
      visited.add(name)
      let found = null
      for (const [, text] of rawMap) {
        if (text.includes(`fun ${name}(`)) { found = functionBody(text, name); break }
      }
      if (found && !out.includes(found)) { out += '\n' + found; changed = true }
    }
  }
  return out
}

function analyseScreen (screen, sources) {
  const nodes = JSON.parse(fs.readFileSync(path.join(referenceDir, `${screen}.json`), 'utf8'))
  const counts = {}
  for (const name of CONTROLS) counts[name] = 0
  for (const node of nodes) if (node.component && node.component in counts) counts[node.component]++

  const labels = []
  const dynamic = []
  for (const node of nodes) {
    const text = normalise(node.text)
    if (text.length <= 2) continue
    if (DYNAMIC_LABEL_PATTERNS.some(pattern => pattern.test(text))) { dynamic.push(text); continue }
    labels.push(text)
  }
  const unique = [...new Set(labels)]
  // Two haystacks. `joined` has Kotlin interpolation collapsed to the digit 0, which lets a
  // template such as "پیش‌نمایش ${label(...)}" match the reference line "پیش‌نمایش موسیقی" --
  // without this a dynamically composed sentence looked absent. `literal` is the plain text,
  // used for labels that are genuinely fixed.
  const excluded = outOfScope(screen)
  const inScope = unique.filter(label => !excluded.has(label))
  const missing = inScope.filter(label =>
    !sources.literal.includes(label) &&
    !sources.literalPatterns.some(p => p.test(label)))

  // A screen body delegates whole sections to helper composables (MusicAudioMaster,
  // TrackScoreSettingsSection, DistillSettingsSection, …) that live in other files. Counting only
  // the root body missed every control those helpers render, which under-reported the port and
  // made real additions invisible. Follow one level of helper calls (recursively, with a visited
  // set) so a control rendered by a called composable is counted exactly once.
  let bodies = SCREENS[screen].map(name => sourceBodyLookup(sources.rawMap, name)).join('\n')
  bodies = expandHelperBodies(bodies, sources.rawMap)
  const android = {}
  for (const name of CONTROLS) android[name] = countRendered(bodies, name)

  return {
    screen,
    labels: inScope.length,
    declaredOutOfScope: unique.length - inScope.length,
    dynamic: [...new Set(dynamic)].length,
    matched: inScope.length - missing.length,
    missing: missing.slice(0, 40),
    missingCount: missing.length,
    reference: counts,
    android
  }
}

/**
 * Counts how many times a component is RENDERED by one screen body.
 *
 * Screens often declare a local wrapper — `@Composable fun toggle(...) { DynovaSettingRow(...) }`
 * — and call it eight times. Counting only the literal component name would report one row
 * where eight exist, which is a false negative that would hide a real gap. So each local
 * composable that contains the component is counted by its own call sites instead, and the
 * wrapper's direct definition is not counted twice.
 */
function countRendered (body, component) {
  // A control written once inside a loop over a literal range renders once per iteration:
  // `(0..1).forEach { DynovaSegmentedControl(...) }` is two segmented controls on screen. Counting
  // the call site alone under-reports, which produced a false "regression" when a screen moved
  // from two hand-written rows to one loop.
  const rangeBlocks = []
  const rangeLoop = /(?:\((\d+)\s*\.\.\s*(\d+)\)|\((\d+)\s+until\s+(\d+)\)|for\s*\(\s*\w+\s+in\s+(\d+)\s*\.\.\s*(\d+)\s*\))/g
  let rangeMatch
  while ((rangeMatch = rangeLoop.exec(body))) {
    const from = Number(rangeMatch[1] ?? rangeMatch[3] ?? rangeMatch[5])
    const to = Number(rangeMatch[2] ?? rangeMatch[4] ?? rangeMatch[6])
    const iterations = Math.abs(to - from) + 1
    if (iterations < 2 || iterations > 24) continue
    const open = body.indexOf('{', rangeMatch.index)
    if (open < 0) continue
    let depth = 0
    let end = open
    for (; end < body.length; end++) {
      if (body[end] === '{') depth++
      else if (body[end] === '}') { depth--; if (depth === 0) break }
    }
    rangeBlocks.push({ start: rangeMatch.index, end: end + 1, iterations,
      inner: body.slice(open, end) })
  }
  // Count the loop bodies separately, then blank them so the outer pass does not see them again.
  let loopTotal = 0
  let masked = body
  for (const block of rangeBlocks.sort((a, b) => b.start - a.start)) {
    loopTotal += countPlain(block.inner, component) * block.iterations
    masked = masked.slice(0, block.start) + ' '.repeat(block.end - block.start) + masked.slice(block.end)
  }
  return loopTotal + countPlain(masked, component)
}

/** The original single-pass counter, with no loop awareness. */
function countPlain (body, component) {
  let total = 0
  let rest = body
  const wrapper = /@Composable\s+fun\s+(\w+)\s*\(/g
  let match
  const wrappers = []
  while ((match = wrapper.exec(body))) {
    const name = match[1]
    const start = match.index
    const open = body.indexOf('{', body.indexOf(')', match.index))
    if (open < 0) continue
    let depth = 0
    let end = open
    for (; end < body.length; end++) {
      if (body[end] === '{') depth++
      else if (body[end] === '}') { depth--; if (depth === 0) break }
    }
    const inner = body.slice(open, end)
    if (inner.includes(component) && !name.startsWith('Anon')) {
      const calls = (body.match(new RegExp(`(?<![\\w.])${name}\\s*\\(`, 'g')) || []).length - 1
      if (calls > 0) { wrappers.push({ name, calls, start, end: end + 1 }); total += calls }
    }
  }
  // Remove wrapper definitions, then count direct uses of the component itself.
  for (const w of wrappers.sort((a, b) => b.start - a.start)) {
    rest = rest.slice(0, w.start) + rest.slice(w.end)
  }
  total += rest.split(component).length - 1
  return total
}

function sourceBodyLookup (map, name) {
  for (const [, text] of map) {
    if (text.includes(`fun ${name}(`)) return functionBody(text, name)
  }
  return ''
}

const raw = readSources()
const sources = {
  interpolated: raw.interpolated,
  literal: raw.literal,
  literalPatterns: raw.literalPatterns,
  rawMap: raw.map
}
const results = Object.keys(SCREENS).map(screen => analyseScreen(screen, sources))

// ---- ceiling comparison -----------------------------------------------------------------
const baseline = fs.existsSync(baselinePath)
  ? JSON.parse(fs.readFileSync(baselinePath, 'utf8'))
  : { screens: {} }

const failures = []
const aboveReference = []
for (const r of results) {
  const ceiling = baseline.screens[r.screen]
  if (!ceiling) continue
  const seen = lens(r)
  if (seen.labelsMatched < ceiling.labelsMatched) {
    failures.push(`${r.screen}: label coverage fell from ${ceiling.labelsMatched} to ${seen.labelsMatched}`)
  }
  for (const name of CONTROLS) {
    // The requirement is the *preview's* count, capped by the best the port has reached. Using the
    // recorded ceiling alone would call it a regression when Android converges downward onto the
    // preview — which is exactly what unifying four split toggles into the preview's one does.
    // Anything above the reference is reported so a deliberately richer Android control stays
    // visible instead of being silently trimmed later.
    const required = Math.min(ceiling.controls[name] ?? 0, r.reference[name] ?? 0)
    if (seen.controls[name] < required) {
      failures.push(`${r.screen}: ${name} count fell to ${seen.controls[name]}, below the ${required} the preview needs`)
    }
    if (seen.controls[name] > (r.reference[name] ?? 0)) {
      aboveReference.push(`${r.screen}: ${name} ${seen.controls[name]} > preview ${r.reference[name]}`)
    }
  }
}

function lens (r) {
  return { labelsMatched: r.matched, controls: r.android }
}

// `--update` rewrites the ceilings from the current state, and that is exactly when a regression
// is easiest to hide: a number that fell would simply become the new floor. So a regression is
// reported but refuses to write until it is acknowledged with --accept-regression, which is for
// deliberate corrections to the *measurement itself*, not for real losses of functionality.
if (update) {
  if (failures.length && !process.argv.includes('--accept-regression')) {
    console.log('\nrefusing to update: the numbers fell below the recorded ceilings.')
    for (const f of failures) console.log(`  ${f}`)
    console.log('\nIf the measurement changed (not the app), re-run with --accept-regression.')
    process.exit(1)
  }
  for (const r of results) baseline.screens[r.screen] = lens(r)
  fs.writeFileSync(baselinePath, JSON.stringify(baseline, null, 1) + '\n')
  console.log(`baseline updated: ${results.length} screens`)
}

if (wantJson) {
  console.log(JSON.stringify({ results, failures }, null, 1))
} else {
  console.log('screen              labels   controls (android / reference)')
  for (const r of results) {
    const parts = CONTROLS.map(n => `${n.replace('Dynova', '')} ${r.android[n]}/${r.reference[n]}`)
    console.log(
      `${r.screen.padEnd(18)} ${String(r.matched).padStart(3)}/${String(r.labels).padEnd(3)}  ${parts.join(' · ')}`
    )
  }
  const totalMissing = results.reduce((sum, r) => sum + r.missingCount, 0)
  console.log(`\nlabels missing across all screens: ${totalMissing}`)
  for (const r of results) {
    if (r.missing.length) console.log(`  ${r.screen}: ${r.missing.slice(0, 6).map(m => JSON.stringify(m)).join(', ')}`)
  }
  if (aboveReference.length) {
    console.log('\ncontrols beyond the preview (deliberate, kept visible):')
    for (const f of aboveReference) console.log(`  ${f}`)
  }
  if (failures.length) {
    console.log('\nPARITY REGRESSIONS:')
    for (const f of failures) console.log(`  ${f}`)
  }
}

if (failures.length) process.exit(1)

// ---- named gaps ---------------------------------------------------------------------------
// Every unmatched label is printed, grouped by screen, so the document can state exactly what
// is still missing instead of a vague percentage. Warnings only: they do not fail the run,
// because "label missing" and "feature missing" are different claims.
if (!wantJson) {
  const gapPath = path.join(here, 'gaps.md')
  const lines = ['# Unmatched preview labels', '',
    'Generated by `tools/parity/check-parity.mjs`. A row here means the preview shows this text',
    'and no Kotlin presentation source contains it. It does not by itself mean the feature is',
    'absent: the number may be runtime-only, or the row may be worded differently. Each entry',
    'has to be resolved by reading the screen.', '']
  for (const r of results) {
    if (!r.missing.length) continue
    lines.push(`## ${r.screen} (${r.missingCount})`, '')
    for (const m of r.missing) lines.push(`- ${m}`)
    lines.push('')
  }
  fs.writeFileSync(gapPath, lines.join('\n'))
}
