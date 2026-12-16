import { fireEvent, render, screen } from '@testing-library/react';
import { describe, expect, it, vi } from 'vitest';
import { MotionProvider } from '@/components/motion/MotionProvider';
import { HabitConstellation, selectOrbitHabits, type HabitPulse } from '@/components/habits/HabitConstellation';

const habits = [
  { id: 'walk', title: 'پیاده‌روی', adherence: 78, currentStreak: 5 },
  { id: 'read', title: 'مطالعه', adherence: 45, currentStreak: 2 },
];

describe('HabitConstellation', () => {
  it('shows computed rhythm and selects a real habit for details', () => {
    const onSelect = vi.fn();
    render(<MotionProvider><HabitConstellation habits={habits} onSelect={onSelect} /></MotionProvider>);
    expect(screen.getByText('62')).toBeInTheDocument();
    const read = screen.getByRole('button', { name: 'مطالعه، پایبندی 45 درصد، زنجیره 2 روز' });
    fireEvent.click(read);
    expect(read).toHaveAttribute('aria-pressed', 'true');
    expect(screen.getAllByText('مطالعه').length).toBeGreaterThanOrEqual(2);
    fireEvent.click(screen.getByRole('button', { name: /نمایش جزئیات عادت/ }));
    expect(onSelect).toHaveBeenCalledWith('read');
  });

  it('balances habits needing attention with streaks worth protecting', () => {
    const set: HabitPulse[] = Array.from({ length: 12 }, (_, index) => ({
      id: `habit-${index}`,
      title: `عادت ${index}`,
      adherence: index * 8,
      currentStreak: index,
    }));
    const selected = selectOrbitHabits(set);
    expect(selected).toHaveLength(8);
    expect(selected.some((habit) => habit.id === 'habit-0')).toBe(true);
    expect(selected.some((habit) => habit.id === 'habit-11')).toBe(true);
    expect(new Set(selected.map((habit) => habit.id)).size).toBe(8);
    expect(selectOrbitHabits(set, -3)).toEqual([]);
  });

  it('renders a deliberate empty invitation and clamps displayed adherence', () => {
    const { container } = render(<MotionProvider><HabitConstellation habits={[]} onSelect={() => undefined} /></MotionProvider>);
    expect(screen.getByText('هنوز عادتی در میدان نیست؛ یک عادت کوچک می‌تواند آغاز ریتم تازه باشد.')).toBeInTheDocument();
    expect(container.querySelector('.habit-constellation__sun b')).toHaveTextContent('0');
  });
});
