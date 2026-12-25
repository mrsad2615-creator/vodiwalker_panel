import { describe, expect, it } from 'vitest';
import type { FocusSession, Goal, Habit, HabitLog, KairosReminder, Task } from '@/types/domain';
import { buildAgendaSnapshot, EMPTY_AGENDA, type AgendaInput } from '@/lib/widgetAgenda';
import { buildWidgetSnapshot } from '@/lib/widgetSnapshot';
import { rankTasks } from '@/lib/priorityModel';
import { widgetDestination, widgetRoomLink } from '@/components/settings/WidgetSync';

// Saturday 2026-12-19, 10:00 local.
const NOW = new Date(2026, 11, 19, 10, 0);
const TODAY = '2026-12-19';

function task(id: string, overrides: Partial<Task> = {}): Task {
  return {
    id, title: `کار ${id}`, description: '', status: 'todo', quadrant: 'q2', priority: 'medium', category: 'work', tags: [],
    subtasks: [], dueDate: TODAY, dueTime: null, plannedStartTime: null, recurrence: 'none', reminderEnabled: false,
    reminderOffsetMin: 0, archived: false, postponeCount: 0, completedAt: null, completedDate: null, createdAt: '', updatedAt: '',
    ...overrides,
  } as Task;
}

function habit(id: string, overrides: Partial<Habit> = {}): Habit {
  return {
    id, name: `عادت ${id}`, description: '', icon: 'brain', accentColor: '#6D4AFF', scheduleType: 'daily',
    scheduledDays: [0, 1, 2, 3, 4, 5, 6], weeklyTarget: 7, trackingMode: 'boolean', targetValue: 1, unit: 'بار',
    reminderTime: null, archived: false, startDate: '2026-11-01', createdAt: '', updatedAt: '', ...overrides,
  } as Habit;
}

function log(habitId: string, status: HabitLog['status'], dateKey = TODAY): HabitLog {
  return { id: `${habitId}::${dateKey}`, habitId, dateKey, status, value: status === 'completed' ? 1 : 0, updatedAt: '' } as HabitLog;
}

function session(id: string, dateKey: string, seconds: number, sample = false): FocusSession {
  return {
    id, mode: 'pomodoro', durationMinutes: Math.round(seconds / 60), durationSeconds: seconds, dateKey, taskId: null,
    taskTitleSnapshot: null, completedNaturally: true, startedAt: '', endedAt: '', ...(sample ? { sample: true } : {}),
  } as FocusSession;
}

function reminder(id: string, time: string, overrides: Partial<KairosReminder> = {}): KairosReminder {
  return {
    id, title: `یادآور ${id}`, note: '', dateKey: TODAY, time, repeat: 'none', priority: 'normal',
    active: true, snoozedUntil: null, postponeCount: 0, doneCount: 0, lastDoneAt: null, createdAt: '', updatedAt: '',
    ...overrides,
  } as KairosReminder;
}

function input(overrides: Partial<AgendaInput> = {}): AgendaInput {
  return {
    tasks: [], habits: [], habitLogs: [], focusSessions: [], goals: [], reminders: [],
    settings: { dailyFocusGoalMinutes: 120, notificationsEnabled: true },
    day: TODAY, now: NOW, showTitles: true, sampleVisible: true, ...overrides,
  };
}

describe('«امروز در یک نگاه» widget agenda', () => {
  it('picks the task the tasks room puts on top, says why, and never offers a blocked one', () => {
    const tasks = [
      task('a', { quadrant: 'q4', priority: 'low', dueDate: null }),
      task('b', { quadrant: 'q1', priority: 'high', dueDate: '2026-12-17' }),
      task('c', { quadrant: 'q1', priority: 'high', dueDate: '2026-12-16', dependsOn: ['b'] } as Partial<Task>),
    ];
    const agenda = buildAgendaSnapshot(input({ tasks }));
    const room = rankTasks(tasks, { todayKey: TODAY, goals: [], capacityMinutes: 120 }).find((row) => row.band !== 'blocked');
    expect(agenda.next?.title).toBe(room?.task.title);
    expect(agenda.next?.title).toBe('کار b');
    expect(agenda.next?.band).toBe('now');
    expect(agenda.next?.why).toContain('روز از موعد گذشته');
    expect(buildAgendaSnapshot(input({ tasks: [task('x', { status: 'completed' })] })).next).toBeNull();
  });

  it('counts habits by Home’s rule and lists the ones still to do first', () => {
    const habits = [
      habit('done'), habit('half', { trackingMode: 'quantitative', targetValue: 4 }), habit('open'), habit('slip'),
      habit('weekly', { scheduleType: 'weekly_target', weeklyTarget: 3 }),
      habit('rest', { scheduleType: 'specific_days', scheduledDays: [1] } as Partial<Habit>),
      habit('old', { archived: true }),
    ];
    const habitLogs = [log('done', 'completed'), log('half', 'partial'), log('slip', 'missed'), log('open', 'completed', '2026-12-18')];
    const agenda = buildAgendaSnapshot(input({ habits, habitLogs }));
    expect(agenda.habitsScheduled).toBe(4);
    expect(agenda.habitsDone).toBe(1);
    expect(agenda.habits.map((row) => [row.name, row.state])).toEqual([
      ['عادت open', 'open'], ['عادت half', 'partial'], ['عادت done', 'done'], ['عادت slip', 'missed'],
    ]);
  });

  it('adds up today’s focus like Home and carries the daily goal', () => {
    const agenda = buildAgendaSnapshot(input({ focusSessions: [session('f1', TODAY, 25 * 60), session('f2', TODAY, 15 * 60 + 30), session('f3', '2026-12-18', 3600)] }));
    expect(agenda.focusMinutes).toBe(41);
    expect(agenda.focusGoal).toBe(120);
  });

  it('lists only alerts still to come in the next 24 hours, at their real (quiet-hours) time', () => {
    const reminders = [
      reminder('past', '09:00'), reminder('noon', '12:00'), reminder('late', '23:30'),
      reminder('tomorrow', '09:30', { dateKey: '2026-12-20' }), reminder('far', '11:00', { dateKey: '2026-12-21' }),
      reminder('night', '20:00'),
    ];
    const agenda = buildAgendaSnapshot(input({
      reminders,
      settings: { dailyFocusGoalMinutes: 120, notificationsEnabled: true, quietHoursEnabled: true, quietStart: '23:00', quietEnd: '07:00' },
    }));
    expect(agenda.remindersOn).toBe(true);
    expect(agenda.reminders.map((row) => row.title)).toEqual(['یادآور noon', 'یادآور night', 'یادآور late']);
    // 23:30 falls in quiet hours, so the alert really fires at 07:00 the next morning.
    expect(new Date(agenda.reminders[2].at)).toEqual(new Date(2026, 11, 20, 7, 0));
    expect(agenda.reminders.every((row) => row.at > NOW.getTime() && row.at <= NOW.getTime() + 24 * 3600_000)).toBe(true);
    const off = buildAgendaSnapshot(input({ reminders, settings: { dailyFocusGoalMinutes: 120, notificationsEnabled: false } }));
    expect(off.remindersOn).toBe(false);
    expect(off.reminders).toEqual([]);
  });

  it('with titles hidden, carries no task, habit, goal or reminder title — only counts and times', () => {
    const goal = { id: 'g1', title: 'هدف محرمانه', completed: false, currentValue: 0, targetValue: 1 } as Goal;
    const agenda = buildAgendaSnapshot(input({
      showTitles: false,
      tasks: [task('secret', { title: 'کار محرمانه', quadrant: 'q1', priority: 'high', goalId: 'g1' } as Partial<Task>)],
      goals: [goal],
      habits: [habit('h', { name: 'عادت محرمانه' })],
      reminders: [reminder('r', '12:00', { title: 'یادآور محرمانه' })],
    }));
    const json = JSON.stringify(agenda);
    expect(json).not.toContain('محرمانه');
    expect(json).not.toContain('"id"');
    expect(agenda.next?.title).toBe('');
    expect(agenda.next?.why).not.toBe('');
    expect(agenda.habits[0].name).toBe('');
    expect(agenda.reminders[0].title).toBe('');
    expect(agenda.reminders[0].at).toBe(new Date(2026, 11, 19, 12, 0).getTime());
  });

  it('drops reasons that quote another title when titles are hidden, even when they are the strongest', () => {
    const goal = { id: 'g1', title: 'هدف محرمانه', completed: false, currentValue: 0, targetValue: 1 } as Goal;
    const quiet = [task('quiet', { quadrant: 'q4', priority: 'low', dueDate: null, goalId: 'g1' } as Partial<Task>)];
    expect(buildAgendaSnapshot(input({ tasks: quiet, goals: [goal] })).next?.why).toContain('هدف محرمانه');
    const hidden = buildAgendaSnapshot(input({ tasks: quiet, goals: [goal], showTitles: false }));
    expect(hidden.next?.why).not.toContain('هدف محرمانه');
    expect(hidden.next?.why).not.toBe('');
  });

  it('leaves sample rows out when samples are hidden, as every room does', () => {
    const rows = input({
      sampleVisible: false,
      tasks: [task('s', { sample: true, quadrant: 'q1', priority: 'high' }), task('real')],
      habits: [habit('sh', { sample: true }), habit('rh')],
      focusSessions: [session('sf', TODAY, 1800, true), session('rf', TODAY, 600)],
    });
    const agenda = buildAgendaSnapshot(rows);
    expect(agenda.next?.title).toBe('کار real');
    expect(agenda.habits.map((row) => row.name)).toEqual(['عادت rh']);
    expect(agenda.focusMinutes).toBe(10);
    expect(buildAgendaSnapshot({ ...rows, sampleVisible: true }).next?.sample).toBe(true);
  });

  it('stays far inside the native 20,000-character snapshot limit', () => {
    const long = 'ب'.repeat(400);
    const many = Array.from({ length: 60 }, (_, i) => String(i));
    const agenda = buildAgendaSnapshot(input({
      tasks: many.map((id) => task(id, { title: long })), habits: many.map((id) => habit(id, { name: long })),
      reminders: many.map((id) => reminder(id, '12:00', { title: long })),
    }));
    expect(agenda.habits).toHaveLength(4);
    expect(agenda.reminders.length).toBeLessThanOrEqual(3);
    const snapshot = { ...buildWidgetSnapshot(many.map((id) => task(id, { title: long })), TODAY, true, true), agenda };
    expect(JSON.stringify(snapshot).length).toBeLessThan(5000);
    // After a wipe there is nothing to list, and reminders are not falsely reported as off.
    expect(EMPTY_AGENDA).toMatchObject({ next: null, habits: [], reminders: [], habitsScheduled: 0, remindersOn: true });
  });

  it('routes the new taps to rooms only; nothing in a widget link writes', () => {
    expect(widgetDestination('kairos-widget://open/habits')).toBe('habits');
    // Reminders live in Settings → «روی گوشی» (R22): the tap opens Settings at the reminder cards.
    expect(widgetDestination('kairos-widget://open/reminders')).toBe('settings');
    expect(widgetRoomLink('kairos-widget://open/reminders')).toBe('reminders');
    expect(widgetRoomLink('kairos-widget://open/habits')).toBeNull();
    expect(widgetDestination('kairos-widget://open/home')).toBe('dashboard');
    expect(widgetDestination('kairos-widget://open/habits?log=1')).toBeNull();
    expect(widgetDestination('kairos-widget://open/reminders/done')).toBeNull();
  });
});
