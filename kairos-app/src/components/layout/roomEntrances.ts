import type { MotionSection } from '@/components/motion/SectionMotion';

/**
 * How each room arrives (R24). Compositor-only keyframes (opacity + transform),
 * played by the room host through the Web Animations API on every reveal.
 *
 * One shared grammar — short (M3 "short/medium" 200–320 ms), emphasized
 * deceleration, a few pixels of travel — with a per-room signature that says
 * what kind of place it is: Home and the rhythm rooms rise, the list rooms slide
 * in along the reading direction, Focus draws you in, utilities arrive quickly.
 * Reduced motion (the OS or the light level) replaces all of them with a short
 * fade in the host.
 */
export interface RoomEntrance {
  keyframes: Keyframe[];
  duration: number;
  easing: string;
}

const EMPHASIZED_DECELERATE = 'cubic-bezier(0.05, 0.7, 0.1, 1)';
const STANDARD_DECELERATE = 'cubic-bezier(0, 0, 0, 1)';

const rise = (px: number, scale = 1): Keyframe[] => [
  { opacity: 0, transform: `translate3d(0, ${px}px, 0) scale(${scale})` },
  { opacity: 1, transform: 'translate3d(0, 0, 0) scale(1)' },
];

// RTL: content reads from the right, so "arriving along the reading direction" comes from the left edge.
const slide = (px: number): Keyframe[] => [
  { opacity: 0, transform: `translate3d(${-px}px, 0, 0)` },
  { opacity: 1, transform: 'translate3d(0, 0, 0)' },
];

const draw = (scale: number): Keyframe[] => [
  { opacity: 0, transform: `scale(${scale})` },
  { opacity: 1, transform: 'scale(1)' },
];

export const ROOM_ENTRANCES: Record<MotionSection, RoomEntrance> = {
  dashboard: { keyframes: rise(10), duration: 280, easing: EMPHASIZED_DECELERATE },
  habits: { keyframes: rise(12, 0.985), duration: 300, easing: EMPHASIZED_DECELERATE },
  motivation: { keyframes: rise(10, 0.99), duration: 300, easing: EMPHASIZED_DECELERATE },
  analytics: { keyframes: rise(8), duration: 260, easing: EMPHASIZED_DECELERATE },
  tasks: { keyframes: slide(14), duration: 250, easing: EMPHASIZED_DECELERATE },
  projects: { keyframes: slide(12), duration: 250, easing: EMPHASIZED_DECELERATE },
  planner: { keyframes: slide(12), duration: 260, easing: EMPHASIZED_DECELERATE },
  knowledge: { keyframes: slide(10), duration: 240, easing: EMPHASIZED_DECELERATE },
  calendar: { keyframes: rise(8), duration: 240, easing: STANDARD_DECELERATE },
  focus: { keyframes: draw(0.965), duration: 320, easing: EMPHASIZED_DECELERATE },
  assistant: { keyframes: rise(6), duration: 220, easing: STANDARD_DECELERATE },
  settings: { keyframes: slide(8), duration: 200, easing: STANDARD_DECELERATE },
};
