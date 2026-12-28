import type { BackgroundId, MotionLevel } from '@/lib/theme';

export type HomeMode = 'cinematic' | 'compact' | 'detailed';

export type NavTab =
  | 'dashboard'
  | 'planner'
  | 'assistant'
  | 'tasks'
  | 'habits'
  | 'projects'
  | 'calendar'
  | 'focus'
  | 'analytics'
  | 'settings'
  | 'motivation'
  | 'knowledge';

export type TaskStatus = 'todo' | 'in_progress' | 'completed';

/**
 * Maps cleanly to the 4 Eisenhower Matrix quadrants:
 * - q1: مهم و فوری (Urgent & Important — Do First)
 * - q2: مهم و غیرفوری (Important, Not Urgent — Schedule)
 * - q3: غیرمهم و فوری (Urgent, Not Important — Delegate / Quick)
 * - q4: غیرمهم و غیرفوری (Neither — Eliminate / Later)
 */
export type EisenhowerQuadrant = 'q1' | 'q2' | 'q3' | 'q4';

export type TaskPriority = 'high' | 'medium' | 'low';

export type TaskCategory =
  | 'work'
  | 'personal'
  | 'health'
  | 'learning'
  | 'finance'
  | 'creative';

export type RecurrenceRule = 'none' | 'daily' | 'weekdays' | 'weekly' | 'monthly';

export interface Subtask {
  id: string;
  title: string;
  completed: boolean;
}

export interface Task {
  /** True only for explicitly added fictional sample records. */
  sample?: boolean;
  id: string;
  title: string;
  description: string;
  /** Local calendar date YYYY-MM-DD (never UTC-shifted), or null if unscheduled */
  dueDate: string | null;
  /** Optional deadline clock time, independent of an intended work slot. */
  dueTime: string | null;
  /** Optional local planned start slot; not a deadline or reminder time. */
  plannedStartTime?: string | null;
  priority: TaskPriority;
  quadrant: EisenhowerQuadrant;
  category: TaskCategory;
  tags: string[];
  status: TaskStatus;
  subtasks: Subtask[];
  recurrence: RecurrenceRule;
  /** Stable identity for occurrences created by newer builds; legacy rows may lack it. */
  recurrenceSeriesId?: string;
  /**
   * Optional link to a goal. When set, the goal's progress is measured from the
   * tasks that point at it instead of a number typed in by hand — that is the
   * difference between a goal and a wish.
   */
  goalId?: string | null;
  /** Optional link to the project this task belongs to. */
  projectId?: string | null;
  /** Estimated minutes, used by the planner before real history exists. */
  estimateMin?: number | null;
  /** Ids of tasks that must finish first. Blocked tasks are flagged, never hidden. */
  dependsOn?: string[];
  /** Optional reminder enabled */
  reminderEnabled: boolean;
  /** Reminder lead time in minutes before dueTime (0 = exact time) */
  reminderOffsetMin: number;
  /** Archived flag for completed tasks moved to archive */
  archived: boolean;
  /** Number of times this task was rescheduled/postponed (feeds Smart Insights!) */
  postponeCount: number;
  createdAt: string;
  updatedAt: string;
  /** Local YYYY-MM-DD date when completed */
  completedDate: string | null;
  completedAt: string | null;
}

export type HabitIconName =
  | 'book'
  | 'dumbbell'
  | 'brain'
  | 'droplets'
  | 'moon'
  | 'flame'
  | 'code'
  | 'pen'
  | 'leaf'
  | 'music'
  | 'shield'
  | 'compass'
  | 'sparkles'
  | 'heart'
  | 'sun'
  | 'target';

export type HabitScheduleType = 'daily' | 'specific_days' | 'weekly_target';

export type HabitTrackingMode = 'boolean' | 'quantitative';

export interface Habit {
  /** True only for explicitly added fictional sample records. */
  sample?: boolean;
  id: string;
  name: string;
  description: string;
  icon: HabitIconName;
  /** Controlled luxury purple/plum/lavender/warm-plum accent hex */
  accentColor: string;
  scheduleType: HabitScheduleType;
  /** Persian weekday indices: 0 = شنبه (Sat) .. 6 = جمعه (Fri) */
  scheduledDays: number[];
  /** Target times per week if scheduleType === 'weekly_target' */
  weeklyTarget: number;
  trackingMode: HabitTrackingMode;
  targetValue: number;
  unit: string;
  reminderTime: string | null;
  /** Optional grouping (v10). Older rows have none and read as uncategorised. */
  category?: TaskCategory | null;
  /** Optional link to a goal the habit serves (v10). Shown, never auto-counted. */
  goalId?: string | null;
  archived: boolean;
  /** Local YYYY-MM-DD date habit began */
  startDate: string;
  createdAt: string;
  updatedAt: string;
}

/**
 * Crucial distinction per product specification:
 * - 'completed': Achieved target for the day
 * - 'partial': Logged partial progress (> 0 and < targetValue)
 * - 'missed': Explicitly marked as NOT done / skipped
 * - Absence of a log record means 'unlogged' (ثبت‌نشده) — NEVER conflated with 'missed'!
 */
export type HabitLogStatus = 'completed' | 'partial' | 'missed';

export interface HabitLog {
  /** True only for explicitly added fictional sample records. */
  sample?: boolean;
  /** Deterministic composite key `${habitId}::${dateKey}` to prevent duplicates */
  id: string;
  habitId: string;
  /** Local YYYY-MM-DD */
  dateKey: string;
  status: HabitLogStatus;
  value: number;
  note?: string;
  updatedAt: string;
}

/**
 * Chrono Core modes. `pomodoro` and `free` are the 1.x pair; `interval` (deep-work
 * blocks) and `countdown` (one fixed stretch) arrived in 1.8.0. Records written by
 * older builds stay readable because the union only grew.
 */
export type FocusModeType = 'pomodoro' | 'free' | 'interval' | 'countdown';

export interface FocusSession {
  /** True only for explicitly added fictional sample records. */
  sample?: boolean;
  id: string;
  mode: FocusModeType;
  /** Actual focused duration in minutes (rounded to 1 decimal or integer >= 1) */
  durationMinutes: number;
  /** Actual focused seconds for precision */
  durationSeconds: number;
  /** Local YYYY-MM-DD */
  dateKey: string;
  taskId: string | null;
  taskTitleSnapshot: string | null;
  completedNaturally: boolean;
  startedAt: string;
  endedAt: string;
}

export interface Goal {
  /** True only for explicitly added fictional sample records. */
  sample?: boolean;
  id: string;
  title: string;
  description: string;
  category: TaskCategory;
  currentValue: number;
  targetValue: number;
  unit: string;
  /** Optional target deadline YYYY-MM-DD */
  deadline: string | null;
  completed: boolean;
  createdAt: string;
  updatedAt: string;
}

export interface StudyRoutine {
  id: string;
  title: string;
  subject: string;
  minutes: number;
  /** JavaScript weekday indices: 0 = Monday .. 6 = Sunday. */
  days: number[];
  enabled: boolean;
}

export interface StudyCourse {
  id: string;
  title: string;
  examDate: string | null;
  createdAt: string;
}

export interface StudyCard {
  id: string;
  courseId: string | null;
  question: string;
  answer: string;
  dueDate: string;
  intervalDays: number;
  repetitions: number;
  lastReviewedDate: string | null;
  createdAt: string;
}

/** Stored shape of the personal Home; lib/homeLayout owns its rules. */
export interface HomeBoardPrefsShape {
  order: Array<'timeline' | 'briefing' | 'focus' | 'tasks' | 'habits' | 'journal' | 'goals' | 'trends' | 'rooms'>;
  hidden: Array<'timeline' | 'briefing' | 'focus' | 'tasks' | 'habits' | 'journal' | 'goals' | 'trends' | 'rooms'>;
  hero: 'today' | 'week' | 'month';
  top3?: { dateKey: string; ids: string[] };
}

export interface UserSettings {
  id: 'default';
  /** Personalisation — the accent the whole product is painted with. */
  accentColor: string;
  backgroundId: BackgroundId;
  motionLevel: MotionLevel;
  /**
   * Automatic motion: follow the battery (top level above 30 %, light at or
   * below 30 % while discharging). Absent on older rows — see motionPreferenceOf.
   */
  motionAuto?: boolean;
  /** Home board layout: cinematic (default), compact grid, detailed. */
  homeMode: HomeMode;
  /**
   * The personal Home (R32): block order, hidden blocks, the hero's opening
   * view and tomorrow's three picks. Absent on older rows — read it through
   * lib/homeLayout.normalizeHomeBoard.
   */
  homeBoard?: HomeBoardPrefsShape;
  /** Each section derives its own hue + environment from the accent. */
  displayName: string;
  dailyFocusGoalMinutes: number;
  dailyTaskGoal: number;
  pomodoroFocusMin: number;
  pomodoroShortBreakMin: number;
  pomodoroLongBreakMin: number;
  pomodoroCyclesBeforeLong: number;
  /** Chrono Core: interval-mode defaults. */
  intervalBlocks: number;
  intervalBlockMin: number;
  intervalRestMin: number;
  /** Chrono Core: countdown-mode default. */
  countdownMin: number;
  /** Chrono Core: walk into the next segment without a tap. */
  autoAdvance: boolean;
  /** Chrono Core: silence interruptions while a session runs (Android DND). */
  dndInFocus: boolean;
  notificationsEnabled: boolean;
  soundEnabled: boolean;
  hapticsEnabled: boolean;
  /** Tracks whether starter sample dataset is currently active */
  hasSampleData: boolean;
  sampleBannerDismissed: boolean;
  /** A one-time first-run/upgrade choice, separate from whether rows exist. */
  sampleSetupComplete?: boolean;
  /** Hide marked samples from normal views and analytics without deleting them. */
  sampleVisible?: boolean;
  /** Show task titles on the Android home screen; default on. */
  widgetShowTitles?: boolean;
  /** Filter the daily widget list; aggregate progress still includes all today’s tasks. */
  widgetTaskFilter?: 'all' | 'open';
  /**
   * When this device last produced a backup file (ISO time). Device-local: it is
   * deliberately absent from `restorableSettings`, so a restored file can never
   * claim this device is backed up.
   */
  lastBackupAt?: string;
  /** Four retained shortcut preferences; the first two are shown in the five-button dock. */
  navShortcuts?: NavTab[];
  motivationFavorites?: string[];
  studyRoutines?: StudyRoutine[];
  studyCourses?: StudyCourse[];
  studyCards?: StudyCard[];
  /** Quiet hours (v10): reminders that fall inside wait until the window ends. */
  quietHoursEnabled?: boolean;
  /** Local HH:MM; the window may cross midnight (23:00 → 07:00). */
  quietStart?: string;
  quietEnd?: string;
  /** Reminder voice: `auto` uses every tone; `gentle` never sounds firm or teasing. */
  reminderTone?: 'auto' | 'gentle';
  updatedAt: string;
}

export interface ToastMessage {
  id: string;
  title: string;
  description?: string;
  tone: 'default' | 'success' | 'warning' | 'reminder';
}

/**
 * A day, as the person who lived it remembers it.
 *
 * One row per date (`id = journal-<dateKey>`) so writing twice edits rather than
 * stacks. `mood` is 1–5 — the only scale a human answers honestly in one second
 * — and `highlight` is the one line worth keeping from the day.
 */
export interface KnowledgeNote {
  id: string;
  title: string;
  content: string;
  tags: string[];
  pinned: boolean;
  createdAt: string;
  updatedAt: string;
}

export interface JournalEntry {
  id: string;
  dateKey: string;
  /** 1 = بد … 5 = عالی */
  mood: number;
  /** 1 = خسته … 5 = پرانرژی. Absent on rows written before v10. */
  energy?: number;
  note: string;
  highlight: string;
  createdAt: string;
  updatedAt: string;
}

/**
 * A moment in the day's timeline (v10). The day row above keeps the mood, the
 * highlight and the free note; moments are the many small entries written as
 * the day happens. Every moment is the user's own text — nothing is generated.
 */
export type JournalMomentKind = 'moment' | 'win' | 'gratitude' | 'reflection' | 'idea' | 'note';

export interface JournalMomentLinks {
  taskIds?: string[];
  habitIds?: string[];
  focusSessionIds?: string[];
}

export interface JournalMoment {
  id: string;
  /** Local YYYY-MM-DD the moment belongs to. */
  dateKey: string;
  /** ISO time the moment happened (defaults to when it was written). */
  at: string;
  kind: JournalMomentKind;
  text: string;
  important: boolean;
  /** Optional mood/energy at that moment, 1–5. */
  mood?: number | null;
  energy?: number | null;
  links?: JournalMomentLinks;
  /** Earlier wordings, newest last, so an edit never silently loses text. */
  revisions?: Array<{ at: string; text: string }>;
  createdAt: string;
  updatedAt: string;
}

export type ReminderPriority = 'high' | 'normal' | 'low';

/** A reminder the user created on its own, not attached to a task or habit (v10). */
export interface KairosReminder {
  id: string;
  title: string;
  note: string;
  /** Local YYYY-MM-DD of the next occurrence. */
  dateKey: string;
  /** Local HH:MM. */
  time: string;
  repeat: RecurrenceRule;
  priority: ReminderPriority;
  /** False once a one-off reminder is done; recurring ones advance instead. */
  active: boolean;
  /** ISO time a snooze moves the next alert to, or null. */
  snoozedUntil?: string | null;
  /** How many times the next occurrence was pushed later (feeds the voice). */
  postponeCount?: number;
  doneCount?: number;
  lastDoneAt?: string | null;
  createdAt: string;
  updatedAt: string;
}

export type ReminderTone = 'friendly' | 'motivational' | 'firm' | 'playful' | 'caring' | 'celebratory';
export type ReminderSource = 'task' | 'habit' | 'custom';
export type ReminderLogEvent = 'scheduled' | 'delivered' | 'opened' | 'done' | 'snoozed' | 'postponed' | 'deferred' | 'skipped';

/** Device-local delivery history. Only events this device actually observed. */
export interface ReminderLogEntry {
  id: string;
  at: string;
  source: ReminderSource;
  entityId: string;
  title: string;
  event: ReminderLogEvent;
  tone?: ReminderTone;
  body?: string;
  detail?: string;
}

/**
 * A project is the middle of the chain the product promised:
 * goal → project → stage → task. A goal says *why*, a project says *what*, a
 * stage says *in which order*, and a task says *today*.
 */
export type ProjectStatus = 'active' | 'paused' | 'done' | 'archived';

export interface Project {
  sample?: boolean;
  id: string;
  /** Upward link. A project may exist without a goal — most do at first. */
  goalId: string | null;
  title: string;
  description: string;
  category: TaskCategory;
  status: ProjectStatus;
  /** Local YYYY-MM-DD. */
  startDate: string | null;
  dueDate: string | null;
  createdAt: string;
  updatedAt: string;
}

/**
 * A stage is one ordered chunk of a project. A milestone is the same row with
 * `kind: 'milestone'` — kept in one table because the difference is how it is
 * read, not what it stores. Storing them separately would mean two migrations
 * and two write paths for one concept.
 */
export type StageKind = 'stage' | 'milestone';

export interface ProjectStage {
  sample?: boolean;
  id: string;
  projectId: string;
  title: string;
  kind: StageKind;
  /** Ascending display order inside the project. */
  order: number;
  /** Optional weight for progress maths; defaults to 1. */
  weight: number;
  done: boolean;
  dueDate: string | null;
  completedAt: string | null;
  createdAt: string;
  updatedAt: string;
}

/** Encrypted, user-selected raster image in the private assistant gallery. */
export interface CompanionMediaRecord {
  id: string;
  createdAt: string;
  mimeType: 'image/jpeg' | 'image/png' | 'image/webp';
  byteLength: number;
  iv: ArrayBuffer;
  ciphertext: ArrayBuffer;
  previewMimeType?: 'image/jpeg' | 'image/png' | 'image/webp';
  previewIv?: ArrayBuffer;
  previewCiphertext?: ArrayBuffer;
  isHidden: boolean;
  isFeatured: boolean;
}

/** A saved answer is a historical snapshot, not live knowledge or permission to act. */
export interface AssistantHistoryEntry {
  id: string;
  createdAt: string;
  prompt?: string;
  intent: string;
  title: string;
  lines: string[];
  action?: { label: string; tab: 'dashboard' | 'tasks' | 'projects' | 'focus' | 'analytics' | 'habits' };
  unknown?: boolean;
  /** Conservatively hidden with sample data; records are never deleted by hiding. */
  sample: boolean;
}

export interface KairosBackupPayload {
  version: number;
  exportedAt: string;
  app: 'KAIROS';
  tasks: Task[];
  habits: Habit[];
  habitLogs: HabitLog[];
  focusSessions: FocusSession[];
  goals: Goal[];
  settings: UserSettings;
  /** v3.2+. Older backups simply do not carry it. */
  journal?: JournalEntry[];
  /** v3.5+. A backup from an older build has no projects and restores fine. */
  projects?: Project[];
  projectStages?: ProjectStage[];
  /** v4+: historical local assistant exchanges, not executable instructions. */
  assistantHistory?: AssistantHistoryEntry[];
  /** v5+: local knowledge vault. Older backup files omit it. */
  knowledgeNotes?: KnowledgeNote[];
  /** v7+: journal timeline moments and custom reminders. Delivery history stays on the device. */
  journalMoments?: JournalMoment[];
  reminders?: KairosReminder[];
  /** v6+: plaintext image payload exists only inside a passphrase-encrypted backup envelope. */
  companionImages?: Array<{ id: string; createdAt: string; mimeType: CompanionMediaRecord['mimeType']; byteLength: number; imageBase64: string; isHidden: boolean; isFeatured: boolean }>;
}
