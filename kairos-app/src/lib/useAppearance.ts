import { useSyncExternalStore } from 'react';
import type { MotionLevel } from './theme';

/**
 * Read the motion preference from the single theme attribute on <html>.
 * Charts and motion components share one observer instead of installing one
 * MutationObserver per mounted component. This avoids a burst of duplicate
 * subscriptions when a dashboard contains many animated visualizations.
 */
function readMotionLevel(): MotionLevel {
  if (typeof document === 'undefined') return 'cinematic';
  const value = document.documentElement.dataset.motion;
  return value === 'standard' || value === 'ultra' ? value : 'cinematic';
}

const listeners = new Set<() => void>();
let observer: MutationObserver | null = null;

function subscribe(listener: () => void): () => void {
  listeners.add(listener);
  if (listeners.size === 1 && typeof document !== 'undefined' && typeof MutationObserver !== 'undefined') {
    observer = new MutationObserver(() => {
      for (const subscriber of listeners) subscriber();
    });
    observer.observe(document.documentElement, { attributes: true, attributeFilter: ['data-motion'] });
  }
  return () => {
    listeners.delete(listener);
    if (listeners.size === 0) {
      observer?.disconnect();
      observer = null;
    }
  };
}

/** Subscribe once per active component; React compares the primitive snapshot. */
export function useMotionLevel(): MotionLevel {
  return useSyncExternalStore(subscribe, readMotionLevel, () => 'cinematic');
}
