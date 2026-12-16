import { describe, expect, it } from 'vitest';
import { getMotionProfile } from '@/components/motion/motionProfile';

describe('shared motion profile', () => {
  it('turns off decorative mascot motion for OS reduced-motion requests', () => {
    const profile = getMotionProfile('ultra', true);
    expect(profile.spatial).toBe(false);
    expect(profile.feedback).toBe(false);
    expect(profile.mascot.bob).toBe(0);
    expect(profile.mascot.cycleSeconds).toBe(0);
  });

  it('keeps the standard tier quiet while retaining brief feedback', () => {
    const profile = getMotionProfile('standard', false);
    expect(profile.spatial).toBe(false);
    expect(profile.feedback).toBe(true);
    expect(profile.mascot.scale).toBe(0);
  });

  it('uses restrained idle motion in cinematic mode and a higher but bounded ultra profile', () => {
    const cinematic = getMotionProfile('cinematic', false);
    const ultra = getMotionProfile('ultra', false);
    expect(cinematic.spatial).toBe(true);
    expect(ultra.mascot.bob).toBeGreaterThan(cinematic.mascot.bob);
    expect(ultra.mascot.scale).toBeLessThan(0.02);
    expect(ultra.mascot.cycleSeconds).toBeGreaterThan(3);
  });
});
