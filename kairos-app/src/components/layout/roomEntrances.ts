import type { MotionSection } from '@/components/motion/SectionMotion';
import { DURATION, EASING, QUIET_FADE, SPRING, STAGGER, springTiming } from '@/lib/motionTokens';
import type { MotionBudget } from '@/lib/deviceTier';

/**
 * The motion identity of each room (R24 entrances, R25 identity matrix).
 *
 * Every room arrives with compositor-only motion (transform and opacity through
 * the Web Animations API) and its own personality:
 *
 * | room | personality | arrival | blocks (first visit) |
 * |---|---|---|---|
 * | Home | assemble | rises 10 px | the on-screen cards rise in reading order, 36 ms apart |
 * | Tasks | precision | slides 16 px along the travel direction | cards follow from the same side, 22 ms apart |
 * | Habits | rhythm | settles from 98.2% on a gentle spring | cards pop from 97%, 30 ms apart |
 * | Focus | immersion | draws you in from 103% | none: the timer is the only subject |
 * | Calendar | time axis | slides 22 px along the travel direction | rows follow, 26 ms apart |
 * | Analytics | data reveal | rises 8 px | charts rise from their baseline (scaleY 0.96), 40 ms apart |
 * | Projects | structure | rises 12 px | columns rise, 30 ms apart |
 * | Planner | timeline | rises 14 px | blocks rise, 28 ms apart |
 * | Settings | utility | slides 6 px, 180 ms | none: settings must feel instant |
 * | Assistant | conversation | rises 14 px from the composer | none |
 * | Motivation | editorial | settles from 101% | blocks fade up, 50 ms apart |
 * | Knowledge | library | slides 12 px along the travel direction | blocks follow, 26 ms apart |
 *
 * Context decides how much of it plays:
 * - first visit: the full arrival plus the block choreography. The first block
 *   (the room's heading) fades in with the others but travels with the room
 *   only (R26): composed travel had moved the Planner heading 30 px (frame
 *   14 px + block 16 px), three times the R24 arrival;
 * - a room shown again: a lighter arrival (60% of the travel, 70% of the
 *   time, half visible from the first frame), no blocks — it must look
 *   exactly as it was left;
 * - lean budget (deviceTier governor): arrival only, 80% of the time;
 * - reduced motion (OS, «سبک», battery governor): a 140 ms fade.
 * Departures are instant on purpose: the room you leave yields at once, so
 * the next interaction never waits behind an exit animation. The arrival's
 * direction (from the side you travelled towards, mirrored for RTL) and the
 * dock's glider carry the continuity instead.
 */
export type RoomPersonality =
  | 'assemble' | 'precision' | 'rhythm' | 'immersion' | 'time-axis' | 'data-reveal'
  | 'structure' | 'timeline' | 'utility' | 'conversation' | 'editorial' | 'library';

type Travel = 'rise' | 'slide' | 'scale';

interface BlockSpec {
  step: number;
  duration: number;
  /**
   * The block's starting offset, composed onto its own transform (composite:
   * add). Lateral rooms leave it null: their blocks start from the travel side.
   */
  transform: string | null;
}

export interface RoomMotion {
  personality: RoomPersonality;
  travel: Travel;
  /** Pixels for rise/slide, start scale for scale. */
  amount: number;
  duration: number;
  easing: string;
  blocks: BlockSpec | null;
}

const gentle = springTiming(SPRING.gentle);

export const ROOM_MOTION: Record<MotionSection, RoomMotion> = {
  dashboard: { personality: 'assemble', travel: 'rise', amount: 10, duration: 280, easing: EASING.emphasizedDecelerate, blocks: { step: 36, duration: 360, transform: 'translate3d(0, 14px, 0) scale(0.985)' } },
  tasks: { personality: 'precision', travel: 'slide', amount: 16, duration: 250, easing: EASING.emphasizedDecelerate, blocks: { step: 22, duration: 280, transform: null } },
  habits: { personality: 'rhythm', travel: 'scale', amount: 0.982, duration: Math.min(gentle.duration, 420), easing: gentle.easing, blocks: { step: 30, duration: 340, transform: 'scale(0.97)' } },
  focus: { personality: 'immersion', travel: 'scale', amount: 1.03, duration: 380, easing: EASING.emphasizedDecelerate, blocks: null },
  calendar: { personality: 'time-axis', travel: 'slide', amount: 22, duration: 260, easing: EASING.emphasizedDecelerate, blocks: { step: 26, duration: 280, transform: null } },
  analytics: { personality: 'data-reveal', travel: 'rise', amount: 8, duration: 260, easing: EASING.emphasizedDecelerate, blocks: { step: 40, duration: 380, transform: 'translate3d(0, 10px, 0) scaleY(0.96)' } },
  projects: { personality: 'structure', travel: 'rise', amount: 12, duration: 260, easing: EASING.emphasizedDecelerate, blocks: { step: 30, duration: 320, transform: 'translate3d(0, 12px, 0)' } },
  planner: { personality: 'timeline', travel: 'rise', amount: 14, duration: 270, easing: EASING.emphasizedDecelerate, blocks: { step: 28, duration: 320, transform: 'translate3d(0, 16px, 0)' } },
  settings: { personality: 'utility', travel: 'slide', amount: 6, duration: 180, easing: EASING.standard, blocks: null },
  assistant: { personality: 'conversation', travel: 'rise', amount: 14, duration: 240, easing: EASING.decelerate, blocks: null },
  motivation: { personality: 'editorial', travel: 'scale', amount: 1.01, duration: 400, easing: EASING.emphasizedDecelerate, blocks: { step: 50, duration: 420, transform: 'translate3d(0, 8px, 0)' } },
  knowledge: { personality: 'library', travel: 'slide', amount: 12, duration: 240, easing: EASING.emphasizedDecelerate, blocks: { step: 26, duration: 280, transform: null } },
};

/** Kept for readers of the R24 table: each room's full arrival. */
export const ROOM_ENTRANCES: Record<MotionSection, { keyframes: Keyframe[]; duration: number; easing: string }> = Object.fromEntries(
  (Object.keys(ROOM_MOTION) as MotionSection[]).map((room) => {
    const motion = ROOM_MOTION[room];
    return [room, { keyframes: arrivalKeyframes(motion, 1, 1), duration: motion.duration, easing: motion.easing }];
  })
) as Record<MotionSection, { keyframes: Keyframe[]; duration: number; easing: string }>;

/**
 * Travel direction: +1 when moving forward through the destinations (to a room
 * later in the list), -1 backwards, 0 when unknown. In RTL the next room sits to
 * the left, so forward arrivals come from the left edge.
 */
function arrivalKeyframes(motion: RoomMotion, direction: number, share: number, fromOpacity = 0): Keyframe[] {
  const amount = motion.travel === 'scale' ? 1 + (motion.amount - 1) * share : motion.amount * share;
  if (motion.travel === 'scale') {
    return [
      { opacity: fromOpacity, transform: `scale(${amount.toFixed(4)})` },
      { opacity: 1, transform: 'scale(1)' },
    ];
  }
  if (motion.travel === 'slide') {
    const sign = direction < 0 ? 1 : -1;
    return [
      { opacity: fromOpacity, transform: `translate3d(${(sign * amount).toFixed(1)}px, 0, 0)` },
      { opacity: 1, transform: 'translate3d(0, 0, 0)' },
    ];
  }
  return [
    { opacity: fromOpacity, transform: `translate3d(0, ${amount.toFixed(1)}px, 0)` },
    { opacity: 1, transform: 'translate3d(0, 0, 0)' },
  ];
}

export interface EntranceContext {
  revisit: boolean;
  quiet: boolean;
  budget: MotionBudget;
  direction: number;
  /** 'ultra' stretches arrivals by a quarter (the designed «فراگیر» level). */
  level?: string;
}

export interface BlockPlan {
  delay: number;
  duration: number;
  /** Starting transform, composed onto the block's own (composite: add); null: no travel of its own. */
  transform: string | null;
}

export interface EntrancePlan {
  personality: RoomPersonality;
  frame: { keyframes: Keyframe[]; duration: number; easing: string };
  blocks: { count: number; plan: (index: number) => BlockPlan } | null;
}

export function entrancePlan(room: MotionSection, context: EntranceContext): EntrancePlan {
  const motion = ROOM_MOTION[room];
  if (context.quiet) {
    return {
      personality: motion.personality,
      frame: { keyframes: [{ opacity: 0.4 }, { opacity: 1 }], duration: QUIET_FADE.duration, easing: QUIET_FADE.easing },
      blocks: null,
    };
  }
  const stretch = context.level === 'ultra' ? 1.25 : 1;
  if (context.revisit) {
    return {
      personality: motion.personality,
      // Half visible from the first frame: a room you know is simply there again.
      frame: { keyframes: arrivalKeyframes(motion, context.direction, 0.6, 0.5), duration: Math.round(motion.duration * 0.7 * stretch), easing: motion.easing },
      blocks: null,
    };
  }
  const lean = context.budget === 'lean';
  const frame = { keyframes: arrivalKeyframes(motion, context.direction, 1), duration: Math.round(motion.duration * (lean ? 0.8 : stretch)), easing: motion.easing };
  const spec = motion.blocks;
  if (!spec || lean) return { personality: motion.personality, frame, blocks: null };
  // Lateral rooms: blocks start from the side the room arrived from.
  const transform = spec.transform ?? `translate3d(${context.direction < 0 ? 10 : -10}px, 0, 0)`;
  return {
    personality: motion.personality,
    frame,
    blocks: {
      count: STAGGER.maxItems,
      plan: (index) => ({
        delay: Math.min(index * spec.step, STAGGER.maxTotal),
        duration: Math.round(spec.duration * stretch),
        // The heading block moves with the room, never further than it.
        transform: index === 0 ? null : transform,
      }),
    },
  };
}

export { DURATION };
