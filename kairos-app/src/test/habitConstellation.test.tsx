import { afterEach, describe, expect, it, vi } from 'vitest';
import { fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import type { Habit, HabitLog } from '@/types/domain';
import { MotionProvider } from '@/components/motion/MotionProvider';
import { HabitConstellation, orbitHue, selectOrbitHabits, type HabitPulse } from '@/components/habits/HabitConstellation';
import { beadAngle, beadAt, buildHabitField, clampPercent, orbitRadius } from '@/lib/habitField';
import { rhythmSummary } from '@/lib/habitRhythm';
import { addDays, getPersianWeekdayIndex } from '@/lib/date';

const TODAY = '2026-12-24';

function habit(overrides: Partial<Habit> & { id: string }): Habit {
  return {
    name: overrides.id, description: '', icon: 'brain', accentColor: '#6D4AFF', scheduleType: 'daily',
    scheduledDays: [0, 1, 2, 3, 4, 5, 6], weeklyTarget: 7, trackingMode: 'boolean', targetValue: 1, unit: 'بار',
    reminderTime: null, archived: false, startDate: addDays(TODAY, -40), createdAt: '', updatedAt: '', ...overrides,
  } as Habit;
}

function log(habitId: string, dateKey: string, status: HabitLog['status'], value = status === 'completed' ? 1 : 0): HabitLog {
  return { id: `${habitId}::${dateKey}`, habitId, dateKey, status, value } as HabitLog;
}

/** A streak of `days` completed days ending today (or yesterday when `fromYesterday`). */
function streak(habitId: string, days: number, fromYesterday = false): HabitLog[] {
  return Array.from({ length: days }, (_, index) => log(habitId, addDays(TODAY, -(index + (fromYesterday ? 1 : 0))), 'completed'));
}

afterEach(() => {
  localStorage.removeItem('kairos.habitField.range');
});

function renderField(habits: Habit[], logs: HabitLog[], extra: Partial<Parameters<typeof HabitConstellation>[0]> = {}) {
  const props = { onSelect: vi.fn(), onSetDay: vi.fn(), onPickDate: vi.fn(), ...extra };
  const view = render(<MotionProvider><HabitConstellation habits={habits} logs={logs} todayKey={TODAY} {...props} /></MotionProvider>);
  return { ...view, props };
}

describe('HabitConstellation: the habit field', () => {
  const walk = habit({ id: 'walk', name: 'پیاده‌روی' });
  const read = habit({ id: 'read', name: 'مطالعه' });
  const logs = [...streak('walk', 5), ...streak('read', 2, true)];

  it('counts today in the core and selects a real habit for details', () => {
    const { container, props } = renderField([walk, read], logs);
    // walk is done today, read is still open: 1 of 2.
    expect(container.querySelector('.hf__core b')).toHaveTextContent('۱ از ۲');
    const chips = screen.getByRole('group', { name: 'عادت‌های میدان' });
    const readChip = within(chips).getByRole('button', { name: /^مطالعه\s*باز\s*،\s*زنجیره ۲ روز، پایداری ۱۴ روز/ });
    fireEvent.click(readChip);
    expect(readChip).toHaveAttribute('aria-pressed', 'true');
    const card = screen.getByRole('article', { name: 'مطالعه' });
    expect(within(card).getByText('هنوز باز')).toBeInTheDocument();
    expect(screen.getAllByText('مطالعه').length).toBeGreaterThanOrEqual(2);
    fireEvent.click(within(card).getByRole('button', { name: /نمایش جزئیات عادت/ }));
    expect(props.onSelect).toHaveBeenCalledWith('read');
  });

  it('closes the card when its habit leaves the field (archived elsewhere)', () => {
    const { rerender, props } = renderField([walk, read], logs);
    fireEvent.click(within(screen.getByRole('group', { name: 'عادت‌های میدان' })).getByRole('button', { name: /^مطالعه/ }));
    expect(screen.getByRole('article', { name: 'مطالعه' })).toBeInTheDocument();
    rerender(<MotionProvider><HabitConstellation habits={[walk]} logs={logs} todayKey={TODAY} {...props} /></MotionProvider>);
    expect(screen.queryByRole('article', { name: 'مطالعه' })).not.toBeInTheDocument();
    expect(within(screen.getByRole('group', { name: 'عادت‌های میدان' })).getAllByRole('button')).toHaveLength(1);
  });

  it('balances habits needing attention with streaks worth protecting', () => {
    const set: HabitPulse[] = Array.from({ length: 12 }, (_, index) => ({
      id: `habit-${index}`,
      title: `عادت ${index}`,
      adherence: index * 8,
      currentStreak: index,
    }));
    const selected = selectOrbitHabits(set);
    expect(selected).toHaveLength(8);
    expect(selected.some((row) => row.id === 'habit-0')).toBe(true);
    expect(selected.some((row) => row.id === 'habit-11')).toBe(true);
    expect(new Set(selected.map((row) => row.id)).size).toBe(8);
    expect(selectOrbitHabits(set, -3)).toEqual([]);
  });

  it('renders a deliberate empty invitation and clamps displayed percentages', () => {
    const { container } = renderField([], []);
    expect(screen.getByText('هنوز عادتی در میدان نیست؛ یک عادت کوچک می‌تواند آغاز ریتم تازه باشد.')).toBeInTheDocument();
    expect(container.querySelector('.hf__viewport')).toBeNull();
    expect(screen.queryByText('انجام‌شده')).toBeNull();
    expect(clampPercent(140)).toBe(100);
    expect(clampPercent(-5)).toBe(0);
    expect(clampPercent(Number.NaN)).toBe(0);
  });

  it('keeps partial progress partial and shows a weekly target as its week', () => {
    const pages = habit({ id: 'pages', name: 'کتاب', trackingMode: 'quantitative', targetValue: 5, unit: 'صفحه' });
    const gym = habit({ id: 'gym', name: 'باشگاه', scheduleType: 'weekly_target', weeklyTarget: 3 });
    const weekDay = getPersianWeekdayIndex(TODAY);
    const earlierThisWeek = weekDay > 0 ? [log('gym', addDays(TODAY, -1), 'completed')] : [];
    const field = buildHabitField([pages, gym], [log('pages', TODAY, 'partial', 3), ...earlierThisWeek], TODAY, 'today');
    const byId = new Map(field.orbits.map((orbit) => [orbit.habit.id, orbit]));
    expect(byId.get('pages')!.today).toMatchObject({ state: 'partial', arc: 0.6 });
    expect(byId.get('gym')!.today.week).toEqual({ done: earlierThisWeek.length, target: 3 });
    expect(byId.get('gym')!.today.arc).toBeCloseTo(earlierThisWeek.length / 3, 6);
    // The weekly habit is judged per week, so it is not part of today's daily count.
    expect(field.today).toEqual({ scheduled: 1, done: 0 });

    renderField([pages, gym], [log('pages', TODAY, 'partial', 3), ...earlierThisWeek]);
    const chips = screen.getByRole('group', { name: 'عادت‌های میدان' });
    expect(within(chips).getByRole('button', { name: /کتاب/ })).toHaveTextContent('۶۰٪');
    expect(within(chips).getByRole('button', { name: /باشگاه/ })).toHaveTextContent(`${earlierThisWeek.length ? '۱' : '۰'} از ۳ هفته`);
    fireEvent.click(within(chips).getByRole('button', { name: /کتاب/ }));
    expect(within(screen.getByRole('article', { name: 'کتاب' })).getAllByText(/۳ از ۵ صفحه/).length).toBeGreaterThan(0);
  });

  it('logs today through the room handler: done, not today, clear; steps for counted habits', () => {
    const pages = habit({ id: 'pages', name: 'کتاب', trackingMode: 'quantitative', targetValue: 5, unit: 'صفحه' });
    const { props } = renderField([walk, pages], [log('pages', TODAY, 'partial', 3)]);
    const chips = screen.getByRole('group', { name: 'عادت‌های میدان' });
    fireEvent.click(within(chips).getByRole('button', { name: /پیاده‌روی/ }));
    let controls = screen.getByRole('group', { name: 'ثبت امروز برای پیاده‌روی' });
    fireEvent.click(within(controls).getByRole('button', { name: 'انجام شد' }));
    expect(props.onSetDay).toHaveBeenLastCalledWith(walk, TODAY, 'completed');
    fireEvent.click(within(controls).getByRole('button', { name: 'امروز نه' }));
    expect(props.onSetDay).toHaveBeenLastCalledWith(walk, TODAY, 'missed');
    expect(within(controls).queryByRole('button', { name: 'پاک کردن ثبت' })).toBeNull();

    fireEvent.click(within(chips).getByRole('button', { name: /کتاب/ }));
    controls = screen.getByRole('group', { name: 'ثبت امروز برای کتاب' });
    fireEvent.click(within(controls).getByRole('button', { name: 'بیشتر' }));
    expect(props.onSetDay).toHaveBeenLastCalledWith(pages, TODAY, 'step_up');
    fireEvent.click(within(controls).getByRole('button', { name: 'کمتر' }));
    expect(props.onSetDay).toHaveBeenLastCalledWith(pages, TODAY, 'step_down');
    fireEvent.click(within(controls).getByRole('button', { name: 'پاک کردن ثبت' }));
    expect(props.onSetDay).toHaveBeenLastCalledWith(pages, TODAY, 'unlogged');
  });

  it('offers no log controls on a rest day and says so', () => {
    const weekday = getPersianWeekdayIndex(TODAY);
    const other = habit({ id: 'swim', name: 'شنا', scheduleType: 'specific_days', scheduledDays: [(weekday + 1) % 7] });
    renderField([other], []);
    fireEvent.click(screen.getByRole('button', { name: /شنا/ }));
    const card = screen.getByRole('article', { name: 'شنا' });
    expect(within(card).getByText('امروز برای این عادت برنامه‌ای نیست؛ روز استراحت.')).toBeInTheDocument();
    expect(within(card).queryByRole('group')).toBeNull();
  });

  it('turns orbits into one bead per day; a past day opens the day command; keyboard reaches every day', () => {
    const history = [log('walk', TODAY, 'completed'), log('walk', addDays(TODAY, -1), 'missed'), log('walk', addDays(TODAY, -3), 'partial', 0)];
    const { container, props } = renderField([walk], history);
    fireEvent.click(screen.getByRole('button', { name: '۱۴ روز' }));
    expect(screen.getByRole('button', { name: '۱۴ روز' })).toHaveAttribute('aria-pressed', 'true');
    expect(localStorage.getItem('kairos.habitField.range')).toBe('d14');
    expect(container.querySelector('.hf__core span')).toHaveTextContent('پایداری ۱۴ روز');
    expect(screen.getByRole('list', { name: 'راهنمای مهره‌ها' })).toHaveTextContent('ثبت نشده');
    const table = screen.getByRole('table', { name: /میدان ریتم عادت‌ها، ۱۴ روز/ });
    expect(within(table).getAllByRole('columnheader').map((cell) => cell.textContent)).toEqual(['عادت', 'امروز', 'زنجیره', 'پایداری ۱۴ روز', 'انجام شد', 'نیمه', 'انجام نشد', 'ثبت نشده']);

    const viewport = screen.getByRole('group', { name: /۱۴ روز اخیر/ });
    fireEvent.keyDown(viewport, { key: 'ArrowDown' });
    expect(screen.getByRole('article', { name: 'پیاده‌روی' })).toBeInTheDocument();
    fireEvent.keyDown(viewport, { key: 'ArrowRight' });
    fireEvent.keyDown(viewport, { key: 'ArrowRight' });
    const card = screen.getByRole('article', { name: 'پیاده‌روی' });
    expect(within(card).getByText(/: انجام نشد/)).toBeInTheDocument();
    fireEvent.click(within(card).getByRole('button', { name: 'ثبت این روز' }));
    expect(props.onPickDate).toHaveBeenCalledWith(addDays(TODAY, -1));
    fireEvent.keyDown(viewport, { key: 'Home' });
    expect(within(screen.getByRole('article', { name: 'پیاده‌روی' })).getByText(/: ثبت نشده/)).toBeInTheDocument();
    fireEvent.keyDown(viewport, { key: 'Escape' });
    fireEvent.keyDown(viewport, { key: 'Escape' });
    expect(screen.queryByRole('article')).toBeNull();
  });

  it('draws once habits arrive after the room mounted it empty (the renderer is not left pending)', async () => {
    const { container, rerender } = render(<MotionProvider><HabitConstellation habits={[]} logs={[]} todayKey={TODAY} onSelect={vi.fn()} /></MotionProvider>);
    expect(container.querySelector('.hf[data-empty="true"]')).not.toBeNull();
    rerender(<MotionProvider><HabitConstellation habits={[walk, read]} logs={logs} todayKey={TODAY} onSelect={vi.fn()} /></MotionProvider>);
    await waitFor(() => expect(container.querySelector('.hf')).toHaveAttribute('data-renderer', 'svg'));
    expect(container.querySelectorAll('.hf-fallback__orbit')).toHaveLength(2);
  });

  it('without WebGL draws a decorative SVG field; a tap on an orbit picks its habit', async () => {
    const { container } = renderField([walk, read], logs);
    const section = container.querySelector<HTMLElement>('.hf');
    await waitFor(() => expect(section).toHaveAttribute('data-renderer', 'svg'));
    const picture = container.querySelector('svg.hf-fallback');
    expect(picture).toHaveAttribute('aria-hidden', 'true');
    expect(picture).toHaveAttribute('focusable', 'false');
    expect(picture?.textContent?.trim()).toBe('');
    expect(picture?.querySelector('text, title, desc, foreignObject, a, button, [tabindex], [aria-label]')).toBeNull();
    expect(container.querySelectorAll('.hf-fallback__orbit')).toHaveLength(2);
    // walk is done today: a full arc; read is open: no arc yet.
    expect(container.querySelectorAll('.hf-fallback__arc')).toHaveLength(1);
    const hit = container.querySelector('[data-habit-id="read"] .hf-fallback__hit') as Element;
    fireEvent.pointerDown(hit, { button: 0, pointerId: 1, clientX: 5, clientY: 5 });
    fireEvent.pointerUp(hit, { button: 0, pointerId: 1, clientX: 5, clientY: 5 });
    expect(screen.getByRole('article', { name: 'مطالعه' })).toBeInTheDocument();
  });
});

describe('habitField: the orbit model', () => {
  it('keeps done, partial, missed, unlogged and rest days apart in the bead window', () => {
    // Scheduled every day except the weekday of three days ago.
    const restDay = getPersianWeekdayIndex(addDays(TODAY, -3));
    const h = habit({ id: 'h', scheduleType: 'specific_days', scheduledDays: [0, 1, 2, 3, 4, 5, 6].filter((d) => d !== restDay), trackingMode: 'quantitative', targetValue: 4 });
    const logs = [log('h', TODAY, 'completed', 4), log('h', addDays(TODAY, -1), 'partial', 2), log('h', addDays(TODAY, -2), 'missed')];
    const field = buildHabitField([h], logs, TODAY, 'd14');
    const days = field.orbits[0].days;
    expect(days).toHaveLength(14);
    expect(days[13]).toMatchObject({ dateKey: TODAY, state: 'done', ratio: 1 });
    expect(days[12]).toMatchObject({ state: 'partial', ratio: 0.5 });
    expect(days[11]).toMatchObject({ state: 'missed', ratio: 0 });
    expect(days[10].state).toBe('rest');
    expect(days[9].state).toBe('unlogged');
    expect(field.orbits[0].counts).toMatchObject({ done: 1, partial: 1, missed: 1, rest: 2, unlogged: 9 });
  });

  it('agrees with the rhythm panel on today and on consistency', () => {
    const habits = [habit({ id: 'a' }), habit({ id: 'b' }), habit({ id: 'c', scheduleType: 'weekly_target', weeklyTarget: 2 })];
    const logs = [log('a', TODAY, 'completed'), log('b', addDays(TODAY, -1), 'completed'), log('a', addDays(TODAY, -2), 'missed')];
    const summary = rhythmSummary(habits, logs, TODAY);
    const today = buildHabitField(habits, logs, TODAY, 'today');
    expect(today.today).toEqual({ scheduled: summary.todayScheduled, done: summary.todayDone });
    const month = buildHabitField(habits, logs, TODAY, 'd30');
    expect(month.window.share).toBeCloseTo(summary.month ?? -1, 6);
    expect(month.orbits.every((orbit) => orbit.days.length === 30)).toBe(true);
  });

  it('shows at most eight orbits and archived habits never', () => {
    const habits = Array.from({ length: 11 }, (_, index) => habit({ id: `h${index}` }));
    const field = buildHabitField([...habits, habit({ id: 'old', archived: true })], [], TODAY, 'today');
    expect(field.orbits).toHaveLength(8);
    expect(field.total).toBe(11);
    expect(field.orbits.some((orbit) => orbit.habit.id === 'old')).toBe(false);
    // Orbits keep the user's own order.
    const order = field.orbits.map((orbit) => Number(orbit.habit.id.slice(1)));
    expect([...order].sort((a, b) => a - b)).toEqual(order);
  });

  it('places beads clockwise from the top with today last, and finds them again', () => {
    for (const count of [14, 30]) {
      for (let index = 0; index < count; index++) expect(beadAt(beadAngle(index, count), count)).toBe(index);
      // Oldest just right of the top, today just left of it.
      expect(Math.cos(beadAngle(0, count))).toBeGreaterThan(0);
      expect(Math.cos(beadAngle(count - 1, count))).toBeLessThan(0);
      expect(Math.sin(beadAngle(0, count))).toBeLessThan(0);
      expect(Math.sin(beadAngle(count - 1, count))).toBeLessThan(0);
    }
    const radii = Array.from({ length: 6 }, (_, index) => orbitRadius(index, 6));
    expect([...radii].sort((a, b) => a - b)).toEqual(radii);
    expect(new Set(Array.from({ length: 8 }, (_, index) => Math.round(orbitHue(292, index)))).size).toBe(8);
  });
});
