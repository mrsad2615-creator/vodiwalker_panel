import { useMemo } from 'react';
import type { MotionLevel } from './theme';
import { useBatteryStatus } from './battery';
import { motionPreferenceOf, resolveMotion, type EffectiveMotion } from './motionGovernor';

interface MotionSettingsLike {
  motionLevel?: MotionLevel | null;
  motionAuto?: boolean | null;
}

/**
 * The motion level the app should run at right now: the user's preference,
 * resolved against the live battery state. Pass the settings row (or the two
 * fields) — the provider cannot read its own context.
 */
export function useEffectiveMotion(settings: MotionSettingsLike | null | undefined): EffectiveMotion {
  const battery = useBatteryStatus();
  const motionLevel = settings?.motionLevel ?? null;
  const motionAuto = settings?.motionAuto ?? null;
  return useMemo(
    () => resolveMotion(motionPreferenceOf({ motionLevel, motionAuto }), battery),
    [battery, motionLevel, motionAuto]
  );
}
