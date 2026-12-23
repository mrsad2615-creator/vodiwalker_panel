import { useLiveQuery } from 'dexie-react-hooks';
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
  return useLiveQuery(() => visibleRows(db.tasks), [], EMPTY_TASKS);
}

export function useHabits(): Habit[] {
  return useLiveQuery(() => visibleRows(db.habits), [], EMPTY_HABITS);
}

export function useHabitLogs(): HabitLog[] {
  return useLiveQuery(() => visibleChildren(db.habitLogs, db.habits, (row) => row.habitId), [], EMPTY_HABIT_LOGS);
}

export function useFocusSessions(): FocusSession[] {
  return useLiveQuery(() => visibleRows(db.focusSessions), [], EMPTY_FOCUS_SESSIONS);
}

export function useGoals(): Goal[] {
  return useLiveQuery(() => visibleRows(db.goals), [], EMPTY_GOALS);
}

export function useSettings(): UserSettings {
  return useLiveQuery(
    async () => {
      const row = await db.settings.get('default');
      if (!row) return DEFAULT_SETTINGS;
      // Rows written before 1.4.0 have no appearance fields — backfill in memory
      // so the theme engine always receives a complete, valid object.
      return { ...DEFAULT_SETTINGS, ...row, id: 'default' as const };
    },
    [],
    DEFAULT_SETTINGS
  );
}

const EMPTY_JOURNAL: JournalEntry[] = [];

export function useProjects(): Project[] {
  return useLiveQuery(() => visibleRows(db.projects), [], EMPTY_PROJECTS);
}

export function useProjectStages(): ProjectStage[] {
  return useLiveQuery(() => visibleChildren(db.projectStages, db.projects, (row) => row.projectId), [], EMPTY_STAGES);
}

export function useJournal(): JournalEntry[] {
  return useLiveQuery(() => db.journal.toArray(), [], EMPTY_JOURNAL);
}

const EMPTY_MOMENTS: JournalMoment[] = [];
const EMPTY_REMINDERS: KairosReminder[] = [];
const EMPTY_REMINDER_LOG: ReminderLogEntry[] = [];

/** Every journal moment, oldest first by time. */
export function useJournalMoments(): JournalMoment[] {
  return useLiveQuery(() => db.journalMoments.orderBy('at').toArray(), [], EMPTY_MOMENTS);
}

/** Custom reminders the user created (task and habit reminders live on their rows). */
export function useReminders(): KairosReminder[] {
  return useLiveQuery(() => db.reminders.toArray(), [], EMPTY_REMINDERS);
}

/** The newest 200 reminder events observed on this device, newest first. */
export function useReminderLog(): ReminderLogEntry[] {
  return useLiveQuery(() => db.reminderLog.orderBy('at').reverse().limit(200).toArray(), [], EMPTY_REMINDER_LOG);
}
