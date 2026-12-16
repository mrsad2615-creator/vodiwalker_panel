import type { Habit, HabitLog, NavTab, Task } from '@/types/domain';
import { fa } from './commands';
import { habitsAtRisk } from './insights';

export interface AssistantSuggestion {
  id: string;
  title: string;
  reason: string;
  nextStep: string;
  tab: NavTab;
  action: string;
}

/** Read-only, deterministic advice. Dates are local date keys, never predictions. */
export function buildAssistantSuggestions(input: { tasks: Task[]; habits: Habit[]; habitLogs: HabitLog[]; todayKey: string }): AssistantSuggestion[] {
  const { tasks, habits, habitLogs, todayKey } = input;
  const open = tasks.filter((task) => !task.archived && task.status !== 'completed');
  const byId = new Map(tasks.map((task) => [task.id, task]));
  // Missing dependencies may be hidden or deleted; avoid asserting they are done.
  const ready = (task: Task) => (task.dependsOn ?? []).every((id) => byId.get(id)?.status === 'completed');
  const order = (a: Task, b: Task) => (a.dueDate ?? '9999').localeCompare(b.dueDate ?? '9999') || (a.dueTime ?? '99:99').localeCompare(b.dueTime ?? '99:99') || a.title.localeCompare(b.title, 'fa') || a.id.localeCompare(b.id);
  const overdue = open.filter((task) => task.dueDate && task.dueDate < todayKey).sort(order);
  const today = open.filter((task) => task.dueDate === todayKey).sort(order);
  const available = [...overdue, ...today].filter(ready);
  const suggestions: AssistantSuggestion[] = [];
  if (available.length) {
    const task = available[0];
    suggestions.push({ id: 'next', title: `قدم بعدی: ${task.title}`,
      reason: task.dueDate! < todayKey ? `موعد این وظیفه گذشته و هنوز باز است؛ ${fa(overdue.length)} وظیفهٔ عقب‌افتاده ثبت شده.` : `این وظیفه برای امروز ثبت شده؛ ${fa(today.length)} وظیفه با موعد امروز باز است.`,
      nextStep: 'ابتدا یک بخش کوچک و مشخص از آن را انتخاب کن؛ بعد اگر خواستی یک بازهٔ تمرکز شروع کن.', tab: 'tasks', action: 'دیدن وظایف' });
  }
  const blocked = [...overdue, ...today].filter((task) => !ready(task));
  if (blocked.length) suggestions.push({ id: 'blocked', title: 'وابستگی‌ها را بررسی کن',
    reason: `${fa(blocked.length)} وظیفهٔ امروز یا عقب‌افتاده وابستگیِ کامل‌نشده یا نامشخص دارد.`,
    nextStep: 'پیش از شروع، وضعیت کارهای وابسته را در بخش وظایف بررسی کن.', tab: 'tasks', action: 'بررسی وظایف' });
  const noDate = open.filter((task) => !task.dueDate);
  if (noDate.length) suggestions.push({ id: 'undated', title: 'برای کارهای بدون تاریخ تصمیم بگیر',
    reason: `${fa(noDate.length)} وظیفهٔ باز بدون تاریخ ثبت شده است.`, nextStep: 'موارد مهم را مرور کن و فقط اگر لازم است برایشان موعد بگذار.', tab: 'tasks', action: 'مرور وظایف' });
  const risky = habitsAtRisk({ habits, habitLogs, todayKey });
  if (risky.length) suggestions.push({ id: 'habit', title: `مرور عادت «${risky[0].habit.name}»`,
    reason: 'ثبت کامل این عادت در بازهٔ اخیر کمتر از بازهٔ قبل بوده؛ ثبت‌نشدن الزاماً به معنی انجام‌نشدن نیست.',
    nextStep: 'اگر مایل هستی برنامهٔ عادت یا ثبت‌های آن را بررسی کن.', tab: 'habits', action: 'دیدن عادت‌ها' });
  if (!suggestions.length && open.length) suggestions.push({ id: 'future', title: 'برنامهٔ پیش رو را مرور کن',
    reason: `${fa(open.length)} وظیفهٔ باز داری، اما هیچ‌کدام برای امروز یا قبل از آن نیست.`,
    nextStep: 'موعدهای آینده را بررسی کن و اگر لازم است زمان آماده‌سازی کنار بگذار.', tab: 'tasks', action: 'دیدن وظایف' });
  if (!suggestions.length) suggestions.push({ id: 'start', title: 'از یک قدم کوچک شروع کن',
    reason: 'در داده‌های قابل‌نمایش، وظیفهٔ بازی ثبت نشده است.',
    nextStep: 'یک کار مشخص بنویس یا عادت‌هایت را مرور کن؛ چیزی به‌طور خودکار ساخته نمی‌شود.', tab: 'tasks', action: 'رفتن به وظایف' });
  return suggestions.slice(0, 3);
}
