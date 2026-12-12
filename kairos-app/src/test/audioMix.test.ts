import { describe, expect, it } from 'vitest';
import {
  activeLayerCount,
  formatSleepRemaining,
  LAYERS,
  normalizeMix,
  SLEEP_TIMER_PRESETS,
  SOUND_PROFILES,
} from '@/lib/audio/layers';

describe('sound mix', () => {
  it('ships fifteen sound layers and seven profiles', () => {
    expect(LAYERS).toHaveLength(15);
    expect(SOUND_PROFILES).toHaveLength(7);
    expect(SLEEP_TIMER_PRESETS).toContain(0);
  });

  it('clamps levels into 0..1 and drops near-silent layers', () => {
    const mix = normalizeMix({ rain: 2, ocean: -3, wind: 0.005, brown: 0.4 });
    expect(mix).toEqual({ rain: 1, brown: 0.4 });
  });

  it('keeps every requested layer in a dense mix', () => {
    const dense = Object.fromEntries(LAYERS.map((layer) => [layer.id, 0.6]));
    const mix = normalizeMix(dense);
    expect(Object.keys(mix)).toHaveLength(LAYERS.length);
    expect(mix).toEqual(dense);
  });

  it('ignores unknown layer ids from older builds', () => {
    expect(normalizeMix({ 'old-layer': 0.7, rain: 0.5 } as never)).toEqual({ rain: 0.5 });
  });

  it('every profile is a valid, non-empty mix', () => {
    for (const profile of SOUND_PROFILES) {
      const mix = normalizeMix(profile.mix);
      expect(activeLayerCount(mix)).toBeGreaterThan(0);
      for (const level of Object.values(mix)) expect(level).toBeGreaterThan(0);
    }
  });

  it('formats the sleep countdown in Latin digits', () => {
    expect(formatSleepRemaining(0)).toBe('0:00');
    expect(formatSleepRemaining(65)).toBe('1:05');
    expect(formatSleepRemaining(3600)).toBe('60:00');
    expect(formatSleepRemaining(-10)).toBe('0:00');
  });
});
