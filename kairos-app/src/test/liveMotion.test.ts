import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import {
  AWAKE_MS,
  DROWSY_MS,
  getLiveState,
  HOLD_MS,
  installLiveMotion,
  noteInteraction,
  phaseFor,
  resetLiveMotionForTests,
  SCROLL_IDLE_MS,
  type LiveState,
} from '@/lib/liveMotion';
import { auroraInterval, driftAt, parseColor } from '@/lib/auroraField';
import { ambientFps } from '@/components/gl/stageRenderer';

/**
 * Live motion (R32): the effects stay, the GPU belongs to the interaction. The
 * orbit and the aurora field draw at a rate set by one rhythm — hold while the
 * user touches or scrolls, awake while they read, drowsy, then rest — and the
 * jank fix is that nothing ambient competes with a scroll frame.
 */

describe('live rhythm', () => {
  let stop: () => void = () => {};
  beforeEach(() => {
    vi.useFakeTimers();
    resetLiveMotionForTests();
  });
  afterEach(() => {
    stop();
    stop = () => {};
    vi.useRealTimers();
    resetLiveMotionForTests();
  });

  it('maps idle time to hold, awake, drowsy and rest', () => {
    expect(phaseFor(0)).toBe('hold');
    expect(phaseFor(HOLD_MS)).toBe('awake');
    expect(phaseFor(AWAKE_MS)).toBe('drowsy');
    expect(phaseFor(DROWSY_MS)).toBe('rest');
  });

  it('holds on a touch, wakes after it and slows down without one', () => {
    stop = installLiveMotion();
    document.dispatchEvent(new Event('pointerdown'));
    expect(getLiveState().phase).toBe('hold');
    vi.advanceTimersByTime(HOLD_MS + 5);
    expect(getLiveState().phase).toBe('awake');
    vi.advanceTimersByTime(AWAKE_MS);
    expect(getLiveState().phase).toBe('drowsy');
    vi.advanceTimersByTime(DROWSY_MS);
    expect(getLiveState().phase).toBe('rest');
  });

  it('flags a scroll burst only for its length', () => {
    noteInteraction('scroll');
    expect(getLiveState()).toEqual({ phase: 'hold', scrolling: true });
    vi.advanceTimersByTime(SCROLL_IDLE_MS + 5);
    expect(getLiveState().scrolling).toBe(false);
  });

  it('rests in the background', () => {
    stop = installLiveMotion();
    Object.defineProperty(document, 'visibilityState', { configurable: true, get: () => 'hidden' });
    document.dispatchEvent(new Event('visibilitychange'));
    expect(getLiveState().phase).toBe('rest');
    Reflect.deleteProperty(document, 'visibilityState');
  });
});

describe('frame budgets', () => {
  const at = (phase: LiveState['phase'], scrolling = false): LiveState => ({ phase, scrolling });

  it('gives the orbit no ambient frame while scrolling or at rest, and less when lean', () => {
    expect(ambientFps(at('awake', true), false)).toBe(0);
    expect(ambientFps(at('rest'), false)).toBe(0);
    expect(ambientFps(at('awake'), false)).toBe(60);
    expect(ambientFps(at('awake'), true)).toBe(30);
    expect(ambientFps(at('hold'), false)).toBe(30);
    expect(ambientFps(at('drowsy'), false)).toBe(24);
  });

  it('lets the aurora drift at 15 fps awake, 8 drowsy, and freeze for any interaction', () => {
    expect(auroraInterval(at('awake'))).toBeCloseTo(1000 / 15);
    expect(auroraInterval(at('drowsy'))).toBeCloseTo(1000 / 8);
    expect(auroraInterval(at('hold'))).toBe(0);
    expect(auroraInterval(at('awake', true))).toBe(0);
    expect(auroraInterval(at('rest'))).toBe(0);
  });

  it('keeps the old drift paths (played alternate, so a loop) and reads theme colours safely', () => {
    const blob = { path: [[0, 0, 0, 1], [0.5, 9, 5, 1.08], [1, -5, 9, 0.96]] as Array<[number, number, number, number]>, period: 26 };
    expect(driftAt(blob, 0)).toEqual({ dx: 0, dy: 0, s: 1 });
    const turn = driftAt(blob, 26);
    expect(turn.dx).toBeCloseTo(-5, 5);
    expect(turn.dy).toBeCloseTo(9, 5);
    const back = driftAt(blob, 52);
    expect(back.dx).toBeCloseTo(0, 5);
    expect(back.dy).toBeCloseTo(0, 5);
    expect(parseColor('rgb(10, 20, 30)', [0, 0, 0])).toEqual([10, 20, 30]);
    expect(parseColor('not a colour', [1, 2, 3])).toEqual([1, 2, 3]);
  });
});
