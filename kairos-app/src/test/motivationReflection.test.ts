import { describe, expect, it } from 'vitest';
import { recentReflection } from '@/lib/motivation';
import type { FocusSession, HabitLog, Task } from '@/types/domain';

describe('recent personal reflection', () => {
  it('counts only real visible records within the stated seven-day range', () => {
    const result = recentReflection({ todayKey: '2026-06-10',
      tasks: [
        { id: '1', status: 'completed', completedDate: '2026-06-04' },
        { id: '2', status: 'completed', completedDate: '2026-06-03' },
        { id: '3', status: 'todo', completedDate: '2026-06-10' },
      ] as Task[],
      sessions: [
        { dateKey: '2026-06-10', durationSeconds: 90, durationMinutes: 2 },
        { dateKey: '2026-06-11', durationSeconds: 500, durationMinutes: 8 },
        { dateKey: '2026-06-06', durationMinutes: 3 },
      ] as FocusSession[],
      habitLogs: [
        { dateKey: '2026-06-05', status: 'completed' },
        { dateKey: '2026-06-10', status: 'partial' },
      ] as HabitLog[],
    });
    expect(result).toEqual({ start: '2026-06-04', end: '2026-06-10', taskCount: 1, sessionCount: 2, focusSeconds: 270, habitCount: 1 });
  });
  it('keeps an empty record set separate from a claim of no activity', () => {
    expect(recentReflection({ todayKey: '2026-06-10', tasks: [], sessions: [], habitLogs: [] })).toMatchObject({ taskCount: 0, sessionCount: 0, habitCount: 0 });
  });
});
