import { useEffect, useMemo, type CSSProperties, type ReactNode } from 'react';
import { useMotionLevel } from '@/lib/useAppearance';
import { AnimatePresence, animate, m, useMotionValue, useReducedMotion, useTransform, type Variants } from 'framer-motion';

/** Motion system for KAIROS. All motion is local, deterministic, interruptible and opt-out aware. */
export type MotionSection =
  | 'dashboard' | 'planner' | 'assistant' | 'tasks' | 'habits' | 'projects' | 'calendar'
  | 'focus' | 'analytics' | 'settings' | 'motivation' | 'knowledge' | 'journal' | 'reminders';

type RouteDirection = 1 | -1;
interface RouteMotionProps {
  section: MotionSection;
  children: ReactNode;
  direction?: RouteDirection;
}

const easeOutQuint = [0.22, 1, 0.36, 1] as const;
const routeStyle: Record<MotionSection, { axis: 'x' | 'y'; distance: number; duration: number }> = {
  dashboard: { axis: 'y', distance: 6, duration: 0.2 },
  planner: { axis: 'x', distance: 7, duration: 0.22 },
  assistant: { axis: 'y', distance: 5, duration: 0.19 },
  tasks: { axis: 'x', distance: 6, duration: 0.19 },
  habits: { axis: 'y', distance: 7, duration: 0.22 },
  projects: { axis: 'x', distance: 5, duration: 0.2 },
  calendar: { axis: 'y', distance: 5, duration: 0.19 },
  focus: { axis: 'y', distance: 4, duration: 0.23 },
  analytics: { axis: 'x', distance: 5, duration: 0.21 },
  settings: { axis: 'x', distance: 4, duration: 0.18 },
  motivation: { axis: 'y', distance: 6, duration: 0.22 },
  knowledge: { axis: 'x', distance: 5, duration: 0.19 },
  journal: { axis: 'y', distance: 6, duration: 0.24 },
  reminders: { axis: 'x', distance: 5, duration: 0.19 },
};

/** A stale/unknown route must degrade to a visible dashboard, never an empty surface. */
export function normalizeMotionSection(section: string): MotionSection {
  return Object.prototype.hasOwnProperty.call(routeStyle, section)
    ? (section as MotionSection)
    : 'dashboard';
}

const reducedRoute: Variants = {
  initial: { opacity: 0 },
  animate: { opacity: 1, transition: { duration: 0.12 } },
  exit: { opacity: 0, transition: { duration: 0.08 } },
};

export function SectionRouteMotion({ section, direction = 1, children }: RouteMotionProps) {
  const systemReduce = useReducedMotion();
  const level = useMotionLevel();
  const quiet = systemReduce || level === 'standard';
  const safeSection = normalizeMotionSection(section);
  const style = routeStyle[safeSection];
  const delta = style.distance * direction;
  const offset = style.axis === 'x' ? { x: delta } : { y: delta };
  const exitOffset = style.axis === 'x' ? { x: -delta * 0.65 } : { y: -delta * 0.65 };
  // ULTRA arrives with depth: the room rises from slightly behind the glass.
  const ultra = level === 'ultra';
  const variants: Variants = quiet ? reducedRoute : {
    initial: { opacity: 0, ...offset, scale: ultra ? 0.982 : 1 },
    animate: { opacity: 1, x: 0, y: 0, scale: 1, transition: { duration: ultra ? style.duration * 1.35 : style.duration, ease: easeOutQuint } },
    exit: { opacity: 0, ...exitOffset, scale: ultra ? 1.01 : 1, transition: { duration: style.duration * 0.72, ease: 'easeIn' } },
  };
  return (
    <m.div
      data-motion-section={safeSection}
      data-motion-direction={direction}
      data-motion-level={quiet ? 'standard' : level}
      variants={variants}
      initial="initial"
      animate="animate"
      exit="exit"
      style={{ transformOrigin: '50% 12%' }}
    >
      <MotionAtmosphere section={safeSection} />
      {children}
    </m.div>
  );
}

interface RevealProps {
  children: ReactNode;
  className?: string;
  delay?: number;
  once?: boolean;
  axis?: 'up' | 'down' | 'start' | 'end' | 'scale';
  as?: 'div' | 'section' | 'article';
}

const revealOffset = {
  up: { y: 18 }, down: { y: -16 }, start: { x: -18 }, end: { x: 18 }, scale: { scale: 0.965, y: 8 },
} as const;

/** Viewport-aware reveal. Observers are managed by Framer; content stays present when motion is reduced. */
export function MotionReveal({ children, className, delay = 0, once = true, axis = 'up', as = 'div' }: RevealProps) {
  const reduce = useReducedMotion();
  const standard = useMotionLevel() === 'standard';
  const quiet = reduce || standard;
  const Tag = m[as];
  return (
    <Tag
      className={className}
      data-motion-reveal={axis}
      data-motion-level={quiet ? 'standard' : 'cinematic'}
      initial={quiet ? { opacity: 1 } : { opacity: 0, ...revealOffset[axis] }}
      whileInView={quiet ? { opacity: 1 } : { opacity: 1, x: 0, y: 0, scale: 1 }}
      viewport={{ once, amount: 0.14, margin: '0px 0px -36px 0px' }}
      transition={{ duration: quiet ? 0 : 0.36, delay: quiet ? 0 : Math.min(delay, 0.48), ease: easeOutQuint }}
    >
      {children}
    </Tag>
  );
}

interface StaggerProps {
  children: ReactNode;
  className?: string;
  stagger?: number;
  delayChildren?: number;
  as?: 'div' | 'section' | 'ul';
}

/** Direct children opt in with data-motion-child; semantic lists can use MotionListItem. */
export function MotionStagger({ children, className, stagger = 0.075, delayChildren = 0.06, as = 'div' }: StaggerProps) {
  const reduce = useReducedMotion();
  const standard = useMotionLevel() === 'standard';
  const quiet = reduce || standard;
  const Tag = m[as];
  const variants = useMemo<Variants>(() => ({
    hidden: {},
    shown: { transition: { staggerChildren: quiet ? 0 : stagger, delayChildren: quiet ? 0 : delayChildren } },
  }), [delayChildren, quiet, stagger]);
  return (
    <Tag
      className={className}
      data-motion-stagger="true"
      variants={variants}
      initial="hidden"
      animate="shown"
    >
      {children}
    </Tag>
  );
}

const childVariants: Variants = {
  hidden: { opacity: 0, y: 14, scale: 0.985 },
  shown: { opacity: 1, y: 0, scale: 1, transition: { duration: 0.48, ease: easeOutQuint } },
};
const staticChildVariants: Variants = {
  hidden: { opacity: 1, y: 0, scale: 1 },
  shown: { opacity: 1, y: 0, scale: 1, transition: { duration: 0 } },
};

export function MotionListItem({ children, className, as = 'div' }: Omit<RevealProps, 'delay' | 'once' | 'axis'>) {
  const reduce = useReducedMotion();
  const standard = useMotionLevel() === 'standard';
  const Tag = m[as];
  return (
    <Tag
      className={className}
      data-motion-child="true"
      variants={reduce || standard ? staticChildVariants : childVariants}
    >
      {children}
    </Tag>
  );
}

interface PressableProps {
  children: ReactNode;
  className?: string;
  disabled?: boolean;
  onClick?: () => void;
  type?: 'button' | 'submit' | 'reset';
  label?: string;
}

/** For decorative / low-risk actions only; native buttons retain their keyboard behavior. */
export function MotionPressable({ children, className, disabled, onClick, type = 'button', label }: PressableProps) {
  const reduce = useReducedMotion();
  const standard = useMotionLevel() === 'standard';
  const quiet = reduce || standard;
  return (
    <m.button
      type={type}
      className={className}
      disabled={disabled}
      aria-label={label}
      whileHover={quiet || disabled ? undefined : { y: -2, scale: 1.012 }}
      whileTap={quiet || disabled ? undefined : { y: 0, scale: 0.975 }}
      transition={{ duration: 0.18, ease: easeOutQuint }}
      onClick={onClick}
    >
      {children}
    </m.button>
  );
}

export type MotionFeedback = 'success' | 'warning' | 'error' | 'neutral';
interface FeedbackProps { children: ReactNode; tone?: MotionFeedback; active?: boolean; className?: string }

/** Short state feedback, not a replacement for text or status announcements. */
export function MotionFeedbackFrame({ children, tone = 'neutral', active = true, className }: FeedbackProps) {
  const reduce = useReducedMotion();
  const standard = useMotionLevel() === 'standard';
  const quiet = reduce || standard;
  const variants: Variants = {
    idle: { opacity: quiet ? 1 : 0, y: quiet ? 0 : 8, scale: quiet ? 1 : 0.98 },
    active: { opacity: 1, y: 0, scale: 1, transition: { duration: quiet ? 0 : 0.35, ease: easeOutQuint } },
    leave: { opacity: 0, y: quiet ? 0 : -5, transition: { duration: quiet ? 0 : 0.18 } },
  };
  return (
    <AnimatePresence mode="wait" initial={false}>
      {active && (
        <m.div
          key={tone}
          className={className}
          data-motion-feedback={tone}
          variants={variants}
          initial="idle"
          animate="active"
          exit="leave"
          role={tone === 'error' ? 'alert' : undefined}
        >
          {children}
        </m.div>
      )}
    </AnimatePresence>
  );
}

interface MotionPopProps { children: ReactNode; active: boolean; className?: string }

/** Compact success punctuation: spatial only, never the sole indication of completion. */
export function MotionPop({ children, active, className }: MotionPopProps) {
  const reduce = useReducedMotion();
  const standard = useMotionLevel() === 'standard';
  const spatial = !reduce && !standard;
  return (
    <m.span
      className={className}
      data-motion-pop={active ? 'active' : 'idle'}
      data-motion-mode={spatial ? 'spatial' : 'quiet'}
      initial={false}
      animate={active && spatial ? { scale: [1, 1.22, 1] } : { scale: 1 }}
      transition={{ duration: spatial ? 0.28 : 0, ease: easeOutQuint }}
    >
      {children}
    </m.span>
  );
}

interface ProgressMotionProps {
  value: number;
  max?: number;
  label: string;
  className?: string;
  fillClassName?: string;
}

/** Determinate accessible progress with a bounded, reduced-motion-aware fill transition. */
export function MotionProgress({ value, max = 100, label, className, fillClassName }: ProgressMotionProps) {
  const reduce = useReducedMotion();
  const standard = useMotionLevel() === 'standard';
  const safeMax = Number.isFinite(max) && max > 0 ? max : 1;
  const safeValue = Number.isFinite(value) ? Math.min(safeMax, Math.max(0, value)) : 0;
  const percent = (safeValue / safeMax) * 100;
  const quiet = reduce || standard;
  return (
    <div
      className={className}
      role="progressbar"
      aria-label={label}
      aria-valuemin={0}
      aria-valuemax={safeMax}
      aria-valuenow={safeValue}
      data-motion-progress={quiet ? 'quiet' : 'animated'}
    >
      <m.span
        aria-hidden="true"
        className={fillClassName}
        initial={false}
        animate={{ width: `${percent}%` }}
        transition={{ duration: quiet ? 0 : 0.48, ease: easeOutQuint }}
      />
    </div>
  );
}

interface NumberRollProps { value: number; format?: (value: number) => string; className?: string; duration?: number }

/** Numeric transition uses spring physics; aria-label exposes the final value, not animated fragments. */
export function MotionNumber({ value, format = String, className, duration = 0.7 }: NumberRollProps) {
  const reduce = useReducedMotion();
  const standard = useMotionLevel() === 'standard';
  const quiet = reduce || standard;
  const numericValue = useMotionValue(value);
  const formatted = useTransform(numericValue, (current) => format(current));
  useEffect(() => {
    const control = animate(numericValue, value, {
      duration: quiet ? 0 : duration,
      ease: easeOutQuint,
    });
    return () => control.stop();
  }, [duration, numericValue, quiet, value]);
  return (
    <>
      <span className="sr-only">{format(value)}</span>
      <m.span className={className} aria-hidden="true">{formatted}</m.span>
    </>
  );
}

interface OrbitProps { label: string; value: number; max: number; className?: string; children?: ReactNode }

/** A calm progress orbit for the focus sanctuary; stroke progress is deterministic and bounded. */
export function MotionOrbit({ label, value, max, className, children }: OrbitProps) {
  const reduce = useReducedMotion();
  const standard = useMotionLevel() === 'standard';
  const quiet = reduce || standard;
  const safeMax = Number.isFinite(max) && max > 0 ? max : 1;
  const ratio = Math.min(1, Math.max(0, Number.isFinite(value) ? value / safeMax : 0));
  const radius = 45;
  const circumference = 2 * Math.PI * radius;
  const style = { '--orbit-length': circumference, '--orbit-progress': circumference * (1 - ratio) } as CSSProperties;
  return (
    <div className={className} data-motion-orbit="true" role="img" aria-label={`${label}: ${Math.round(ratio * 100)}%`}>
      <svg viewBox="0 0 100 100" aria-hidden="true" focusable="false">
        <circle className="motion-orbit__track" cx="50" cy="50" r={radius} />
        <m.circle
          className="motion-orbit__value"
          cx="50" cy="50" r={radius}
          style={style}
          initial={quiet ? false : { strokeDashoffset: circumference }}
          animate={{ strokeDashoffset: circumference * (1 - ratio) }}
          transition={{ duration: quiet ? 0 : 1.15, ease: easeOutQuint }}
        />
      </svg>
      <div className="motion-orbit__content">{children}</div>
    </div>
  );
}

/** Shared ambient layer. CSS keeps it paint-only and disables it for reduced motion / low-power settings. */
export function MotionAtmosphere({ section }: { section: MotionSection }) {
  return (
    <div className="motion-atmosphere" data-atmosphere={section} aria-hidden="true">
      <span className="motion-atmosphere__veil" />
      <span className="motion-atmosphere__grain" />
      <span className="motion-atmosphere__glow motion-atmosphere__glow--one" />
      <span className="motion-atmosphere__glow motion-atmosphere__glow--two" />
    </div>
  );
}
