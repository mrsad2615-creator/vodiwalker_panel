import { fireEvent, render, screen } from '@testing-library/react';
import { describe, expect, it } from 'vitest';
import { MotionProvider } from '@/components/motion/MotionProvider';
import { WeeklyOrbit } from '@/components/analytics/WeeklyOrbit';

const points = Array.from({ length: 9 }, (_, index) => ({
  key: `day-${index}`,
  label: `روز ${index + 1}`,
  focus: index * 12,
  tasks: index % 4,
  habits: index % 3,
}));

describe('WeeklyOrbit', () => {
  it('caps the visual orbit to seven points and keeps the data available to assistive technology', () => {
    document.documentElement.dataset.motion = 'standard';
    const { container } = render(<MotionProvider><WeeklyOrbit points={points} /></MotionProvider>);
    expect(screen.getByRole('region', { name: 'نمای مداری روند هفتگی' })).toBeInTheDocument();
    expect(container.querySelectorAll('[data-orbit-node]')).toHaveLength(7);
    expect(container.querySelector('.weekly-orbit__rings')).not.toHaveAttribute('style');
    expect(screen.getByText(/روز 3: 24 دقیقه تمرکز، 2 وظیفه/)).toBeInTheDocument();
    fireEvent.click(screen.getByRole('button', { name: 'روز 3: 24 دقیقه تمرکز، 2 وظیفه، 2 عادت' }));
    expect(screen.getByRole('button', { name: 'روز 3: 24 دقیقه تمرکز، 2 وظیفه، 2 عادت' })).toHaveAttribute('aria-pressed', 'true');
    expect(screen.getByText('روز 3')).toBeInTheDocument();
    delete document.documentElement.dataset.motion;
  });

  it('renders a useful empty state without crashing before data arrives', () => {
    const { container } = render(<MotionProvider><WeeklyOrbit points={[]} /></MotionProvider>);
    expect(container.querySelectorAll('[data-orbit-node]')).toHaveLength(0);
    expect(screen.getByText('نقطهٔ داده')).toBeInTheDocument();
  });
});
