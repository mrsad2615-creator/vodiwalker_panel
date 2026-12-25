import { describe, expect, it } from 'vitest';
import { readdirSync, readFileSync, statSync } from 'node:fs';
import path from 'node:path';

/**
 * WCAG 2.5.3 (label in name): a control's accessible name contains the words it shows, so
 * speech-input users can say what they see. axe checks this only for controls that are on
 * screen when it runs; Home's «همهٔ کارها» button was named «همهٔ وظایف» until the design
 * audit happened to capture it in view (R22). This scan covers every button and link whose
 * content is literal text, optionally beside self-closing icons, and that has an aria-label.
 */
const SRC = path.resolve(__dirname, '..');

function sources(dir: string): string[] {
  return readdirSync(dir).flatMap((name) => {
    const full = path.join(dir, name);
    if (statSync(full).isDirectory()) return name === 'test' ? [] : sources(full);
    return full.endsWith('.tsx') ? [full] : [];
  });
}

const normalise = (text: string) => text.replace(/\u200c/g, '').replace(/\s+/g, ' ').trim();

describe('label in name', () => {
  it('every button and link with literal text names itself with that text', () => {
    // Attributes may hold simple {expressions}; the content is text and self-closing icons only.
    const pattern = /<(button|a)\b((?:[^<>{}]|\{[^{}]*\})*?)\baria-label="([^"{}]+)"((?:[^<>{}]|\{[^{}]*\})*?)>((?:[^<{}]|<[A-Za-z][^<>]*\/>)*?)<\/\1>/g;
    const icons = /<[A-Za-z][^<>]*\/>/g;
    const mismatches: string[] = [];
    let checked = 0;
    for (const file of sources(SRC)) {
      const text = readFileSync(file, 'utf8');
      for (const match of text.matchAll(pattern)) {
        const label = match[3];
        const shown = match[5].replace(icons, ' ').trim();
        if (!shown || shown.includes('<')) continue;
        checked += 1;
        if (!normalise(label).includes(normalise(shown))) {
          const line = text.slice(0, match.index).split('\n').length;
          mismatches.push(`${path.relative(SRC, file)}:${line}: «${shown}» is named «${label}»`);
        }
      }
    }
    expect(checked).toBeGreaterThanOrEqual(5); // the scan must keep finding controls to check
    expect(mismatches).toEqual([]);
  });
});
