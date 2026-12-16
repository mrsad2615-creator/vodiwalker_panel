import { describe, expect, it } from 'vitest';
import type { FocusSession } from '@/types/domain';
import { focusDurationSeconds, sumFocusMinutes } from '@/lib/focusDuration';
import { buildDailySeries } from '@/lib/homeMetrics';
import { buildWeeklyReport } from '@/lib/report';
import { computeAnnualHeatmap, computeAnnualReview, computeMonthlyReview, computeDailyDashboardSummary } from '@/lib/analytics';
import { dateKeyToJalaali, jalaaliToDateKey } from '@/lib/date';

const day = '2026-06-10';
function session(id: string, dateKey: string, seconds: number): FocusSession {
  return { id, dateKey, durationMinutes: Math.round(seconds / 60), durationSeconds: seconds,
    mode: 'pomodoro', taskId: null, taskTitleSnapshot: null, completedNaturally: false,
    startedAt: `${dateKey}T10:00:00Z`, endedAt: `${dateKey}T10:01:00Z` };
}

describe('focus duration across screens', () => {
  it('uses exact seconds, falls back for historical rows, and ignores malformed duration', () => {
    expect(focusDurationSeconds({ durationSeconds: 90, durationMinutes: 2 })).toBe(90);
    expect(focusDurationSeconds({ durationMinutes: 2 })).toBe(120);
    expect(focusDurationSeconds({ durationSeconds: -1, durationMinutes: 2 })).toBe(120);
    expect(focusDurationSeconds({ durationMinutes: NaN })).toBe(0);
    expect(focusDurationSeconds({ durationSeconds: 0, durationMinutes: 2 })).toBe(0);
  });

  it('sums seconds before rounding on home, report, heatmap and monthly review', () => {
    const rows = [session('a', day, 90), session('b', day, 90), session('c', day, 90)];
    expect(sumFocusMinutes(rows)).toBe(4.5);
    expect(buildDailySeries({ focusSessions: rows, tasks: [], habitLogs: [] }, day, 1)[0].focusMinutes).toBe(4.5);
    expect(buildWeeklyReport({ focusSessions: rows, tasks: [], habitLogs: [] }, day).focusMinutes).toBe(5);
    const { jy, jm } = dateKeyToJalaali(day);
    const heat = computeAnnualHeatmap({ jalaaliYear: jy, tasks: [], habits: [], habitLogs: [], focusSessions: rows, todayKey: day, mode: 'overall' });
    expect(heat.cells.find((cell) => cell.dateKey === day)?.focusMinutes).toBe(5);
    expect(computeMonthlyReview(jy, jm, [], [], [], rows, day).totalFocusMinutes).toBe(5);
  });

  it('keeps the dashboard and selected weekly bucket accurate when days contain fractional minutes', () => {
    const { jy, jm } = dateKeyToJalaali(day);
    const first = jalaaliToDateKey(jy, jm, 1);
    const second = jalaaliToDateKey(jy, jm, 2);
    const rows = [session('a', first, 90), session('b', second, 90)];
    const monthly = computeMonthlyReview(jy, jm, [], [], [], rows, day);
    expect(monthly.mostProductiveWeek?.focusMinutes).toBe(3);
    const todayRows = [session('a', day, 90), session('b', day, 90)];
    expect(computeDailyDashboardSummary([], [], [], todayRows, day).todayFocusMinutes).toBe(3);
  });

  it('rounds the annual total only once instead of adding twelve rounded months', () => {
    const jy = dateKeyToJalaali(day).jy;
    const first = jalaaliToDateKey(jy, 1, 1);
    const second = jalaaliToDateKey(jy, 2, 1);
    const rows = [session('a', first, 90), session('b', second, 90)];
    expect(computeAnnualReview(jy, [], [], [], rows, day).totalFocusMinutes).toBe(3);
  });
});
