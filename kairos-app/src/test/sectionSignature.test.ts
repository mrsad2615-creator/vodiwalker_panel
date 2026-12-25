import { readFileSync, readdirSync } from 'node:fs';
import { join } from 'node:path';
import { describe, expect, it } from 'vitest';
import { SECTION_IDENTITIES } from '@/lib/sections';
import {
  SIGNATURE_DEEP,
  SIGNATURE_HUES,
  SIGNATURE_INK,
  SIGNATURE_TONE,
  hueDistance,
  signatureHex,
} from '@/lib/sectionSignature';
import { contrastRatio } from '@/lib/theme';

/**
 * The hybrid palette: one interactive accent everywhere, plus one decorative
 * signature hue per room. These tests keep the twelve hues one family, keep the
 * CSS twin in sync with the TypeScript table, and keep signatures out of
 * controls (fill, border, text and focus rings stay on the user's accent).
 */

const STYLES = join(process.cwd(), 'src/styles');
const read = (file: string) => readFileSync(join(STYLES, file), 'utf8').replace(/\/\*[\s\S]*?\*\//g, '');
const SIGNATURE_CSS = read('signature.css');
const CANVAS = '#0A0A0C';
const ROOMS = Object.keys(SECTION_IDENTITIES) as Array<keyof typeof SECTION_IDENTITIES>;

describe('section signature hues', () => {
  it('gives each of the twelve rooms its own hue, at least 20° from every other', () => {
    expect(Object.keys(SIGNATURE_HUES).sort()).toEqual([...ROOMS].sort());
    const hues = Object.values(SIGNATURE_HUES);
    expect(new Set(hues).size).toBe(12);
    for (let i = 0; i < hues.length; i += 1) {
      for (let j = i + 1; j < hues.length; j += 1) expect(hueDistance(hues[i], hues[j])).toBeGreaterThanOrEqual(20);
    }
  });

  it('keeps one family: every room shares the same OKLCH lightness and chroma', () => {
    expect(SIGNATURE_CSS).toContain(`--sig: oklch(${SIGNATURE_TONE.l} ${SIGNATURE_TONE.c} var(--sig-h));`);
    expect(SIGNATURE_CSS).toContain(`--sig-ink: oklch(${SIGNATURE_INK.l} ${SIGNATURE_INK.c} var(--sig-h));`);
    expect(SIGNATURE_CSS).toContain(`--sig-deep: oklch(${SIGNATURE_DEEP.l} ${SIGNATURE_DEEP.c} var(--sig-h));`);
  });

  it('mirrors the TypeScript table in signature.css', () => {
    const css = Object.fromEntries(
      [...SIGNATURE_CSS.matchAll(/\[data-sig='([a-z]+)'\]\s*\{\s*--sig-h:\s*(\d+);\s*\}/g)].map((match) => [match[1], Number(match[2])])
    );
    expect(css).toEqual(SIGNATURE_HUES);
  });

  /**
   * R25: the hue changed on <html> with every room switch, and :root
   * transitioned it — every element of the page was re-styled on every frame
   * of every switch. The hue is scoped to the room frames and to the few shell
   * surfaces that follow the active room; the root keeps a static default.
   */
  it('never keys the signature on the root, and animates it only on the shell surfaces', () => {
    const all = readdirSync(STYLES).filter((file) => file.endsWith('.css')).map(read).join('\n');
    // <html data-section> is a marker only: no rule may key on it.
    expect(all).not.toMatch(/\[data-section[\]=~|^$*]/);
    for (const { selector, body } of rules(all)) {
      if (!/transition[^;]*--sig/.test(body)) continue;
      expect(selector, selector).not.toMatch(/^:root\s*$/);
      expect(selector, selector).toMatch(/\[data-sig\]/);
    }
    // Every scope recomputes its own colours from its own hue (registered colours compute where declared).
    expect(SIGNATURE_CSS).toMatch(/:root,\s*\[data-sig\]\s*\{[^}]*--sig:/);
  });

  it('keeps the signature ink (the only signature text: eyebrows) far above AA on the canvas', () => {
    for (const room of ROOMS) {
      expect(contrastRatio(signatureHex(room, 'ink'), CANVAS)).toBeGreaterThanOrEqual(7);
      expect(contrastRatio(signatureHex(room, 'tone'), CANVAS)).toBeGreaterThanOrEqual(4.5);
    }
  });
});

/* ---------------------------------------------------------------------------
   Decoration only
   --------------------------------------------------------------------------- */

/** Innermost `selector { body }` rules (at-rule wrappers are transparent here). */
function rules(css: string): Array<{ selector: string; body: string }> {
  return [...css.matchAll(/([^{}]+)\{([^{}]*)\}/g)].map((match) => ({ selector: match[1].trim(), body: match[2] }));
}

const CONTROL = /(^|[^\w-])(button|input|select|textarea|summary)(?![\w-])|\.(btn-[\w-]+|flagship-icon-btn[\w-]*|flagship-btn[\w-]*|kairos-nav-item|shell-sheet-tile|tasks-hero__add|motivation-filter|segmented)(?![\w-])|:focus(-visible)?\b|\[aria-(pressed|current|checked|selected)/;

/** A selector paints a control when its last compound targets one (not a pseudo-element or a child part). */
function paintsControl(selector: string): boolean {
  return selector.split(',').some((part) => {
    const compounds = part.trim().split(/\s*[\s>+~]\s*/).filter(Boolean);
    const last = compounds[compounds.length - 1] ?? '';
    return CONTROL.test(last) && !last.includes('::');
  });
}

/** Rules that colour a control with a signature token. */
function signatureOnControls(css: string): string[] {
  return rules(css)
    .filter((rule) => paintsControl(rule.selector) && /var\(--(sig|tile-sig)\b/.test(rule.body))
    .map((rule) => rule.selector);
}

describe('signatures stay decorative', () => {
  it('the guard itself catches a planted violation and passes legitimate art', () => {
    expect(signatureOnControls('.flagship-btn { color: var(--sig); }')).toEqual(['.flagship-btn']);
    expect(signatureOnControls('.room button:focus-visible { outline: 2px solid var(--sig-ink); }')).toHaveLength(1);
    expect(signatureOnControls('.shell-sheet-tile { border-color: var(--tile-sig); }')).toHaveLength(1);
    expect(signatureOnControls('.shell-sheet-tile::before { background: var(--tile-sig); }')).toEqual([]);
    expect(signatureOnControls('.shell-sheet-tile__icon { color: var(--tile-sig); }')).toEqual([]);
    expect(signatureOnControls('.flagship-hero::after { background: var(--sig); }')).toEqual([]);
  });

  it('no stylesheet paints a control (fill, border, text or focus ring) with a signature token', () => {
    const offenders = readdirSync(STYLES)
      .filter((file) => file.endsWith('.css'))
      .flatMap((file) => signatureOnControls(read(file)).map((selector) => `${file}: ${selector}`));
    expect(offenders).toEqual([]);
  });

  it('re-points the accent tokens to the signature only inside decorative scenes', () => {
    const repointing = readdirSync(STYLES)
      .filter((file) => file.endsWith('.css'))
      .flatMap((file) => rules(read(file))
        .filter((rule) => /(^|[;\s])--accent[\w-]*\s*:[^;]*var\(--sig/.test(rule.body))
        .map((rule) => `${file}: ${rule.selector}`));
    expect(repointing).toEqual(['signature.css: .room-scene']);
  });

  it('never uses a signature for a focus outline', () => {
    for (const file of readdirSync(STYLES).filter((name) => name.endsWith('.css'))) {
      expect(read(file)).not.toMatch(/outline[^;{}]*var\(--(sig|tile-sig)/);
    }
  });
});
