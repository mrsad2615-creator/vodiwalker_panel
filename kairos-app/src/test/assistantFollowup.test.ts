import { describe, expect, it } from 'vitest';
import { resolveReadFollowup } from '@/lib/assistantFollowup';

describe('safe read-only conversational followups', () => {
  it('resolves short followups only using the last explicit read topic', () => {
    expect(resolveReadFollowup('و فردا چطور؟', 'tasks')).toMatchObject({ type: 'read', query: 'وظایف فردا' });
    expect(resolveReadFollowup('دیروز چی؟', 'focus')).toMatchObject({ type: 'read', query: 'تمرکز دیروز' });
    expect(resolveReadFollowup('هفته قبل چطور بود؟', 'focus')).toMatchObject({ type: 'read', query: 'تمرکز هفته قبل' });
    expect(resolveReadFollowup('فردا چطور؟', null)).toEqual({ type: 'clarify' });
  });
  it('does not interpret actions or arbitrary instructions as followups', () => {
    for (const text of ['فردا تکمیل کن', 'فردا حذف کن', 'این هفته ویرایش کن', 'فردا چطور و پروژه را متوقف کن']) {
      expect(resolveReadFollowup(text, 'tasks')).toEqual({ type: 'none' });
    }
  });
});
