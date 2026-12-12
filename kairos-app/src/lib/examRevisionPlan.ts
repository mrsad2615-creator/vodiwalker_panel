import { addDays } from '@/lib/date';

export interface ExamRevisionInput {
  courseId: string;
  courseTitle: string;
  examDate: string;
  today: string;
  existingTags: string[][];
}

export interface ExamRevisionSession {
  dueDate: string;
  title: string;
  tag: string;
  index: number;
  total: number;
}

/**
 * Creates a small, transparent revision cadence before an exam. It never
 * schedules on exam day, caps output at five sessions, and is idempotent when
 * generated tasks are passed back as existing tags.
 */
export function buildExamRevisionPlan(input: ExamRevisionInput): ExamRevisionSession[] {
  const { courseId, courseTitle, examDate, today } = input;
  if (!courseId || !courseTitle.trim() || examDate <= today) return [];
  const first = addDays(today, 1);
  const last = addDays(examDate, -1);
  if (last < first) return [];

  const span = Math.round((new Date(`${last}T12:00:00`).getTime() - new Date(`${first}T12:00:00`).getTime()) / 86_400_000) + 1;
  const count = Math.min(5, Math.max(1, Math.ceil(span / 2)));
  const existing = new Set(input.existingTags.flat());
  return Array.from({ length: count }, (_, index) => {
    const offset = count === 1 ? Math.floor((span - 1) / 2) : Math.round(index * (span - 1) / (count - 1));
    const tag = `revision:${courseId}:${examDate}:${index + 1}`;
    return {
      dueDate: addDays(first, offset),
      title: `مرور ${courseTitle.trim()} · جلسهٔ ${index + 1} از ${count}`,
      tag,
      index: index + 1,
      total: count,
    };
  }).filter((session) => !existing.has(session.tag));
}
