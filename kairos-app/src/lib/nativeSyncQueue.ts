import { Capacitor } from '@capacitor/core';

/** Quiet spell before a native reminder sync (see the reminder effects in AppProvider). */
export const NATIVE_SYNC_DELAY_MS = 400;

/**
 * Runs `run` after NATIVE_SYNC_DELAY_MS unless cancelled first (an effect's
 * inputs changed again — the newer sync replaces it). Each native sync cancels
 * and reschedules a whole family of alarms over the bridge, so a burst of edits
 * (four habits ticked in a row) becomes one sync after the burst.
 *
 * A pending sync runs at once when the app goes to the background, so a change
 * is never left unsynced when Android pauses the WebView. Off the native
 * platform the syncs are no-ops, and nothing is scheduled. A failed sync is
 * reported with the `kairos-reminder-sync-error` window event.
 *
 * Returns the cancel function (the effect cleanup), or undefined when nothing
 * was scheduled.
 */
export function deferNativeSync(run: () => Promise<void>): (() => void) | undefined {
  if (!Capacitor.isNativePlatform()) return undefined;
  let settled = false;
  const finish = () => {
    settled = true;
    window.clearTimeout(timer);
    document.removeEventListener('visibilitychange', onVisibility);
  };
  const fire = () => {
    if (settled) return;
    finish();
    void run().catch(() => {
      window.dispatchEvent(new Event('kairos-reminder-sync-error'));
    });
  };
  const onVisibility = () => {
    if (document.visibilityState === 'hidden') fire();
  };
  const timer = window.setTimeout(fire, NATIVE_SYNC_DELAY_MS);
  document.addEventListener('visibilitychange', onVisibility);
  return () => {
    if (!settled) finish();
  };
}
