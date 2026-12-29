import type { NavTab } from '@/types/domain';

/** Keep all four legacy shortcut slots, including the two not currently visible,
 * so upgrading the dock never overwrites the user's earlier preferences. */
export type ShortcutTab = Exclude<NavTab, 'dashboard' | 'assistant'>;
export const SHORTCUTS: readonly ShortcutTab[] = ['planner', 'tasks', 'habits', 'focus', 'motivation', 'projects', 'calendar', 'analytics', 'settings', 'knowledge'];
export const DEFAULT_SHORTCUTS: ShortcutTab[] = ['tasks', 'habits', 'focus', 'motivation'];

/** Rooms that existed only in R21 test builds; they became part of Home (journal) and Settings (reminders). */
const RETIRED_SHORTCUTS: readonly unknown[] = ['journal', 'reminders'];

export function normalizeShortcuts(input: unknown): ShortcutTab[] {
  let value = input;
  if (Array.isArray(value) && value.length === 4 && value.some((entry) => RETIRED_SHORTCUTS.includes(entry))) {
    // A retired slot takes the first default not already in the dock; the other choices stay.
    // Four slots and four defaults: there is always a free default for each retired slot.
    const slots: unknown[] = value;
    const free = DEFAULT_SHORTCUTS.filter((tab) => !slots.includes(tab));
    value = slots.map((entry) => (RETIRED_SHORTCUTS.includes(entry) ? free.shift() : entry));
  }
  if (!Array.isArray(value) || value.length !== 4 || new Set(value).size !== 4 ||
      value.some((entry) => !SHORTCUTS.includes(entry as ShortcutTab))) return [...DEFAULT_SHORTCUTS];
  return value as ShortcutTab[];
}

/** Move an existing shortcut into the slot by swapping, never leaving duplicates. */
export function changeShortcut(slots: ShortcutTab[], index: number, next: ShortcutTab): ShortcutTab[] {
  if (index < 0 || index >= 4 || !SHORTCUTS.includes(next)) return normalizeShortcuts(slots);
  const result = [...normalizeShortcuts(slots)];
  const oldIndex = result.indexOf(next);
  if (oldIndex >= 0) result[oldIndex] = result[index];
  result[index] = next;
  return result;
}
