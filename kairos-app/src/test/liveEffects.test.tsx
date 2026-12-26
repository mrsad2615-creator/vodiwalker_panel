import { readFileSync } from 'node:fs';
import { join } from 'node:path';
import { render } from '@testing-library/react';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { MotionGlobalConfig } from 'framer-motion';
import type { Task } from '@/types/domain';
import { MotionProvider } from '@/components/motion/MotionProvider';
import { TaskConstellation } from '@/components/tasks/TaskConstellation';
import { liveEffectsEnabled, setLiveEffects } from '@/lib/liveEffects';
import { searchSettings } from '@/features/settings/settingsIndex';

// R28: the shipped app runs without live effects. The shared setup turns them on
// for the rest of the suite; this file checks the default and the off paths.

const SRC = join(__dirname, '..');

function task(id: string): Task {
  return {
    id, title: id, description: '', dueDate: null, dueTime: null, priority: 'high', quadrant: 'q1', category: 'work',
    tags: [], status: 'todo', subtasks: [], recurrence: 'none', goalId: null, reminderEnabled: false, reminderOffsetMin: 0,
    archived: false, postponeCount: 0, createdAt: '2026-12-01T00:00:00.000Z', updatedAt: '2026-12-01T00:00:00.000Z',
    completedDate: null, completedAt: null,
  } as Task;
}

describe('live effects: off in the shipped app', () => {
  beforeEach(() => setLiveEffects(false));
  afterEach(() => setLiveEffects(true));

  it('starts off, and the startup policy makes framer-motion finish every animation at once', async () => {
    vi.resetModules();
    const fresh = await import('@/lib/liveEffects');
    const framer = await import('framer-motion');
    expect(fresh.liveEffectsEnabled()).toBe(false);
    framer.MotionGlobalConfig.skipAnimations = false;
    fresh.applyLiveEffectsPolicy();
    expect(framer.MotionGlobalConfig.skipAnimations).toBe(true);
  });

  it('switching keeps framer-motion in step', () => {
    expect(liveEffectsEnabled()).toBe(false);
    expect(MotionGlobalConfig.skipAnimations).toBe(true);
    setLiveEffects(true);
    expect(MotionGlobalConfig.skipAnimations).toBe(false);
  });

  it('shows the task field as its static picture and never asks for a WebGL context', () => {
    const getContext = vi.spyOn(HTMLCanvasElement.prototype, 'getContext');
    const { container } = render(
      <MotionProvider>
        <TaskConstellation tasks={[task('a'), task('b')]} todayKey="2026-12-24" onOpenTask={vi.fn()} onComplete={vi.fn()} onFocus={vi.fn()} onReschedule={vi.fn()} onMoveQuadrant={vi.fn()} />
      </MotionProvider>,
    );
    expect(container.querySelector('.tf__canvas')).toHaveAttribute('hidden');
    expect(container.querySelector('svg')).not.toBeNull();
    expect(container.querySelector('canvas')).toBeNull();
    expect(getContext).not.toHaveBeenCalled();
    getContext.mockRestore();
  });

  it('hides the motion-level setting from search while nothing moves', () => {
    expect(searchSettings('موشن').map((entry) => entry.id)).not.toContain('motion');
    setLiveEffects(true);
    expect(searchSettings('موشن').map((entry) => entry.id)).toContain('motion');
  });

  it('stops every CSS animation and transition from the first cascade layer of the bundle', () => {
    const css = readFileSync(join(SRC, 'styles/instant.css'), 'utf8');
    const body = css.slice(css.indexOf('@layer instant {'));
    expect(body.length).toBeGreaterThan(0);
    for (const rule of [
      'animation-duration: 0.01ms !important',
      'animation-delay: 0s !important',
      'animation-iteration-count: 1 !important',
      'animation-play-state: running !important',
      'animation-timeline: auto !important',
      'transition-duration: 0.01ms !important',
      'transition-delay: 0s !important',
    ]) expect(body).toContain(rule);
    // Imported before every other stylesheet (fonts included), so its layer is the first one declared.
    const main = readFileSync(join(SRC, 'main.tsx'), 'utf8');
    const firstStyle = main.search(/^import '[^']*(\.css|@fontsource[^']*)';$/m);
    expect(main.slice(firstStyle)).toMatch(/^import '@\/styles\/instant\.css';/);
    expect(main).toMatch(/applyLiveEffectsPolicy\(\);\s*\n\s*bootstrapAppearance\(\);/);
  });

  it('opens the app without a minimum splash time or a fade', () => {
    const app = readFileSync(join(SRC, 'App.tsx'), 'utf8');
    expect(app).toMatch(/splashHoldMs: 0,/);
    expect(app).toMatch(/exitFadeMs: 0,/);
  });
});
