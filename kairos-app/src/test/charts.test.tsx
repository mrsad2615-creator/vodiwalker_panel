import { describe, expect, it } from 'vitest';
import { fireEvent, render, screen } from '@testing-library/react';
import { LuxuryBarChart } from '@/components/charts/LuxuryBarChart';
import { LuxuryAreaChart } from '@/components/charts/LuxuryAreaChart';
import { WeeklyTrendChart } from '@/components/charts/WeeklyTrendChart';

const days = [
  { key: 'a', label: 'شنبه', value: 40, sublabel: 'شنبه • ۴۰ دقیقه' },
  { key: 'b', label: 'یکشنبه', value: 65, highlighted: true },
  { key: 'c', label: 'دوشنبه', value: 0 },
  { key: 'd', label: 'سه‌شنبه', value: 90 },
];

describe('charts', () => {
  it('renders the bar chart with an axis and every label', () => {
    render(<LuxuryBarChart data={days} unitSuffix="m" />);
    expect(screen.getByRole('group', { name: /نمودار ستونی/ })).toBeInTheDocument();
    days.forEach((day) => {
      expect(screen.getByText(day.label)).toBeInTheDocument();
      expect(screen.getByRole('button', { name: `${day.label}: ${String(day.value).replace(/[0-9]/g, (digit) => '۰۱۲۳۴۵۶۷۸۹'[Number(digit)])}m` })).toHaveAttribute('tabindex', '0');
    });
  });

  it('rounds the bar scale up so the maximum datapoint is never clipped', () => {
    const { container } = render(<LuxuryBarChart data={[{ key: 'peak', label: 'امروز', value: 16 }]} />);
    expect(container.querySelector('svg')).toHaveTextContent('۲۰');
    expect(container.innerHTML).not.toContain('NaN');
    expect(container.innerHTML).not.toContain('Infinity');
  });

  it('reports invalid values rather than silently plotting them as zero', () => {
    render(<LuxuryBarChart data={[{ key: 'bad', label: 'امروز', value: Number.NaN }]} />);
    expect(screen.getByRole('status')).toHaveTextContent('دادهٔ این نمودار قابل نمایش نیست.');
  });

  it('renders the area chart with axis ticks and the peak readout', () => {
    render(
      <LuxuryAreaChart
        points={[
          { key: '1', label: 'روز ۱', value: 30 },
          { key: '2', label: 'روز ۲', value: 74 },
          { key: '3', label: 'روز ۳', value: 55 },
        ]}
        maxValue={100}
        unitSuffix="pts"
      />
    );
    expect(screen.getByRole('group', { name: /نمودار روند/ })).toHaveAttribute('tabindex', '0');
    expect(screen.getByText('اوج: روز ۲')).toBeInTheDocument();
    expect(screen.getByText('روز ۱')).toBeInTheDocument();
    const chart = screen.getByRole('group', { name: /نمودار روند/ });
    chart.focus();
    fireEvent.keyDown(chart, { key: 'ArrowRight' });
    expect(screen.getByText('روز ۲')).toBeInTheDocument();
  });

  it('survives an empty series', () => {
    const { container } = render(<LuxuryAreaChart points={[]} />);
    expect(container).toBeEmptyDOMElement();
  });

  it('reports invalid area values instead of drawing misleading zero geometry', () => {
    render(<LuxuryAreaChart points={[{ key: 'bad', label: 'امروز', value: Number.NaN }]} />);
    expect(screen.getByRole('status')).toHaveTextContent('دادهٔ این نمودار قابل نمایش نیست.');
  });
});

describe('weekly trend', () => {
  const week = [
    { key: '1', label: 'ش', dateLabel: '۲۳ آبان', value: 40, previous: 30 },
    { key: '2', label: 'ی', dateLabel: '۲۴ آبان', value: 0, previous: 20 },
    { key: '3', label: 'د', dateLabel: '۲۵ آبان', value: 75, previous: 75 },
    { key: '4', label: 'س', dateLabel: '۲۶ آبان', value: 55, previous: 0, isToday: true },
  ];

  it('summarises the week and labels itself for a screen reader', () => {
    render(<WeeklyTrendChart data={week} target={60} unitSuffix=" دقیقه" valueLabel="تمرکز" />);
    const chart = screen.getByRole('group', { name: /نمودار تمرکز/ });
    expect(chart.getAttribute('aria-label')).toContain('تمرکز');
    expect(screen.getByRole('button', { name: /۲۳ آبان، تمرکز: ۴۰ دقیقه/ })).toHaveAttribute('tabindex', '0');
    expect(chart.getAttribute('aria-label')).toMatch(/[۰-۹]/);
    expect(screen.getByTestId('weekly-trend')).toBeInTheDocument();
  });

  it('draws no NaN geometry, even for a week of zeros', () => {
    const { container } = render(
      <WeeklyTrendChart
        data={week.map((day) => ({ ...day, value: 0, previous: 0 }))}
        target={60}
      />
    );
    expect(container.innerHTML).not.toContain('NaN');
    expect(container.innerHTML).not.toContain('Infinity');
    expect(screen.getByText('این هفته چیزی ثبت نشده')).toBeInTheDocument();
  });

  it('keeps the numbers reachable without the picture', () => {
    render(<WeeklyTrendChart data={week} />);
    // A hidden table carries the same data for assistive tech.
    expect(screen.getByRole('table')).toBeInTheDocument();
    expect(screen.getAllByRole('row').length).toBe(week.length + 1);
  });

  it('lets keyboard users focus and move between daily values', () => {
    render(<WeeklyTrendChart data={week} unitSuffix=" دقیقه" valueLabel="تمرکز" />);
    const first = screen.getByRole('button', { name: /۲۳ آبان، تمرکز: ۴۰ دقیقه/ });
    first.focus();
    fireEvent.keyDown(first, { key: 'ArrowRight' });
    expect(screen.getByRole('button', { name: /۲۴ آبان، تمرکز: ۰ دقیقه/ })).toHaveFocus();
  });

  it('quotes the honest comparison instead of a bare number in the header', () => {
    render(<WeeklyTrendChart data={week} />);
    expect(screen.getByText(/بهترین روز/)).toBeInTheDocument();
  });
});
