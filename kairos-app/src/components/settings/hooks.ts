import { useCallback, useEffect, useRef, useState } from 'react';

/**
 * A local, editable copy of a stored value that follows the store.
 *
 * Edits stay local (instant, no flicker while a save is in flight) and, when
 * the stored value changes for any reason — the save landing, a restore, the
 * same setting edited in another room — the copy adopts it. Uses React's
 * "adjust state while rendering" pattern, so there is no effect and no extra
 * paint with a stale value.
 */
export function useSyncedDraft<T>(source: T, same: (draft: T, source: T) => boolean = Object.is): [T, (next: T) => void] {
  const [draft, setDraft] = useState(source);
  const [seen, setSeen] = useState(source);
  if (!Object.is(source, seen)) {
    setSeen(source);
    // `same` lets a field keep an equivalent draft (a name with the trailing
    // space the user is about to follow with a surname, saved trimmed).
    if (!same(draft, source)) setDraft(source);
  }
  return [draft, setDraft];
}

/**
 * Debounced call that is never lost: a pending call is flushed when the
 * component unmounts (leaving the room mid-edit still saves the last value).
 */
export function useDebouncedCallback<A extends unknown[]>(fn: (...args: A) => void, ms: number): (...args: A) => void {
  const fnRef = useRef(fn);
  const timer = useRef<number | null>(null);
  const pending = useRef<A | null>(null);

  useEffect(() => {
    fnRef.current = fn;
  }, [fn]);

  useEffect(() => () => {
    if (timer.current !== null) window.clearTimeout(timer.current);
    const args = pending.current;
    pending.current = null;
    if (args) fnRef.current(...args);
  }, []);

  return useCallback((...args: A) => {
    pending.current = args;
    if (timer.current !== null) window.clearTimeout(timer.current);
    timer.current = window.setTimeout(() => {
      timer.current = null;
      const next = pending.current;
      pending.current = null;
      if (next) fnRef.current(...next);
    }, ms);
  }, [ms]);
}
