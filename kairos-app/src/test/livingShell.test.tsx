import { act, fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import { afterEach, beforeEach, describe, expect, it } from 'vitest';
import App from '@/App';
import { LivingBackdrop } from '@/components/layout/LivingBackdrop';
import { clearAllUserData, db, ensureSettings } from '@/lib/db';
import { completeFirstRun } from '@/test/helpers/firstRun';

/**
 * The living shell: a decorative, multi-layer backdrop that follows the room
 * and sleeps in the background, a section chip that adds no duplicate text,
 * and a dock glider that slides to the active tab.
 */

function setVisibility(state: DocumentVisibilityState) {
  Object.defineProperty(document, 'visibilityState', { configurable: true, get: () => state });
  act(() => {
    document.dispatchEvent(new Event('visibilitychange'));
  });
}

afterEach(() => {
  setVisibility('visible');
});

describe('LivingBackdrop', () => {
  it('is pure decoration: hidden from assistive tech, text-free and unfocusable', () => {
    const { container } = render(<LivingBackdrop section="habits" />);
    const backdrop = container.querySelector('.living-backdrop') as HTMLElement;
    expect(backdrop).toHaveAttribute('aria-hidden', 'true');
    expect(backdrop).toHaveAttribute('data-backdrop-section', 'habits');
    expect(backdrop.textContent).toBe('');
    expect(backdrop.querySelectorAll('[tabindex], button, a, [role]')).toHaveLength(0);
    backdrop.querySelectorAll('svg').forEach((svg) => expect(svg).toHaveAttribute('focusable', 'false'));
    // Three aurora fields drawn into one canvas (R32: one layer instead of
    // three will-change boxes, a vignette and two fixed pseudo-elements); no
    // star-dust planes (the R8 "dots" rejected in R13).
    const field = backdrop.querySelector('canvas.living-backdrop__field');
    expect(field).toHaveAttribute('data-fields', '3');
    expect(backdrop.querySelectorAll('.living-backdrop__aurora, .living-backdrop__vignette')).toHaveLength(0);
    expect(backdrop.querySelectorAll('.living-backdrop__plane, svg, circle')).toHaveLength(0);
  });

  it('pauses while the app is in the background and resumes when it returns', () => {
    const { container } = render(<LivingBackdrop section="dashboard" />);
    const backdrop = container.querySelector('.living-backdrop') as HTMLElement;
    expect(backdrop).toHaveAttribute('data-live', 'true');
    setVisibility('hidden');
    expect(backdrop).toHaveAttribute('data-live', 'false');
    setVisibility('visible');
    expect(backdrop).toHaveAttribute('data-live', 'true');
  });

  it('replays the room-change bloom and light sweep when the section changes (they never loop)', () => {
    const { container, rerender } = render(<LivingBackdrop section="tasks" />);
    const before = container.querySelector('.living-backdrop__bloom');
    const sweepBefore = container.querySelector('.living-backdrop__sweep');
    rerender(<LivingBackdrop section="focus" />);
    const after = container.querySelector('.living-backdrop__bloom');
    expect(after).not.toBe(before);
    expect(container.querySelector('.living-backdrop__sweep')).not.toBe(sweepBefore);
    expect(container.querySelector('.living-backdrop')).toHaveAttribute('data-backdrop-section', 'focus');
  });
});

describe('living shell in the app', () => {
  beforeEach(async () => {
    window.localStorage.clear();
    await clearAllUserData();
    await db.settings.clear();
    await ensureSettings();
  });

  it('follows the room with the backdrop, the section chip and the dock glider', async () => {
    render(<App />);
    fireEvent.click(screen.getByRole('status', { name: /kairos/i }));
    await completeFirstRun();

    const backdrop = document.querySelector('.kairos-ambient-bg > .living-backdrop');
    expect(backdrop).toHaveAttribute('data-backdrop-section', 'dashboard');
    expect(document.documentElement.dataset.section).toBe('dashboard');
    const chip = document.querySelector('.shell-section-chip');
    expect(chip).toHaveAttribute('aria-hidden', 'true');
    expect(chip).toHaveAttribute('data-label', 'خانه');
    expect(chip?.textContent).toBe('');

    const nav = screen.getByRole('navigation', { name: 'ناوبری اصلی' });
    const dock = nav.querySelector<HTMLElement>('.kairos-nav-dock');
    expect(dock?.style.getPropertyValue('--nav-index')).toBe('0');
    expect(nav.querySelector('.kairos-nav-glider')).toHaveAttribute('aria-hidden', 'true');
    expect(within(nav).getAllByRole('button')).toHaveLength(5);

    fireEvent.click(within(nav).getByRole('button', { name: 'دستیار' }));
    await waitFor(() => expect(document.documentElement.dataset.section).toBe('assistant'));
    expect(backdrop).toHaveAttribute('data-backdrop-section', 'assistant');
    expect(document.querySelector('.shell-section-chip')).toHaveAttribute('data-label', 'دستیار');
    expect(dock?.style.getPropertyValue('--nav-index')).toBe('3');

    // A room reached through «بیشتر» parks the glider on the «بیشتر» slot.
    fireEvent.click(within(nav).getByRole('button', { name: 'بیشتر' }));
    const sheet = await screen.findByRole('dialog', { name: 'بخش‌های دیگر' });
    fireEvent.click(within(sheet).getByRole('button', { name: 'بخش تقویم' }));
    await waitFor(() => expect(document.documentElement.dataset.section).toBe('calendar'));
    expect(dock?.style.getPropertyValue('--nav-index')).toBe('4');
    expect(within(nav).getByRole('button', { name: 'بیشتر' })).toHaveAttribute('aria-current', 'page');
    expect(within(nav).getByRole('button', { name: 'دستیار' })).not.toHaveAttribute('aria-current');
    // Choosing a room closes «بیشتر» at once (no exit standing between the tap and the room).
    expect(document.querySelector('.shell-more')).toBeNull();

    // R25: the signature hue is scoped, never set on <html>. The shell surfaces
    // that show the active room carry its hue; each room frame keeps its own.
    expect(backdrop).toHaveAttribute('data-sig', 'calendar');
    expect(document.querySelector('.shell-header')).toHaveAttribute('data-sig', 'calendar');
    expect(dock).toHaveAttribute('data-sig', 'calendar');
    expect(document.getElementById('kairos-sheet-host')).toHaveAttribute('data-sig', 'calendar');
    expect(document.querySelector('.room-frame[data-motion-section="assistant"]')).toHaveAttribute('data-sig', 'assistant');
    expect(document.querySelector('.room-frame[data-motion-section="calendar"]')).toHaveAttribute('data-sig', 'calendar');
    expect(document.documentElement.style.getPropertyValue('--sig-h')).toBe('');
  }, 60_000);

  it('lets «بیشتر» fall away when dismissed, inert from its first frame', async () => {
    render(<App />);
    fireEvent.click(screen.getByRole('status', { name: /kairos/i }));
    await completeFirstRun();
    const nav = screen.getByRole('navigation', { name: 'ناوبری اصلی' });
    fireEvent.click(within(nav).getByRole('button', { name: 'بیشتر' }));
    await screen.findByRole('dialog', { name: 'بخش‌های دیگر' });
    fireEvent.click(screen.getByRole('button', { name: 'بستن فهرست' }));
    // Leaving: still drawn for its short exit, but out of reach and out of the accessibility tree.
    const leaving = document.querySelector<HTMLElement>('.shell-more');
    expect(leaving).toHaveClass('is-closing');
    expect(leaving).toHaveAttribute('inert');
    expect(leaving).toHaveAttribute('aria-hidden', 'true');
    expect(screen.queryByRole('dialog', { name: 'بخش‌های دیگر' })).not.toBeInTheDocument();
    // Without animation events (reduced motion, this test) a timer ends the exit.
    await waitFor(() => expect(document.querySelector('.shell-more')).toBeNull());
    // Opening again during an exit brings it straight back.
    fireEvent.click(within(nav).getByRole('button', { name: 'بیشتر' }));
    expect(await screen.findByRole('dialog', { name: 'بخش‌های دیگر' })).toBeInTheDocument();
    expect(document.querySelector('.shell-more')).not.toHaveClass('is-closing');
  }, 60_000);
});
