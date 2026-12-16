import { db } from './db';
import type { FocusSession, Goal, Habit, HabitLog, Project, ProjectStage, Task } from '@/types/domain';
import type { UndoEntry } from './undo';
import { assistantBatchTasks } from './assistantTaskDraft';

/** A consistent, read-only view of the data the assistant is allowed to see.
 * Missing settings fail closed: no answer may be made from an empty fallback.
 * This is a point-in-time view, not a lock held while the person reads a reply.
 */
export interface AssistantSnapshot {
  tasks: Task[];
  habits: Habit[];
  habitLogs: HabitLog[];
  sessions: FocusSession[];
  goals: Goal[];
  projects: Project[];
  stages: ProjectStage[];
  lastChange: UndoEntry | null;
  lastBatch: UndoEntry | null;
}

export async function readAssistantSnapshot(): Promise<AssistantSnapshot | null> {
  return db.transaction('r', [db.settings, db.tasks, db.habits, db.habitLogs, db.focusSessions, db.goals, db.projects, db.projectStages, db.undoHistory], async () => {
    const [settings, allTasks, allHabits, allLogs, allSessions, allGoals, allProjects, allStages, undo] = await Promise.all([
      db.settings.get('default'), db.tasks.toArray(), db.habits.toArray(), db.habitLogs.toArray(),
      db.focusSessions.toArray(), db.goals.toArray(), db.projects.toArray(), db.projectStages.toArray(),
      db.undoHistory.orderBy('at').reverse().toArray(),
    ]);
    if (!settings) return null;
    const hidden = settings.sampleVisible === false;
    const visible = <T extends { sample?: boolean }>(rows: T[]) => hidden ? rows.filter((row) => row.sample !== true) : rows;
    const hiddenHabits = new Set(hidden ? allHabits.filter((row) => row.sample).map((row) => row.id) : []);
    const hiddenProjects = new Set(hidden ? allProjects.filter((row) => row.sample).map((row) => row.id) : []);
    const hiddenTasks = new Set(hidden ? allTasks.filter((row) => row.sample).map((row) => row.id) : []);
    return {
      tasks: visible(allTasks), habits: visible(allHabits), goals: visible(allGoals), projects: visible(allProjects),
      habitLogs: visible(allLogs).filter((row) => !hiddenHabits.has(row.habitId)),
      stages: visible(allStages).filter((row) => !hiddenProjects.has(row.projectId)),
      sessions: visible(allSessions).filter((row) => !row.taskId || !hiddenTasks.has(row.taskId)),
      lastBatch: undo.find((entry) => {
        const rows = assistantBatchTasks(entry);
        return !!rows && rows.every((row) => {
          const current = allTasks.find((task) => task.id === row.id);
          return !!current && !(hidden && current.sample === true);
        });
      }) ?? null,
      lastChange: undo.find((entry) => {
        if (entry.undoneAt || entry.label !== 'تغییر تأییدشده در دستیار' || !['task', 'project'].includes(entry.entity)) return false;
        const before = entry.before as { sample?: boolean } | null;
        const after = entry.after as { sample?: boolean } | null;
        const current = entry.entity === 'task' ? allTasks.find((row) => row.id === entry.entityId) : allProjects.find((row) => row.id === entry.entityId);
        return !!before && !!after && !!current && !(hidden && (before.sample === true || after.sample === true || current.sample === true));
      }) ?? null,
    };
  });
}
