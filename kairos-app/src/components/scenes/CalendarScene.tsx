import { useId } from 'react';
import { RoomScene } from './RoomScene';
import { dustField, r2, svgSafeId } from './sceneMath';

export interface SkyDay {
  key: string;
  today: boolean;
  past: boolean;
  busy: boolean;
}

const CX = 100;
const HORIZON = 150;
const SKY = { rx: 70, ry: 92 };
const RING = { rx: 84, ry: 116 };
const STARS = dustField(6619, 20, { x0: 8, y0: 8, x1: 192, y1: 132 });
const RAYS = Array.from({ length: 12 }, (_, index) => index * 30);

/** Point on the upper half-ellipse; t = 0 is the right end (sunrise in RTL), t = 1 the left. */
function onArc(rx: number, ry: number, t: number): [number, number] {
  const theta = Math.min(1, Math.max(0, t)) * Math.PI;
  return [r2(CX + rx * Math.cos(theta)), r2(HORIZON - ry * Math.sin(theta))];
}

interface CalendarSceneProps {
  /** Minutes since local midnight. */
  minutes: number;
  /** Days of the month on screen, in order. */
  days: SkyDay[];
}

/**
 * The sky of the day. The sun crosses the arc with the real time of day (rising
 * on the right, as the page reads) and becomes a crescent moon after dark, when
 * the stars come out. Around it the month on screen is a ring of day ticks:
 * past days lit, today long and bright, busy days marked with a dot.
 */
export function CalendarScene({ minutes, days }: CalendarSceneProps) {
  const uid = svgSafeId(useId());
  const isDay = minutes >= 360 && minutes < 1080;
  const t = isDay ? (minutes - 360) / 720 : (((minutes - 1080) % 1440) + 1440) % 1440 / 720;
  const [bx, by] = onArc(SKY.rx, SKY.ry, t);
  const sky = `M${CX + SKY.rx} ${HORIZON}A${SKY.rx} ${SKY.ry} 0 0 0 ${CX - SKY.rx} ${HORIZON}`;
  const count = Math.max(1, days.length);

  return (
    <RoomScene room="calendar" mood={isDay ? 'day' : 'night'}>
      <defs>
        <radialGradient id={`${uid}-glow`}>
          <stop offset="0%" className="scene-stop--light" stopOpacity="0.7" />
          <stop offset="35%" className="scene-stop--accent" stopOpacity="0.3" />
          <stop offset="100%" className="scene-stop--accent" stopOpacity="0" />
        </radialGradient>
        <linearGradient id={`${uid}-horizon`} gradientUnits="userSpaceOnUse" x1="4" y1="0" x2="196" y2="0">
          <stop offset="0%" className="scene-stop--accent" stopOpacity="0" />
          <stop offset="50%" className="scene-stop--light" stopOpacity="0.7" />
          <stop offset="100%" className="scene-stop--accent" stopOpacity="0" />
        </linearGradient>
        <mask id={`${uid}-crescent`}>
          <circle cx={bx} cy={by} r="8.5" fill="white" />
          <circle cx={r2(bx + 4)} cy={r2(by - 3)} r="7.4" fill="black" />
        </mask>
      </defs>
      <g className="cs-stars">
        {STARS.map((star) => <circle key={star.key} className="scene-twinkle cs-star" cx={star.x} cy={star.y} r={star.r} style={{ animationDelay: `${star.delay}s` }} />)}
      </g>
      <path className="cs-sky" d={sky} />
      <g className="cs-month">
        {days.map((day, index) => {
          const [x, y] = onArc(RING.rx, RING.ry, (index + 0.5) / count);
          const dx = x - CX;
          const dy = y - HORIZON;
          const norm = Math.hypot(dx / RING.rx, dy / RING.ry) || 1;
          const ux = dx / RING.rx / norm;
          const uy = dy / RING.ry / norm;
          const length = day.today ? 9 : 4.5;
          return (
            <g key={day.key} className="cs-day" data-past={day.past} data-today={day.today} style={{ animationDelay: `${index * 0.022}s` }}>
              <line x1={x} y1={y} x2={r2(x + ux * length)} y2={r2(y + uy * length)} />
              {day.busy && <circle className="cs-day__busy" cx={r2(x + ux * (length + 4))} cy={r2(y + uy * (length + 4))} r="1.25" />}
            </g>
          );
        })}
      </g>
      <line className="cs-horizon" x1="4" y1={HORIZON} x2="196" y2={HORIZON} stroke={`url(#${uid}-horizon)`} />
      <g className="cs-body">
        <circle className="cs-body__glow" cx={bx} cy={by} r="26" fill={`url(#${uid}-glow)`} />
        {isDay ? (
          <>
            <g className="cs-rays" style={{ transformOrigin: `${bx}px ${by}px` }}>
              {RAYS.map((angle) => {
                const rad = ((angle - 90) * Math.PI) / 180;
                return <line key={angle} x1={r2(bx + Math.cos(rad) * 12.5)} y1={r2(by + Math.sin(rad) * 12.5)} x2={r2(bx + Math.cos(rad) * 16.5)} y2={r2(by + Math.sin(rad) * 16.5)} />;
              })}
            </g>
            <circle className="cs-sun" cx={bx} cy={by} r="8.5" />
          </>
        ) : (
          <circle className="cs-moon" cx={bx} cy={by} r="8.5" mask={`url(#${uid}-crescent)`} />
        )}
      </g>
    </RoomScene>
  );
}
