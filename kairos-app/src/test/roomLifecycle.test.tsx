import { act, fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import App from '@/App';
import { setupAndroidBackButton } from '@/lib/native';
import { ROOM_KEEP_ALIVE } from '@/lib/roomCache';
import { clearAllUserData, db, ensureSettings } from '@/lib/db';
import { completeFirstRun } from '@/test/helpers/firstRun';
import { visibleRoom } from '@/test/helpers/rooms';

/**
 * Room lifecycle in the real app (R24): the keep-alive limit drops the least
 * recently used room (never Home), a dropped room starts fresh when it is
 * opened again, and the Android back button is registered once for the life of
 * the shell — closing the sheet first, then returning Home, then leaving.
 */

const backHandlers = vi.hoisted(() => [] as Array<() => boolean>);

vi.mock('@/lib/native', async (importOriginal) => {
  const actual = await importOriginal<typeof import('@/lib/native')>();
  return {
    ...actual,
    setupAndroidBackButton: vi.fn(async (handler: () => boolean) => {
      backHandlers.push(handler);
      return () => {};
    }),
  };
});

const mountedRooms = () =>
  [...document.querySelectorAll<HTMLElement>('.room-frame')].map((frame) => frame.getAttribute('data-motion-section'));

const dock = () => screen.getByRole('navigation', { name: 'ناوبری اصلی' });

async function openRoom(label: string, id: string) {
  fireEvent.click(within(dock()).getByRole('button', { name: 'بیشتر' }));
  fireEvent.click(await screen.findByRole('button', { name: `بخش ${label}` }));
  await waitFor(() => {
    expect(visibleRoom()).toHaveAttribute('data-motion-section', id);
    expect(screen.queryByRole('status', { name: 'در حال آماده‌سازی بخش' })).toBeNull();
  }, { timeout: 20000 });
}

async function startApp() {
  render(<App />);
  fireEvent.click(screen.getByRole('status', { name: /kairos/i }));
  await completeFirstRun();
}

describe('room lifecycle', () => {
  beforeEach(async () => {
    backHandlers.length = 0;
    vi.mocked(setupAndroidBackButton).mockClear();
    window.localStorage.clear();
    await clearAllUserData();
    await db.settings.clear();
    await ensureSettings();
  });

  it('drops the least recently used room past the limit, never Home, and a dropped room starts fresh', async () => {
    await startApp();
    await openRoom('وظایف', 'tasks');
    fireEvent.click(await screen.findByRole('button', { name: 'کانبان' }, { timeout: 20000 }));
    expect(screen.getByRole('button', { name: 'کانبان' })).toHaveAttribute('aria-pressed', 'true');

    for (const [label, id] of [['عادت‌ها', 'habits'], ['پروژه‌ها', 'projects'], ['تقویم', 'calendar'], ['تمرکز', 'focus']]) {
      await openRoom(label, id);
    }
    // Six rooms, in first-visit order: nothing has been dropped yet.
    expect(mountedRooms()).toEqual(['dashboard', 'tasks', 'habits', 'projects', 'calendar', 'focus']);
    expect(ROOM_KEEP_ALIVE).toBe(6);

    // The seventh drops Tasks, the least recently used room. Home is older but pinned.
    await openRoom('تحلیل عملکرد', 'analytics');
    expect(mountedRooms()).toEqual(['dashboard', 'habits', 'projects', 'calendar', 'focus', 'analytics']);

    // Tasks comes back as a fresh room (its first view), and Habits makes room for it.
    await openRoom('وظایف', 'tasks');
    expect(await screen.findByRole('button', { name: 'لیست' }, { timeout: 20000 })).toHaveAttribute('aria-pressed', 'true');
    expect(screen.getByRole('button', { name: 'کانبان' })).toHaveAttribute('aria-pressed', 'false');
    expect(mountedRooms()).toEqual(['dashboard', 'projects', 'calendar', 'focus', 'analytics', 'tasks']);
  }, 120_000);

  it('registers the back button once; back closes the sheet, then returns Home, then lets the app leave', async () => {
    await startApp();
    await openRoom('وظایف', 'tasks');
    await openRoom('عادت‌ها', 'habits');
    await waitFor(() => expect(backHandlers).toHaveLength(1));
    const back = backHandlers[0];

    fireEvent.click(within(dock()).getByRole('button', { name: 'بیشتر' }));
    await screen.findByRole('dialog', { name: 'بخش‌های دیگر' });
    let handled = false;
    act(() => { handled = back(); });
    expect(handled).toBe(true);
    await waitFor(() => expect(screen.queryByRole('dialog', { name: 'بخش‌های دیگر' })).not.toBeInTheDocument());
    expect(visibleRoom()).toHaveAttribute('data-motion-section', 'habits');

    act(() => { handled = back(); });
    expect(handled).toBe(true);
    await waitFor(() => expect(visibleRoom()).toHaveAttribute('data-motion-section', 'dashboard'));

    act(() => { handled = back(); });
    expect(handled).toBe(false);
    // Navigating never registered a second listener.
    expect(setupAndroidBackButton).toHaveBeenCalledTimes(1);
  }, 120_000);
});
