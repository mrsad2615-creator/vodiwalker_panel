import { describe, expect, it, vi } from 'vitest';
import { render, screen } from '@testing-library/react';
import { MotionReveal, normalizeMotionSection, SectionRouteMotion, type MotionSection } from '@/components/motion/SectionMotion';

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
      <SectionRouteMotion section={section}>
        <h1>Section content</h1>
      </SectionRouteMotion>,
    );
    expect(container.querySelector(`[data-motion-section="${section}"]`)).not.toBeNull();
    expect(container.querySelector(`[data-atmosphere="${section}"]`)).toHaveAttribute('aria-hidden', 'true');
    expect(screen.getByRole('heading', { name: 'Section content' })).toBeInTheDocument();
  });

  it('keeps the section controls and content in the normal semantic tree', () => {
    render(
      <SectionRouteMotion section="tasks">
        <button type="button">Complete task</button>
      </SectionRouteMotion>,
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
    const { container, unmount } = render(<MotionReveal>Readable content</MotionReveal>);
    expect(container.querySelector('[data-motion-level="standard"]')).toBeInTheDocument();
    expect(screen.getByText('Readable content')).toBeVisible();
    unmount();
    vi.unstubAllGlobals();
    if (original === undefined) delete document.documentElement.dataset.motion;
    else document.documentElement.dataset.motion = original;
  });
});
