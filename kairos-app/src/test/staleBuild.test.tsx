import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { render, screen } from '@testing-library/react';
import { ErrorBoundary } from '@/components/ui/ErrorBoundary';
import {
  STALE_BUILD_WINDOW_MS,
  claimStaleBuildReload,
  installStaleBuildRecovery,
  isReloadingForStaleBuild,
  resetStaleBuildRecoveryForTests,
} from '@/lib/staleBuild';

/** What Vite dispatches when a lazy chunk of the running build cannot be loaded. */
function preloadError(): Event {
  const event = new Event('vite:preloadError', { cancelable: true });
  Object.assign(event, { payload: new TypeError('Failed to fetch dynamically imported module: /assets/JournalView-old.js') });
  return event;
}

function memoryStorage(): Storage {
  const data = new Map<string, string>();
  return {
    get length() { return data.size; },
    clear: () => data.clear(),
    getItem: (key) => data.get(key) ?? null,
    key: (index) => [...data.keys()][index] ?? null,
    removeItem: (key) => { data.delete(key); },
    setItem: (key, value) => { data.set(key, String(value)); },
  };
}

function Thrower(): never {
  throw new TypeError("Cannot read properties of undefined (reading 'JournalView')");
}

describe('stale web build recovery', () => {
  let uninstall: (() => void) | null = null;

  beforeEach(() => {
    window.sessionStorage.clear();
    window.localStorage.removeItem('kairos:last-error');
    resetStaleBuildRecoveryForTests();
  });

  afterEach(() => {
    uninstall?.();
    uninstall = null;
    resetStaleBuildRecoveryForTests();
    vi.restoreAllMocks();
  });

  it('allows one reload per minute in a tab, and none without session storage', () => {
    const storage = memoryStorage();
    expect(claimStaleBuildReload(1_000, storage)).toBe(true);
    expect(claimStaleBuildReload(1_000 + STALE_BUILD_WINDOW_MS - 1, storage)).toBe(false);
    expect(claimStaleBuildReload(1_000 + STALE_BUILD_WINDOW_MS, storage)).toBe(true);
    expect(claimStaleBuildReload(5_000, null)).toBe(false);
    const broken = memoryStorage();
    broken.getItem = () => { throw new Error('blocked'); };
    expect(claimStaleBuildReload(5_000, broken)).toBe(false);
  });

  it('reloads once when a lazy part of an older build is missing, and swallows the follow-up errors', () => {
    const reload = vi.fn();
    uninstall = installStaleBuildRecovery(window, reload);
    const first = preloadError();
    window.dispatchEvent(first);
    expect(reload).toHaveBeenCalledTimes(1);
    expect(first.defaultPrevented).toBe(true);
    expect(isReloadingForStaleBuild()).toBe(true);
    const second = preloadError();
    window.dispatchEvent(second);
    expect(reload).toHaveBeenCalledTimes(1);
    expect(second.defaultPrevented).toBe(true);
  });

  it('lets a second failure after the reload reach the error screen: no reload loop', () => {
    const reload = vi.fn();
    uninstall = installStaleBuildRecovery(window, reload);
    window.dispatchEvent(preloadError());
    expect(reload).toHaveBeenCalledTimes(1);
    // The reloaded page: a fresh module, the same tab session.
    resetStaleBuildRecoveryForTests();
    const again = preloadError();
    window.dispatchEvent(again);
    expect(reload).toHaveBeenCalledTimes(1);
    expect(again.defaultPrevented).toBe(false);
    expect(isReloadingForStaleBuild()).toBe(false);
  });

  it('shows the recovery screen for a real error, and a quiet surface while reloading into the new build', () => {
    vi.spyOn(console, 'error').mockImplementation(() => undefined);
    const { unmount } = render(<ErrorBoundary><Thrower /></ErrorBoundary>);
    expect(screen.getByText('مشکلی پیش آمد')).toBeTruthy();
    expect(screen.getByRole('button', { name: 'بازخوانی برنامه' })).toBeTruthy();
    expect(window.localStorage.getItem('kairos:last-error')).toContain('JournalView');
    unmount();
    window.localStorage.removeItem('kairos:last-error');

    uninstall = installStaleBuildRecovery(window, vi.fn());
    window.dispatchEvent(preloadError());
    const { container } = render(<ErrorBoundary><Thrower /></ErrorBoundary>);
    expect(screen.queryByText('مشکلی پیش آمد')).toBeNull();
    expect(container.querySelector('[aria-busy="true"]')).not.toBeNull();
    expect(window.localStorage.getItem('kairos:last-error')).toBeNull();
  });
});
