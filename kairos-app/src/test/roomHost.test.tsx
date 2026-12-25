import { act, fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import { useState } from 'react';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import App from '@/App';
import { RoomErrorBoundary } from '@/components/layout/RoomHost';
import { initialNavState, navigate, ROOM_KEEP_ALIVE, visitRoom } from '@/lib/roomCache';
import { clearAllUserData, db, ensureSettings } from '@/lib/db';
import { completeFirstRun } from '@/test/helpers/firstRun';

/**
 * The room host (R24): rooms are kept alive behind <Activity>, so leaving a
 * room and coming back keeps what you left there — the open view, the scroll
 * position — and a failure inside one room stays inside that room.
 */

const visibleRooms = () =>
  [...document.querySelectorAll<HTMLElement>('.room-frame')].filter((node) => node.style.display !== 'none');

describe('room cache', () => {
  it('keeps first-visit order, pins Home and evicts the least recently used room', () => {
    let state = initialNavState();
    for (const tab of ['tasks', 'habits', 'projects', 'calendar', 'focus'] as const) state = navigate(state, tab);
    expect(state.alive).toEqual(['dashboard', 'tasks', 'habits', 'projects', 'calendar', 'focus']);
    expect(state.alive).toHaveLength(ROOM_KEEP_ALIVE);

    // Revisit Tasks: it becomes the most recent, nothing moves in the DOM order.
    state = navigate(state, 'tasks');
    expect(state.alive).toEqual(['dashboard', 'tasks', 'habits', 'projects', 'calendar', 'focus']);

    // A seventh room evicts the least recently used one (Habits), never Home.
    state = navigate(state, 'settings');
    expect(state.alive).toEqual(['dashboard', 'tasks', 'projects', 'calendar', 'focus', 'settings']);
    state = navigate(state, 'analytics');
    expect(state.alive).not.toContain('projects');
    expect(state.alive[0]).toBe('dashboard');
    expect(state.tab).toBe('analytics');
  });

  it('never evicts the assistant once opened, and maps unknown ids to Home', () => {
    let state = initialNavState();
    for (const tab of ['assistant', 'tasks', 'habits', 'projects', 'calendar', 'focus', 'settings', 'analytics'] as const) state = navigate(state, tab);
    expect(state.alive).toContain('assistant');
    expect(state.alive).toContain('dashboard');
    expect(state.alive).toHaveLength(ROOM_KEEP_ALIVE);
    // An id from an old build or a stale link cannot create a second Home.
    state = navigate(state, 'journal' as never);
    expect(state.tab).toBe('dashboard');
    expect(state.alive.filter((room) => room === 'dashboard')).toHaveLength(1);
  });

  it('returns the same object when nothing changes', () => {
    const state = initialNavState();
    expect(navigate(state, 'dashboard')).toBe(state);
    const cache = { alive: ['dashboard', 'tasks'] as const, recency: ['dashboard', 'tasks'] as const };
    expect(visitRoom({ alive: [...cache.alive], recency: [...cache.recency] }, 'tasks')).toEqual({ alive: ['dashboard', 'tasks'], recency: ['dashboard', 'tasks'] });
  });
});

describe('room error boundary', () => {
  it('keeps a failure inside its room and recovers on retry', () => {
    vi.spyOn(console, 'error').mockImplementation(() => {});
    let fail = true;
    function Flaky() {
      if (fail) throw new Error('room exploded');
      return <p>اتاق سالم</p>;
    }
    function Harness() {
      const [count, setCount] = useState(0);
      return (
        <>
          <button type="button" onClick={() => setCount((value) => value + 1)}>بیرون {count}</button>
          <RoomErrorBoundary room="tasks"><Flaky /></RoomErrorBoundary>
        </>
      );
    }
    render(<Harness />);
    const alert = screen.getByRole('alert');
    expect(alert).toHaveTextContent('وظایف باز نشد');
    // The rest of the app keeps working.
    fireEvent.click(screen.getByRole('button', { name: 'بیرون 0' }));
    expect(screen.getByRole('button', { name: 'بیرون 1' })).toBeInTheDocument();

    fail = false;
    fireEvent.click(within(alert).getByRole('button', { name: 'دوباره امتحان کن' }));
    expect(screen.getByText('اتاق سالم')).toBeInTheDocument();
    expect(screen.queryByRole('alert')).not.toBeInTheDocument();
    vi.mocked(console.error).mockRestore();
  });
});

describe('rooms in the app', () => {
  beforeEach(async () => {
    window.localStorage.clear();
    await clearAllUserData();
    await db.settings.clear();
    await ensureSettings();
  });

  it('shows one room at a time and keeps a visited room as it was left', async () => {
    render(<App />);
    fireEvent.click(screen.getByRole('status', { name: /kairos/i }));
    await completeFirstRun();
    const nav = screen.getByRole('navigation', { name: 'ناوبری اصلی' });
    const main = document.querySelector<HTMLElement>('main.app-scroll')!;

    fireEvent.click(within(nav).getByRole('button', { name: 'وظایف' }));
    await screen.findByRole('button', { name: 'کانبان' }, { timeout: 20000 });
    fireEvent.click(screen.getByRole('button', { name: 'کانبان' }));
    expect(screen.getByRole('button', { name: 'کانبان' })).toHaveAttribute('aria-pressed', 'true');
    act(() => {
      main.scrollTop = 700;
    });
    expect(visibleRooms()).toHaveLength(1);
    expect(visibleRooms()[0]).toHaveAttribute('data-motion-section', 'tasks');

    // Home: Tasks is hidden, not unmounted; the new room starts at its own scroll.
    fireEvent.click(within(nav).getByRole('button', { name: 'خانه' }));
    await waitFor(() => expect(visibleRooms()[0]).toHaveAttribute('data-motion-section', 'dashboard'));
    expect(visibleRooms()).toHaveLength(1);
    expect(document.querySelector('.room-frame[data-motion-section="tasks"]')).not.toBeNull();
    expect(main.scrollTop).toBe(0);
    expect(screen.queryByRole('button', { name: 'کانبان' })).not.toBeInTheDocument();

    // Back to Tasks: same view, same place.
    fireEvent.click(within(nav).getByRole('button', { name: 'وظایف' }));
    await waitFor(() => expect(visibleRooms()[0]).toHaveAttribute('data-motion-section', 'tasks'));
    expect(screen.getByRole('button', { name: 'کانبان' })).toHaveAttribute('aria-pressed', 'true');
    expect(main.scrollTop).toBe(700);

    // Tapping the room you are in goes back to its top.
    fireEvent.click(within(nav).getByRole('button', { name: 'وظایف' }));
    expect(main.scrollTop).toBe(0);
  }, 60_000);
});
