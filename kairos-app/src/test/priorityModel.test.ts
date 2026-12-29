import { describe, expect, it } from 'vitest';
import type { Task } from '@/types/domain';
import {
  assessTask, dependencyCandidates, explainAssessment, rankTasks, recommendNext, workloadToday,
} from '@/lib/priorityModel';

const TODAY = '2026-12-20';
const NOW = new Date(2026, 11, 20, 10, 0);

function task(id: string, overrides: Partial<Task> = {}): Task {
  return {
    id, title: id, description: '', status: 'todo', quadrant: 'q2', priority: 'medium', category: 'work', tags: [],
    subtasks: [], dueDate: null, dueTime: null, plannedStartTime: null, recurrence: 'none', reminderEnabled: false,
    reminderOffsetMin: 0, archived: false, postponeCount: 0, completedAt: null, completedDate: null,
    createdAt: '2026-12-01T08:00:00.000Z', updatedAt: '2026-12-01T08:00:00.000Z',
    ...overrides,
  } as Task;
}

const ctx = { todayKey: TODAY, now: NOW };

describe('priority model', () => {
  it('puts an overdue important task in «now» and says why, in the user\'s terms', () => {
    const overdue = task('report', { quadrant: 'q1', priority: 'high', dueDate: '2026-12-17' });
    const result = assessTask(overdue, [overdue], ctx);
    expect(result.band).toBe('now');
    expect(result.overdueDays).toBe(3);
    expect(result.factors.map((factor) => factor.id)).toEqual(expect.arrayContaining(['quadrant', 'priority', 'deadline']));
    expect(result.factors.find((factor) => factor.id === 'deadline')?.label).toBe('۳ روز از موعد گذشته');
    expect(explainAssessment(result)).toContain('روز از موعد گذشته');
  });

  it('scores are the sum of the listed factors, so the explanation is the whole story', () => {
    const row = task('a', { quadrant: 'q2', priority: 'high', dueDate: TODAY, status: 'in_progress', estimateMin: 15 });
    const result = assessTask(row, [row], ctx);
    const sum = result.factors.reduce((total, factor) => total + factor.points, 0);
    expect(result.score).toBe(Math.round(Math.min(100, sum)));
  });

  it('marks a task waiting on an open task as blocked, names the blocker and lifts the blocker', () => {
    const blocker = task('design', { dueDate: '2026-12-25' });
    const waiting = task('build', { quadrant: 'q1', priority: 'high', dueDate: TODAY, dependsOn: ['design'] });
    const ranked = rankTasks([blocker, waiting], ctx);
    const assessed = ranked.find((row) => row.task.id === 'build')!;
    expect(assessed.band).toBe('blocked');
    expect(assessed.factors[0]).toMatchObject({ id: 'blocked', label: 'منتظر «design»' });
    expect(assessed.blockedBy.map((row) => row.id)).toEqual(['design']);
    expect(ranked.find((row) => row.task.id === 'design')!.factors.some((factor) => factor.id === 'unblocks')).toBe(true);
    // The recommendation never points at something that cannot start.
    expect(recommendNext([blocker, waiting], ctx)?.task.id).toBe('design');

    const done = { ...blocker, status: 'completed' as const, completedDate: TODAY };
    expect(assessTask(waiting, [done, waiting], ctx).band).not.toBe('blocked');
  });

  it('ranks open tasks only, highest score first, and never edits a task', () => {
    const tasks = [
      task('low', { quadrant: 'q4', priority: 'low' }),
      task('soon', { quadrant: 'q2', dueDate: '2026-12-21' }),
      task('urgent', { quadrant: 'q1', priority: 'high', dueDate: TODAY }),
      task('finished', { status: 'completed', completedDate: TODAY }),
      task('archived', { archived: true, quadrant: 'q1' }),
    ];
    const before = JSON.stringify(tasks);
    const ranked = rankTasks(tasks, ctx);
    expect(ranked.map((row) => row.task.id)).toEqual(['urgent', 'soon', 'low']);
    expect(JSON.stringify(tasks)).toBe(before);
  });

  it('lets low-value work wait on an overloaded day, and counts unestimated work honestly', () => {
    const heavy = Array.from({ length: 9 }, (_, index) => task(`due${index}`, { dueDate: TODAY, estimateMin: 30 }));
    const optional = task('optional', { quadrant: 'q4', priority: 'low', dueDate: '2026-12-28' });
    const load = workloadToday([...heavy, optional], TODAY, 240);
    expect(load).toMatchObject({ plannedMinutes: 270, overloaded: true, unestimated: 0 });
    const result = assessTask(optional, [...heavy, optional], { ...ctx, capacityMinutes: 240 });
    expect(result.factors.find((factor) => factor.id === 'workload')?.points).toBe(-8);

    const unestimated = workloadToday([task('x', { dueDate: TODAY })], TODAY, 240);
    expect(unestimated).toMatchObject({ plannedMinutes: 30, unestimated: 1, overloaded: false });
  });

  it('records postponement as a reason, not a penalty that hides the task', () => {
    const row = task('dodged', { postponeCount: 4, dueDate: TODAY });
    const result = assessTask(row, [row], ctx);
    expect(result.factors.find((factor) => factor.id === 'postponed')).toMatchObject({ label: '۴ بار عقب افتاده', tone: 'hold' });
    expect(result.score).toBeGreaterThan(0);
  });

  it('offers only dependencies that cannot form a cycle', () => {
    const a = task('a', { dependsOn: ['b'] });
    const b = task('b', { dependsOn: ['c'] });
    const c = task('c');
    const d = task('d', { status: 'completed' });
    // c may not wait on a or b: both already wait on c (b directly, a through b).
    expect(dependencyCandidates('c', [a, b, c, d]).map((row) => row.id)).toEqual([]);
    expect(dependencyCandidates('a', [a, b, c, d]).map((row) => row.id)).toEqual(['b', 'c']);
    // A task that is not saved yet cannot close a loop; completed tasks are never offered.
    expect(dependencyCandidates(null, [a, b, c, d]).map((row) => row.id)).toEqual(['a', 'b', 'c']);
  });
});
