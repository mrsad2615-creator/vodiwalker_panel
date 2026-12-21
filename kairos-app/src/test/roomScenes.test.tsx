import { readFileSync } from 'node:fs';
import { join } from 'node:path';
import type { ReactElement } from 'react';
import { act, render } from '@testing-library/react';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { AssistantScene } from '@/components/scenes/AssistantScene';
import { CalendarScene, type SkyDay } from '@/components/scenes/CalendarScene';
import { KnowledgeScene, buildConstellation } from '@/components/scenes/KnowledgeScene';
import { PlannerScene } from '@/components/scenes/PlannerScene';
import { SettingsScene } from '@/components/scenes/SettingsScene';
import { DashboardScene } from '@/components/scenes/DashboardScene';
import { TasksScene } from '@/components/scenes/TasksScene';
import { HabitsScene } from '@/components/scenes/HabitsScene';
import { ProjectsScene } from '@/components/scenes/ProjectsScene';
import { FocusScene } from '@/components/scenes/FocusScene';
import { AnalyticsScene } from '@/components/scenes/AnalyticsScene';
import { MotivationScene } from '@/components/scenes/MotivationScene';
import { SCENE_H, SCENE_W, hashString } from '@/components/scenes/sceneMath';

/**
 * Room scenes are decoration. They may never add a name, role, text or focus
 * stop to a room, never show a character, and only animate where motion is
 * welcome. These tests pin that contract for all twelve rooms.
 */

const notes = Array.from({ length: 9 }, (_, index) => ({
  id: `seed-n${index + 1}`,
  title: `یادداشت ${index + 1}`,
  tags: index % 3 === 0 ? ['ایده'] : ['مطالعه', 'روش'],
  pinned: index < 2,
  content: 'واژه '.repeat(index * 12),
}));

const days: SkyDay[] = Array.from({ length: 30 }, (_, index) => ({
  key: `2026-12-${String(index + 1).padStart(2, '0')}`,
  today: index === 17,
  past: index < 17,
  busy: index % 4 === 0,
}));

const scenes: Array<[string, ReactElement]> = [
  ['knowledge', <KnowledgeScene notes={notes} />],
  ['assistant', <AssistantScene thinking={false} activity={[0, 0.2, 0.45, 1, 0.3, 0, 0.6]} pulseKey={2} />],
  ['settings', <SettingsScene hue={262} motion="cinematic" backgroundIndex={2} />],
  ['planner', <PlannerScene nodes={['done', 'done', 'planned', 'overflow']} progress={0.5} />],
  ['calendar', <CalendarScene minutes={13 * 60 + 5} days={days} />],
  ['dashboard', <DashboardScene tasks={{ value: 0.5 }} habits={{ value: 1 }} focus={{ value: 0.25 }} />],
  ['tasks', <TasksScene high={2} medium={5} low={0} rate={0.4} />],
  ['habits', <HabitsScene days={[0, 0.5, 1, 1, 0.25, 1, 0, 1, 1, 1, 0.5, 1, 1, 0.75]} />],
  ['projects', <ProjectsScene towers={[{ progress: 0.8 }, { progress: 0.2, late: true }, { progress: 0 }]} />],
  ['focus', <FocusScene running session={0.4} today={0.6} />],
  ['analytics', <AnalyticsScene series={[0, 25, 50, 0, 90, 40, 30, 0, 60, 45, 10, 0, 75, 20]} />],
  ['motivation', <MotivationScene weights={[3, 1, 0, 2]} active={1} />],
];

afterEach(() => {
  vi.unstubAllGlobals();
  Reflect.deleteProperty(document, 'visibilityState');
});

describe('room scenes', () => {
  it.each(scenes)('%s scene is decorative: hidden from assistive tech, text-free and unfocusable', (room, element) => {
    const { container } = render(element);
    const scene = container.querySelector<HTMLElement>('.room-scene');
    expect(scene).not.toBeNull();
    expect(scene).toHaveAttribute('aria-hidden', 'true');
    expect(scene).toHaveAttribute('data-scene', room);
    expect(scene?.textContent?.trim()).toBe('');
    expect(scene?.querySelector('text, title, desc, foreignObject, img, image, a, button, [role], [tabindex], [aria-label]')).toBeNull();
    expect(scene?.querySelector('svg')).toHaveAttribute('focusable', 'false');
  });

  it('the thinking assistant and quiet rooms report their state for CSS', () => {
    const { container, rerender } = render(<AssistantScene thinking={false} activity={[]} pulseKey={0} />);
    expect(container.querySelector('.room-scene')).toHaveAttribute('data-state', 'idle');
    rerender(<AssistantScene thinking activity={[]} pulseKey={1} />);
    expect(container.querySelector('.room-scene')).toHaveAttribute('data-state', 'active');
  });

  it('the focus nebula reports a running session and draws its arc only while one exists', () => {
    const { container, rerender } = render(<FocusScene running={false} session={0} today={0.3} />);
    expect(container.querySelector('.room-scene')).toHaveAttribute('data-state', 'idle');
    expect(container.querySelector('.sf-session')).toBeNull();
    rerender(<FocusScene running session={0.5} today={0.3} />);
    expect(container.querySelector('.room-scene')).toHaveAttribute('data-state', 'active');
    expect(container.querySelector('.sf-session')).toHaveAttribute('stroke-dasharray', '0.5 1');
    expect(container.querySelector('.sf-today')).toHaveAttribute('stroke-dasharray', '0.3 1');
  });

  it('draws the new rooms from their real numbers', () => {
    const home = render(<DashboardScene tasks={{ value: 0.5 }} habits={{ value: 2 }} focus={{ value: -1 }} />);
    const arcs = Array.from(home.container.querySelectorAll('.sd-arc')).map((arc) => arc.getAttribute('stroke-dasharray'));
    expect(arcs).toEqual(['0.5 1', '1 1', '0 1']); // clamped to 0–1
    home.unmount();

    const helix = render(<HabitsScene days={Array.from({ length: 20 }, (_, index) => (index % 2 ? 1 : 0))} />);
    expect(helix.container.querySelectorAll('.sh-rung')).toHaveLength(14); // the last fourteen days
    expect(helix.container.querySelectorAll('.sh-rung[data-today="true"]')).toHaveLength(1);
    expect(helix.container.querySelectorAll('.sh-rung[data-full="true"]')).toHaveLength(7);
    helix.unmount();

    const skyline = render(<ProjectsScene towers={[{ progress: 1 }, { progress: 0.5, late: true }]} />);
    expect(skyline.container.querySelectorAll('.sp-tower')).toHaveLength(2);
    expect(skyline.container.querySelectorAll('.sp-tower[data-late="true"] .sp-warning')).toHaveLength(1);
    expect(skyline.container.querySelector('.sp-beacon')).not.toBeNull();
    skyline.unmount();

    const spectrum = render(<AnalyticsScene series={[10, 20, 30]} />);
    expect(spectrum.container.querySelectorAll('.sa-bar')).toHaveLength(3);
    expect(spectrum.container.querySelectorAll('.sa-bar[data-today="true"]')).toHaveLength(1);
    spectrum.unmount();

    const prism = render(<TasksScene high={0} medium={3} low={1} rate={0} />);
    expect(prism.container.querySelector('.st-lane[data-lane="high"]')).toHaveAttribute('data-empty', 'true');
    expect(prism.container.querySelector('.st-lane[data-lane="medium"]')).toHaveAttribute('data-empty', 'false');
    expect(prism.container.querySelectorAll('.st-out-pulse')).toHaveLength(0);
    prism.unmount();

    const agora = render(<MotivationScene weights={[0, 0, 4, 0]} active={2} />);
    const clusters = Array.from(agora.container.querySelectorAll('.sm-cluster'));
    expect(clusters).toHaveLength(4);
    expect(clusters[2]).toHaveAttribute('data-active', 'true');
    expect(clusters[2].querySelectorAll('.sm-voice').length).toBeGreaterThan(clusters[0].querySelectorAll('.sm-voice').length);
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
    const { container } = render(<PlannerScene nodes={['planned']} progress={0} />);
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

  it('places knowledge stars by id: deterministic, on the board, and spread around the sky', () => {
    const first = buildConstellation(notes);
    expect(buildConstellation(notes)).toEqual(first);
    for (const star of first.stars) {
      expect(star.x).toBeGreaterThanOrEqual(0);
      expect(star.x).toBeLessThanOrEqual(SCENE_W);
      expect(star.y).toBeGreaterThanOrEqual(0);
      expect(star.y).toBeLessThanOrEqual(SCENE_H);
    }
    // Regression: plain FNV-1a put ids that differ only in the last character
    // ~179° apart, collapsing the sky onto one line.
    const octants = new Set(notes.map((note) => Math.floor((hashString(note.id) % 360) / 45)));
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
