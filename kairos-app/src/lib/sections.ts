import type { NavTab } from '@/types/domain';
import { applyAppearance, type Appearance } from './theme';

/**
 * Section identity.
 *
 * The product keeps ONE interactive accent and ONE canvas. Every control in
 * every room (buttons, inputs, toggles, selected states, focus rings, links)
 * wears the user's own accent, so a room never fights the user's colour choice
 * and the app never feels like separate apps stitched together.
 *
 * Rooms are told apart by composition (the shape of the screen and its living
 * scene), by the uppercase Latin voice that announces them, and by a decorative
 * signature hue that lives only in art: scenes, the backdrop, glows, seams and
 * eyebrow ink. Those hues are defined in lib/sectionSignature.ts and
 * styles/signature.css, scoped by `data-sig` attributes (each room frame
 * carries its own; the shell surfaces carry the active room's); they never
 * reach the accent tokens of controls.
 *
 * This module therefore owns exactly two facts per section: its eyebrow, and the
 * `data-section` marker on <html>. Nothing else is computed per section here.
 */
export interface SectionIdentity {
  id: NavTab;
  /** Uppercase Latin eyebrow used above section titles. */
  eyebrow: string;
}

export const SECTION_IDENTITIES: Record<NavTab, SectionIdentity> = {
  dashboard: { id: 'dashboard', eyebrow: 'TODAY' },
  planner: { id: 'planner', eyebrow: 'WEEKLY' },
  assistant: { id: 'assistant', eyebrow: 'ASSISTANT' },
  focus: { id: 'focus', eyebrow: 'FOCUS' },
  tasks: { id: 'tasks', eyebrow: 'PLANNER' },
  habits: { id: 'habits', eyebrow: 'RITUALS' },
  projects: { id: 'projects', eyebrow: 'PROJECTS' },
  calendar: { id: 'calendar', eyebrow: 'CALENDAR' },
  analytics: { id: 'analytics', eyebrow: 'INSIGHT' },
  settings: { id: 'settings', eyebrow: 'STUDIO' },
  motivation: { id: 'motivation', eyebrow: 'CIVICPSYCHOLOGY' },
  knowledge: { id: 'knowledge', eyebrow: 'KNOWLEDGE' },
};

export const SECTION_LIST: SectionIdentity[] = Object.values(SECTION_IDENTITIES);

export function sectionEyebrow(section: NavTab): string {
  return (SECTION_IDENTITIES[section] ?? SECTION_IDENTITIES.dashboard).eyebrow;
}

/**
 * Applies the user's appearance unchanged and marks which room we are standing
 * in. The accent, environment and motion level are never touched here: one
 * interactive palette everywhere.
 *
 * `data-section` is a marker only (R25): no colour or layout rule may key on it
 * from the root, because a style change on <html> re-styles the whole document
 * on every room switch. The signature hue is scoped by `data-sig` instead.
 */
export function applySectionAppearance(base: Appearance, section: NavTab): void {
  applyAppearance(base);

  if (typeof document === 'undefined') return;
  document.documentElement.dataset.section = section;
}
