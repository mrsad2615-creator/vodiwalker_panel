import { describe, expect, it, vi } from 'vitest';
import { fireEvent, render, screen } from '@testing-library/react';
import {
  AnalyticsShowcase,
  FocusShowcase,
  HabitsShowcase,
  TasksShowcase,
} from '@/features/dashboard/Showcases';
import { buildDailySeries, habitWeekMatrix, taskBreakdown } from '@/lib/homeMetrics';
import type { Habit } from '@/types/domain';

const TODAY = '2025-06-10';
const series = buildDailySeries({ focusSessions: [], tasks: [], habitLogs: [] }, TODAY, 14);

describe('Home showcases', () => {
  it('focus week compares daily minutes with accessible selectable bars', () => {
    render(
      <FocusShowcase minutes={45} goalMinutes={120} series={series} onStart={vi.fn()} />
    );
    expect(screen.getByText('45m')).toBeInTheDocument();
    // Numeric renders the digits and the suffix as separate nodes.
    expect(screen.getByText('38')).toBeInTheDocument();
    expect(screen.getByText('تمرکز امروز')).toBeInTheDocument();
    // Each day is named as it is said (weekday + Jalali date), not by its storage key.
    const days = screen.getAllByRole('button', { name: /دقیقه تمرکز/ });
    expect(days).toHaveLength(7);
    expect(days[6]).toHaveAccessibleName(/خرداد: \d+ دقیقه تمرکز، امروز$/);
    expect(days[6].getAttribute('aria-label')).toContain('20 خرداد');
    for (const day of days) expect(day.getAttribute('aria-label')).not.toMatch(/\d{4}-\d{2}/);
    expect(days[6]).toHaveAttribute('aria-pressed', 'true');
    fireEvent.click(days[0]);
    expect(days[0]).toHaveAttribute('aria-pressed', 'true');
    expect(days[6]).toHaveAttribute('aria-pressed', 'false');
    expect(screen.getByText('روز انتخاب‌شده')).toBeInTheDocument();
  });

  it('tasks bar counts every status and toggles a row', () => {
    const onToggle = vi.fn();
    render(
      <TasksShowcase
        breakdown={taskBreakdown([])}
        nextTasks={[{ id: 't1', title: 'کار آزمایشی', dueTime: '10:00' }]}
        onToggle={onToggle}
        onOpenTask={vi.fn()}
        onOpenAll={vi.fn()}
      />
    );

    fireEvent.click(screen.getByRole('button', { name: 'تکمیل کار آزمایشی' }));
    expect(onToggle).toHaveBeenCalledWith('t1');
  });

  it('habit matrix draws one cell per habit per day', () => {
    const habits = [
      { id: 'h1', name: 'کتاب', icon: 'book', accentColor: '#fff', archived: false },
      { id: 'h2', name: 'ورزش', icon: 'dumbbell', accentColor: '#fff', archived: false },
    ] as unknown as Habit[];
    const matrix = habitWeekMatrix(habits, [], TODAY, 7);

    render(<HabitsShowcase matrix={matrix} onOpenAll={vi.fn()} onStart={vi.fn()} />);
    expect(screen.getAllByTestId('habit-cell')).toHaveLength(14);
  });

  it('habit rail is a control: one tap on a card logs that habit', () => {
    const habits = [
      { id: 'h1', name: 'کتاب', icon: 'book', accentColor: '#fff', archived: false },
      { id: 'h2', name: 'ورزش', icon: 'dumbbell', accentColor: '#fff', archived: false },
    ] as unknown as Habit[];
    const matrix = habitWeekMatrix(habits, [], TODAY, 7);
    const onToggle = vi.fn();

    render(
      <HabitsShowcase matrix={matrix} onToggle={onToggle} onOpenAll={vi.fn()} onStart={vi.fn()} />
    );

    const card = screen.getByRole('button', { name: /کتاب؛ امروز بدون ثبت/ });
    expect(card).toHaveAttribute('aria-pressed', 'false');
    fireEvent.click(card);
    expect(onToggle).toHaveBeenCalledWith('h1');
  });

  it('habit rail shows today as done when the log exists', () => {
    const habits = [
      { id: 'h1', name: 'کتاب', icon: 'book', accentColor: '#fff', archived: false },
    ] as unknown as Habit[];
    const matrix = habitWeekMatrix(
      habits,
      [{ id: 'l1', habitId: 'h1', dateKey: TODAY, status: 'completed', value: 1 } as never],
      TODAY,
      7
    );

    render(
      <HabitsShowcase matrix={matrix} onToggle={vi.fn()} onOpenAll={vi.fn()} onStart={vi.fn()} />
    );
    expect(screen.getByRole('button', { name: /کتاب؛ امروز انجام‌شده/ })).toHaveAttribute(
      'aria-pressed',
      'true'
    );
  });

  it('analytics trend layers 14-day focus, task, and habit data on aligned small multiples', () => {
    const { container } = render(
      <AnalyticsShowcase
        series={series}
        comparison={{ focusMinutes: 0, tasksDone: 0, habitsDone: 0, deltaPercent: null }}
        onOpen={vi.fn()}
      />
    );
    const charts = [...container.querySelectorAll<SVGSVGElement>('svg[data-trend-series]')];
    expect(charts.map((chart) => chart.dataset.trendSeries)).toEqual(['focus', 'tasks', 'habits']);
    for (const chart of charts) {
      const line = chart.querySelector('path[data-trend-line]');
      expect(line).not.toBeNull();
      expect((line!.getAttribute('d')?.match(/ C /g) ?? []).length).toBe(13);
      expect(chart).toHaveAttribute('aria-label', expect.stringContaining('۱۴ روز'));
    }
    expect(screen.getByText(/مجموع تمرکز/)).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'تحلیل کامل' })).toBeInTheDocument();
  });

  it('renders an empty habit board as an invitation, not a blank box', () => {
    const matrix = habitWeekMatrix([], [], TODAY, 7);
    render(<HabitsShowcase matrix={matrix} onOpenAll={vi.fn()} onStart={vi.fn()} />);
    expect(screen.getByText(/یک کار کوتاه و تکرارپذیر/)).toBeInTheDocument();
  });
});
