import { readFileSync } from 'node:fs';
import { join } from 'node:path';
import { fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import { describe, expect, it, vi } from 'vitest';
import type { EisenhowerQuadrant, Task } from '@/types/domain';
import { MotionProvider } from '@/components/motion/MotionProvider';
import { TaskConstellation } from '@/components/tasks/TaskConstellation';
import { rankTasks, type PriorityAssessment } from '@/lib/priorityModel';
import {
  buildTaskField, canMoveToTomorrow, dueInfo, idealPoint, MAX_ON_FIELD, MIN_GAP, QUADRANT_FIELD, urgencyOf,
} from '@/lib/taskField';
import { addDays } from '@/lib/date';

const TODAY = '2026-12-24';

function task(overrides: Partial<Task> & { id: string }): Task {
  return {
    title: overrides.id,
    description: '',
    dueDate: null,
    dueTime: null,
    priority: 'medium',
    quadrant: 'q2',
    category: 'work',
    tags: [],
    status: 'todo',
    subtasks: [],
    recurrence: 'none',
    goalId: null,
    reminderEnabled: false,
    reminderOffsetMin: 0,
    archived: false,
    postponeCount: 0,
    createdAt: '2026-12-01T00:00:00.000Z',
    updatedAt: '2026-12-01T00:00:00.000Z',
    completedDate: null,
    completedAt: null,
    ...overrides,
  } as Task;
}

const assess = (tasks: Task[]) => new Map<string, PriorityAssessment>(rankTasks(tasks, { todayKey: TODAY, now: new Date(2026, 11, 24, 9, 0) }).map((row) => [row.task.id, row]));

function renderMap(tasks: Task[], handlers: Partial<Parameters<typeof TaskConstellation>[0]> = {}) {
  const props = { onOpenTask: vi.fn(), onComplete: vi.fn(), onFocus: vi.fn(), onReschedule: vi.fn(), onMoveQuadrant: vi.fn(), ...handlers };
  const view = render(<MotionProvider><TaskConstellation tasks={tasks} todayKey={TODAY} {...props} /></MotionProvider>);
  return { ...view, props };
}

const sample = [
  task({ id: 'urgent', title: 'ارسال پیشنهاد', quadrant: 'q1', priority: 'high', dueDate: TODAY }),
  task({ id: 'plan', title: 'طراحی فصل بعد', quadrant: 'q2', status: 'in_progress', priority: 'medium' }),
  task({ id: 'done', title: 'کار بسته‌شده', quadrant: 'q1', status: 'completed', priority: 'high' }),
];

describe('TaskConstellation: the four-quadrant map', () => {
  it('counts only open tasks, selects a quadrant and opens a task from its list', () => {
    const { props } = renderMap(sample);
    // The completed task is not on the map (it used to be the «FOCUS 2» core).
    expect(screen.getByText(/۲ کار باز/)).toBeInTheDocument();
    const quads = screen.getByRole('group', { name: 'چهار ناحیه' });
    const planning = within(quads).getByRole('button', { name: /برنامه‌ریزی کن\s*۱\s*مهم و غیرفوری\s*،?\s*ناحیهٔ ۲ از ۴/ });
    expect(planning).toHaveAttribute('aria-pressed', 'false');
    fireEvent.click(planning);
    expect(planning).toHaveAttribute('aria-pressed', 'true');
    expect(screen.getByRole('heading', { name: 'ناحیهٔ ۲: برنامه‌ریزی کن' })).toBeInTheDocument();
    fireEvent.click(screen.getByRole('button', { name: /طراحی فصل بعد/ }));
    const card = screen.getByRole('article', { name: 'طراحی فصل بعد' });
    fireEvent.click(within(card).getByRole('button', { name: 'باز کردن' }));
    expect(props.onOpenTask).toHaveBeenCalledWith('plan');
  });

  it('closes the card when its task leaves the map (completed elsewhere, filtered out)', () => {
    const { rerender, props } = renderMap(sample);
    fireEvent.click(screen.getByRole('button', { name: /طراحی فصل بعد/ }));
    expect(screen.getByRole('article', { name: 'طراحی فصل بعد' })).toBeInTheDocument();
    const remaining = sample.map((row) => (row.id === 'plan' ? { ...row, status: 'completed' as const } : row));
    rerender(<MotionProvider><TaskConstellation tasks={remaining} todayKey={TODAY} {...props} /></MotionProvider>);
    expect(screen.queryByRole('article', { name: 'طراحی فصل بعد' })).not.toBeInTheDocument();
    expect(screen.getByText(/۱ کار باز/)).toBeInTheDocument();
  });

  it('clearly reports an empty quadrant', () => {
    renderMap(sample);
    fireEvent.click(screen.getByRole('button', { name: /واگذار کن/ }));
    expect(screen.getByText('این ناحیه آرام است؛ می‌توانی ظرفیتش را به کار مهم‌تری بدهی.')).toBeInTheDocument();
  });

  it('lists every task of a quadrant, not only the top three', () => {
    const many = Array.from({ length: 9 }, (_, index) => task({ id: `t${index}`, title: `کار ${index}`, quadrant: 'q2' }));
    renderMap(many);
    fireEvent.click(screen.getByRole('button', { name: /برنامه‌ریزی کن/ }));
    const list = document.querySelector('.tf-queue__list') as HTMLElement;
    expect(within(list).getAllByRole('button')).toHaveLength(6);
    fireEvent.click(screen.getByRole('button', { name: 'نمایش همهٔ ۹ کار این ناحیه' }));
    expect(within(list).getAllByRole('button')).toHaveLength(9);
  });

  it('acts on a task from its card: done, focus, tomorrow and a quadrant move only on request', () => {
    const { props } = renderMap(sample);
    fireEvent.click(screen.getByRole('button', { name: /ارسال پیشنهاد/ }));
    const card = screen.getByRole('article', { name: 'ارسال پیشنهاد' });
    expect(within(card).getByText(/چرا این ارتفاع:/)).toBeInTheDocument();
    fireEvent.click(within(card).getByRole('button', { name: 'انجام شد' }));
    expect(props.onComplete).toHaveBeenCalledWith(expect.objectContaining({ id: 'urgent' }));
    fireEvent.click(within(card).getByRole('button', { name: 'تمرکز روی این' }));
    expect(props.onFocus).toHaveBeenCalledWith(expect.objectContaining({ id: 'urgent' }));
    fireEvent.click(within(card).getByRole('button', { name: 'فردا' }));
    expect(props.onReschedule).toHaveBeenCalledWith(expect.objectContaining({ id: 'urgent' }), addDays(TODAY, 1));
    expect(props.onMoveQuadrant).not.toHaveBeenCalled();
    fireEvent.click(within(card).getByRole('button', { name: 'ناحیهٔ دیگر' }));
    const choices = within(card).getByRole('group', { name: 'انتقال به ناحیهٔ دیگر' });
    expect(within(choices).getAllByRole('button').map((button) => button.textContent)).toEqual([
      expect.stringContaining('برنامه‌ریزی کن'), expect.stringContaining('واگذار کن'), expect.stringContaining('حذف یا محدود کن'),
    ]);
    fireEvent.click(within(choices).getByRole('button', { name: /واگذار کن/ }));
    expect(props.onMoveQuadrant).toHaveBeenCalledWith(expect.objectContaining({ id: 'urgent' }), 'q3');
  });

  it('offers "tomorrow" only for work due today, overdue or unscheduled', () => {
    const future = task({ id: 'later', title: 'کار آینده', quadrant: 'q2', dueDate: addDays(TODAY, 5) });
    renderMap([future]);
    fireEvent.click(screen.getByRole('button', { name: /کار آینده/ }));
    const card = screen.getByRole('article', { name: 'کار آینده' });
    expect(within(card).queryByRole('button', { name: /فردا/ })).toBeNull();
    expect(canMoveToTomorrow({ due: dueInfo({ dueDate: null, dueTime: null }, TODAY) })).toBe(true);
    expect(canMoveToTomorrow({ due: dueInfo({ dueDate: addDays(TODAY, -2), dueTime: null }, TODAY) })).toBe(true);
    expect(canMoveToTomorrow({ due: dueInfo({ dueDate: addDays(TODAY, 1), dueTime: null }, TODAY) })).toBe(false);
  });

  it('shows what a blocked task waits for and goes there; a blocked task is not offered for focus', () => {
    const design = task({ id: 'design', title: 'طراحی', quadrant: 'q2', dueDate: addDays(TODAY, 3) });
    const build = task({ id: 'build', title: 'ساخت', quadrant: 'q1', priority: 'high', dueDate: TODAY, dependsOn: ['design'] });
    renderMap([design, build]);
    expect(screen.getByText(/۱ منتظر کار دیگر/)).toBeInTheDocument();
    fireEvent.click(screen.getByRole('button', { name: /ساخت/ }));
    const card = screen.getByRole('article', { name: 'ساخت' });
    expect(within(card).getByText(/منتظر «طراحی» است/)).toBeInTheDocument();
    expect(within(card).queryByRole('button', { name: 'تمرکز روی این' })).toBeNull();
    fireEvent.click(within(card).getByRole('button', { name: 'رفتن به «طراحی»' }));
    expect(screen.getByRole('article', { name: 'طراحی' })).toBeInTheDocument();
    // The table names the dependency without repeating the list's wording.
    const table = screen.getByRole('table', { name: 'کارهای باز روی نقشهٔ چهار ناحیه' });
    expect(within(table).getByRole('row', { name: /ساخت/ })).toHaveTextContent('در انتظار «طراحی»');
  });

  it('is operable by keyboard in reading order: quadrant 1 at the top right', () => {
    renderMap(sample);
    const viewport = screen.getByRole('group', { name: /نقشهٔ کارها/ });
    expect(viewport).toHaveAttribute('tabindex', '0');
    const pressed = () => screen.getAllByRole('button', { pressed: true }).map((button) => button.textContent);
    fireEvent.keyDown(viewport, { key: 'ArrowUp' });
    expect(pressed()).toEqual([expect.stringContaining('انجام بده')]);
    fireEvent.keyDown(viewport, { key: 'ArrowLeft' });
    expect(pressed()).toEqual([expect.stringContaining('برنامه‌ریزی کن')]);
    fireEvent.keyDown(viewport, { key: 'ArrowDown' });
    expect(pressed()).toEqual([expect.stringContaining('حذف یا محدود کن')]);
    fireEvent.keyDown(viewport, { key: 'ArrowRight' });
    expect(pressed()).toEqual([expect.stringContaining('واگذار کن')]);
    fireEvent.keyDown(viewport, { key: 'ArrowUp' });
    fireEvent.keyDown(viewport, { key: 'Enter' });
    expect(screen.getByRole('article', { name: 'ارسال پیشنهاد' })).toBeInTheDocument();
    fireEvent.keyDown(viewport, { key: 'Escape' });
    expect(screen.queryByRole('article')).toBeNull();
    fireEvent.keyDown(viewport, { key: 'Escape' });
    expect(screen.queryAllByRole('button', { pressed: true })).toHaveLength(0);
  });

  it('without WebGL draws a decorative SVG field; a tap on a pillar picks its task; the table carries the numbers', async () => {
    const { container } = renderMap(sample);
    const section = container.querySelector<HTMLElement>('.tf');
    await waitFor(() => expect(section).toHaveAttribute('data-renderer', 'svg'));
    const picture = container.querySelector('svg.tf-fallback');
    expect(picture).toHaveAttribute('aria-hidden', 'true');
    expect(picture).toHaveAttribute('focusable', 'false');
    expect(picture?.textContent?.trim()).toBe('');
    expect(picture?.querySelector('text, title, desc, foreignObject, a, button, [tabindex], [aria-label]')).toBeNull();
    const pillars = container.querySelectorAll('.tf-fallback__pillar');
    expect(pillars).toHaveLength(2);
    const urgent = container.querySelector('.tf-fallback__pillar[data-task-id="urgent"] .tf-fallback__glass') as Element;
    fireEvent.pointerDown(urgent, { button: 0, pointerId: 1, clientX: 10, clientY: 10 });
    fireEvent.pointerUp(urgent, { button: 0, pointerId: 1, clientX: 10, clientY: 10 });
    expect(screen.getByRole('article', { name: 'ارسال پیشنهاد' })).toBeInTheDocument();
    const table = screen.getByRole('table', { name: 'کارهای باز روی نقشهٔ چهار ناحیه' });
    expect(within(table).getAllByRole('row')).toHaveLength(3);
  });

  it('has no looping motion left: the pulsing cores are gone and the field styles never repeat', () => {
    for (const file of ['src/components/tasks/TaskConstellation.tsx', 'src/components/habits/HabitConstellation.tsx']) {
      const source = readFileSync(join(process.cwd(), file), 'utf8');
      expect(source, file).not.toMatch(/repeat:\s*Infinity/);
      expect(source, file).not.toMatch(/\bm\.div\b/);
    }
    const css = readFileSync(join(process.cwd(), 'src/styles/field-stages.css'), 'utf8');
    expect(css).not.toMatch(/\binfinite\b/);
    expect(css).not.toMatch(/animation-iteration-count/);
  });

  it('never puts a middle dot beside a number (in Persian text it reads as the digit zero)', () => {
    const nearNumber = /·\s*(\$\{|\{fa|[۰-۹0-9])|(\}|[۰-۹0-9])\s*·/;
    for (const file of ['src/components/tasks/TaskConstellation.tsx', 'src/components/habits/HabitConstellation.tsx']) {
      const source = readFileSync(join(process.cwd(), file), 'utf8');
      const offending = source.split('\n').filter((line) => nearNumber.test(line));
      expect(offending, file).toEqual([]);
    }
    renderMap([task({ id: 'a', quadrant: 'q1', dueDate: addDays(TODAY, -3) }), task({ id: 'b', quadrant: 'q2', subtasks: [{ id: 's', title: 's', completed: false }] })]);
    const region = screen.getByRole('region', { name: 'نقشهٔ چهار ناحیه' });
    expect(region.textContent ?? '').not.toMatch(/[۰-۹]\s*·|·\s*[۰-۹]/);
  });
});

describe('taskField: the placement model', () => {
  const quadrants: EisenhowerQuadrant[] = ['q1', 'q2', 'q3', 'q4'];

  it('keeps every task in the quadrant the user chose (q1 top right … q4 bottom left)', () => {
    const tasks = quadrants.flatMap((quadrant) => Array.from({ length: 5 }, (_, index) => task({
      id: `${quadrant}-${index}`, quadrant, priority: index % 2 ? 'high' : 'low', dueDate: index === 4 ? null : addDays(TODAY, index * 3 - 2),
    })));
    const field = buildTaskField(tasks, assess(tasks), TODAY);
    expect(field.drawn).toHaveLength(20);
    for (const row of field.drawn) {
      const { urgent, important } = QUADRANT_FIELD[row.quadrant];
      expect(row.quadrant).toBe(row.task.quadrant);
      expect(row.x > 0).toBe(urgent);
      expect(row.z < 0).toBe(important);
      expect(Math.abs(row.x)).toBeLessThanOrEqual(1);
      expect(Math.abs(row.z)).toBeLessThanOrEqual(1);
    }
    expect(field.quadrants.q1.count + field.quadrants.q2.count + field.quadrants.q3.count + field.quadrants.q4.count).toBe(20);
  });

  it('puts a nearer deadline nearer the urgent edge and a higher priority nearer the important edge', () => {
    for (const quadrant of quadrants) {
      const near = task({ id: `${quadrant}-near`, quadrant, dueDate: TODAY });
      const far = task({ id: `${quadrant}-far`, quadrant, dueDate: addDays(TODAY, 20) });
      const high = task({ id: `${quadrant}-high`, quadrant, priority: 'high', dueDate: addDays(TODAY, 10) });
      const low = task({ id: `${quadrant}-low`, quadrant, priority: 'low', dueDate: addDays(TODAY, 10) });
      const tasks = [near, far, high, low];
      const field = buildTaskField(tasks, assess(tasks), TODAY);
      const at = (id: string) => field.byId.get(id)!;
      expect(at(`${quadrant}-near`).x, quadrant).toBeGreaterThan(at(`${quadrant}-far`).x);
      expect(at(`${quadrant}-high`).z, quadrant).toBeLessThan(at(`${quadrant}-low`).z);
    }
    expect(urgencyOf(dueInfo({ dueDate: addDays(TODAY, -3), dueTime: null }, TODAY))).toBeGreaterThan(urgencyOf(dueInfo({ dueDate: TODAY, dueTime: null }, TODAY)));
    const order = [-3, 0, 1, 2, 5, 12].map((days) => urgencyOf(dueInfo({ dueDate: addDays(TODAY, days), dueTime: null }, TODAY)));
    expect([...order].sort((a, b) => b - a)).toEqual(order);
    expect(urgencyOf(dueInfo({ dueDate: null, dueTime: null }, TODAY))).toBeLessThan(order[order.length - 1]);
    const a = idealPoint('q1', 1, 1);
    expect(a.x).toBeGreaterThan(0.8);
    expect(a.z).toBeLessThan(-0.8);
  });

  it('makes height the priority score and marks overdue, blocked, in progress and subtasks', () => {
    const blocker = task({ id: 'blocker', quadrant: 'q2' });
    const rows = [
      blocker,
      task({ id: 'late', quadrant: 'q1', priority: 'high', dueDate: addDays(TODAY, -2) }),
      task({ id: 'wait', quadrant: 'q1', dependsOn: ['blocker'] }),
      task({ id: 'doing', quadrant: 'q2', status: 'in_progress', subtasks: [{ id: 's1', title: 'a', completed: true }, { id: 's2', title: 'b', completed: false }] }),
    ];
    const assessments = assess(rows);
    const field = buildTaskField(rows, assessments, TODAY);
    for (const row of field.tasks) expect(row.height).toBeCloseTo(assessments.get(row.id)!.score / 100, 6);
    expect(field.byId.get('late')!.due).toMatchObject({ kind: 'overdue', days: -2, label: '۲ روز گذشته از موعد' });
    expect(field.overdue).toBe(1);
    expect(field.byId.get('wait')).toMatchObject({ blocked: true });
    expect(field.byId.get('wait')!.blockers.map((row) => row.id)).toEqual(['blocker']);
    expect(field.byId.get('doing')).toMatchObject({ inProgress: true, subtasks: { done: 1, total: 2 } });
    expect(field.tasks[0].assessment.score).toBeGreaterThanOrEqual(field.tasks[field.tasks.length - 1].assessment.score);
  });

  it('leaves completed and archived tasks off and keeps crowded pillars apart, the same way every time', () => {
    const crowd = Array.from({ length: 14 }, (_, index) => task({ id: `c${index}`, quadrant: 'q3', dueDate: TODAY }));
    const tasks = [...crowd, task({ id: 'gone', status: 'completed' }), task({ id: 'old', archived: true })];
    const first = buildTaskField(tasks, assess(tasks), TODAY);
    const again = buildTaskField(tasks, assess(tasks), TODAY);
    expect(first.byId.has('gone')).toBe(false);
    expect(first.byId.has('old')).toBe(false);
    expect(first.drawn.map((row) => [row.id, row.x, row.z])).toEqual(again.drawn.map((row) => [row.id, row.x, row.z]));
    const gap = first.footprint * MIN_GAP;
    for (let i = 0; i < first.drawn.length; i++) {
      for (let j = i + 1; j < first.drawn.length; j++) {
        const a = first.drawn[i];
        const b = first.drawn[j];
        expect(Math.hypot(a.x - b.x, a.z - b.z)).toBeGreaterThan(gap * 0.97);
      }
    }
  });

  it('gathers tied tasks into a small 2D cluster at their point, not a line along the edge', () => {
    // Four long-overdue, high-priority tasks: the same urgency and importance (seen in the sample data).
    const tied = [-66, -64, -58, -22].map((days, index) => task({ id: `late-${index}`, quadrant: 'q1', priority: 'high', dueDate: addDays(TODAY, days) }));
    const field = buildTaskField(tied, assess(tied), TODAY);
    const xs = field.drawn.map((row) => row.x);
    const zs = field.drawn.map((row) => row.z);
    const spread = (values: number[]) => Math.max(...values) - Math.min(...values);
    expect(spread(xs)).toBeGreaterThan(field.footprint * MIN_GAP * 0.5);
    expect(spread(zs)).toBeGreaterThan(field.footprint * MIN_GAP * 0.5);
    // They stay in the urgent, important corner of quadrant 1.
    for (const row of field.drawn) {
      expect(row.x).toBeGreaterThan(0.35);
      expect(row.z).toBeLessThan(-0.35);
    }
    // The strongest claim keeps its exact point; the rest sit around it.
    const top = field.drawn[0];
    const ideal = idealPoint('q1', top.urgency, top.importance);
    // (Within the tile's edge margin.)
    expect(Math.hypot(top.x - ideal.x, top.z - ideal.z)).toBeLessThan(0.05);
    for (const row of field.drawn.slice(1)) expect(Math.hypot(row.x - top.x, row.z - top.z)).toBeLessThan(field.footprint * MIN_GAP * 2.1);
  });

  it('stands at most MAX_ON_FIELD pillars, the highest scores, while the list keeps them all', () => {
    const tasks = Array.from({ length: MAX_ON_FIELD + 10 }, (_, index) => task({ id: `t${index}`, quadrant: (['q1', 'q2', 'q3', 'q4'] as const)[index % 4], dueDate: index % 3 ? addDays(TODAY, index % 9) : null }));
    const field = buildTaskField(tasks, assess(tasks), TODAY);
    expect(field.tasks).toHaveLength(MAX_ON_FIELD + 10);
    expect(field.drawn).toHaveLength(MAX_ON_FIELD);
    const lowestDrawn = Math.min(...field.drawn.map((row) => row.assessment.score));
    const highestLeft = Math.max(...field.tasks.slice(MAX_ON_FIELD).map((row) => row.assessment.score));
    expect(lowestDrawn).toBeGreaterThanOrEqual(highestLeft);
  });
});
