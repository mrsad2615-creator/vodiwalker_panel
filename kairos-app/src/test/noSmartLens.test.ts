import { existsSync, readdirSync, readFileSync, statSync } from 'node:fs';
import { join, relative } from 'node:path';
import { describe, expect, it } from 'vitest';

// R20: the owner asked for the smart lens («لنز هوشمند») to go from every section.
// The render check runs in the test that visits every room (marked R20 there).
const SRC = join(process.cwd(), 'src');

function filesUnder(dir: string): string[] {
  return readdirSync(dir).flatMap((name) => {
    const path = join(dir, name);
    return statSync(path).isDirectory() ? filesUnder(path) : [path];
  });
}

describe('no smart lens', () => {
  it('the lens, its engine and its styles are gone', () => {
    for (const path of ['components/intel/SmartLens.tsx', 'lib/sectionIntel.ts', 'styles/smart-lens.css']) {
      expect(existsSync(join(SRC, path)), path).toBe(false);
    }
  });

  it('no app source refers to them', () => {
    const offenders = filesUnder(SRC)
      .map((path) => relative(SRC, path))
      .filter((path) => /\.(tsx?|css)$/.test(path) && !path.startsWith('test/'))
      .filter((path) => /SmartLens|sectionIntel|smart-lens|لنز هوشمند/.test(readFileSync(join(SRC, path), 'utf8')));
    expect(offenders).toEqual([]);
  });
});
