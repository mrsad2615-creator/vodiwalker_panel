import { readFileSync } from 'node:fs';
import { join } from 'node:path';
import { describe, expect, it } from 'vitest';
import type { FocusSession, Habit, HabitLog, KnowledgeNote, NavTab, Project, ProjectStage, Task } from '@/types/domain';
import { addDays, getTodayKey } from '@/lib/date';
import { resolveMotion } from '@/lib/motionGovernor';
import { INTEL_LIMIT, largestFreeWindow, rankTasks, sectionIntel, type IntelInput, type IntelKind } from '@/lib/sectionIntel';

/**
 * The smart lens is pure arithmetic over local rows. Every test passes a fixed
 * `now`, so the same rows always give the same signals.
 */

const NOW = new Date(2026, 11, 18, 14, 0); // Thursday 18 Dec 2026, 14:00 local
const TODAY = getTodayKey(NOW);
const at = (dayOffset: number, hour: number, minute = 0) => {
  const date = new Date(2026, 11, 18 + dayOffset, hour, minute);
  return date.toISOString();
};

let seq = 0;
function task(patch: Partial<Task> = {}): Task {
  seq += 1;
  return {
    id: `t${seq}`,
    title: `کار ${seq}`,
    description: '',
    dueDate: null,
    dueTime: null,
    priority: 'medium',
    quadrant: 'q2',
    category: 'work',
    tags: [],
    status: 'todo',
    subtasks: [],
    recurrence: 'none',
    reminderEnabled: false,
    reminderOffsetMin: 0,
    archived: false,
    postponeCount: 0,
    createdAt: at(-20, 9),
    updatedAt: at(-1, 9),
    completedDate: null,
    completedAt: null,
    ...patch,
  };
}

function done(dayOffset: number, hour = 10, patch: Partial<Task> = {}): Task {
  return task({ status: 'completed', completedDate: addDays(TODAY, dayOffset), completedAt: at(dayOffset, hour), ...patch });
}

function habit(patch: Partial<Habit> = {}): Habit {
  seq += 1;
  return {
    id: `h${seq}`,
    name: `عادت ${seq}`,
    description: '',
    icon: 'droplets',
    accentColor: 'var(--accent)',
    scheduleType: 'daily',
    scheduledDays: [0, 1, 2, 3, 4, 5, 6],
    weeklyTarget: 7,
    trackingMode: 'boolean',
    targetValue: 1,
    unit: '',
    reminderTime: null,
    archived: false,
    startDate: addDays(TODAY, -90),
    createdAt: at(-90, 8),
    updatedAt: at(-90, 8),
    ...patch,
  };
}

const log = (habitId: string, dayOffset: number, hour: number): HabitLog => ({
  id: `${habitId}::${addDays(TODAY, dayOffset)}`,
  habitId,
  dateKey: addDays(TODAY, dayOffset),
  status: 'completed',
  value: 1,
  updatedAt: at(dayOffset, hour),
});

function session(dayOffset: number, hour: number, minutes: number, completedNaturally = true): FocusSession {
  seq += 1;
  return {
    id: `s${seq}`,
    mode: 'pomodoro',
    durationMinutes: minutes,
    durationSeconds: minutes * 60,
    dateKey: addDays(TODAY, dayOffset),
    taskId: null,
    taskTitleSnapshot: null,
    completedNaturally,
    startedAt: at(dayOffset, hour),
    endedAt: at(dayOffset, hour, minutes),
  };
}

function input(patch: Partial<IntelInput> = {}): IntelInput {
  return {
    now: NOW,
    todayKey: TODAY,
    tasks: [],
    habits: [],
    habitLogs: [],
    sessions: [],
    projects: [],
    stages: [],
    notes: [],
    settings: { dailyTaskGoal: 5, dailyFocusGoalMinutes: 120, notificationsEnabled: true, motivationFavorites: [] },
    ...patch,
  };
}

const ROOMS: NavTab[] = ['dashboard', 'planner', 'assistant', 'tasks', 'habits', 'focus', 'motivation', 'projects', 'calendar', 'analytics', 'settings', 'knowledge'];
const ORDER: Record<IntelKind, number> = { alert: 0, suggestion: 1, forecast: 2, pattern: 3, learning: 4 };

describe('smart lens contract', () => {
  it.each(ROOMS)('%s: explains itself even with an empty database', (room) => {
    const signals = sectionIntel(room, input({ motion: resolveMotion('auto') }));
    expect(signals.length).toBeGreaterThan(0);
    expect(signals.length).toBeLessThanOrEqual(INTEL_LIMIT);
    for (const signal of signals) {
      expect(signal.title.trim()).not.toBe('');
      expect(signal.detail.trim()).not.toBe('');
      expect(signal.why.trim()).not.toBe('');
      if (signal.meter !== undefined) {
        expect(signal.meter).toBeGreaterThanOrEqual(0);
        expect(signal.meter).toBeLessThanOrEqual(1);
      }
      // Persian digits only in the text the user reads.
      expect(`${signal.title} ${signal.detail}`).not.toMatch(/[0-9]/);
    }
    expect(new Set(signals.map((signal) => signal.id)).size).toBe(signals.length);
  });

  it('orders the most actionable signals first and caps the list', () => {
    const rich = input({
      tasks: [task({ dueDate: addDays(TODAY, -3), title: 'گزارش' }), ...Array.from({ length: 6 }, (_, i) => done(-1 - i)), task({ updatedAt: at(-30, 9) })],
    });
    for (const room of ROOMS) {
      const kinds = sectionIntel(room, rich).map((signal) => ORDER[signal.kind]);
      expect([...kinds].sort((a, b) => a - b)).toEqual(kinds);
    }
  });

  it('is pure: the same rows and the same moment give the same answer', () => {
    const rows = input({ tasks: [task({ dueDate: TODAY, priority: 'high' }), done(-2), done(-4)], sessions: [session(-1, 9, 25)] });
    for (const room of ROOMS) expect(sectionIntel(room, rows)).toEqual(sectionIntel(room, rows));
  });

  it('never reaches for the network or the clock', () => {
    const files = ['lib/sectionIntel.ts', 'lib/motionGovernor.ts', 'lib/battery.ts', 'components/intel/SmartLens.tsx'];
    for (const file of files) {
      const code = readFileSync(join(process.cwd(), 'src', file), 'utf8');
      // Code only: a URL in a string literal would be a request target; comments may cite specs.
      expect(code).not.toMatch(/\bfetch\s*\(|XMLHttpRequest|WebSocket|sendBeacon|EventSource|['"`]https?:\/\//);
    }
    const engine = readFileSync(join(process.cwd(), 'src/lib/sectionIntel.ts'), 'utf8');
    expect(engine).not.toMatch(/Date\.now\(|new Date\(\)|Math\.random/);
  });
});

describe('room engines', () => {
  it('the tasks lens starts with the oldest overdue task; the assistant digest raises overdue work as an alert', () => {
    const rows = input({ tasks: [task({ dueDate: addDays(TODAY, -5), title: 'تمدید بیمه' }), task({ dueDate: addDays(TODAY, -1) }), task({ dueDate: TODAY })] });
    const tasksLens = sectionIntel('tasks', rows);
    expect(tasksLens[0].kind).toBe('suggestion');
    expect(tasksLens[0].title).toContain('تمدید بیمه');
    const assistant = sectionIntel('assistant', rows);
    const overdue = assistant.find((signal) => signal.id === 'digest-overdue');
    expect(overdue?.kind).toBe('alert');
    expect(overdue?.title).toContain('۲');
    expect(overdue?.detail).toContain('تمدید بیمه');
  });

  it('ranks the next task by due date, priority and state, with the reasons spelled out', () => {
    const later = task({ dueDate: addDays(TODAY, 6), priority: 'low', title: 'بعداً' });
    const urgent = task({ dueDate: TODAY, priority: 'high', quadrant: 'q1', title: 'فوری' });
    const started = task({ status: 'in_progress', title: 'نیمه‌کاره' });
    const ranked = rankTasks([later, started, urgent], TODAY, NOW);
    expect(ranked.map((pick) => pick.task.title)).toEqual(['فوری', 'نیمه‌کاره', 'بعداً']);
    expect(ranked[0].reasons).toEqual(expect.arrayContaining(['سررسید امروز', 'اولویت بالا', 'فوری و مهم']));
    const home = sectionIntel('dashboard', input({ tasks: [later, started, urgent] }));
    expect(home.find((signal) => signal.id === 'next-task')?.title).toContain('فوری');
  });

  it('warns about a habit that is usually done by now and is not yet logged today', () => {
    const water = habit({ name: 'آب کافی' });
    const logs = [-1, -2, -3, -4, -5].map((day) => log(water.id, day, 9));
    const signals = sectionIntel('habits', input({ habits: [water], habitLogs: logs }));
    expect(signals[0]).toMatchObject({ id: 'habit-risk', kind: 'alert' });
    expect(signals[0].title).toContain('آب کافی');
    expect(signals[0].title).toContain('۹');
    // Logged today: no warning.
    const calm = sectionIntel('habits', input({ habits: [water], habitLogs: [...logs, log(water.id, 0, 8)] }));
    expect(calm.some((signal) => signal.id === 'habit-risk')).toBe(false);
  });

  it('forecasts a late project from its real pace and names the next stage', () => {
    const project: Project = { id: 'p1', goalId: null, title: 'وب‌سایت', description: '', category: 'work', status: 'active', startDate: addDays(TODAY, -40), dueDate: addDays(TODAY, 7), createdAt: at(-40, 9), updatedAt: at(-1, 9) };
    const stage = (order: number, isDone: boolean, completedDay?: number): ProjectStage => ({
      id: `st${order}`, projectId: 'p1', title: `مرحله ${order}`, kind: 'stage', order, weight: 1, done: isDone, dueDate: null,
      completedAt: completedDay === undefined ? null : at(completedDay, 12), createdAt: at(-40, 9), updatedAt: at(-1, 9),
    });
    const stages = [stage(1, true, -20), stage(2, false), stage(3, false), stage(4, false), stage(5, false), stage(6, false)];
    const signals = sectionIntel('projects', input({ projects: [project], stages }));
    expect(signals[0]).toMatchObject({ id: 'project-eta', kind: 'alert' });
    expect(signals[0].title).toContain('دیر می‌رسد');
    expect(signals.find((signal) => signal.id === 'project-next-step')?.title).toContain('مرحله 2');
  });

  it('learns the ideal focus length from sessions finished naturally', () => {
    const sessions = [-1, -2, -3, -4, -5, -6].map((day) => session(day, 9, 50));
    const signals = sectionIntel('focus', input({ sessions }));
    const ideal = signals.find((signal) => signal.id === 'ideal-length');
    expect(ideal?.kind).toBe('suggestion');
    expect(ideal?.title).toContain('۵۰');
    const thin = sectionIntel('focus', input({ sessions: sessions.slice(0, 2) }));
    expect(thin.find((signal) => signal.id === 'ideal-length')?.kind).toBe('learning');
  });

  it('finds the largest free window between timed tasks and flags overlaps', () => {
    expect(largestFreeWindow([{ start: 15 * 60, end: 16 * 60, title: 'a' }], 14 * 60)).toEqual({ start: 16 * 60, end: 22 * 60 });
    const rows = input({ tasks: [task({ dueDate: TODAY, dueTime: '15:00', estimateMin: 60 }), task({ dueDate: TODAY, dueTime: '15:30', estimateMin: 30 })] });
    const signals = sectionIntel('calendar', rows);
    expect(signals[0]).toMatchObject({ id: 'overlap', kind: 'alert' });
    expect(signals.find((signal) => signal.id === 'free-window')?.title).toContain('۱۶:۰۰');
  });

  it('warns when the day is planned beyond the measured capacity and suggests what to move', () => {
    const sessions = [-1, -2, -3, -4].map((day) => session(day, 9, 60));
    const today = [task({ dueDate: TODAY, estimateMin: 90, title: 'طولانی' }), task({ dueDate: TODAY, estimateMin: 45, priority: 'high' })];
    const signals = sectionIntel('planner', input({ tasks: today, sessions }));
    expect(signals[0]).toMatchObject({ id: 'capacity', kind: 'alert' });
    expect(signals.find((signal) => signal.id === 'move-task')?.title).toContain('طولانی');
  });

  it('rediscovers an old, connected note and spots tags that travel together', () => {
    const note = (id: string, tags: string[], dayOffset: number): KnowledgeNote => ({ id, title: `یادداشت ${id}`, content: '', tags, pinned: false, createdAt: at(dayOffset, 9), updatedAt: at(dayOffset, 9) });
    const notes = [note('a', ['مطالعه', 'روش'], -40), note('b', ['مطالعه', 'روش'], -2), note('c', ['ایده'], -1)];
    const signals = sectionIntel('knowledge', input({ notes }));
    expect(signals.find((signal) => signal.id === 'rediscover')?.title).toContain('یادداشت a');
    expect(signals.find((signal) => signal.id === 'tag-bond')?.title).toContain('۲');
  });

  it('tells Settings what the battery governor will do next', () => {
    const low = sectionIntel('settings', input({ motion: resolveMotion('auto', { supported: true, level: 0.22, charging: false }) }));
    expect(low[0]).toMatchObject({ id: 'motion-governor', kind: 'alert' });
    expect(low[0].detail).toContain('۲۲٪');
    const ok = sectionIntel('settings', input({ motion: resolveMotion('auto', { supported: true, level: 0.8, charging: false }) }));
    expect(ok.find((signal) => signal.id === 'motion-governor')?.kind).toBe('forecast');
  });

  it('flags reminders that can never arrive because notifications are off', () => {
    const rows = input({ tasks: [task({ reminderEnabled: true, dueDate: TODAY, dueTime: '18:00' })], settings: { dailyTaskGoal: 5, dailyFocusGoalMinutes: 120, notificationsEnabled: false } });
    expect(sectionIntel('settings', rows)[0]).toMatchObject({ id: 'silent-reminders', kind: 'alert' });
  });
});
