import { isLiveTableReady, useLiveTable } from './liveTable';
import type {
  FocusSession,
  Goal,
  Habit,
  HabitLog,
  JournalEntry,
  JournalMoment,
  KairosReminder,
  Project,
  ReminderLogEntry,
  ProjectStage,
  Task,
  UserSettings,
} from '@/types/domain';
import { db, DEFAULT_SETTINGS } from './db';
import type { Table } from 'dexie';

/** Shared by every normal view, search, recommendations and reminder scheduling. */
export async function visibleRows<T extends { sample?: boolean }>(table: Table<T, string>): Promise<T[]> {
  const [rows, settings] = await Promise.all([table.toArray(), db.settings.get('default')]);
  return settings?.sampleVisible === false ? rows.filter((row) => row.sample !== true) : rows;
}

/** A log or stage belongs to its parent; hide it with a marked sample parent
 * even when an older write did not copy the sample flag. Rows stay untouched. */
export async function visibleChildren<T extends { sample?: boolean }>(
  table: Table<T, string>, parents: Table<{ id: string; sample?: boolean }, string>, parentId: (row: T) => string
): Promise<T[]> {
  const [rows, settings] = await Promise.all([table.toArray(), db.settings.get('default')]);
  if (settings?.sampleVisible !== false) return rows;
  const sampleIds = new Set((await parents.toArray()).filter((parent) => parent.sample === true).map((parent) => parent.id));
  return rows.filter((row) => row.sample !== true && !sampleIds.has(parentId(row)));
}

const EMPTY_TASKS: Task[] = [];
const EMPTY_HABITS: Habit[] = [];
const EMPTY_HABIT_LOGS: HabitLog[] = [];
const EMPTY_FOCUS_SESSIONS: FocusSession[] = [];
const EMPTY_GOALS: Goal[] = [];
const EMPTY_PROJECTS: Project[] = [];
const EMPTY_STAGES: ProjectStage[] = [];

export function useTasks(): Task[] {
  return useLiveTable('tasks', () => visibleRows(db.tasks), EMPTY_TASKS);
}

export function useHabits(): Habit[] {
  return useLiveTable('habits', () => visibleRows(db.habits), EMPTY_HABITS);
}

export function useHabitLogs(): HabitLog[] {
  return useLiveTable('habitLogs', () => visibleChildren(db.habitLogs, db.habits, (row) => row.habitId), EMPTY_HABIT_LOGS);
}

export function useFocusSessions(): FocusSession[] {
  return useLiveTable('focusSessions', () => visibleRows(db.focusSessions), EMPTY_FOCUS_SESSIONS);
}

export function useGoals(): Goal[] {
  return useLiveTable('goals', () => visibleRows(db.goals), EMPTY_GOALS);
}

async function readSettings(): Promise<UserSettings> {
  const row = await db.settings.get('default');
  if (!row) return DEFAULT_SETTINGS;
  // Rows written before 1.4.0 have no appearance fields — backfill in memory
  // so the theme engine always receives a complete, valid object.
  return { ...DEFAULT_SETTINGS, ...row, id: 'default' as const };
}

export function useSettings(): UserSettings {
  return useLiveTable('settings', readSettings, DEFAULT_SETTINGS);
}

const EMPTY_JOURNAL: JournalEntry[] = [];

export function useProjects(): Project[] {
  return useLiveTable('projects', () => visibleRows(db.projects), EMPTY_PROJECTS);
}

export function useProjectStages(): ProjectStage[] {
  return useLiveTable('projectStages', () => visibleChildren(db.projectStages, db.projects, (row) => row.projectId), EMPTY_STAGES);
}

export function useJournal(): JournalEntry[] {
  return useLiveTable('journal', () => db.journal.toArray(), EMPTY_JOURNAL);
}

const EMPTY_MOMENTS: JournalMoment[] = [];
const EMPTY_REMINDERS: KairosReminder[] = [];
const EMPTY_REMINDER_LOG: ReminderLogEntry[] = [];

/** Every journal moment, oldest first by time. */
export function useJournalMoments(): JournalMoment[] {
  return useLiveTable('journalMoments', () => db.journalMoments.orderBy('at').toArray(), EMPTY_MOMENTS);
}

/** Custom reminders the user created (task and habit reminders live on their rows). */
export function useReminders(): KairosReminder[] {
  return useLiveTable('reminders', () => db.reminders.toArray(), EMPTY_REMINDERS);
}

/** The newest 200 reminder events observed on this device, newest first. */
export function useReminderLog(): ReminderLogEntry[] {
  return useLiveTable('reminderLog', () => db.reminderLog.orderBy('at').reverse().limit(200).toArray(), EMPTY_REMINDER_LOG);
}

type TableKey = 'tasks' | 'habits' | 'habitLogs' | 'focusSessions' | 'goals' | 'settings' | 'projects' | 'projectStages' | 'journal' | 'journalMoments' | 'reminders' | 'reminderLog';

/**
 * True once every listed table has delivered its first rows. False means "still
 * reading", which is not "empty": render a placeholder, never the empty state
 * (it would flash and vanish). Call it in render after the same tables' hooks —
 * the render that receives the first rows also sees true.
 */
export function rowsReady(...keys: TableKey[]): boolean {
  return keys.every((key) => isLiveTableReady(key));
}
