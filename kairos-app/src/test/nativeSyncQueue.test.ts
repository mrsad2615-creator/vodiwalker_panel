import { Capacitor } from '@capacitor/core';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { deferNativeSync, NATIVE_SYNC_DELAY_MS } from '@/lib/nativeSyncQueue';

/**
 * Native reminder syncs (R24): a burst of edits becomes one sync after a quiet
 * spell, and a pending sync runs at once when the app goes to the background.
 */

function setVisibility(state: DocumentVisibilityState) {
  Object.defineProperty(document, 'visibilityState', { configurable: true, get: () => state });
  document.dispatchEvent(new Event('visibilitychange'));
}

describe('deferNativeSync', () => {
  beforeEach(() => {
    vi.useFakeTimers();
    vi.spyOn(Capacitor, 'isNativePlatform').mockReturnValue(true);
  });

  afterEach(() => {
    vi.useRealTimers();
    vi.restoreAllMocks();
    Object.defineProperty(document, 'visibilityState', { configurable: true, get: () => 'visible' });
  });

  it('coalesces a burst: each newer request cancels the pending one, and only the last runs', () => {
    const runs = [vi.fn(async () => {}), vi.fn(async () => {}), vi.fn(async () => {})];
    let cancel = deferNativeSync(runs[0]);
    vi.advanceTimersByTime(NATIVE_SYNC_DELAY_MS - 50);
    cancel?.(); // the effect's inputs changed again
    cancel = deferNativeSync(runs[1]);
    vi.advanceTimersByTime(NATIVE_SYNC_DELAY_MS - 50);
    cancel?.();
    cancel = deferNativeSync(runs[2]);
    vi.advanceTimersByTime(NATIVE_SYNC_DELAY_MS - 1);
    expect(runs[2]).not.toHaveBeenCalled();
    vi.advanceTimersByTime(1);
    expect(runs[0]).not.toHaveBeenCalled();
    expect(runs[1]).not.toHaveBeenCalled();
    expect(runs[2]).toHaveBeenCalledTimes(1);
    cancel?.(); // a late cleanup after the run is harmless
    vi.advanceTimersByTime(NATIVE_SYNC_DELAY_MS * 3);
    expect(runs[2]).toHaveBeenCalledTimes(1);
  });

  it('runs a pending sync at once when the app goes to the background, and only once', () => {
    const run = vi.fn(async () => {});
    deferNativeSync(run);
    setVisibility('hidden');
    expect(run).toHaveBeenCalledTimes(1);
    vi.advanceTimersByTime(NATIVE_SYNC_DELAY_MS * 2);
    setVisibility('visible');
    setVisibility('hidden');
    expect(run).toHaveBeenCalledTimes(1);
  });

  it('never runs a cancelled sync, even when the app goes to the background', () => {
    const run = vi.fn(async () => {});
    const cancel = deferNativeSync(run);
    cancel?.();
    setVisibility('hidden');
    vi.advanceTimersByTime(NATIVE_SYNC_DELAY_MS * 2);
    expect(run).not.toHaveBeenCalled();
  });

  it('reports a failed sync with the reminder sync error event', async () => {
    const onError = vi.fn();
    window.addEventListener('kairos-reminder-sync-error', onError);
    deferNativeSync(() => Promise.reject(new Error('bridge')));
    vi.advanceTimersByTime(NATIVE_SYNC_DELAY_MS);
    await vi.waitFor(() => expect(onError).toHaveBeenCalledTimes(1));
    window.removeEventListener('kairos-reminder-sync-error', onError);
  });

  it('schedules nothing off the native platform', () => {
    vi.mocked(Capacitor.isNativePlatform).mockReturnValue(false);
    const run = vi.fn(async () => {});
    expect(deferNativeSync(run)).toBeUndefined();
    vi.advanceTimersByTime(NATIVE_SYNC_DELAY_MS * 2);
    setVisibility('hidden');
    expect(run).not.toHaveBeenCalled();
  });
});
