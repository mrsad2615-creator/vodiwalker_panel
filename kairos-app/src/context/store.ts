import { useCallback, useSyncExternalStore } from 'react';

/**
 * A tiny external store for app state that changes often (the active room, the
 * focus clock, toasts, the task sheet). Readers subscribe through
 * useSyncExternalStore, so an update re-renders only the components that read
 * that value — never every consumer of a shared context. It also matters for the
 * rooms kept alive behind <Activity mode="hidden">: a hidden room's
 * subscriptions are effects, so they are released while it is hidden and the
 * room catches up once when it is shown again, instead of re-rendering in the
 * background on every tick.
 */
export interface Store<T> {
  get(): T;
  set(next: T | ((previous: T) => T)): void;
  subscribe(listener: () => void): () => void;
}

export function createStore<T>(initial: T): Store<T> {
  let value = initial;
  const listeners = new Set<() => void>();
  return {
    get: () => value,
    set(next) {
      const resolved = typeof next === 'function' ? (next as (previous: T) => T)(value) : next;
      if (Object.is(resolved, value)) return;
      value = resolved;
      // A copy: a listener may unsubscribe (or subscribe) while we notify.
      for (const listener of [...listeners]) listener();
    },
    subscribe(listener) {
      listeners.add(listener);
      return () => {
        listeners.delete(listener);
      };
    },
  };
}

export function useStore<T>(store: Store<T>): T {
  return useSyncExternalStore(store.subscribe, store.get, store.get);
}

/**
 * Reads one derived value. The selector must return a primitive (or a value that
 * is stable for the same input), because the result is compared with Object.is:
 * the component re-renders only when that value changes.
 */
export function useStoreSelector<T, S>(store: Store<T>, selector: (value: T) => S): S {
  const read = useCallback(() => selector(store.get()), [store, selector]);
  return useSyncExternalStore(store.subscribe, read, read);
}
