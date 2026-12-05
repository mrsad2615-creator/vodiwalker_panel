import { beforeEach, describe, expect, it, vi } from 'vitest';
import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import { db } from '@/lib/db';
import { KnowledgePage } from '@/features/knowledge/KnowledgePage';

describe('local knowledge vault', () => {
  beforeEach(async () => {
    await db.knowledgeNotes.clear();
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

  it('rejects empty titles and keeps the table unchanged', async () => {
    render(<KnowledgePage />);
    fireEvent.click(screen.getByRole('button', { name: 'ساخت اولین یادداشت' }));
    fireEvent.click(screen.getByRole('button', { name: 'ذخیرهٔ یادداشت' }));
    expect(screen.getByRole('alert')).toHaveTextContent('عنوان وارد کنید');
    expect(await db.knowledgeNotes.count()).toBe(0);
  });
});
