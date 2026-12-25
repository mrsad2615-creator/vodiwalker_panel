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
    // Three aurora fields; no star-dust planes (the R8 "dots" rejected in R13).
    expect(backdrop.querySelectorAll('.living-backdrop__aurora')).toHaveLength(3);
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
  }, 60_000);
});
