import { fireEvent, render, screen } from '@testing-library/react';
import { describe, expect, it, vi } from 'vitest';
import { MotionProvider } from '@/components/motion/MotionProvider';
import { TaskConstellation } from '@/components/tasks/TaskConstellation';

const tasks = [
  { id: 'urgent', title: 'ارسال پیشنهاد', quadrant: 'q1' as const, status: 'todo' as const, priority: 'high' as const },
  { id: 'plan', title: 'طراحی فصل بعد', quadrant: 'q2' as const, status: 'in_progress' as const, priority: 'medium' as const },
  { id: 'done', title: 'کار بسته‌شده', quadrant: 'q1' as const, status: 'completed' as const, priority: 'high' as const },
];

describe('TaskConstellation', () => {
  it('maps live task counts into selectable priority regions and opens a task from its queue', () => {
    const onOpenTask = vi.fn();
    render(<MotionProvider><TaskConstellation tasks={tasks} onOpenTask={onOpenTask} /></MotionProvider>);
    expect(screen.getByText('2', { selector: '.task-constellation__core b' })).toBeInTheDocument();
    // jsdom 27 gives unstyled spans their default `display: inline`, so the computed name joins the parts without
    // spaces. Chromium, with the real grid CSS, names it «برنامه‌ریزی مهم و غیرفوری 1 ناحیهٔ 2 از ۴».
    const planning = screen.getByRole('button', { name: /برنامه‌ریزی\s*مهم و غیرفوری\s*1\s*ناحیهٔ 2 از ۴/ });
    fireEvent.click(planning);
    expect(planning).toHaveAttribute('aria-pressed', 'true');
    fireEvent.click(screen.getByRole('button', { name: /طراحی فصل بعد/ }));
    expect(onOpenTask).toHaveBeenCalledWith('plan');
  });

  it('clearly reports an empty priority region', () => {
    render(<MotionProvider><TaskConstellation tasks={[]} onOpenTask={() => undefined} /></MotionProvider>);
    expect(screen.getByText('این ناحیه آرام است؛ می‌توانی ظرفیتش را به کار مهم‌تری بدهی.')).toBeInTheDocument();
  });
});
