import { useSyncExternalStore } from 'react';
import { liveQuery, type Subscription } from 'dexie';

/**
 * One shared live query per data set (R24).
 *
 * Before, every component that read tasks (the provider, Home, the task room,
 * search, the assistant…) ran its own Dexie liveQuery: the same table was read
 * and observed several times, each room started with an empty array on every
 * mount (a false empty state until its own query resolved) and re-read the
 * table again on every visit.
 *
 * Now one query per key is shared by all readers through useSyncExternalStore:
 * - the first reader starts it, later readers get the current rows at once;
 * - a result that did not change keeps its identity, so nothing re-renders;
 * - after the last reader leaves, the live query lingers for LINGER_MS and is
 *   then stopped, but its last rows are KEPT: rooms hidden behind <Activity>
 *   release their subscriptions, and a room shown again must render the rows
 *   it showed before (stale for at most one query round trip) — never the
 *   empty default, which would flash an empty state over real data. The query
 *   restarts with the first reader and replaces the rows only if they changed.
 *
 * Under test the linger is 0 (no stray timers) and test/setup.ts resets the
 * cache after every test.
 */
export const LINGER_MS = import.meta.env?.MODE === 'test' ? 0 : 30_000;

/** What readers see. Replaced (never mutated) on every change, so React notices errors too. */
interface Snapshot<T> {
  value: T;
  error: unknown;
}

interface Entry<T> {
  snapshot: Snapshot<T>;
  hasValue: boolean;
  listeners: Set<() => void>;
  subscription: Subscription | null;
  linger: ReturnType<typeof setTimeout> | null;
}

const entries = new Map<string, Entry<unknown>>();

function sameRows(a: unknown, b: unknown): boolean {
  if (Object.is(a, b)) return true;
  if (!Array.isArray(a) || !Array.isArray(b) || a.length !== b.length) return false;
  // Dexie hands out fresh objects on every read: compare the rows' content once,
  // shallowly per row (rows are flat records; nested arrays are compared as JSON).
  for (let index = 0; index < a.length; index += 1) {
    const left = a[index] as Record<string, unknown> | null;
    const right = b[index] as Record<string, unknown> | null;
    if (left === right) continue;
    if (!left || !right || typeof left !== 'object' || typeof right !== 'object') return false;
    const keys = Object.keys(left);
    if (keys.length !== Object.keys(right).length) return false;
    for (const key of keys) {
      const l = left[key];
      const r = right[key];
      if (Object.is(l, r)) continue;
      if (typeof l === 'object' && l !== null && typeof r === 'object' && r !== null) {
        if (JSON.stringify(l) !== JSON.stringify(r)) return false;
        continue;
      }
      return false;
    }
  }
  return true;
}

function entryFor<T>(key: string, fallback: T): Entry<T> {
  let entry = entries.get(key) as Entry<T> | undefined;
  if (!entry) {
    entry = { snapshot: { value: fallback, error: null }, hasValue: false, listeners: new Set(), subscription: null, linger: null };
    entries.set(key, entry as Entry<unknown>);
  }
  return entry;
}

function notify(entry: Entry<unknown>): void {
  for (const listener of [...entry.listeners]) listener();
}

function start<T>(entry: Entry<T>, querier: () => Promise<T> | T): void {
  if (entry.subscription) return;
  entry.subscription = liveQuery(querier).subscribe({
    next: (rows) => {
      const recovered = entry.snapshot.error !== null;
      if (entry.hasValue && !recovered && sameRows(entry.snapshot.value, rows)) return;
      entry.snapshot = { value: entry.hasValue && sameRows(entry.snapshot.value, rows) ? entry.snapshot.value : rows, error: null };
      entry.hasValue = true;
      notify(entry as Entry<unknown>);
    },
    error: (error) => {
      // A failed live query is finished: drop it, so the next reader (the room's
      // "try again") starts a new one.
      entry.subscription = null;
      entry.snapshot = { value: entry.snapshot.value, error: error ?? new Error('live query failed') };
      notify(entry as Entry<unknown>);
    },
  });
}

/** Stops the live query; the last rows stay as the snapshot until a reader restarts it. */
function stop<T>(entry: Entry<T>): void {
  entry.subscription?.unsubscribe();
  entry.subscription = null;
  // A remembered failure is not replayed to the next reader: it retries instead.
  if (entry.snapshot.error !== null) entry.snapshot = { value: entry.snapshot.value, error: null };
}

function subscribeTo<T>(key: string, querier: () => Promise<T> | T, fallback: T) {
  return (listener: () => void) => {
    const entry = entryFor(key, fallback);
    if (entry.linger) {
      clearTimeout(entry.linger);
      entry.linger = null;
    }
    entry.listeners.add(listener);
    start(entry, querier);
    return () => {
      entry.listeners.delete(listener);
      if (entry.listeners.size > 0) return;
      if (LINGER_MS <= 0) {
        stop(entry);
        return;
      }
      entry.linger = setTimeout(() => {
        entry.linger = null;
        if (entry.listeners.size === 0) stop(entry);
      }, LINGER_MS);
    };
  };
}

const subscribers = new Map<string, (listener: () => void) => () => void>();
const snapshots = new Map<string, () => unknown>();

/**
 * Rows for `key`, shared by every reader. `querier` must always produce the same
 * data for the same key (it is only called by the first reader). Throws the
 * query's error so the nearest error boundary can offer recovery.
 */
export function useLiveTable<T>(key: string, querier: () => Promise<T> | T, fallback: T): T {
  let subscribe = subscribers.get(key) as ((listener: () => void) => () => void) | undefined;
  if (!subscribe) {
    subscribe = subscribeTo(key, querier, fallback);
    subscribers.set(key, subscribe);
  }
  let snapshot = snapshots.get(key) as (() => Snapshot<T>) | undefined;
  if (!snapshot) {
    snapshot = () => entryFor(key, fallback).snapshot;
    snapshots.set(key, snapshot as () => unknown);
  }
  const state = useSyncExternalStore(subscribe, snapshot, snapshot);
  if (state.error !== null) throw state.error;
  return state.value;
}

/**
 * Whether `key` has produced its first result (false = still loading, which is
 * not the same as "empty"). Read it in render right after the rows hook: the
 * render that receives the first rows also sees `true`.
 */
export function isLiveTableReady(key: string): boolean {
  return entries.get(key)?.hasValue === true;
}

/** Test seam: forget every shared query. */
export function resetLiveTablesForTests(): void {
  for (const entry of entries.values()) {
    if (entry.linger) clearTimeout(entry.linger);
    stop(entry);
    entry.listeners.clear();
  }
  entries.clear();
  subscribers.clear();
  snapshots.clear();
}
