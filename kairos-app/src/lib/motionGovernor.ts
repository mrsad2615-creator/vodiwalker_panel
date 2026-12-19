import type { MotionLevel } from './theme';
import { fa } from './persianDigits';

/**
 * Motion governor — turns the user's motion *preference* into the *effective*
 * level written to <html data-motion>.
 *
 * The owner's rule (Request 8): effects follow the phone's battery. While the
 * battery is above 30 % the app runs at its top level; once it reaches 30 %
 * (and is not charging) every live effect steps down to the light level to save
 * power. A manual level chosen in Settings always wins, and the operating
 * system's "reduce motion" switch still overrides everything in CSS and in
 * Framer Motion (MotionConfig reducedMotion="user").
 */
export type MotionPreference = 'auto' | MotionLevel;

/** At or below this charge (0–1) an automatic preference steps down. */
export const BATTERY_LOW_LEVEL = 0.3;

export interface BatteryState {
  /** False where the platform does not expose battery status (Firefox, Safari, tests). */
  supported: boolean;
  /** Charge 0–1, or null when unknown. */
  level: number | null;
  /** True while plugged in, null when unknown. */
  charging: boolean | null;
}

export const UNKNOWN_BATTERY: BatteryState = Object.freeze({ supported: false, level: null, charging: null });

export type MotionReason = 'manual' | 'battery-low' | 'battery-ok' | 'charging' | 'unknown';

export interface EffectiveMotion {
  preference: MotionPreference;
  level: MotionLevel;
  reason: MotionReason;
  battery: BatteryState;
}

interface MotionSettingsLike {
  motionLevel?: MotionLevel | null;
  motionAuto?: boolean | null;
}

/**
 * Reads the preference from the settings row.
 * - `motionAuto: true` → automatic; `false` → the stored manual level.
 * - Rows written before the automatic mode existed carry no flag. Their
 *   `cinematic` was the untouched default, so it now reads as automatic; an
 *   explicit `standard` (calm) or `ultra` choice is respected as manual.
 */
export function motionPreferenceOf(settings: MotionSettingsLike | null | undefined): MotionPreference {
  const level = settings?.motionLevel;
  const manual: MotionLevel = level === 'standard' || level === 'ultra' || level === 'cinematic' ? level : 'cinematic';
  if (settings?.motionAuto === true) return 'auto';
  if (settings?.motionAuto === false) return manual;
  return manual === 'cinematic' ? 'auto' : manual;
}

/** Pure resolution: same inputs, same level — easy to test and to explain in the UI. */
export function resolveMotion(preference: MotionPreference, battery: BatteryState = UNKNOWN_BATTERY): EffectiveMotion {
  if (preference !== 'auto') return { preference, level: preference, reason: 'manual', battery };
  const level = battery.level;
  if (!battery.supported || level === null || !Number.isFinite(level)) {
    return { preference, level: 'ultra', reason: 'unknown', battery };
  }
  if (battery.charging === true) return { preference, level: 'ultra', reason: 'charging', battery };
  // Chromium reports two decimals; compare with a hair of tolerance so 0.30 counts as "reached 30 %".
  if (level <= BATTERY_LOW_LEVEL + 1e-9) return { preference, level: 'standard', reason: 'battery-low', battery };
  return { preference, level: 'ultra', reason: 'battery-ok', battery };
}

/** Whole-percent charge for display, or null. */
export function batteryPercent(battery: BatteryState): number | null {
  if (!battery.supported || battery.level === null || !Number.isFinite(battery.level)) return null;
  return Math.round(Math.min(1, Math.max(0, battery.level)) * 100);
}

/** One honest Persian line for Settings: what the governor is doing and why. */
export function describeMotion(motion: EffectiveMotion): string {
  const raw = batteryPercent(motion.battery);
  const percent = raw === null ? null : fa(raw);
  switch (motion.reason) {
    case 'manual':
      return 'سطح دستی انتخاب شده؛ باتری روی افکت‌ها اثری ندارد.';
    case 'charging':
      return percent === null ? 'در حال شارژ؛ افکت‌ها در بالاترین سطح‌اند.' : `در حال شارژ (${percent}٪)؛ افکت‌ها در بالاترین سطح‌اند.`;
    case 'battery-low':
      return `باتری ${percent}٪ است؛ برای صرفه‌جویی، افکت‌ها سبک شدند.`;
    case 'battery-ok':
      return `باتری ${percent}٪ است؛ افکت‌ها در بالاترین سطح‌اند و از ۳۰٪ به پایین سبک می‌شوند.`;
    default:
      return 'این دستگاه وضعیت باتری را گزارش نمی‌کند؛ افکت‌ها در بالاترین سطح‌اند.';
  }
}
