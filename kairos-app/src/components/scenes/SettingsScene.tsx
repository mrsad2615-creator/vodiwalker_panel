import { useId, type CSSProperties } from 'react';
import type { MotionLevel } from '@/lib/theme';
import { RoomScene } from './RoomScene';
import { polar, r2, svgSafeId, type Point } from './sceneMath';

const C: Point = [100, 88];
const MOTION_ANGLE: Record<MotionLevel, number> = { standard: -58, cinematic: 0, ultra: 58 };
const ENV_ANGLES = [124, 148, 172, 196, 220, 244];

function ticks(radius: number, count: number, major: number): string {
  let d = '';
  for (let index = 0; index < count; index += 1) {
    const angle = (index / count) * 360;
    const [x1, y1] = polar(C[0], C[1], index % major === 0 ? radius - 8 : radius - 4, angle);
    const [x2, y2] = polar(C[0], C[1], radius, angle);
    d += `M${x1} ${y1}L${x2} ${y2}`;
  }
  return d;
}

function arc(radius: number, from: number, to: number): string {
  const [x1, y1] = polar(C[0], C[1], radius, from);
  const [x2, y2] = polar(C[0], C[1], radius, to);
  return `M${x1} ${y1}A${radius} ${radius} 0 ${to - from > 180 ? 1 : 0} 1 ${x2} ${y2}`;
}

const BEZEL = ticks(70, 60, 5);
const MOTION_TRACK = arc(33, -58, 58);
const HUE_SWEEP = arc(52, -22, 22);
const [MARKER_X, MARKER_Y] = polar(C[0], C[1], 52, 0);
const [NEEDLE_X, NEEDLE_Y] = polar(C[0], C[1], 29, 0);

interface SettingsSceneProps {
  /** OKLCH hue of the user's accent, 0–360. */
  hue: number;
  motion: MotionLevel;
  /** Index of the active background environment (0–5). */
  backgroundIndex: number;
}

/**
 * The studio console. A precision dial whose marker points at the user's real
 * accent hue, whose needle sits on the motion level and whose six lights are the
 * six environments. Change a setting and the dial glides to it.
 */
export function SettingsScene({ hue, motion, backgroundIndex }: SettingsSceneProps) {
  const uid = svgSafeId(useId());
  const origin = { transformOrigin: `${C[0]}px ${C[1]}px` } as CSSProperties;
  const safeHue = Number.isFinite(hue) ? r2(((hue % 360) + 360) % 360) : 0;

  return (
    <RoomScene room="settings" mood={motion}>
      <defs>
        <radialGradient id={`${uid}-glow`}>
          <stop offset="0%" className="scene-stop--accent" stopOpacity="0.5" />
          <stop offset="100%" className="scene-stop--accent" stopOpacity="0" />
        </radialGradient>
        <radialGradient id={`${uid}-knob`} cx="36%" cy="30%" r="80%">
          <stop offset="0%" className="scene-stop--light" />
          <stop offset="45%" className="scene-stop--hover" />
          <stop offset="100%" className="scene-stop--deep" />
        </radialGradient>
      </defs>
      <circle className="ss-glow" cx={C[0]} cy={C[1]} r="78" fill={`url(#${uid}-glow)`} />
      <g className="ss-bezel" style={origin}>
        <circle className="scene-stroke scene-stroke--faint" cx={C[0]} cy={C[1]} r="74" />
        <path className="scene-stroke scene-stroke--tick" d={BEZEL} />
      </g>
      <circle className="scene-stroke scene-stroke--faint" cx={C[0]} cy={C[1]} r="52" />
      <g className="ss-hue" style={{ ...origin, transform: `rotate(${safeHue}deg)` }}>
        <path className="ss-hue__sweep" d={HUE_SWEEP} />
        <circle className="ss-hue__halo" cx={MARKER_X} cy={MARKER_Y} r="8.5" />
        <circle className="ss-hue__marker" cx={MARKER_X} cy={MARKER_Y} r="4.4" />
      </g>
      <path className="ss-motion-track" d={MOTION_TRACK} />
      {(Object.keys(MOTION_ANGLE) as MotionLevel[]).map((level) => {
        const [x, y] = polar(C[0], C[1], 33, MOTION_ANGLE[level]);
        return <circle key={level} className="ss-detent" data-active={level === motion} cx={x} cy={y} r={level === motion ? 2.6 : 1.8} />;
      })}
      <g className="ss-needle" style={{ ...origin, transform: `rotate(${MOTION_ANGLE[motion]}deg)` }}>
        <line x1={C[0]} y1={C[1]} x2={NEEDLE_X} y2={NEEDLE_Y} />
        <circle cx={NEEDLE_X} cy={NEEDLE_Y} r="2.2" />
      </g>
      <g className="ss-envs">
        {ENV_ANGLES.map((angle, index) => {
          const [x, y] = polar(C[0], C[1], 22, angle);
          return <circle key={angle} className="ss-env" data-active={index === backgroundIndex} cx={x} cy={y} r={index === backgroundIndex ? 2.5 : 1.6} />;
        })}
      </g>
      <g className="ss-knob">
        <circle cx={C[0]} cy={C[1]} r="12.5" fill={`url(#${uid}-knob)`} />
        <circle className="ss-knob__shine" cx={C[0] - 3.5} cy={C[1] - 4.5} r="3.4" />
      </g>
    </RoomScene>
  );
}
