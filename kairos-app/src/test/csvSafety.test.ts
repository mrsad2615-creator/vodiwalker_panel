import { describe, expect, it } from 'vitest';
import { focusSessionsToCsv, habitLogsToCsv, tasksToCsv } from '@/lib/csv';
import type { FocusSession, Habit, HabitLog, Task } from '@/types/domain';

describe('spreadsheet export safety', () => {
  it('prefixes formula-like text, control characters and escapes cell separators', () => {
    const row = (id: string, title: string) => ({ id, title, status: 'todo', tags: [],
      dueDate: null, dueTime: null, priority: 'low', quadrant: 'q1', category: 'work',
      completedDate: null, postponeCount: 0, createdAt: '2026-01-01' } as unknown as Task);
    const csv = tasksToCsv([row('1', '=1+1'), row('2', '  +1'), row('3', '\t@SUM(1,1)'),
      row('4', '＝1+1'), row('5', 'safe,"=1+1'), row('6', 'عادی')]);
    expect(csv).toContain('"\'=1+1"');
    expect(csv).toContain('"\'  +1"');
    expect(csv).toContain('"\'\t@SUM(1,1)"');
    expect(csv).toContain('"\'＝1+1"');
    expect(csv).toContain('"safe,""=1+1"');
    expect(csv).toContain('عادی');
  });

  it('protects habit names and notes without changing negative numeric values', () => {
    const csv = habitLogsToCsv([{ id: 'h', name: '@name' } as Habit], [
      { habitId: 'h', dateKey: '2026-01-01', status: 'partial', value: -1, note: '=1+1' } as HabitLog,
    ]);
    expect(csv).toContain('"\'@name",partial,-1,"\'=1+1"');
  });

  it('adds seconds at the end while retaining the old columns and historical fallback', () => {
    const csv = focusSessionsToCsv([{ dateKey: '2026-01-01', mode: 'free', durationMinutes: 2,
      durationSeconds: 90, taskId: null, startedAt: '2026-01-01' },
      { dateKey: '2026-01-02', mode: 'free', durationMinutes: 3, taskId: null,
        startedAt: '2026-01-02' }] as FocusSession[]);
    expect(csv).toContain('date,mode,minutes,task_id,started_at,seconds');
    expect(csv).toContain('2026-01-01,free,2,,2026-01-01,90');
    expect(csv).toContain('2026-01-02,free,3,,2026-01-02,180');
  });
});
