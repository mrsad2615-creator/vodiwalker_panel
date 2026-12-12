import { describe, expect, it } from 'vitest';
import { buildExamRevisionPlan } from '@/lib/examRevisionPlan';

describe('buildExamRevisionPlan', () => {
  it('spreads a short, bounded set of review sessions before the exam', () => {
    const plan = buildExamRevisionPlan({ courseId: 'bio', courseTitle: 'زیست', today: '2026-04-01', examDate: '2026-04-10', existingTags: [] });
    expect(plan.length).toBeGreaterThan(1);
    expect(plan.length).toBeLessThanOrEqual(5);
    expect(plan[0].dueDate > '2026-04-01').toBe(true);
    expect((plan.at(-1)?.dueDate ?? '') < '2026-04-10').toBe(true);
    expect(plan.map((item) => item.tag)).toEqual(expect.arrayContaining(['revision:bio:2026-04-10:1']));
  });

  it('does not schedule on or after exam day and is idempotent', () => {
    const input = { courseId: 'math', courseTitle: 'ریاضی', today: '2026-04-01', examDate: '2026-04-02', existingTags: [] as string[][] };
    expect(buildExamRevisionPlan(input)).toEqual([]);
    const plan = buildExamRevisionPlan({ ...input, examDate: '2026-04-08' });
    expect(buildExamRevisionPlan({ ...input, examDate: '2026-04-08', existingTags: [plan[0].tag ? [plan[0].tag] : []] })).toHaveLength(plan.length - 1);
    expect(buildExamRevisionPlan({ ...input, examDate: '2026-04-01' })).toEqual([]);
  });
});
