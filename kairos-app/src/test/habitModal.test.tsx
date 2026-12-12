import { beforeEach, describe, expect, it } from 'vitest';
import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import { AppProvider, useApp } from '@/context/AppContext';
import { HabitModal } from '@/features/habits/HabitModal';
import { db } from '@/lib/db';

function HabitHarness() {
  const { toasts } = useApp();
  return <><HabitModal open onClose={() => undefined} />{toasts.map((toast) => <p key={toast.id}>{toast.title}</p>)}</>;
}

beforeEach(async () => {
  localStorage.clear();
  await db.transaction('rw', db.tables, () => Promise.all(db.tables.map((table) => table.clear())));
});

describe('habit editor confirmation flow', () => {
  it('keeps an obvious, accessible create action visible in the sheet and saves the entered habit', async () => {
    render(<AppProvider><HabitHarness /></AppProvider>);
    const dialog = await screen.findByRole('dialog', { name: 'ایجاد عادت جدید' });
    const confirm = screen.getByRole('button', { name: 'تأیید و افزودن عادت' });
    expect(dialog).toContainElement(confirm);
    expect(confirm).toHaveClass('min-h-12');

    fireEvent.change(screen.getByPlaceholderText('مثلاً: مطالعه روزانه، مدیتیشن، تمرین قدرتی'), { target: { value: 'مطالعهٔ آرام' } });
    fireEvent.click(confirm);
    await waitFor(async () => expect(await db.habits.toArray()).toHaveLength(1));
    expect(await db.habits.toArray()).toMatchObject([{ name: 'مطالعهٔ آرام' }]);
    expect(await screen.findByText('عادت جدید ساخته شد')).toBeInTheDocument();
  });

  it('keeps the form open and explains when the required name is missing', async () => {
    render(<AppProvider><HabitHarness /></AppProvider>);
    fireEvent.click(await screen.findByRole('button', { name: 'تأیید و افزودن عادت' }));
    expect(await screen.findByText('نام عادت را وارد کنید')).toBeInTheDocument();
    expect(screen.getByRole('dialog', { name: 'ایجاد عادت جدید' })).toBeInTheDocument();
    expect(await db.habits.count()).toBe(0);
  });
});
