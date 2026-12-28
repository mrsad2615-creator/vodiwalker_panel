import { describe, expect, it } from 'vitest';
import type { FocusSession, Habit, HabitLog, Task } from '@/types/domain';
import { parseCapture } from '@/lib/quickCapture';
import { freeWindow, rankNextSteps, taskClock } from '@/lib/nextStep';
import { buildBriefing, dayPhase } from '@/lib/briefing';
import {
  DEFAULT_BLOCK_ORDER,
  isValidHomeBoard,
  moveBlock,
  normalizeHomeBoard,
  toggleBlock,
  top3For,
  visibleBlocks,
} from '@/lib/homeLayout';
import { restorableSettings } from '@/lib/backupSettings';
import { durationParts } from '@/lib/numeralScript';

/**
 * «فرمانگاه امروز» (R32): the pure parts of Home's command center — the Persian
 * sentence reader, the next-step ranking, the morning/evening briefing and the
 * personal board — pinned on a fixed clock: Thursday 17 Dec 2026 (26 Azar 1405).
 */

const NOW = new Date(2026, 11, 17, 10, 0);
const TODAY = '2026-12-17';

const HABIT_REFS = [
  { id: 'h1', name: 'آب', trackingMode: 'quantitative' as const, targetValue: 8, unit: 'لیوان' },
  { id: 'h2', name: 'ورزش', trackingMode: 'boolean' as const, targetValue: 1 },
];

function task(overrides: Partial<Task> & { id: string }): Task {
  return {
    title: overrides.id,
    description: '',
    dueDate: TODAY,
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
    createdAt: '2026-12-01T08:00:00.000Z',
    updatedAt: '2026-12-01T08:00:00.000Z',
    completedDate: null,
    completedAt: null,
    ...overrides,
  };
}

function habit(overrides: Partial<Habit> & { id: string }): Habit {
  return {
    name: overrides.id,
    description: '',
    icon: 'book',
    accentColor: 'violet',
    scheduleType: 'daily',
    scheduledDays: [],
    weeklyTarget: 7,
    trackingMode: 'boolean',
    targetValue: 1,
    unit: '',
    reminderTime: null,
    archived: false,
    startDate: '2026-12-01',
    createdAt: '2026-12-01T08:00:00.000Z',
    updatedAt: '2026-12-01T08:00:00.000Z',
    ...overrides,
  };
}

const read = (text: string, now = NOW) => parseCapture(text, { now, habits: HABIT_REFS });

describe('quick capture reads a Persian sentence', () => {
  it.each([
    ['فردا ساعت ۵ جلسه', { kind: 'task', title: 'جلسه', dueDate: '2026-12-18', dueTime: '17:00' }],
    ['پس‌فردا ۹ صبح دندانپزشکی فوری', { kind: 'task', dueDate: '2026-12-19', dueTime: '09:00', priority: 'high' }],
    ['امشب ساعت ۱۰ زنگ به مامان', { kind: 'task', dueDate: '2026-12-17', dueTime: '22:00' }],
    ['جمعه خرید', { kind: 'task', title: 'خرید', dueDate: '2026-12-18' }],
    ['شنبه هفته بعد ارائه', { kind: 'task', dueDate: '2026-12-19' }],
    ['یک‌شنبه ساعت ۳ و نیم کلاس', { kind: 'task', dueDate: '2026-12-20', dueTime: '15:30' }],
    ['۵ دی تمدید بیمه', { kind: 'task', dueDate: '2026-12-26' }],
    ['سه روز دیگه تحویل پروژه مهم', { kind: 'task', title: 'تحویل پروژه', dueDate: '2026-12-20', priority: 'high' }],
    ['ربع به ۷ عصر شام', { kind: 'task', dueTime: '18:45' }],
    ['ساعت ۸ شب تماس', { kind: 'task', dueTime: '20:00' }],
    ['فردا صبح دویدن', { kind: 'task', dueDate: '2026-12-18', dueTime: '09:00' }],
    ['خرید نان', { kind: 'task', title: 'خرید نان', dueDate: null, dueTime: null }],
  ])('«%s» becomes a task', (text, expected) => {
    expect(read(text)).toMatchObject(expected);
  });

  it('starts focus with or without a length, and keeps a dated focus as a task', () => {
    expect(read('تمرکز ۴۵ دقیقه روی گزارش')).toMatchObject({ kind: 'focus', minutes: 45, title: 'گزارش' });
    expect(read('۲۵ دقیقه‌ای تمرکز')).toMatchObject({ kind: 'focus', minutes: 25 });
    expect(read('فردا تمرکز روی پایان‌نامه')).toMatchObject({ kind: 'task', dueDate: '2026-12-18' });
  });

  it('logs a known habit (with an amount for a counted one)', () => {
    expect(read('۲ لیوان آب')).toMatchObject({ kind: 'habit', habitId: 'h1', habitValue: 2 });
    expect(read('امروز ورزش کردم')).toMatchObject({ kind: 'habit', habitId: 'h2' });
  });

  it('keeps a lived moment as a journal moment, word for word', () => {
    expect(read('امروز جلسه خوبی داشتم')).toMatchObject({ kind: 'moment' });
    expect(read('ایده: اپ سفر')).toMatchObject({ kind: 'moment', momentKind: 'idea' });
  });

  it('marks what it understood, so the preview can show it', () => {
    const result = read('فردا ساعت ۵ جلسه');
    expect(result.tokens.map((token) => token.role)).toEqual(expect.arrayContaining(['date', 'time']));
  });
});

describe('the next step', () => {
  const base = { habits: [] as Habit[], habitLogs: [] as HabitLog[], sessions: [] as FocusSession[], todayKey: TODAY, now: NOW, focusGoalMinutes: 0 };

  it('puts a soon-timed, important task first and says why', () => {
    const steps = rankNextSteps({
      ...base,
      tasks: [
        task({ id: 'later', title: 'بعداً', priority: 'low', quadrant: 'q4' }),
        task({ id: 'soon', title: 'جلسه', priority: 'high', quadrant: 'q1', dueTime: '10:30' }),
      ],
    });
    expect(steps[0]).toMatchObject({ kind: 'task', taskId: 'soon' });
    expect(steps[0].reasons.join(' ')).toContain('دقیقهٔ دیگر');
  });

  it('counts overdue days the right way round and ranks them up', () => {
    const steps = rankNextSteps({
      ...base,
      tasks: [task({ id: 'today', title: 'امروز' }), task({ id: 'old', title: 'قدیمی', dueDate: '2026-12-14' })],
    });
    expect(steps[0].taskId).toBe('old');
    expect(steps[0].reasons[0]).toBe('۳ روز عقب افتاده');
  });

  it('lifts last evening\'s picks and lowers a task still waiting on another', () => {
    const steps = rankNextSteps({
      ...base,
      top3: ['picked'],
      tasks: [
        task({ id: 'blocker', title: 'پیش‌نیاز', priority: 'low' }),
        task({ id: 'waits', title: 'منتظر', priority: 'high', quadrant: 'q1', dependsOn: ['blocker'] }),
        task({ id: 'picked', title: 'انتخاب‌شده', priority: 'low', quadrant: 'q3' }),
      ],
    });
    expect(steps[0].taskId).toBe('picked');
    const waits = steps.find((step) => step.taskId === 'waits');
    expect(waits?.reasons[0]).toBe('منتظر «پیش‌نیاز»');
    expect(steps.indexOf(waits!)).toBeGreaterThan(steps.findIndex((step) => step.taskId === 'blocker'));
  });

  it('prefers a task that fits the free time before the next fixed item', () => {
    const tasks = [
      task({ id: 'fixed', title: 'جلسهٔ ثابت', dueTime: '11:00', priority: 'low', quadrant: 'q4' }),
      task({ id: 'fits', title: 'کوتاه', estimateMin: 30 }),
      task({ id: 'long', title: 'بلند', estimateMin: 120 }),
    ];
    expect(freeWindow(tasks, TODAY, NOW)).toMatchObject({ minutes: 60, next: { taskId: 'fixed' } });
    const steps = rankNextSteps({ ...base, tasks });
    expect(steps.findIndex((step) => step.taskId === 'fits')).toBeLessThan(steps.findIndex((step) => step.taskId === 'long'));
  });

  it('suggests focus toward the goal, a habit due now, and the journal in the evening', () => {
    const evening = new Date(2026, 11, 17, 21, 0);
    const steps = rankNextSteps({
      ...base,
      now: evening,
      tasks: [],
      focusGoalMinutes: 60,
      habits: [habit({ id: 'read', name: 'مطالعه', reminderTime: '20:30' })],
    });
    expect(steps.map((step) => step.kind)).toEqual(expect.arrayContaining(['habit', 'focus', 'journal']));
  });

  it('asks for a first entry when there is nothing at all', () => {
    expect(rankNextSteps({ ...base, tasks: [] })).toEqual([expect.objectContaining({ kind: 'capture' })]);
  });

  it('reads a planned start before the deadline time', () => {
    expect(taskClock({ plannedStartTime: '09:30', dueTime: '17:00' })).toBe('09:30');
    expect(taskClock({ plannedStartTime: null, dueTime: '17:00' })).toBe('17:00');
  });
});

describe('the briefing', () => {
  const input = { habits: [] as Habit[], habitLogs: [] as HabitLog[], sessions: [] as FocusSession[], todayKey: TODAY, focusGoalMinutes: 60 };

  it('follows the day: morning read until 11, review from the evening', () => {
    expect(dayPhase(new Date(2026, 11, 17, 7, 0))).toBe('morning');
    expect(dayPhase(new Date(2026, 11, 17, 13, 0))).toBe('midday');
    expect(dayPhase(new Date(2026, 11, 17, 18, 0))).toBe('evening');
    expect(dayPhase(new Date(2026, 11, 17, 23, 30))).toBe('night');
  });

  it('opens the morning with today\'s load and the nearest fixed time', () => {
    const briefing = buildBriefing({
      ...input,
      now: new Date(2026, 11, 17, 8, 0),
      tasks: [task({ id: 'a', title: 'گزارش', dueTime: '09:00' }), task({ id: 'b', title: 'خرید' })],
    });
    expect(briefing.review).toBe(false);
    expect(briefing.lines.map((line) => line.text).join(' ')).toContain('نزدیک‌ترین: «گزارش» ساعت ۰۹:۰۰');
  });

  it('closes the evening with leftovers (oldest first) and three picks for tomorrow', () => {
    const briefing = buildBriefing({
      ...input,
      now: new Date(2026, 11, 17, 20, 0),
      tasks: [
        task({ id: 'today', title: 'امروز' }),
        task({ id: 'old', title: 'قدیمی', dueDate: '2026-12-15' }),
        task({ id: 'tomorrow', title: 'فردا', dueDate: '2026-12-18', priority: 'high' }),
        task({ id: 'done', title: 'تمام', status: 'completed', completedDate: TODAY }),
        task({ id: 'far', title: 'دور', dueDate: '2027-01-10' }),
      ],
    });
    expect(briefing.review).toBe(true);
    expect(briefing.tomorrowKey).toBe('2026-12-18');
    expect(briefing.leftovers.map((t) => t.id)).toEqual(['old', 'today']);
    expect(briefing.suggestedTop3.map((t) => t.id)).toEqual(['tomorrow', 'old', 'today']);
    expect(briefing.tomorrowCount).toBe(1);
  });
});

describe('the personal board', () => {
  it('repairs anything into a full, duplicate-free order', () => {
    expect(normalizeHomeBoard(undefined).order).toEqual(DEFAULT_BLOCK_ORDER);
    const repaired = normalizeHomeBoard({ order: ['goals', 'goals', 'nope', 'timeline'], hidden: ['rooms', 'x'], hero: 'galaxy' });
    expect(repaired.order.slice(0, 2)).toEqual(['goals', 'timeline']);
    expect(new Set(repaired.order).size).toBe(DEFAULT_BLOCK_ORDER.length);
    expect(repaired).toMatchObject({ hidden: ['rooms'], hero: 'today' });
  });

  it('moves, hides and filters blocks per board level', () => {
    let prefs = normalizeHomeBoard(undefined);
    prefs = moveBlock(prefs, 'goals', -1);
    expect(prefs.order.indexOf('goals')).toBe(DEFAULT_BLOCK_ORDER.indexOf('goals') - 1);
    expect(moveBlock(prefs, prefs.order[0], -1)).toBe(prefs);
    prefs = toggleBlock(prefs, 'trends');
    expect(visibleBlocks(prefs, 'cinematic')).not.toContain('trends');
    expect(visibleBlocks(prefs, 'compact')).not.toContain('goals');
    // The system panel lives in «rooms»: every level keeps it (one .hs-status per board).
    for (const level of ['cinematic', 'compact', 'detailed'] as const) expect(visibleBlocks(prefs, level)).toContain('rooms');
    expect(toggleBlock(prefs, 'trends').hidden).not.toContain('trends');
  });

  it('keeps tomorrow\'s picks only for their day, with a stable empty list', () => {
    const prefs = normalizeHomeBoard({ top3: { dateKey: '2026-12-18', ids: ['a', 'b', 'a', 'c', 'd'] } });
    expect(top3For(prefs, '2026-12-18')).toEqual(['a', 'b', 'c']);
    expect(top3For(prefs, TODAY)).toEqual([]);
    expect(top3For(prefs, TODAY)).toBe(top3For(prefs, '2026-12-19'));
  });

  it('travels in a backup, and a damaged board refuses the file like any bad setting', () => {
    const board = normalizeHomeBoard({ hero: 'week', hidden: ['goals'] });
    expect(isValidHomeBoard(board)).toBe(true);
    expect(restorableSettings({ homeBoard: board }).homeBoard).toEqual(board);
    expect(restorableSettings({ homeMode: 'compact' })).not.toHaveProperty('homeBoard');
    expect(() => restorableSettings({ homeBoard: { order: ['timeline', 'timeline'], hidden: [], hero: 'today' } })).toThrow('invalid-backup-settings');
    expect(() => restorableSettings({ homeBoard: { ...board, hero: 'galaxy' } })).toThrow('invalid-backup-settings');
  });
});

describe('Home numerals', () => {
  it('reads durations in Persian on Home and keeps the Latin compact form elsewhere', () => {
    expect(durationParts('persian', 45)).toEqual({ value: '۴۵', unit: 'دقیقه' });
    expect(durationParts('persian', 70)).toEqual({ value: '۱:۱۰', unit: 'ساعت' });
    expect(durationParts('persian', 120)).toEqual({ value: '۲', unit: 'ساعت' });
    expect(durationParts('latin', 70)).toEqual({ value: '1h 10m', unit: '' });
  });
});
