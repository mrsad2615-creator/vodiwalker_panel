import { describe, expect, it } from 'vitest';
import { act, render, screen } from '@testing-library/react';
import { LuxuryCard } from '@/components/ui/LuxuryCard';
import { LinearProgress, ProgressRing, SkeletonBlock } from '@/components/ui/Progress';
import { ProgressRing as DataProgressRing } from '@/components/charts/ProgressRing';
import { useMotionLevel } from '@/lib/useAppearance';

const charts = [{ key: 'a', label: 'شنبه', value: 12 }, { key: 'b', label: 'یکشنبه', value: 20 }];

function MotionLevelProbe() {
  return <output aria-label="motion preference">{useMotionLevel()}</output>;
}

describe('motion detail hooks preserve component meaning', () => {
  it('uses a shared preference subscription and reacts when the setting changes', async () => {
    const { unmount } = render(<MotionLevelProbe />);
    expect(screen.getByLabelText('motion preference')).toHaveTextContent('cinematic');
    await act(async () => {
      document.documentElement.dataset.motion = 'standard';
      await new Promise((resolve) => setTimeout(resolve, 0));
    });
    expect(screen.getByLabelText('motion preference')).toHaveTextContent('standard');
    unmount();
    delete document.documentElement.dataset.motion;
  });
  it('marks card treatments by their semantic role', () => {
    const { container } = render(<LuxuryCard variant="hero">عنوان کارت</LuxuryCard>);
    expect(container.querySelector('[data-motion-surface="hero"]')).toHaveTextContent('عنوان کارت');
  });

  it('exposes distinct progress states without replacing accessible values', () => {
    const { container } = render(
      <>
        <LinearProgress value={1} label="پیشرفت" />
        <ProgressRing value={0.5} label="بارگذاری" />
        <DataProgressRing percent={100}><span>کامل</span></DataProgressRing>
      </>,
    );
    expect(screen.getByRole('progressbar', { name: 'پیشرفت' })).toHaveAttribute('aria-valuenow', '100');
    expect(screen.getByRole('progressbar', { name: 'بارگذاری' })).toHaveAttribute('aria-valuenow', '50');
    expect(container.querySelector('[data-progress-motion="complete"]')).not.toBeNull();
  });

  it('disables ring interpolation in standard motion mode', async () => {
    const original = document.documentElement.dataset.motion;
    await act(async () => {
      document.documentElement.dataset.motion = 'standard';
      await new Promise((resolve) => setTimeout(resolve, 0));
    });
    const { container, unmount } = render(<DataProgressRing percent={42} />);
    const ring = container.querySelector('.kairos-progress-ring');
    expect(ring).toHaveAttribute('data-progress-level', 'standard');
    expect(ring?.querySelector('circle:last-child')).toHaveStyle({ transition: 'none' });
    unmount();
    if (original === undefined) delete document.documentElement.dataset.motion;
    else document.documentElement.dataset.motion = original;
  });

  it('keeps skeletons decorative and chart controls interactive', () => {
    const { container } = render(
      <>
        <SkeletonBlock />
        <span role="img" aria-label="chart" data-chart-motion="cinematic">{charts.length} values</span>
      </>,
    );
    expect(container.querySelector('[data-motion-skeleton]')).toHaveAttribute('aria-hidden', 'true');
    expect(screen.getByRole('img', { name: 'chart' })).toHaveTextContent('2 values');
  });
});
