import { describe, expect, it } from 'vitest';
import { dueStudyCards, gradeStudyCard } from '@/lib/studyReview';
import type { StudyCard } from '@/types/domain';

const card: StudyCard = { id: 'one', courseId: null, question: 'Why?', answer: 'Because.', dueDate: '2026-11-20', intervalDays: 0, repetitions: 0, lastReviewedDate: null, createdAt: '2026-11-20T09:00:00.000Z' };

describe('spaced retrieval planner', () => {
  it('starts with retrieval tomorrow and expands successful recall intervals transparently', () => {
    const first = gradeStudyCard(card, 'good', '2026-11-20');
    expect(first.intervalDays).toBe(1);
    expect(first.dueDate).toBe('2026-11-21');
    const second = gradeStudyCard(first, 'good', first.dueDate);
    expect(second.intervalDays).toBe(3);
    expect(second.dueDate).toBe('2026-11-24');
  });

  it('resets a missed card gently and keeps a hard card on a short interval', () => {
    const missed = gradeStudyCard(card, 'again', '2026-11-20');
    expect(missed).toMatchObject({ repetitions: 0, intervalDays: 1, dueDate: '2026-11-21' });
    const hard = gradeStudyCard({ ...card, repetitions: 3, intervalDays: 7 }, 'hard', '2026-11-20');
    expect(hard).toMatchObject({ repetitions: 4, intervalDays: 9, dueDate: '2026-11-29' });
  });

  it('only queues cards that are due, oldest first', () => {
    const future = { ...card, id: 'future', dueDate: '2026-11-22' };
    const due = { ...card, id: 'due', dueDate: '2026-11-19' };
    expect(dueStudyCards([future, card, due], '2026-11-20').map((item) => item.id)).toEqual(['due', 'one']);
  });
});
