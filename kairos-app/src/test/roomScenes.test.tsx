import { readdirSync, readFileSync } from 'node:fs';
import { join } from 'node:path';
import { act, fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { CommandStage } from '@/components/gl/CommandStage';
import { hashString } from '@/components/scenes/sceneMath';
import { getTodayKey } from '@/lib/date';
import type { StageSources } from '@/lib/stageModel';
import type { FocusSession, Task } from '@/types/domain';

/**
 * Since R19 no room except Home opens with artwork, and since R21 Home's
 * orrery is replaced by the command stage: a real chart (WebGL where present,
 * an SVG picture otherwise — jsdom always gets the picture) whose numbers are
 * also in a table for assistive tech. The picture itself stays decorative.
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
/** R21 features that live inside a room (R22): the journal sheet on Home, the reminder cards in Settings. */
const ROOM_PARTS = [
  'features/journal/JournalView.tsx',
  'features/reminders/ReminderCenter.tsx',
];

function sources(overrides: Partial<StageSources> = {}): StageSources {
  return {
    tasks: [], habits: [], habitLogs: [], focusSessions: [], journal: [], moments: [],
    settings: { dailyTaskGoal: 4, dailyFocusGoalMinutes: 60 },
    ...overrides,
  };
}

function doneTask(id: string, dateKey: string): Task {
  return {
    id, title: id, description: '', status: 'completed', quadrant: 'q2', priority: 'medium', category: 'personal',
    dueDate: dateKey, dueTime: null, completedDate: dateKey, completedAt: `${dateKey}T10:00:00.000Z`, reminderTime: null,
    recurrence: 'none', archived: false, createdAt: `${dateKey}T08:00:00.000Z`, updatedAt: `${dateKey}T10:00:00.000Z`,
  } as unknown as Task;
}

function focus(id: string, dateKey: string, minutes: number): FocusSession {
  return { id, dateKey, durationMinutes: minutes, durationSeconds: minutes * 60, mode: 'pomodoro', startedAt: `${dateKey}T09:00:00.000Z`, endedAt: `${dateKey}T10:00:00.000Z`, completed: true } as unknown as FocusSession;
}

afterEach(() => {
  vi.unstubAllGlobals();
  Reflect.deleteProperty(document, 'visibilityState');
  localStorage.removeItem('kairos.stage.range');
});

describe('room scenes', () => {
  it('keeps artwork out of every room and puts the command stage in the home hero', () => {
    const src = join(process.cwd(), 'src');
    for (const page of [...ROOM_PAGES, ...ROOM_PARTS]) {
      const text = readFileSync(join(src, page), 'utf8');
      expect(text, page).not.toMatch(/\bscene=\{/);
      expect(text, page).not.toMatch(/from '@\/components\/scenes\/[A-Za-z]+Scene'/);
    }
    const home = readFileSync(join(src, 'features/dashboard/DashboardPage.tsx'), 'utf8');
    expect(home).not.toMatch(/\bscene=\{/);
    expect(home).toMatch(/<CommandStage\b/);
    expect(readdirSync(join(src, 'components/scenes')).sort()).toEqual(['RoomScene.tsx', 'sceneMath.ts', 'useMinuteClock.ts']);
  });

  it('without WebGL draws the SVG picture: decorative, text-free and unfocusable, with the numbers in a table', async () => {
    const todayKey = getTodayKey();
    const { container } = render(<CommandStage sources={sources({ tasks: [doneTask('a', todayKey), doneTask('b', todayKey)], focusSessions: [focus('f', todayKey, 30)] })} />);
    const stage = container.querySelector<HTMLElement>('.cmd-stage');
    await waitFor(() => expect(stage).toHaveAttribute('data-renderer', 'svg'));
    const picture = container.querySelector('svg.cmd-fallback');
    expect(picture).toHaveAttribute('aria-hidden', 'true');
    expect(picture).toHaveAttribute('focusable', 'false');
    expect(picture?.textContent?.trim()).toBe('');
    expect(picture?.querySelector('text, title, desc, foreignObject, img, image, a, button, [tabindex], [aria-label]')).toBeNull();
    const table = within(container).getByRole('table', { name: /داده‌های صحنهٔ روز/ });
    const row = within(table).getByRole('row', { name: /امروز/ });
    expect(within(row).getAllByRole('cell').map((cell) => cell.textContent)).toEqual(['۲', '—', '۳۰']);
  });

  it('draws today\'s orbits from the real numbers, clamped to one turn', async () => {
    const todayKey = getTodayKey();
    const tasks = Array.from({ length: 6 }, (_, index) => doneTask(`t${index}`, todayKey));
    const { container } = render(<CommandStage sources={sources({ tasks, focusSessions: [focus('f', todayKey, 15)] })} />);
    await waitFor(() => expect(container.querySelector('svg.cmd-fallback')).not.toBeNull());
    const arcs = Array.from(container.querySelectorAll('.cmd-fallback__arc')).map((arc) => [arc.closest('[data-metric]')?.getAttribute('data-metric'), arc.getAttribute('stroke-dasharray')]);
    // 6 of a goal of 4 is capped at one full turn; 15 of 60 focus minutes is a quarter; no habits, no arc.
    expect(arcs).toEqual([['tasks', '1.000 1'], ['focus', '0.250 1']]);
  });

  it('is operable without a pointer: ranges, metrics and days by keyboard, explained in a live card', () => {
    const todayKey = getTodayKey();
    render(<CommandStage sources={sources({ tasks: [doneTask('a', todayKey)] })} />);
    const card = document.querySelector('.cmd-stage__detail') as HTMLElement;
    expect(card).toHaveAttribute('aria-live', 'polite');
    fireEvent.click(screen.getByRole('button', { name: '۷ روز' }));
    expect(screen.getByRole('button', { name: '۷ روز' })).toHaveAttribute('aria-pressed', 'true');
    expect(localStorage.getItem('kairos.stage.range')).toBe('week');
    expect(screen.getAllByRole('row')).toHaveLength(8);
    const viewport = screen.getByRole('group', { name: /۷ روز اخیر/ });
    expect(viewport).toHaveAttribute('tabindex', '0');
    fireEvent.keyDown(viewport, { key: 'ArrowRight' });
    expect(within(card).getByText('امروز')).toBeInTheDocument();
    fireEvent.keyDown(viewport, { key: 'ArrowRight' });
    expect(within(card).queryByText('امروز')).toBeNull();
    fireEvent.keyDown(viewport, { key: 'ArrowDown' });
    expect(screen.getByRole('button', { name: /کار/ , pressed: true })).toBeInTheDocument();
    fireEvent.keyDown(viewport, { key: 'Escape' });
    expect(screen.queryByRole('button', { pressed: true, name: /کار/ })).toBeNull();
  });

  it('opens the journal of the picked day and the room of the picked metric', () => {
    const onOpenJournal = vi.fn();
    const onOpenRoom = vi.fn();
    render(<CommandStage sources={sources()} onOpenJournal={onOpenJournal} onOpenRoom={onOpenRoom} />);
    fireEvent.click(screen.getByRole('button', { name: /امروز در ژورنال/ }));
    expect(onOpenJournal).toHaveBeenCalledWith(getTodayKey());
    fireEvent.click(screen.getByRole('button', { name: /تمرکز/, pressed: false }));
    fireEvent.click(screen.getByRole('button', { name: 'رفتن به تمرکز' }));
    expect(onOpenRoom).toHaveBeenCalledWith('focus');
  });

  it('pauses when the stage leaves the screen or the app goes to the background', () => {
    const callbacks: IntersectionObserverCallback[] = [];
    class FakeObserver {
      constructor(callback: IntersectionObserverCallback) { callbacks.push(callback); }
      observe() {}
      unobserve() {}
      disconnect() {}
      takeRecords() { return []; }
    }
    vi.stubGlobal('IntersectionObserver', FakeObserver);
    const { container } = render(<CommandStage sources={sources()} />);
    const viewport = container.querySelector('.cmd-stage__viewport');
    const report = (isIntersecting: boolean) => act(() => {
      callbacks.forEach((callback) => callback([{ isIntersecting } as IntersectionObserverEntry], {} as IntersectionObserver));
    });

    expect(viewport).toHaveAttribute('data-live', 'true');
    report(false);
    expect(viewport).toHaveAttribute('data-live', 'false');
    report(true);
    expect(viewport).toHaveAttribute('data-live', 'true');

    Object.defineProperty(document, 'visibilityState', { configurable: true, get: () => 'hidden' });
    act(() => { document.dispatchEvent(new Event('visibilitychange')); });
    expect(viewport).toHaveAttribute('data-live', 'false');
    Reflect.deleteProperty(document, 'visibilityState');
    act(() => { document.dispatchEvent(new Event('visibilitychange')); });
    expect(viewport).toHaveAttribute('data-live', 'true');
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
    'src/styles/settings-room.css',
    'src/styles/flagship-rooms.css',
    'src/styles/field-stages.css',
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
