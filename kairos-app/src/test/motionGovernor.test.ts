import { readFileSync } from 'node:fs';
import { join } from 'node:path';
import { describe, expect, it } from 'vitest';
import {
  BATTERY_LOW_LEVEL,
  UNKNOWN_BATTERY,
  batteryPercent,
  describeMotion,
  motionPreferenceOf,
  resolveMotion,
  type BatteryState,
} from '@/lib/motionGovernor';

/**
 * The owner's rule (Request 8): effects follow the phone's battery. Above 30 %
 * the app runs at its top level; at 30 % or below, and not charging, every live
 * effect steps down to the light level. A manual level always wins.
 */

const battery = (level: number | null, charging: boolean | null = false): BatteryState => ({
  supported: level !== null,
  level,
  charging,
});

describe('motion preference from the settings row', () => {
  it('reads the explicit automatic flag first', () => {
    expect(motionPreferenceOf({ motionLevel: 'standard', motionAuto: true })).toBe('auto');
    expect(motionPreferenceOf({ motionLevel: 'ultra', motionAuto: false })).toBe('ultra');
    expect(motionPreferenceOf({ motionLevel: 'cinematic', motionAuto: false })).toBe('cinematic');
  });

  it('treats an untouched legacy default as automatic but keeps explicit legacy choices manual', () => {
    expect(motionPreferenceOf({ motionLevel: 'cinematic' })).toBe('auto');
    expect(motionPreferenceOf({ motionLevel: 'standard' })).toBe('standard');
    expect(motionPreferenceOf({ motionLevel: 'ultra' })).toBe('ultra');
    expect(motionPreferenceOf(null)).toBe('auto');
    expect(motionPreferenceOf({})).toBe('auto');
  });
});

describe('resolveMotion (pure)', () => {
  it('keeps the top level above 30 % and steps down at 30 % or below while discharging', () => {
    expect(BATTERY_LOW_LEVEL).toBe(0.3);
    expect(resolveMotion('auto', battery(0.31))).toMatchObject({ level: 'ultra', reason: 'battery-ok' });
    expect(resolveMotion('auto', battery(1))).toMatchObject({ level: 'ultra', reason: 'battery-ok' });
    expect(resolveMotion('auto', battery(0.3))).toMatchObject({ level: 'standard', reason: 'battery-low' });
    expect(resolveMotion('auto', battery(0.29))).toMatchObject({ level: 'standard', reason: 'battery-low' });
    expect(resolveMotion('auto', battery(0.05))).toMatchObject({ level: 'standard', reason: 'battery-low' });
  });

  it('keeps the top level while charging, even when the charge is low', () => {
    expect(resolveMotion('auto', battery(0.12, true))).toMatchObject({ level: 'ultra', reason: 'charging' });
  });

  it('falls back to the top level when the device does not report its battery', () => {
    expect(resolveMotion('auto', UNKNOWN_BATTERY)).toMatchObject({ level: 'ultra', reason: 'unknown' });
    expect(resolveMotion('auto')).toMatchObject({ level: 'ultra', reason: 'unknown' });
    expect(resolveMotion('auto', { supported: true, level: Number.NaN, charging: false })).toMatchObject({ reason: 'unknown' });
  });

  it('never lets the battery override a manual level', () => {
    for (const level of ['standard', 'cinematic', 'ultra'] as const) {
      expect(resolveMotion(level, battery(0.04))).toMatchObject({ level, reason: 'manual', preference: level });
      expect(resolveMotion(level, battery(0.95, true))).toMatchObject({ level, reason: 'manual' });
    }
  });

  it('is deterministic', () => {
    const state = battery(0.3);
    expect(resolveMotion('auto', state)).toEqual(resolveMotion('auto', state));
  });
});

describe('the Settings status line', () => {
  it('reports whole percents in Persian digits and says why the level was chosen', () => {
    expect(batteryPercent(battery(0.304))).toBe(30);
    expect(batteryPercent(UNKNOWN_BATTERY)).toBeNull();
    expect(describeMotion(resolveMotion('auto', battery(0.3)))).toContain('۳۰٪');
    expect(describeMotion(resolveMotion('auto', battery(0.3)))).toContain('سبک');
    expect(describeMotion(resolveMotion('auto', battery(0.82)))).toContain('۸۲٪');
    expect(describeMotion(resolveMotion('auto', battery(0.82)))).toContain('۳۰٪');
    expect(describeMotion(resolveMotion('auto', battery(0.2, true)))).toContain('شارژ');
    expect(describeMotion(resolveMotion('auto', UNKNOWN_BATTERY))).toContain('گزارش نمی‌کند');
    expect(describeMotion(resolveMotion('standard', battery(0.9)))).toContain('دستی');
  });
});

describe('motion governor privacy', () => {
  // Moved from sectionIntel.test.ts when the smart lens and its engine were removed (R20).
  it('never reaches for the network', () => {
    for (const file of ['lib/motionGovernor.ts', 'lib/battery.ts']) {
      const code = readFileSync(join(process.cwd(), 'src', file), 'utf8');
      // Code only: a URL in a string literal would be a request target; comments may cite specs.
      expect(code, file).not.toMatch(/\bfetch\s*\(|XMLHttpRequest|WebSocket|sendBeacon|EventSource|['"`]https?:\/\//);
    }
  });
});
