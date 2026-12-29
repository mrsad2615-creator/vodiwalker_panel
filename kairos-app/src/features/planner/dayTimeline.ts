export interface TimelineInput {
  id: string;
  title: string;
  /** "HH:MM" local time, or null when the task has no time yet. */
  start: string | null;
  minutes: number;
  /** fixed = the user saved this start time; suggested = the planner proposes it. */
  kind: 'fixed' | 'suggested';
  /** "HH:MM" deadline; shown as a flag when the task has no start time. */
  deadline?: string | null;
}

export interface TimelineMarker {
  id: string;
  title: string;
  /** Deadline in minutes after midnight. */
  at: number;
}

export interface TimelineBlock {
  id: string;
  title: string;
  start: number;
  end: number;
  kind: 'fixed' | 'suggested';
  /** 0 or 1: overlapping blocks are stacked on a second lane. */
  lane: 0 | 1;
}

export interface DayTimelineModel {
  blocks: TimelineBlock[];
  /** Deadlines of tasks that have no start time yet. */
  markers: TimelineMarker[];
  /** Visible window in minutes after midnight, on whole hours. */
  from: number;
  to: number;
  /** Minutes covered by at least one block. */
  busyMinutes: number;
  /** Gaps between the first start and the last end. */
  freeMinutes: number;
  /** Latest end of any block; null when only deadlines are known. */
  endsAt: number | null;
  /** True when at least two blocks overlap. */
  overlaps: boolean;
}

const DAY = 24 * 60;
const MIN_WINDOW = 4 * 60;

export function parseClock(value: string | null | undefined): number | null {
  const match = /^([01]\d|2[0-3]):([0-5]\d)$/.exec(value ?? '');
  return match ? Number(match[1]) * 60 + Number(match[2]) : null;
}

export function formatClock(minutes: number): string {
  const safe = ((Math.round(minutes) % DAY) + DAY) % DAY;
  return `${String(Math.floor(safe / 60)).padStart(2, '0')}:${String(safe % 60).padStart(2, '0')}`;
}

/**
 * Lays the selected day's timed tasks on a clock. Pure: the planner passes in
 * fixed and suggested start times; nothing is written. Blocks never extend past
 * midnight, overlapping blocks get a second lane, and the window always covers
 * at least four hours so a single task still reads as part of a day.
 */
export function buildDayTimeline(items: TimelineInput[], dayStart: string): DayTimelineModel | null {
  const markers: TimelineMarker[] = items
    .filter((item) => parseClock(item.start) === null)
    .map((item) => ({ id: item.id, title: item.title, at: parseClock(item.deadline) }))
    .filter((item): item is TimelineMarker => item.at !== null)
    .sort((a, b) => a.at - b.at);
  const parsed = items
    .map((item) => {
      const start = parseClock(item.start);
      if (start === null) return null;
      const minutes = Math.min(DAY - start, Math.max(10, Math.round(Number.isFinite(item.minutes) ? item.minutes : 25)));
      return { id: item.id, title: item.title, start, end: start + minutes, kind: item.kind };
    })
    .filter((item): item is Omit<TimelineBlock, 'lane'> => item !== null)
    .sort((a, b) => a.start - b.start || a.end - b.end);
  if (!parsed.length && !markers.length) return null;

  const laneEnds = [-1, -1];
  let overlaps = false;
  const blocks: TimelineBlock[] = parsed.map((item) => {
    const lane: 0 | 1 = item.start >= laneEnds[0] ? 0 : 1;
    if (lane === 1) overlaps = true;
    laneEnds[lane] = Math.max(laneEnds[lane], item.end);
    return { ...item, lane };
  });

  let busyMinutes = 0;
  let cursor = -1;
  for (const block of blocks) {
    const from = Math.max(block.start, cursor);
    if (block.end > from) busyMinutes += block.end - from;
    cursor = Math.max(cursor, block.end);
  }
  const points = [...blocks.map((block) => block.start), ...markers.map((marker) => marker.at)];
  // Leave two hours after the last deadline so its label fits on the track.
  const lastPoint = Math.max(...blocks.map((block) => block.end), ...markers.map((marker) => marker.at + 120));
  const firstStart = Math.min(...points);
  const endsAt = blocks.length ? Math.max(...blocks.map((block) => block.end)) : null;
  const anchor = parseClock(dayStart) ?? firstStart;
  const from = Math.floor(Math.min(firstStart, anchor) / 60) * 60;
  let to = Math.min(DAY, Math.ceil(lastPoint / 60) * 60);
  if (to - from < MIN_WINDOW) to = Math.min(DAY, from + MIN_WINDOW);
  const blockStart = blocks.length ? blocks[0].start : 0;
  return {
    blocks,
    markers,
    from,
    to,
    busyMinutes,
    freeMinutes: endsAt === null ? 0 : Math.max(0, endsAt - blockStart - busyMinutes),
    endsAt,
    overlaps,
  };
}

/**
 * Today (nowMinutes given): the first deadline still ahead, or null once all
 * have passed. Any other day (nowMinutes null): the first deadline of the day.
 */
export function nextDeadline(model: DayTimelineModel, nowMinutes: number | null): TimelineMarker | null {
  if (nowMinutes === null) return model.markers[0] ?? null;
  return model.markers.find((marker) => marker.at >= nowMinutes) ?? null;
}
