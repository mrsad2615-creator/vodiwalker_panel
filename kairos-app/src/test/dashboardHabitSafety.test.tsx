import { configure, fireEvent, render, screen, waitFor } from '@testing-library/react';
import { afterAll, beforeAll, beforeEach, afterEach, describe, expect, it, vi } from 'vitest';
import { AppProvider, useApp } from '@/context/AppContext';
import { DashboardPage } from '@/features/dashboard/DashboardPage';
import { createHabit, db, ensureSettings, upsertHabitLog } from '@/lib/db';
import { getTodayKey } from '@/lib/date';

function HomeHarness() {
  const { ready, toasts } = useApp();
  return <>{ready && <DashboardPage />}{toasts.map((toast) => <div key={toast.id}>{toast.title}</div>)}</>;
}
async function makeHabit() {
  return createHabit({ name: 'آب', description: '', icon: 'brain', accentColor: '#6D4AFF', scheduleType: 'daily', scheduledDays: [0, 1, 2, 3, 4, 5, 6], weeklyTarget: 7, trackingMode: 'quantitative', targetValue: 20, unit: 'لیوان', reminderTime: null, startDate: getTodayKey() });
}
beforeEach(async () => {
  localStorage.clear();
  await db.transaction('rw', db.tables, () => Promise.all(db.tables.map((table) => table.clear())));
  await ensureSettings();
});
afterEach(() => vi.restoreAllMocks());

describe('dashboard habit data integrity', () => {
  // Renders the whole dashboard and waits on live queries; on a loaded CI runner the
  // 1 s default is too tight. The assertions are unchanged.
  beforeAll(() => configure({ asyncUtilTimeout: 5000 }));
  afterAll(() => configure({ asyncUtilTimeout: 1000 }));

  it('increments a numerical habit instead of marking 1 as a completed target of 20', async () => {
    const habit = await makeHabit();
    render(<AppProvider><HomeHarness /></AppProvider>);
    const card = await screen.findByRole('button', { name: /آب؛ امروز/ });
    fireEvent.click(card);
    await waitFor(async () => expect(await db.habitLogs.get(`${habit.id}::${getTodayKey()}`)).toMatchObject({ status: 'partial', value: 5 }));
    const updated = await screen.findByRole('button', { name: /آب؛ امروز/ });
    fireEvent.click(updated);
    await waitFor(async () => expect(await db.habitLogs.get(`${habit.id}::${getTodayKey()}`)).toMatchObject({ status: 'partial', value: 10 }));
  });

  it('adds a quick second tap to what is stored, even before the card redraws', async () => {
    const habit = await makeHabit();
    const logId = `${habit.id}::${getTodayKey()}`;
    render(<AppProvider><HomeHarness /></AppProvider>);
    fireEvent.click(await screen.findByRole('button', { name: /آب؛ امروز/ }));
    // The card redraws as partial (5 of 20) …
    await screen.findByRole('button', { name: /آب؛ امروز نیمه‌کاره/ });
    // … then the stored value moves on (a tap still being drawn, or another
    // screen) and the next tap lands before the card can redraw.
    await upsertHabitLog(habit.id, getTodayKey(), 'partial', 10);
    fireEvent.click(screen.getByRole('button', { name: /آب؛ امروز نیمه‌کاره/ }));
    await waitFor(async () => expect(await db.habitLogs.get(logId)).toMatchObject({ status: 'partial', value: 15 }));
    expect(screen.queryByText('ثبت عادت انجام نشد')).not.toBeInTheDocument();
  });

  it('reports an unsuccessful write and leaves the habit log unchanged', async () => {
    const habit = await makeHabit();
    render(<AppProvider><HomeHarness /></AppProvider>);
    const card = await screen.findByRole('button', { name: /آب؛ امروز/ });
    vi.spyOn(db.undoHistory, 'add').mockRejectedValueOnce(new Error('storage unavailable'));
    fireEvent.click(card);
    expect(await screen.findByText('ثبت عادت انجام نشد')).toBeInTheDocument();
    expect(await db.habitLogs.get(`${habit.id}::${getTodayKey()}`)).toBeUndefined();
  });
});
