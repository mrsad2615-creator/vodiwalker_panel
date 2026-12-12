import { useId } from 'react';
import { useMotionLevel } from '@/lib/useAppearance';

interface ProgressRingProps {
  percent: number;
  size?: number;
  strokeWidth?: number;
  trackColor?: string;
  children?: React.ReactNode;
}

export function ProgressRing({
  percent,
  size = 112,
  strokeWidth = 8,
  trackColor = 'color-mix(in srgb, var(--accent-fg) 11%, transparent)',
  children,
}: ProgressRingProps) {
  const gradId = useId();
  const motionLevel = useMotionLevel();
  const animate = motionLevel !== 'standard';
  const safePercent = Number.isFinite(percent) ? percent : 0;
  const clamped = Math.max(0, Math.min(100, safePercent));
  const radius = (size - strokeWidth) / 2;
  const circumference = 2 * Math.PI * radius;
  const dashOffset = circumference - (clamped / 100) * circumference;

  return (
    <div
      className="kairos-progress-ring relative inline-flex items-center justify-center shrink-0"
      data-progress-motion={clamped >= 100 ? 'complete' : clamped > 0 ? 'active' : 'idle'}
      data-progress-level={motionLevel}
      style={{ width: size, height: size }}
    >
      <svg
        width={size}
        height={size}
        viewBox={`0 0 ${size} ${size}`}
        className="-rotate-90"
        aria-hidden="true"
      >
        <defs>
          <linearGradient id={gradId} x1="0%" y1="0%" x2="100%" y2="100%">
            <stop offset="0%" stopColor="var(--accent-fg)" />
            <stop offset="55%" stopColor="var(--accent)" />
            <stop offset="100%" stopColor="var(--accent-fg)" />
          </linearGradient>
        </defs>
        <circle
          cx={size / 2}
          cy={size / 2}
          r={radius}
          fill="none"
          stroke={trackColor}
          strokeWidth={strokeWidth}
        />
        <circle
          cx={size / 2}
          cy={size / 2}
          r={radius}
          fill="none"
          stroke={`url(#${gradId})`}
          strokeWidth={strokeWidth}
          strokeLinecap="round"
          strokeDasharray={circumference}
          strokeDashoffset={dashOffset}
          style={{
            transition: animate ? 'stroke-dashoffset 0.72s cubic-bezier(0.22, 1, 0.36, 1)' : 'none',
            filter: clamped > 0 ? 'drop-shadow(0 0 6px color-mix(in srgb, var(--accent) 45%, transparent))' : undefined,
          }}
        />
      </svg>
      {children && (
        <div className="absolute inset-0 flex flex-col items-center justify-center">
          {children}
        </div>
      )}
    </div>
  );
}
