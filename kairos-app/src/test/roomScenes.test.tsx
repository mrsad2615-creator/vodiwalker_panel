import { readdirSync, readFileSync } from 'node:fs';
import { join } from 'node:path';
import { act, render } from '@testing-library/react';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { DashboardScene } from '@/components/scenes/DashboardScene';
import { hashString } from '@/components/scenes/sceneMath';

/**
 * Since R19 only the home board opens with a living scene; the other eleven
 * rooms open with their real numbers and no artwork. The home scene is still
 * decoration: it may never add a name, role, text or focus stop to the room,
 * never shows a character, and only animates where motion is welcome.
 */

const ROOM_PAGES = [
  'features/analytics/AnalyticsPage.tsx',
  'features/assistant/CommandCenter.tsx',
  'features/calendar/CalendarPage.tsx',
  'features/focus/FocusPage.tsx',
  'features/habits/HabitsPage.tsx',
  'features/knowledge/KnowledgePage.tsx',
  'features/motivation/MotivationPage.tsx',
  'features/planner/PlannerPage.tsx',
  'features/projects/ProjectsPage.tsx',
  'features/settings/SettingsPage.tsx',
  'features/tasks/TasksPage.tsx',
];

afterEach(() => {
  vi.unstubAllGlobals();
  Reflect.deleteProperty(document, 'visibilityState');
});

describe('room scenes', () => {
  it('keeps the scene on the home board only', () => {
    const src = join(process.cwd(), 'src');
    for (const page of ROOM_PAGES) {
      const text = readFileSync(join(src, page), 'utf8');
      expect(text, page).not.toMatch(/\bscene=\{/);
      expect(text, page).not.toMatch(/from '@\/components\/scenes\/[A-Za-z]+Scene'/);
    }
    expect(readFileSync(join(src, 'features/dashboard/DashboardPage.tsx'), 'utf8')).toMatch(/scene=\{\s*<DashboardScene/);
    expect(readdirSync(join(src, 'components/scenes')).sort()).toEqual(['DashboardScene.tsx', 'RoomScene.tsx', 'sceneMath.ts', 'useMinuteClock.ts']);
  });

  it('the home scene is decorative: hidden from assistive tech, text-free and unfocusable', () => {
    const { container } = render(<DashboardScene tasks={{ value: 0.5 }} habits={{ value: 1 }} focus={{ value: 0.25 }} />);
    const scene = container.querySelector<HTMLElement>('.room-scene');
    expect(scene).not.toBeNull();
    expect(scene).toHaveAttribute('aria-hidden', 'true');
    expect(scene).toHaveAttribute('data-scene', 'dashboard');
    expect(scene?.textContent?.trim()).toBe('');
    expect(scene?.querySelector('text, title, desc, foreignObject, img, image, a, button, [role], [tabindex], [aria-label]')).toBeNull();
    expect(scene?.querySelector('svg')).toHaveAttribute('focusable', 'false');
  });

  it('draws the home orbits from the real numbers, clamped to 0–1', () => {
    const { container } = render(<DashboardScene tasks={{ value: 0.5 }} habits={{ value: 2 }} focus={{ value: -1 }} />);
    const arcs = Array.from(container.querySelectorAll('.sd-arc')).map((arc) => arc.getAttribute('stroke-dasharray'));
    expect(arcs).toEqual(['0.5 1', '1 1', '0 1']);
  });

  it('pauses when the scene leaves the screen or the app goes to the background', () => {
    const callbacks: IntersectionObserverCallback[] = [];
    class FakeObserver {
      constructor(callback: IntersectionObserverCallback) { callbacks.push(callback); }
      observe() {}
      unobserve() {}
      disconnect() {}
      takeRecords() { return []; }
    }
    vi.stubGlobal('IntersectionObserver', FakeObserver);
    const { container } = render(<DashboardScene tasks={{ value: 0 }} habits={{ value: 0 }} focus={{ value: 0 }} />);
    const scene = container.querySelector('.room-scene');
    const report = (isIntersecting: boolean) => act(() => {
      callbacks.forEach((callback) => callback([{ isIntersecting } as IntersectionObserverEntry], {} as IntersectionObserver));
    });

    expect(scene).toHaveAttribute('data-live', 'true');
    report(false);
    expect(scene).toHaveAttribute('data-live', 'false');
    report(true);
    expect(scene).toHaveAttribute('data-live', 'true');

    Object.defineProperty(document, 'visibilityState', { configurable: true, get: () => 'hidden' });
    act(() => { document.dispatchEvent(new Event('visibilitychange')); });
    expect(scene).toHaveAttribute('data-live', 'false');
    Reflect.deleteProperty(document, 'visibilityState');
    act(() => { document.dispatchEvent(new Event('visibilitychange')); });
    expect(scene).toHaveAttribute('data-live', 'true');
  });

  // hashString still places the knowledge map's notes (features/knowledge/knowledgeMap.ts).
  it('spreads ids that differ only in the last character around the circle', () => {
    // Regression: plain FNV-1a put such ids ~179° apart, collapsing the map onto one line.
    const ids = Array.from({ length: 9 }, (_, index) => `seed-n${index + 1}`);
    const octants = new Set(ids.map((id) => Math.floor((hashString(id) % 360) / 45)));
    expect(octants.size).toBeGreaterThanOrEqual(6);
  });

  it('spreads sequential ids evenly (chi-square, 400 ids, 8 sectors)', () => {
    for (const make of [(index: number) => `note-${index}`, (index: number) => `3f2a9c1e-77b0-4c1d-9e5a-${String(index).padStart(12, '0')}`]) {
      const bins = Array.from({ length: 8 }, () => 0);
      for (let index = 0; index < 400; index += 1) bins[Math.floor((hashString(make(index)) % 360) / 45)] += 1;
      const chiSquare = bins.reduce((sum, count) => sum + (count - 50) ** 2 / 50, 0);
      expect(chiSquare).toBeLessThan(14.07); // 95% critical value, 7 degrees of freedom
    }
  });
});

function stripComments(css: string) {
  return css.replace(/\/\*[\s\S]*?\*\//g, '');
}

/** Removes every `@media (prefers-reduced-motion: no-preference) { … }` block (brace-matched). */
function withoutMotionBlocks(css: string) {
  const opener = /@media\s*\(prefers-reduced-motion:\s*no-preference\)\s*\{/g;
  let output = '';
  let cursor = 0;
  for (let match = opener.exec(css); match; match = opener.exec(css)) {
    output += css.slice(cursor, match.index);
    let depth = 1;
    let index = match.index + match[0].length;
    while (index < css.length && depth > 0) {
      if (css[index] === '{') depth += 1;
      if (css[index] === '}') depth -= 1;
      index += 1;
    }
    cursor = index;
    opener.lastIndex = index;
  }
  return output + css.slice(cursor);
}

describe('room scene and feature styles', () => {
  const files = [
    'src/styles/room-scenes.css',
    'src/styles/room-features.css',
    'src/styles/section-scenes.css',
    'src/styles/signature.css',
    'src/styles/living-shell.css',
    'src/styles/smart-lens.css',
    'src/styles/settings-room.css',
  ].map((file) => [file, stripComments(readFileSync(join(process.cwd(), file), 'utf8'))] as const);

  it.each(files)('%s animates only under prefers-reduced-motion: no-preference and a non-standard motion level', (_file, css) => {
    const outside = withoutMotionBlocks(css);
    expect(outside).not.toMatch(/(^|[;{\s])animation(-name)?\s*:\s*(?!none)/m);
    const inside = css.length - outside.length;
    expect(inside).toBeGreaterThan(0);
    for (const rule of css.matchAll(/([^{}]+)\{[^{}]*\banimation\s*:[^{}]*\}/g)) {
      expect(rule[1]).toContain(":root:not([data-motion='standard'])");
    }
  });

  it.each(files)('%s keeps text at 0.75rem (12px) or larger and uses theme colours only', (_file, css) => {
    for (const [, value, unit] of css.matchAll(/font-size:\s*([\d.]+)(rem|px|em)/g)) {
      const px = unit === 'px' ? Number(value) : Number(value) * 16;
      expect(px).toBeGreaterThanOrEqual(12);
    }
    expect(css).not.toMatch(/#[0-9a-f]{3,8}\b/i);
  });
});
