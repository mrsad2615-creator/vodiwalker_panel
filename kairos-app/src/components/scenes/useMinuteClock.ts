import { useSyncExternalStore } from 'react';

function subscribe(onChange: () => void) {
  // Checked four times a minute; the snapshot only changes at minute boundaries,
  // so React re-renders at most once per minute.
  const timer = window.setInterval(onChange, 15_000);
  return () => window.clearInterval(timer);
}
const readMinute = () => Math.floor(Date.now() / 60_000);

/** Minutes since local midnight, refreshed once per minute while mounted. */
export function useMinuteOfDay(): number {
  const minuteStamp = useSyncExternalStore(subscribe, readMinute, readMinute);
  const date = new Date(minuteStamp * 60_000);
  return date.getHours() * 60 + date.getMinutes();
}

/** Epoch minute, refreshed once per minute while mounted (for minute-fresh predictions). */
export function useMinuteStamp(): number {
  return useSyncExternalStore(subscribe, readMinute, readMinute);
}
