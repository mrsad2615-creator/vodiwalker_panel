import { describe, expect, it } from 'vitest';
import { getMotionProfile } from '@/components/motion/motionProfile';

describe('shared motion profile', () => {
  it('turns off decorative and feedback motion for OS reduced-motion requests', () => {
    for (const level of ['standard', 'cinematic', 'ultra'] as const) {
      const profile = getMotionProfile(level, true);
      expect(profile.spatial).toBe(false);
      expect(profile.feedback).toBe(false);
    }
  });

  it('keeps the standard tier quiet while retaining brief feedback', () => {
    const profile = getMotionProfile('standard', false);
    expect(profile.spatial).toBe(false);
    expect(profile.feedback).toBe(true);
  });

  it('allows spatial motion in the cinematic and ultra tiers', () => {
    expect(getMotionProfile('cinematic', false)).toEqual({ spatial: true, feedback: true });
    expect(getMotionProfile('ultra', false)).toEqual({ spatial: true, feedback: true });
  });
});
