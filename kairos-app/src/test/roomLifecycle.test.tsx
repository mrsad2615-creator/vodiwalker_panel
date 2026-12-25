import { act, fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import App from '@/App';
import { setupAndroidBackButton } from '@/lib/native';
import { ROOM_KEEP_ALIVE } from '@/lib/roomCache';
import { resetDeviceTierForTests } from '@/lib/deviceTier';
import { setRoomWarmupForTests } from '@/components/layout/RoomHost';
import { MotionGlobalConfig } from 'framer-motion';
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
    // (R25: the room that makes way is unmounted in the deferred room switch, not inside the tap.)
    await openRoom('تحلیل عملکرد', 'analytics');
    await waitFor(() => expect(mountedRooms()).toEqual(['dashboard', 'habits', 'projects', 'calendar', 'focus', 'analytics']));

    // Tasks comes back as a fresh room (its first view), and Habits makes room for it.
    await openRoom('وظایف', 'tasks');
    expect(await screen.findByRole('button', { name: 'لیست' }, { timeout: 20000 })).toHaveAttribute('aria-pressed', 'true');
    expect(screen.getByRole('button', { name: 'کانبان' })).toHaveAttribute('aria-pressed', 'false');
    await waitFor(() => expect(mountedRooms()).toEqual(['dashboard', 'projects', 'calendar', 'focus', 'analytics', 'tasks']));
  }, 120_000);

  it('keeps four rooms on a phone that reports 2 GB or less (R25)', async () => {
    resetDeviceTierForTests('low');
    try {
      await startApp();
      for (const [label, id] of [['وظایف', 'tasks'], ['عادت‌ها', 'habits'], ['پروژه‌ها', 'projects'], ['تقویم', 'calendar']]) {
        await openRoom(label, id);
      }
      // Home stays; the least recently used visited room (Tasks) made way.
      await waitFor(() => expect(mountedRooms()).toEqual(['dashboard', 'habits', 'projects', 'calendar']));
    } finally {
      resetDeviceTierForTests();
    }
  }, 120_000);

  it('prepares the likeliest next room hidden at idle time, without evicting anything (R25)', async () => {
    setRoomWarmupForTests(true);
    // This user usually goes from Home to Tasks (an on-device history, no other data).
    window.localStorage.setItem('kairos:nav-graph:v1', JSON.stringify({ dashboard: { tasks: 4, calendar: 1 } }));
    try {
      await startApp();
      await waitFor(() => expect(mountedRooms()).toEqual(['dashboard', 'tasks']), { timeout: 15000 });
      const prepared = document.querySelector<HTMLElement>('.room-frame[data-motion-section="tasks"]')!;
      expect(prepared.style.display).toBe('none');
      expect(visibleRoom()).toHaveAttribute('data-motion-section', 'dashboard');

      // Opening it shows the room already built: no loading frame, its own content.
      fireEvent.click(within(dock()).getByRole('button', { name: 'وظایف' }));
      await waitFor(() => expect(visibleRoom()).toHaveAttribute('data-motion-section', 'tasks'));
      expect(screen.queryByRole('status', { name: 'در حال آماده‌سازی بخش' })).toBeNull();
      expect(await screen.findByRole('button', { name: 'کانبان' }, { timeout: 20000 })).toBeInTheDocument();
    } finally {
      setRoomWarmupForTests(false);
    }
  }, 120_000);

  it('lets a prepared room go at idle time when the user went elsewhere (R25)', async () => {
    setRoomWarmupForTests(true);
    window.localStorage.setItem('kairos:nav-graph:v1', JSON.stringify({ dashboard: { tasks: 4, calendar: 1 } }));
    try {
      await startApp();
      await waitFor(() => expect(mountedRooms()).toEqual(['dashboard', 'tasks']), { timeout: 15000 });
      await openRoom('تقویم', 'calendar');
      // The guess was wrong: the prepared Tasks room is unmounted, the visited rooms stay.
      await waitFor(() => expect(mountedRooms()).toEqual(['dashboard', 'calendar']), { timeout: 15000 });
    } finally {
      setRoomWarmupForTests(false);
    }
  }, 120_000);

  it('settles framer entrances at once when a room is shown again, then lets motion run (R25)', async () => {
    const writes: boolean[] = [];
    let value = false;
    Object.defineProperty(MotionGlobalConfig, 'skipAnimations', {
      configurable: true,
      get: () => value,
      set: (next: boolean) => {
        writes.push(next);
        value = next;
      },
    });
    try {
      await startApp();
      await openRoom('وظایف', 'tasks');
      // First visits animate normally.
      expect(writes).toEqual([]);
      fireEvent.click(within(dock()).getByRole('button', { name: 'خانه' }));
      await waitFor(() => expect(visibleRoom()).toHaveAttribute('data-motion-section', 'dashboard'));
      // Home was shown again: replays were skipped during the reveal, and motion is back on after it.
      await waitFor(() => expect(writes).toEqual([true, false]));
      expect(MotionGlobalConfig.skipAnimations).toBe(false);
    } finally {
      Reflect.deleteProperty(MotionGlobalConfig, 'skipAnimations');
      MotionGlobalConfig.skipAnimations = false;
    }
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
