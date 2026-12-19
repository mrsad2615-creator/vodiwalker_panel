import { existsSync, readdirSync, readFileSync, statSync } from 'node:fs';
import { join, relative } from 'node:path';
import { fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import { beforeEach, describe, expect, it } from 'vitest';
import App from '@/App';
import { db } from '@/lib/db';
import { completeFirstRun } from '@/test/helpers/firstRun';

/**
 * The section characters (one mascot card on top of every room, plus the study
 * figure in the planner hero) were removed on request. These checks keep them
 * from returning through the shell, a page or a stray asset reference, and
 * check that the five upgraded rooms open with exactly one flagship hero.
 */

const ROOMS: { label: string; flagship?: string }[] = [
  { label: 'خانه' },
  { label: 'برنامه‌ریز', flagship: 'planner' },
  { label: 'دستیار', flagship: 'assistant' },
  { label: 'وظایف' },
  { label: 'عادت‌ها' },
  { label: 'تمرکز' },
  { label: 'بینش سیاسی' },
  { label: 'پروژه‌ها' },
  { label: 'تقویم', flagship: 'calendar' },
  { label: 'تحلیل عملکرد' },
  { label: 'تنظیمات', flagship: 'settings' },
  { label: 'خزانه دانش', flagship: 'knowledge' },
];

// Built by concatenation so this file never matches its own scan.
const FORBIDDEN = ['Section' + 'Character', 'section-' + 'character', 'section-' + 'mascot', 'study-' + 'mascot', 'mascot' + 'Feedback'];
const THIS_FILE = 'noSectionCharacters.test.tsx';

function sourceFiles(dir: string): string[] {
  return readdirSync(dir).flatMap((name) => {
    const path = join(dir, name);
    if (statSync(path).isDirectory()) return sourceFiles(path);
    return /\.(tsx?|css)$/.test(name) && name !== THIS_FILE ? [path] : [];
  });
}

function visibleRoom(): HTMLElement {
  const wrappers = Array.from(document.querySelectorAll<HTMLElement>('.app-safe-content > div'));
  const room = wrappers.find((wrapper) => !wrapper.hidden);
  if (!room) throw new Error('no visible room');
  return room;
}

function expectNoCharacter(scope: ParentNode) {
  expect(scope.querySelector('.section-character, [data-character-section]')).toBeNull();
  const images = Array.from(scope.querySelectorAll('img')).map((image) => image.getAttribute('src') ?? '');
  expect(images.filter((src) => /mascot/i.test(src))).toEqual([]);
}

beforeEach(async () => {
  window.localStorage.clear();
  await db.transaction('rw', db.tables, () => Promise.all(db.tables.map((table) => table.clear())));
});

describe('section characters are gone', () => {
  it('keeps every source file and public asset free of the removed characters', () => {
    const root = join(process.cwd(), 'src');
    const offenders = sourceFiles(root).flatMap((file) => {
      const text = readFileSync(file, 'utf8');
      return FORBIDDEN.filter((token) => text.includes(token)).map((token) => `${relative(root, file)} → ${token}`);
    });
    expect(offenders).toEqual([]);
    expect(existsSync(join(process.cwd(), 'public', 'section-' + 'mascots'))).toBe(false);
    expect(existsSync(join(process.cwd(), 'public', 'study-' + 'mascot-cutout.png'))).toBe(false);
  });

  it('opens all twelve rooms without a character and gives the five flagship rooms one hero each', async () => {
    render(<App />);
    fireEvent.click(screen.getByRole('status', { name: /kairos/i }));
    await completeFirstRun();
    expectNoCharacter(document);

    for (const room of ROOMS) {
      fireEvent.click(within(screen.getByRole('navigation', { name: 'ناوبری اصلی' })).getByRole('button', { name: 'بیشتر' }));
      fireEvent.click(await screen.findByRole('button', { name: `بخش ${room.label}` }));
      // Routes animate with AnimatePresence mode="sync": the previous room stays
      // mounted until its exit finishes, so count heroes only once it has left.
      await waitFor(() => {
        expect(screen.queryByRole('status', { name: 'در حال آماده‌سازی بخش' })).toBeNull();
        expect(visibleRoom().textContent?.trim().length ?? 0).toBeGreaterThan(20);
        const heroes = visibleRoom().querySelectorAll('.flagship-hero');
        expect(heroes).toHaveLength(room.flagship ? 1 : 0);
        if (room.flagship) expect(heroes[0]).toHaveAttribute('data-flagship', room.flagship);
      }, { timeout: 15000 });
      expectNoCharacter(document);
      const hero = visibleRoom().querySelector<HTMLElement>('.flagship-hero');
      if (room.flagship) expect(within(hero as HTMLElement).getByRole('heading', { level: 1 })).toBeInTheDocument();
      else expect(hero).toBeNull();
    }
  }, 120_000);
});
