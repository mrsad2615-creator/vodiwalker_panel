import { describe, expect, it } from 'vitest';
import type { KairosEvent } from '@/lib/events';
import { isRecentMascotEvent, mascotCueForEvent } from '@/components/motion/mascotFeedback';

const event = (overrides: Partial<KairosEvent> = {}): KairosEvent => ({
  id: 'e1', at: new Date(10_000).toISOString(), kind: 'task.status', entity: 'task', entityId: 't1', source: 'user', level: 2,
  data: { from: 'todo', to: 'completed' }, ...overrides,
});

describe('mascot feedback cues', () => {
  it('celebrates completed tasks and habits, but ignores reversals and non-user events', () => {
    expect(mascotCueForEvent(event())).toBe('task-done');
    expect(mascotCueForEvent(event({ kind: 'task.status', data: { to: 'todo' } }))).toBeNull();
    expect(mascotCueForEvent(event({ source: 'automation' }))).toBeNull();
    expect(mascotCueForEvent(event({ source: 'undo' }))).toBeNull();
    expect(mascotCueForEvent(event({ source: 'system' }))).toBeNull();
    expect(mascotCueForEvent(event({ kind: 'habit.logged', entity: 'habitLog', data: { status: 'completed' } }))).toBe('habit-done');
    expect(mascotCueForEvent(event({ kind: 'habit.logged', entity: 'habitLog', data: { status: 'partial' } }))).toBeNull();
    expect(mascotCueForEvent(event({ kind: 'habit.logged', entity: 'habitLog', data: { status: 'missed' } }))).toBeNull();
  });

  it('celebrates substantial focus sessions and ignores invalid or stale timestamps', () => {
    expect(mascotCueForEvent(event({ kind: 'focus.recorded', entity: 'focusSession', data: { minutes: 25 } }))).toBe('focus-finished');
    expect(mascotCueForEvent(event({ kind: 'focus.recorded', entity: 'focusSession', data: { minutes: 2 } }))).toBeNull();
    expect(mascotCueForEvent(event({ kind: 'goal.updated', entity: 'goal', data: { completed: true } }))).toBe('goal-done');
    expect(mascotCueForEvent(event({ kind: 'goal.updated', entity: 'goal', data: { completed: false } }))).toBeNull();
    expect(mascotCueForEvent(event({ kind: 'stage.toggled', entity: 'project', data: { done: true } }))).toBe('project-stage-done');
    expect(mascotCueForEvent(event({ kind: 'stage.toggled', entity: 'project', data: { done: false } }))).toBeNull();
    expect(isRecentMascotEvent(event(), 14_999)).toBe(true);
    expect(isRecentMascotEvent(event(), 15_000)).toBe(true);
    expect(isRecentMascotEvent(event(), 15_001)).toBe(false);
    expect(isRecentMascotEvent(event(), 9_999)).toBe(false);
    expect(isRecentMascotEvent(event({ at: 'invalid' }), 12_000)).toBe(false);
  });
});
