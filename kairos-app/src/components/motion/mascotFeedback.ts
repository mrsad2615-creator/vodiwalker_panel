import type { KairosEvent } from '@/lib/events';

export type MascotCue = 'task-done' | 'habit-done' | 'focus-finished' | 'goal-done' | 'project-stage-done';

/** Turn only a recent, user-authored success event into visual feedback. */
export function mascotCueForEvent(event: KairosEvent): MascotCue | null {
  if (event.source !== 'user') return null;
  if (event.kind === 'task.status' && event.data?.to === 'completed') return 'task-done';
  if (event.kind === 'habit.logged' && event.data?.status === 'completed') return 'habit-done';
  if (event.kind === 'focus.recorded' && Number(event.data?.minutes) >= 5) return 'focus-finished';
  if (event.kind === 'goal.updated' && event.data?.completed === true) return 'goal-done';
  if (event.kind === 'stage.toggled' && event.entity === 'project' && event.data?.done === true) return 'project-stage-done';
  return null;
}

export const MASCOT_FEEDBACK_WINDOW_MS = 5_000;
export const MASCOT_FEEDBACK_DURATION_MS = 900;

export function isRecentMascotEvent(event: KairosEvent, now = Date.now()): boolean {
  const at = Date.parse(event.at);
  return Number.isFinite(at) && now >= at && now - at <= MASCOT_FEEDBACK_WINDOW_MS;
}
