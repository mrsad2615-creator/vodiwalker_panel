import { describe, expect, it, vi } from 'vitest';
import { render, screen } from '@testing-library/react';
import { MotionNumber, MotionPop, MotionProgress, MotionReveal, normalizeMotionSection, SectionRouteMotion, type MotionSection } from '@/components/motion/SectionMotion';
import { MotionProvider } from '@/components/motion/MotionProvider';

const sections: MotionSection[] = [
  'dashboard', 'assistant', 'tasks', 'habits', 'projects', 'calendar',
  'focus', 'analytics', 'settings', 'motivation', 'knowledge',
];

describe('flagship section motion', () => {
  it('falls back safely when a stale tab identifier is encountered', () => {
    expect(normalizeMotionSection('removed-tab')).toBe('dashboard');
  });

  it.each(sections)('provides a unique motion identity for %s', (section) => {
    const { container } = render(
      <MotionProvider><SectionRouteMotion section={section}>
        <h1>Section content</h1>
      </SectionRouteMotion></MotionProvider>,
    );
    expect(container.querySelector(`[data-motion-section="${section}"]`)).not.toBeNull();
    expect(container.querySelector(`[data-atmosphere="${section}"]`)).toHaveAttribute('aria-hidden', 'true');
    expect(screen.getByRole('heading', { name: 'Section content' })).toBeInTheDocument();
  });

  it('clamps progress and exposes the real value through progressbar semantics', () => {
    const { container, rerender } = render(<MotionProvider><MotionProgress value={130} label="Goal progress" className="track" /></MotionProvider>);
    const bar = container.querySelector('[role="progressbar"]');
    expect(bar).toHaveAttribute('aria-label', 'Goal progress');
    expect(bar).toHaveAttribute('aria-valuenow', '100');
    expect(bar?.firstElementChild).toHaveStyle({ width: '100%' });
    rerender(<MotionProvider><MotionProgress value={-8} max={40} label="Focus progress" className="track" /></MotionProvider>);
    expect(container.querySelector('[role="progressbar"]')).toHaveAttribute('aria-valuenow', '0');
    rerender(<MotionProvider><MotionProgress value={Number.NaN} max={0} label="Unknown progress" className="track" /></MotionProvider>);
    const safeBar = container.querySelector('[role="progressbar"]');
    expect(safeBar).toHaveAttribute('aria-valuemax', '1');
    expect(safeBar).toHaveAttribute('aria-valuenow', '0');
  });

  it('keeps completion feedback spatially still in the standard motion tier', () => {
    const original = document.documentElement.dataset.motion;
    document.documentElement.dataset.motion = 'standard';
    const { container, unmount } = render(<MotionProvider><MotionPop active><span>Done</span></MotionPop></MotionProvider>);
    expect(container.querySelector('[data-motion-pop="active"]')).toHaveAttribute('data-motion-mode', 'quiet');
    unmount();
    if (original === undefined) delete document.documentElement.dataset.motion;
    else document.documentElement.dataset.motion = original;
  });

  it('exposes the final number to assistive technology while hiding animated fragments', () => {
    const { container } = render(<MotionProvider><MotionNumber value={42} format={(value) => `${Math.round(value)} دقیقه`} /></MotionProvider>);
    expect(container.querySelector('.sr-only')).toHaveTextContent('42 دقیقه');
    expect(container.querySelector('span[aria-hidden="true"]')).toHaveTextContent('42 دقیقه');
  });

  it('keeps the section controls and content in the normal semantic tree', () => {
    render(
      <MotionProvider><SectionRouteMotion section="tasks">
        <button type="button">Complete task</button>
      </SectionRouteMotion></MotionProvider>,
    );
    expect(screen.getByRole('button', { name: 'Complete task' })).toBeEnabled();
  });

  it('honours the lightweight motion setting for viewport reveals', () => {
    const original = document.documentElement.dataset.motion;
    vi.stubGlobal('IntersectionObserver', class {
      observe() {}
      unobserve() {}
      disconnect() {}
    });
    document.documentElement.dataset.motion = 'standard';
    const { container, unmount } = render(<MotionProvider><MotionReveal>Readable content</MotionReveal></MotionProvider>);
    expect(container.querySelector('[data-motion-level="standard"]')).toBeInTheDocument();
    expect(screen.getByText('Readable content')).toBeVisible();
    unmount();
    vi.unstubAllGlobals();
    if (original === undefined) delete document.documentElement.dataset.motion;
    else document.documentElement.dataset.motion = original;
  });
});
