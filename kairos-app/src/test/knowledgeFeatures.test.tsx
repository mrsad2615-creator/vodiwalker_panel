import { fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import { beforeEach, describe, expect, it } from 'vitest';
import { KnowledgePage } from '@/features/knowledge/KnowledgePage';
import { db } from '@/lib/db';
import type { KnowledgeNote } from '@/types/domain';

const note = (id: string, title: string, content: string, tags: string[], updatedAt: string, pinned = false): KnowledgeNote => ({
  id, title, content, tags, pinned, createdAt: updatedAt, updatedAt,
});

beforeEach(async () => {
  localStorage.clear();
  await db.knowledgeNotes.clear();
  await db.knowledgeNotes.bulkAdd([
    note('k1', 'الفبای تمرکز', 'تمرکز عمیق با جلسه‌های کوتاه', ['روش'], '2026-12-01T10:00:00.000Z'),
    note('k2', 'یادداشت بودجه', 'بودجهٔ ماهانه و پس‌انداز', ['مالی'], '2026-12-03T10:00:00.000Z'),
    note('k3', 'بازبینی هفته', 'مرور هفته و تمرکز روی اولویت‌ها', ['روش'], '2026-12-02T10:00:00.000Z', true),
  ]);
});

const groups = () => screen.getByRole('region', { name: 'یادداشت‌های ذخیره‌شده' });

describe('knowledge vault features', () => {
  it('highlights search matches inside titles and text', async () => {
    render(<KnowledgePage />);
    await waitFor(() => expect(within(groups()).getAllByRole('heading').length).toBeGreaterThan(0));
    fireEvent.change(screen.getByLabelText('جست‌وجوی یادداشت‌ها'), { target: { value: 'بودجه' } });
    await waitFor(() => expect(groups().querySelectorAll('mark').length).toBeGreaterThan(0));
    for (const mark of groups().querySelectorAll('mark')) expect(mark.textContent).toBe('بودجه');
  });

  it('remembers the chosen sort order between visits', async () => {
    const first = render(<KnowledgePage />);
    const sort = await screen.findByLabelText('مرتب‌سازی یادداشت‌ها');
    fireEvent.change(sort, { target: { value: 'alpha' } });
    expect(localStorage.getItem('kairos-knowledge-sort')).toBe('alpha');
    first.unmount();
    render(<KnowledgePage />);
    expect(await screen.findByLabelText('مرتب‌سازی یادداشت‌ها')).toHaveValue('alpha');
  });

  it('switches to the knowledge map, where every note is a star that opens it', async () => {
    render(<KnowledgePage />);
    const view = await screen.findByRole('group', { name: 'نمای یادداشت‌ها' });
    fireEvent.click(within(view).getByRole('button', { name: 'نقشه' }));
    const map = await screen.findByRole('region', { name: 'نقشهٔ دانش' });
    expect(within(view).getByRole('button', { name: 'نقشه' })).toHaveAttribute('aria-pressed', 'true');
    await waitFor(() => expect(within(map).getAllByRole('button', { name: /^باز کردن / })).toHaveLength(3));
    fireEvent.click(within(map).getByRole('button', { name: 'باز کردن یادداشت بودجه' }));
    const editor = await screen.findByRole('region', { name: 'ویرایش یادداشت' });
    expect(within(editor).getByLabelText('عنوان')).toHaveValue('یادداشت بودجه');
  });

  it('focuses search with the / key unless the user is typing', async () => {
    render(<KnowledgePage />);
    const search = await screen.findByLabelText('جست‌وجوی یادداشت‌ها');
    fireEvent.keyDown(document.body, { key: '/' });
    expect(document.activeElement).toBe(search);
    search.blur();
    // The toolbar appears with the first notes (a live query): wait for it rather than racing it.
    const sort = await screen.findByLabelText('مرتب‌سازی یادداشت‌ها');
    sort.focus();
    fireEvent.keyDown(sort, { key: '/' });
    expect(document.activeElement).toBe(sort);
  });
});
