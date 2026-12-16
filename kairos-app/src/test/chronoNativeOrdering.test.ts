import { beforeEach, describe, expect, it, vi } from 'vitest';
import type { FocusClockState } from '@/lib/focusTimer';

const native = vi.hoisted(() => ({ start: vi.fn(), update: vi.fn(), stop: vi.fn() }));
vi.mock('@capacitor/core', () => ({
  Capacitor: { isNativePlatform: () => true, getPlatform: () => 'android' },
  registerPlugin: () => native,
}));
import { mirrorChronoRun, startChronoNotification, stopChronoNotification } from '@/lib/chrono/native';

const state: FocusClockState = {
  mode: 'countdown', phase: 'focus', isRunning: true, focusMinutes: 25,
  shortBreakMinutes: 5, longBreakMinutes: 15, remainingSeconds: 120,
  elapsedSeconds: 0, completedCycles: 0, linkedTaskId: null,
  sessionStartedAt: null, anchorMs: 100_000, anchorRemaining: 120, anchorElapsed: 0,
  plan: [{ kind: 'focus', label: 'تمرکز', seconds: 120 }], segmentIndex: 0,
};

describe('native mirror ordering', () => {
  beforeEach(() => { native.start.mockReset(); native.update.mockReset(); native.stop.mockReset(); });
  it('waits for a delayed stop before starting a new session and projects its current clock', async () => {
    let finish!: () => void;
    native.stop.mockImplementationOnce(() => new Promise<void>((resolve) => { finish = resolve; }));
    native.start.mockResolvedValue(undefined);
    const now = vi.spyOn(Date, 'now').mockReturnValue(100_000);
    try {
      const stop = stopChronoNotification();
      const start = startChronoNotification(state);
      await vi.waitFor(() => expect(native.stop).toHaveBeenCalledTimes(1));
      expect(native.start).not.toHaveBeenCalled();
      now.mockReturnValue(105_000);
      finish();
      await Promise.all([stop, start]);
      expect(native.start).toHaveBeenCalledWith(expect.objectContaining({ remainingSeconds: 115, elapsedSeconds: 5 }));
    } finally { now.mockRestore(); }
  });

  it('performs the update fallback before a later stop, including after an error', async () => {
    native.update.mockRejectedValueOnce(new Error('unavailable'));
    let finish!: () => void;
    native.start.mockImplementationOnce(() => new Promise<void>((resolve) => { finish = resolve; }));
    native.stop.mockClear().mockResolvedValue(undefined);
    const update = mirrorChronoRun({ ...state, isRunning: false });
    const stop = stopChronoNotification();
    await vi.waitFor(() => expect(native.start).toHaveBeenCalledTimes(1));
    expect(native.stop).not.toHaveBeenCalled();
    finish();
    await Promise.all([update, stop]);
    expect(native.stop).toHaveBeenCalledTimes(1);
  });
});
