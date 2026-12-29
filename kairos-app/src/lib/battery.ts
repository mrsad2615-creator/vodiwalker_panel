import { useSyncExternalStore } from 'react';
import { UNKNOWN_BATTERY, type BatteryState } from './motionGovernor';

/**
 * On-device battery status, shared by the whole app through one subscription.
 *
 * Uses the W3C Battery Status API (`navigator.getBattery`). It exists in the
 * Android System WebView that runs KAIROS (a secure https://localhost context,
 * Capacitor's default scheme) and in Chromium browsers. Firefox and Safari do
 * not expose it — there, and in tests, the state simply stays "unknown" and
 * the motion governor keeps its top level. Nothing is sent anywhere: the API is
 * read-only and local, with no permission prompt.
 */
interface BatteryManagerLike extends EventTarget {
  level: number;
  charging: boolean;
}

type GetBattery = () => Promise<BatteryManagerLike>;

let snapshot: BatteryState = UNKNOWN_BATTERY;
let started = false;
let manager: BatteryManagerLike | null = null;
const listeners = new Set<() => void>();

function publish(next: BatteryState) {
  if (next.supported === snapshot.supported && next.level === snapshot.level && next.charging === snapshot.charging) return;
  snapshot = next;
  for (const listener of listeners) listener();
}

function read(source: BatteryManagerLike): BatteryState {
  const level = typeof source.level === 'number' && Number.isFinite(source.level) ? Math.min(1, Math.max(0, source.level)) : null;
  const charging = typeof source.charging === 'boolean' ? source.charging : null;
  return { supported: level !== null, level, charging };
}

const onChange = () => {
  if (manager) publish(read(manager));
};

function start() {
  if (started) return;
  started = true;
  if (typeof navigator === 'undefined') return;
  const getBattery = (navigator as Navigator & { getBattery?: GetBattery }).getBattery;
  if (typeof getBattery !== 'function') return;
  let pending: Promise<BatteryManagerLike>;
  try {
    pending = getBattery.call(navigator);
  } catch {
    return;
  }
  void Promise.resolve(pending).then(
    (battery) => {
      if (!battery) return;
      manager = battery;
      battery.addEventListener('levelchange', onChange);
      battery.addEventListener('chargingchange', onChange);
      publish(read(battery));
    },
    () => {
      // SecurityError / NotAllowedError (permissions policy, insecure origin): stay unknown.
    }
  );
}

export function subscribeBattery(listener: () => void): () => void {
  listeners.add(listener);
  start();
  return () => {
    listeners.delete(listener);
  };
}

export function getBatterySnapshot(): BatteryState {
  return snapshot;
}

const serverSnapshot = () => UNKNOWN_BATTERY;

/** Live battery state; re-renders only when the level or charging state changes. */
export function useBatteryStatus(): BatteryState {
  return useSyncExternalStore(subscribeBattery, getBatterySnapshot, serverSnapshot);
}

/** Test seam: forget the cached manager so a mocked navigator.getBattery is picked up again. */
export function resetBatteryForTests(): void {
  if (manager) {
    manager.removeEventListener('levelchange', onChange);
    manager.removeEventListener('chargingchange', onChange);
  }
  manager = null;
  started = false;
  if (snapshot !== UNKNOWN_BATTERY) {
    snapshot = UNKNOWN_BATTERY;
    for (const listener of listeners) listener();
  }
  if (listeners.size > 0) start();
}
