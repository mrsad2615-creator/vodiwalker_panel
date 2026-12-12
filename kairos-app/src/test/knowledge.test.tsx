import { beforeEach, describe, expect, it, vi } from 'vitest';
import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import { db } from '@/lib/db';
import { KnowledgePage } from '@/features/knowledge/KnowledgePage';

describe('local knowledge vault', () => {
  beforeEach(async () => {
    await db.knowledgeNotes.clear();
    localStorage.removeItem('kairos.knowledge-draft.v1:new');
  });

  it('creates and searches a local note, pins it and requires confirmation before deletion', async () => {
    render(<KnowledgePage />);
    fireEvent.click(screen.getByRole('button', { name: 'ساخت اولین یادداشت' }));
    fireEvent.change(screen.getByLabelText('عنوان'), { target: { value: 'نکتهٔ محلی' } });
    fireEvent.change(screen.getByLabelText('متن'), { target: { value: 'متن محرمانهٔ من' } });
    fireEvent.change(screen.getByLabelText('برچسب‌ها، با ویرگول جدا شوند'), { target: { value: 'کار، ایده' } });
    fireEvent.click(screen.getByRole('button', { name: 'ذخیرهٔ یادداشت' }));
    await waitFor(async () => expect(await db.knowledgeNotes.count()).toBe(1));
    expect((await db.knowledgeNotes.toArray())[0].tags).toEqual(['کار', 'ایده']);

    fireEvent.change(screen.getByLabelText('جست‌وجوی یادداشت‌ها'), { target: { value: 'محرمانه' } });
    expect(screen.getByText('نکتهٔ محلی')).toBeInTheDocument();
    fireEvent.click(screen.getByRole('button', { name: 'سنجاق نکتهٔ محلی' }));
    await waitFor(async () => expect((await db.knowledgeNotes.toArray())[0].pinned).toBe(true));

    const confirm = vi.spyOn(window, 'confirm').mockReturnValue(false);
    fireEvent.click(screen.getByRole('button', { name: 'حذف' }));
    expect(await db.knowledgeNotes.count()).toBe(1);
    confirm.mockReturnValue(true);
    fireEvent.click(screen.getByRole('button', { name: 'حذف' }));
    await waitFor(async () => expect(await db.knowledgeNotes.count()).toBe(0));
    confirm.mockRestore();
  });

  it('recovers a local draft after leaving and returning to the section', async () => {
    const first = render(<KnowledgePage />);
    fireEvent.click(screen.getByRole('button', { name: 'ساخت اولین یادداشت' }));
    fireEvent.change(screen.getByLabelText('عنوان'), { target: { value: 'فکر ناتمام' } });
    fireEvent.change(screen.getByLabelText('متن'), { target: { value: 'متن بازیابی‌شونده' } });
    first.unmount();

    render(<KnowledgePage />);
    fireEvent.click(screen.getByRole('button', { name: 'ساخت اولین یادداشت' }));
    expect(screen.getByLabelText('عنوان')).toHaveValue('فکر ناتمام');
    expect(screen.getByLabelText('متن')).toHaveValue('متن بازیابی‌شونده');
    expect(screen.getByRole('status')).toHaveTextContent('پیش‌نویس محلی بازیابی شد');
  });

  it('preserves the draft and refuses to overwrite a concurrently changed note', async () => {
    const now = '2026-11-20T10:00:00.000Z';
    await db.knowledgeNotes.put({ id: 'conflict-note', title: 'اصل', content: 'نسخهٔ اول', tags: [], pinned: false, createdAt: now, updatedAt: now });
    render(<KnowledgePage />);
    await screen.findByText('اصل');
    fireEvent.click(screen.getByText('اصل').closest('button')!);
    fireEvent.change(screen.getByLabelText('متن'), { target: { value: 'متن من' } });
    await db.knowledgeNotes.update('conflict-note', { content: 'ویرایش دستگاه دیگر', updatedAt: '2026-11-20T10:01:00.000Z' });
    fireEvent.click(screen.getByRole('button', { name: 'ذخیرهٔ یادداشت' }));
    expect(await screen.findByRole('alert')).toHaveTextContent('در این فاصله تغییر کرده است');
    expect((await db.knowledgeNotes.get('conflict-note'))?.content).toBe('ویرایش دستگاه دیگر');
    expect(JSON.parse(localStorage.getItem('kairos.knowledge-draft.v1:conflict-note') ?? '{}').content).toBe('متن من');
  });

  it('rejects empty titles and keeps the table unchanged', async () => {
    render(<KnowledgePage />);
    fireEvent.click(screen.getByRole('button', { name: 'ساخت اولین یادداشت' }));
    fireEvent.click(screen.getByRole('button', { name: 'ذخیرهٔ یادداشت' }));
    expect(screen.getByRole('alert')).toHaveTextContent('عنوان وارد کنید');
    expect(await db.knowledgeNotes.count()).toBe(0);
  });
});
