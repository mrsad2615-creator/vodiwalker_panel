import { normalizeCommand } from './commands';

/** Only a short, read-only continuation is inferred. It cannot create an action.
 * Topic is session-local; persisted history is not authority or instructions.
 */
export type ReadTopic = 'tasks' | 'focus';
export type Followup = { type: 'none' } | { type: 'clarify' } | { type: 'read'; query: string; interpretation: string };

export function resolveReadFollowup(raw: string, previous: ReadTopic | null): Followup {
  const text = normalizeCommand(raw);
  const match = /^(?:و )?(امروز|دیروز|فردا|این هفته|هفته قبل|هفته گذشته)(?: چطور(?:ه| بود| است)?| چی| چه طور)?$/.exec(text);
  if (!match) return { type: 'none' };
  if (!previous) return { type: 'clarify' };
  const subject = previous === 'tasks' ? 'وظایف' : 'تمرکز';
  return { type: 'read', query: `${subject} ${match[1]}`, interpretation: `برداشت من: پرسش دربارهٔ ${subject} ${match[1]} است.` };
}
