import { addDays } from '@/lib/date';
import type { StudyCard } from '@/types/domain';

export type ReviewRating = 'again' | 'hard' | 'good' | 'easy';
const SPACED_INTERVALS = [1, 3, 7, 14, 30, 60, 90] as const;

/**
 * A small, explainable spaced-retrieval scheduler. It is not a claim of
 * adaptive AI: learners self-rate recall, and intervals widen after successful
 * retrieval. The first review is tomorrow, then 3, 7, 14, 30, 60 and 90 days.
 */
export function gradeStudyCard(card: StudyCard, rating: ReviewRating, today: string): StudyCard {
  if (rating === 'again') return { ...card, intervalDays: 1, repetitions: 0, dueDate: addDays(today, 1), lastReviewedDate: today };
  if (rating === 'hard') {
    const intervalDays = Math.max(1, Math.ceil(Math.max(1, card.intervalDays) * 1.2));
    return { ...card, intervalDays, repetitions: card.repetitions + 1, dueDate: addDays(today, intervalDays), lastReviewedDate: today };
  }
  const nextIndex = Math.min(SPACED_INTERVALS.length - 1, card.repetitions + (rating === 'easy' ? 1 : 0));
  const intervalDays = SPACED_INTERVALS[nextIndex];
  return { ...card, intervalDays, repetitions: card.repetitions + 1, dueDate: addDays(today, intervalDays), lastReviewedDate: today };
}

export function dueStudyCards(cards: StudyCard[], today: string): StudyCard[] {
  return cards.filter((card) => card.dueDate <= today).sort((a, b) => a.dueDate.localeCompare(b.dueDate) || a.createdAt.localeCompare(b.createdAt));
}
