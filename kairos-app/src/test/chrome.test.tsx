import { completeFirstRun } from '@/test/helpers/firstRun';
import { readFileSync } from 'node:fs';
import { join } from 'node:path';
import { beforeEach, describe, expect, it } from 'vitest';
import { act, fireEvent, render, screen, waitFor } from '@testing-library/react';
import App from '@/App';
import { db } from '@/lib/db';

/** Reads the collapsible wrapper the top bar lives in. */
function headerWrapper(): HTMLElement {
  const header = document.querySelector('.app-safe-header');
  if (!header?.parentElement) throw new Error('top bar not mounted');
  return header.parentElement as HTMLElement;
}

describe('Top bar behaves like a product, not a fixed slab', () => {
  beforeEach(async () => {
    window.localStorage.clear();
    await db.transaction(
      'rw',
      [db.tasks, db.habits, db.habitLogs, db.focusSessions, db.goals, db.settings],
      async () => {
        await Promise.all([
          db.tasks.clear(),
          db.habits.clear(),
          db.habitLogs.clear(),
          db.focusSessions.clear(),
          db.goals.clear(),
          db.settings.clear(),
        ]);
      }
    );
  });

  it('tucks itself away on scroll down and returns on scroll up', async () => {
    render(<App />);
    fireEvent.click(screen.getByRole('status', { name: /kairos/i }));
    await completeFirstRun();
    await waitFor(() => expect(screen.getByText('پیشرفت امروز')).toBeInTheDocument());

    expect(document.querySelector('main.app-scroll')).not.toBeNull();
    expect(headerWrapper().dataset.chrome).toBe('visible');
    // Hiding must be visual only — any layout change makes the bar bounce.
    expect(headerWrapper().style.gridTemplateRows).toBe('');

    // Re-query every time: the shell can re-mount when settings arrive from
    // IndexedDB, and a stale node would swallow the event.
    const scrollTo = async (top: number) => {
      // `.app-scroll` is the shell's scroller; a bare `main` selector can pick
      // up another tree during a transition, and then the event goes nowhere.
      const node = document.querySelector('main.app-scroll') as HTMLElement;
      expect(node.isConnected).toBe(true);
      Object.defineProperty(node, 'scrollTop', {
        value: top,
        writable: true,
        configurable: true,
      });
      await act(async () => {
        fireEvent.scroll(node);
      });
    };

    // Drive the handler inside act and assert synchronously: no timers, no
    // frames, nothing a slow CI runner can miss.
    await scrollTo(260);
    expect(headerWrapper().dataset.chrome).toBe('hidden');
    expect(headerWrapper().style.transform).toBe('translateY(-104%)');

    await scrollTo(120);
    expect(headerWrapper().dataset.chrome).toBe('visible');
    expect(headerWrapper().style.transform).toBe('translateY(0)');
  });

  it('never lets the grain layer become full-screen static', () => {
    // Regression guard for the 1.4.2 defect: a per-section rule raised the grain
    // layer to ~1.0 and turned every screen into television noise.
    const css = readFileSync(join(process.cwd(), 'src/styles/design-system.css'), 'utf8');

    const grains = [...css.matchAll(/--atmosphere-grain:\s*([\d.]+)/g)].map((m) =>
      Number(m[1])
    );
    expect(grains.length).toBeGreaterThan(4);
    for (const value of grains) expect(value).toBeLessThanOrEqual(0.03);

    // The grain layer's own opacity must always come from the token. Since R32
    // the grain is painted inside the living backdrop (one layer with the
    // atmosphere) instead of a fixed ::after of the shell.
    const shell = readFileSync(join(process.cwd(), 'src/styles/living-shell.css'), 'utf8');
    const grain = shell.match(/\.living-backdrop__grain\s*\{([^}]*)\}/);
    expect(grain?.[1]).toContain('opacity: var(--atmosphere-grain');
    expect(shell).not.toMatch(/living-backdrop__grain\s*\{[^}]*opacity:\s*0?\.[5-9]/);
    expect(css).not.toMatch(/kairos-ambient-bg::(before|after)\s*\{/);
  });
});
