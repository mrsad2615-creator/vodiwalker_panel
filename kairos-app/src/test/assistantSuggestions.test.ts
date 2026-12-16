import { describe, expect, it } from 'vitest';
import { buildAssistantSuggestions } from '@/lib/assistantSuggestions';
import { needsSpecialistSupport } from '@/lib/assistantSafety';
import type { Task } from '@/types/domain';

const todayKey = '2026-11-20';
const make = (id: string, props: Partial<Task> = {}): Task => ({
  id, title: id, description: '', dueDate: null, dueTime: null, priority: 'medium', quadrant: 'q2', category: 'work',
  tags: [], status: 'todo', subtasks: [], recurrence: 'none', reminderEnabled: false, reminderOffsetMin: 0,
  archived: false, postponeCount: 0, createdAt: '', updatedAt: '', completedAt: null, completedDate: null, ...props,
});
const build = (tasks: Task[]) => buildAssistantSuggestions({ tasks, habits: [], habitLogs: [], todayKey });

describe('rule-based assistant suggestions', () => {
  it('offers a transparent first step without inventing work when empty', () => {
    expect(build([])[0]).toMatchObject({ id: 'start', tab: 'tasks' });
    expect(build([])[0].reason).toContain('وظیفهٔ بازی');
  });
  it('chooses the oldest ready overdue task; excludes completed, archived and blocked tasks', () => {
    const rows = [make('مسدود', { dueDate: '2026-11-01', dependsOn: ['missing'] }), make('دیر', { dueDate: '2026-11-10' }), make('امروز', { dueDate: todayKey }), make('تمام', { status: 'completed', dueDate: '2026-10-01' }), make('آرشیو', { archived: true, dueDate: '2026-10-01' })];
    const before = structuredClone(rows); const cards = build(rows);
    expect(cards[0].title).toContain('دیر');
    expect(cards[0].reason).toContain('۲ وظیفهٔ عقب‌افتاده');
    expect(cards.find((card) => card.id === 'blocked')?.reason).toContain('۱ وظیفه');
    expect(rows).toEqual(before);
  });
  it('distinguishes undated and future tasks without asserting urgency', () => {
    expect(build([make('آینده', { dueDate: '2026-12-01' })])[0].id).toBe('future');
    expect(build([make('بی تاریخ')])[0].id).toBe('undated');
    expect(build([make('بسته', { dueDate: todayKey, dependsOn: ['missing'] })])[0].id).toBe('blocked');
  });
  it('does not recommend a task blocked by a missing prerequisite', () => {
    expect(build([make('منتظر', { dueDate: todayKey, dependsOn: ['unknown'] })]).some((card) => card.id === 'next')).toBe(false);
    expect(build([make('آماده', { dueDate: todayKey, dependsOn: ['done'] }), make('done', { status: 'completed' })])[0].id).toBe('next');
  });
  it('retains a narrow medical keyword screen without a model', () => {
    expect(needsSpecialistSupport('برای تمرکز چه قرصی بخورم؟')).toBe(true);
    expect(needsSpecialistSupport('خود آزاری')).toBe(true);
    expect(needsSpecialistSupport('چطور تمرکز کنم؟')).toBe(false);
  });
});
