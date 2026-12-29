import { useEffect, useRef, type CSSProperties } from 'react';
import { Numeric } from '@/components/ui/Numeric';
import { Clock, FlagCheckered } from '@/components/ui/icons';
import { formatDurationShort } from '@/lib/format';
import { formatClock, nextDeadline, type DayTimelineModel } from './dayTimeline';

const PX_PER_MIN = 1.5;

interface DayTimelineProps {
  model: DayTimelineModel;
  /** Minutes after midnight when the selected day is today; null otherwise. */
  nowMinutes: number | null;
}

/**
 * The selected day on a clock: every timed task as a block (saved times solid,
 * suggestions dashed), deadlines of untimed tasks as flags, the free gaps
 * between blocks, and a live «now» line.
 * The ribbon is a visual companion of the task list below — the list stays the
 * accessible, interactive source — so the ribbon is aria-hidden and its labels
 * are drawn from data attributes, never duplicated as text.
 */
export function DayTimeline({ model, nowMinutes }: DayTimelineProps) {
  const scroller = useRef<HTMLDivElement>(null);
  const span = model.to - model.from;
  const hours = Array.from({ length: Math.floor(span / 60) + 1 }, (_, index) => model.from + index * 60);
  const nowAt = nowMinutes !== null && nowMinutes >= model.from && nowMinutes <= model.to ? nowMinutes : null;
  const focusPoint = nowAt ?? model.blocks[0]?.start ?? model.markers[0]?.at ?? model.from;
  const deadline = nextDeadline(model, nowMinutes);
  /** Pixels a deadline label may use before the next flag (or the track end). */
  const labelRoom = (index: number) => {
    const next = model.markers[index + 1];
    return Math.round(((next ? next.at : model.to) - model.markers[index].at) * PX_PER_MIN + (next ? -8 : 12));
  };

  // Park «now» (or the first block) near the inline-start edge with half an
  // hour of lead, so most of the ribbon shows what is still ahead. RTL scroll
  // offsets are negative in current engines, so move towards the inline end.
  useEffect(() => {
    const node = scroller.current;
    if (!node) return;
    const offset = (focusPoint - model.from - 30) * PX_PER_MIN;
    node.scrollLeft = getComputedStyle(node).direction === 'rtl' ? -Math.max(0, offset) : Math.max(0, offset);
  }, [focusPoint, model.from]);

  return (
    <div className="day-timeline">
      <div className="day-timeline__head">
        <p className="day-timeline__title"><Clock size={15} weight="bold" aria-hidden="true" />خط زمانی روز</p>
        <p className="day-timeline__summary">
          {model.endsAt !== null && <span><FlagCheckered size={13} weight="fill" aria-hidden="true" />پایان تقریبی <Numeric value={formatClock(model.endsAt)} /></span>}
          {model.busyMinutes > 0 && <span>کار <Numeric value={formatDurationShort(model.busyMinutes)} /></span>}
          {deadline && <span className={nowMinutes !== null ? 'day-timeline__warn' : undefined}>{nowMinutes !== null ? 'مهلت بعدی' : 'نخستین مهلت'} <Numeric value={formatClock(deadline.at)} /></span>}
          {model.freeMinutes > 0 && <span>فاصلهٔ آزاد <Numeric value={formatDurationShort(model.freeMinutes)} /></span>}
          {model.overlaps && <span className="day-timeline__warn">هم‌پوشانی دارد</span>}
        </p>
      </div>
      <div ref={scroller} className="day-timeline__scroller" aria-hidden="true">
        <div className="day-timeline__track" style={{ width: `${span * PX_PER_MIN}px` } as CSSProperties} data-lanes={model.overlaps ? 2 : 1} data-markers={model.markers.length > 0}>
          {hours.map((minute) => (
            <span key={minute} className="day-timeline__hour" style={{ insetInlineStart: `${(minute - model.from) * PX_PER_MIN}px` }} data-time={formatClock(minute)} />
          ))}
          {model.blocks.map((block, index) => (
            <span
              key={block.id}
              className="day-timeline__block"
              data-kind={block.kind}
              data-lane={block.lane}
              data-label={block.title}
              data-time={formatClock(block.start)}
              style={{
                insetInlineStart: `${(block.start - model.from) * PX_PER_MIN}px`,
                width: `${Math.max(16, (block.end - block.start) * PX_PER_MIN - 3)}px`,
                animationDelay: `${index * 45}ms`,
              }}
            />
          ))}
          {model.markers.map((marker, index) => {
            const room = labelRoom(index);
            return (
              <span
                key={`deadline-${marker.id}`}
                className="day-timeline__deadline"
                data-label={marker.title}
                data-time={formatClock(marker.at)}
                data-chip={room >= 72 ? 'full' : room >= 50 ? 'time' : 'none'}
                style={{ insetInlineStart: `${(marker.at - model.from) * PX_PER_MIN}px`, '--chip-room': `${Math.min(170, room)}px` } as CSSProperties}
              />
            );
          })}
          {nowAt !== null && <span className="day-timeline__now" style={{ insetInlineStart: `${(nowAt - model.from) * PX_PER_MIN}px` }} />}
        </div>
      </div>
      <p className="day-timeline__legend" aria-hidden="true">
        {model.blocks.some((block) => block.kind === 'fixed') && <><span className="day-timeline__key" data-kind="fixed" />ساعت ثبت‌شده</>}
        {model.blocks.some((block) => block.kind === 'suggested') && <><span className="day-timeline__key" data-kind="suggested" />پیشنهاد برنامه‌ریز</>}
        {model.markers.length > 0 && <><span className="day-timeline__key day-timeline__key--deadline" />مهلت</>}
        {nowAt !== null && <><span className="day-timeline__key day-timeline__key--now" />اکنون</>}
      </p>
    </div>
  );
}
