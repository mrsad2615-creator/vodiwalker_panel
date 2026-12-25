import { render, screen } from '@testing-library/react';
import { describe, expect, it } from 'vitest';
import { DayTimeline } from '@/features/planner/DayTimeline';
import { buildDayTimeline, formatClock, nextDeadline, parseClock, type TimelineInput } from '@/features/planner/dayTimeline';

const item = (id: string, start: string | null, minutes: number, extra: Partial<TimelineInput> = {}): TimelineInput => ({
  id, title: `کار ${id}`, start, minutes, kind: 'fixed', ...extra,
});

describe('day timeline model', () => {
  it('parses and formats clock times strictly', () => {
    expect(parseClock('09:05')).toBe(545);
    expect(parseClock('23:59')).toBe(1439);
    for (const bad of ['24:00', '9:05', '12:60', '', null, undefined]) expect(parseClock(bad)).toBeNull();
    expect(formatClock(545)).toBe('09:05');
    expect(formatClock(1440)).toBe('00:00');
  });

  it('returns null when nothing has a time or a deadline', () => {
    expect(buildDayTimeline([item('a', null, 30)], '09:00')).toBeNull();
    expect(buildDayTimeline([], '09:00')).toBeNull();
  });

  it('measures busy and free time and the expected end of the day', () => {
    const model = buildDayTimeline([item('a', '09:00', 60), item('b', '11:00', 30)], '09:00');
    expect(model).toMatchObject({ busyMinutes: 90, freeMinutes: 60, endsAt: 690, overlaps: false, from: 540 });
    expect(model?.blocks.map((block) => block.lane)).toEqual([0, 0]);
    // The window always spans at least four hours.
    expect((model?.to ?? 0) - (model?.from ?? 0)).toBeGreaterThanOrEqual(240);
  });

  it('moves overlapping blocks to a second lane and counts shared time once', () => {
    const model = buildDayTimeline([item('a', '10:00', 60), item('b', '10:30', 60)], '09:00');
    expect(model?.overlaps).toBe(true);
    expect(model?.blocks.map((block) => [block.id, block.lane])).toEqual([['a', 0], ['b', 1]]);
    expect(model?.busyMinutes).toBe(90);
  });

  it('gives tiny tasks a visible minimum and never runs past midnight', () => {
    const model = buildDayTimeline([item('tiny', '08:00', 3), item('late', '23:30', 90)], '08:00');
    const [tiny, late] = model?.blocks ?? [];
    expect(tiny.end - tiny.start).toBe(10);
    expect(late.end).toBe(1440);
    expect(model?.to).toBe(1440);
  });

  it('starts the window at the planning day start when that is earlier', () => {
    expect(buildDayTimeline([item('a', '13:20', 30)], '08:30')?.from).toBe(480);
    expect(buildDayTimeline([item('a', '07:10', 30)], '09:00')?.from).toBe(420);
  });

  it('shows deadlines of untimed tasks as markers with room for their labels', () => {
    const model = buildDayTimeline([
      item('timed', '09:00', 30),
      item('due-late', null, 30, { deadline: '16:30' }),
      item('due-soon', null, 30, { deadline: '14:00' }),
      item('no-deadline', null, 30),
      item('timed-with-deadline', '10:00', 30, { deadline: '11:00' }),
    ], '09:00');
    expect(model?.markers.map((marker) => [marker.id, marker.at])).toEqual([['due-soon', 840], ['due-late', 990]]);
    expect(model?.to).toBeGreaterThanOrEqual(990 + 120);
    expect(model?.endsAt).toBe(630);
  });

  it('builds a deadline-only day without inventing an end time', () => {
    const model = buildDayTimeline([item('due', null, 30, { deadline: '14:00' })], '09:00');
    expect(model).toMatchObject({ blocks: [], endsAt: null, busyMinutes: 0, freeMinutes: 0 });
    expect(model?.markers).toHaveLength(1);
  });

  it('names the next deadline today, the first one on other days, and none once all have passed', () => {
    const model = buildDayTimeline([item('a', null, 30, { deadline: '11:00' }), item('b', null, 30, { deadline: '15:00' })], '09:00');
    if (!model) throw new Error('expected a model');
    expect(nextDeadline(model, 12 * 60)?.id).toBe('b');
    expect(nextDeadline(model, 10 * 60)?.id).toBe('a');
    expect(nextDeadline(model, 16 * 60)).toBeNull();
    expect(nextDeadline(model, null)?.id).toBe('a');
  });
});

describe('day timeline view', () => {
  it('keeps the ribbon decorative and the summary readable, with no extra buttons', () => {
    const model = buildDayTimeline([
      item('a', '09:00', 60),
      item('b', '10:30', 45, { kind: 'suggested' }),
      item('c', null, 30, { deadline: '15:00' }),
    ], '09:00');
    if (!model) throw new Error('expected a model');
    const { container } = render(<DayTimeline model={model} nowMinutes={10 * 60} />);
    expect(screen.getByText('خط زمانی روز')).toBeInTheDocument();
    expect(screen.getByText(/پایان تقریبی/)).toBeInTheDocument();
    expect(screen.getByText(/مهلت بعدی/)).toBeInTheDocument();
    expect(container.querySelector('.day-timeline__scroller')).toHaveAttribute('aria-hidden', 'true');
    expect(screen.queryAllByRole('button')).toHaveLength(0);
    // Task titles live in data attributes only, so they never duplicate the task list for assistive tech.
    expect(screen.queryByText('کار a')).toBeNull();
    expect(container.querySelector('[data-label="کار a"][data-kind="fixed"]')).not.toBeNull();
    expect(container.querySelector('[data-label="کار b"][data-kind="suggested"]')).not.toBeNull();
    expect(container.querySelector('.day-timeline__now')).not.toBeNull();
  });

  it('labels the first deadline on a day that is not today and hides the now line', () => {
    const model = buildDayTimeline([item('c', null, 30, { deadline: '15:00' })], '09:00');
    if (!model) throw new Error('expected a model');
    const { container } = render(<DayTimeline model={model} nowMinutes={null} />);
    expect(screen.getByText(/نخستین مهلت/)).toBeInTheDocument();
    expect(screen.queryByText(/پایان تقریبی/)).toBeNull();
    expect(container.querySelector('.day-timeline__now')).toBeNull();
  });
});
