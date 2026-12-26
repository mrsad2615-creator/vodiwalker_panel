import { act, cleanup, render, waitFor } from '@testing-library/react';
import { Activity } from 'react';
import { afterEach, describe, expect, it, vi } from 'vitest';
import type { Task } from '@/types/domain';
import { MotionProvider } from '@/components/motion/MotionProvider';
import { resetGlKeeperForTests, sweepParkedRenderers } from '@/components/gl/glKeeper';

/**
 * A room's WebGL field is built after the room has painted, never inside the
 * commit of the tap that opened it (R24: the context and the shaders held a tap's
 * first frame for 3.5 s on the Tasks first visit), and a room shown again feeds
 * its kept renderer again — visible, current data. R26: a field mounted again
 * after its room was evicted takes its scene's spare — the same renderer and
 * context, reset and pointed at the new component — instead of building anew.
 */

type Spy = ReturnType<typeof vi.fn>;
interface FakeRenderer {
  update: Spy; resize: Spy; setVisible: Spy; setReducedMotion: Spy; project: Spy; pick: Spy;
  orbit: Spy; resetOrbit: Spy; dispose: Spy; trim: Spy; rebind: Spy; reset: Spy; lost: boolean;
}
const made = vi.hoisted(() => ({ count: 0, renderers: [] as FakeRenderer[] }));
vi.mock('@/components/gl/taskFieldRenderer', () => ({
  createTaskFieldRenderer: vi.fn(() => {
    made.count += 1;
    const renderer = {
      update: vi.fn(),
      resize: vi.fn(),
      setVisible: vi.fn(),
      setReducedMotion: vi.fn(),
      project: vi.fn(() => null),
      pick: vi.fn(() => null),
      orbit: vi.fn(),
      resetOrbit: vi.fn(),
      dispose: vi.fn(),
      trim: vi.fn(),
      rebind: vi.fn(),
      reset: vi.fn(),
      lost: false,
    } satisfies FakeRenderer;
    made.renderers.push(renderer);
    return renderer;
  }),
}));

import { TaskConstellation } from '@/components/tasks/TaskConstellation';

const TODAY = '2026-12-24';
const tasks = [
  { id: 'a', title: 'ارسال پیشنهاد', description: '', dueDate: TODAY, dueTime: null, priority: 'high', quadrant: 'q1', category: 'work', tags: [], status: 'todo', subtasks: [], recurrence: 'none', goalId: null, reminderEnabled: false, reminderOffsetMin: 0, archived: false, postponeCount: 0, createdAt: '2026-12-01T00:00:00.000Z', updatedAt: '2026-12-01T00:00:00.000Z', completedDate: null, completedAt: null },
] as unknown as Task[];

function Room({ mounted, shown }: { mounted: boolean; shown: boolean }) {
  return mounted ? <Field shown={shown} /> : null;
}

function Field({ shown }: { shown: boolean }) {
  return (
    <MotionProvider>
      <Activity mode={shown ? 'visible' : 'hidden'}>
        <TaskConstellation tasks={tasks} todayKey={TODAY} onOpenTask={vi.fn()} onComplete={vi.fn()} onFocus={vi.fn()} onReschedule={vi.fn()} onMoveQuadrant={vi.fn()} />
      </Activity>
    </MotionProvider>
  );
}

afterEach(() => {
  // Unmount first: an unmounted field parks its renderer as the scene's spare, which the next test must not inherit.
  cleanup();
  made.count = 0;
  made.renderers.length = 0;
  resetGlKeeperForTests();
});

describe('WebGL fields attach after the first paint', () => {
  it('builds nothing inside the commit, then one renderer once the room has painted', async () => {
    const view = render(<Field shown />);
    // The commit (and its passive effects) are over: still no context.
    expect(made.count).toBe(0);
    expect(view.container.querySelector('.tf')).toHaveAttribute('data-renderer', 'pending');
    await waitFor(() => expect(made.count).toBe(1));
    await waitFor(() => expect(view.container.querySelector('.tf')).toHaveAttribute('data-renderer', 'webgl'));
    const renderer = made.renderers[0];
    expect(renderer.update).toHaveBeenCalled();
  });

  it('a room shown again gets its kept renderer back, visible and fed, without a new context', async () => {
    const view = render(<Field shown />);
    await waitFor(() => expect(made.renderers[0]?.update).toHaveBeenCalled());
    const renderer = made.renderers[0];

    act(() => view.rerender(<Field shown={false} />));
    expect(renderer.setVisible).toHaveBeenLastCalledWith(false);
    renderer.update.mockClear();
    renderer.setVisible.mockClear();

    act(() => view.rerender(<Field shown />));
    await waitFor(() => expect(renderer.update).toHaveBeenCalled());
    expect(made.count).toBe(1);
    expect(renderer.dispose).not.toHaveBeenCalled();
  });

  it('a field mounted again after its room was evicted takes the spare: same renderer, reset and rebound, no new context', async () => {
    const view = render(<Room mounted shown />);
    await waitFor(() => expect(made.renderers[0]?.update).toHaveBeenCalled());
    const renderer = made.renderers[0];
    const firstCanvas = view.container.querySelector('.tf__canvas canvas');
    expect(firstCanvas).not.toBeNull();

    // Hidden (effects cleaned up), then evicted: the room's DOM leaves the page.
    act(() => view.rerender(<Room mounted shown={false} />));
    act(() => view.rerender(<Room mounted={false} shown={false} />));
    sweepParkedRenderers();
    expect(renderer.dispose).not.toHaveBeenCalled();
    renderer.update.mockClear();

    act(() => view.rerender(<Room mounted shown />));
    await waitFor(() => expect(renderer.update).toHaveBeenCalled());
    expect(made.count).toBe(1);
    expect(renderer.reset).toHaveBeenCalledTimes(1);
    expect(renderer.rebind).toHaveBeenCalledTimes(1);
    expect(renderer.setVisible).toHaveBeenLastCalledWith(true);
    expect(view.container.querySelector('.tf')).toHaveAttribute('data-renderer', 'webgl');
    // The canvas (and so its context) moved into the new host.
    expect(view.container.querySelector('.tf__canvas canvas')).toBe(firstCanvas);
    expect(renderer.dispose).not.toHaveBeenCalled();
  });

  it('a field unmounted while shown keeps its renderer as the spare too', async () => {
    const view = render(<Room mounted shown />);
    await waitFor(() => expect(made.renderers[0]?.update).toHaveBeenCalled());
    const renderer = made.renderers[0];
    act(() => view.rerender(<Room mounted={false} shown />));
    expect(renderer.dispose).not.toHaveBeenCalled();
    act(() => view.rerender(<Room mounted shown />));
    await waitFor(() => expect(renderer.reset).toHaveBeenCalledTimes(1));
    expect(made.count).toBe(1);
  });
});
