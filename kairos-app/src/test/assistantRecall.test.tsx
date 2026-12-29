import { fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { AppProvider } from '@/context/AppContext';
import { CommandCenter } from '@/features/assistant/CommandCenter';
import { db, ensureSettings } from '@/lib/db';

beforeEach(async () => {
  window.localStorage.clear();
  await db.transaction('rw', db.tables, () => Promise.all(db.tables.map((table) => table.clear())));
  await ensureSettings();
});
afterEach(() => vi.restoreAllMocks());

async function ask(text: string, count: number) {
  fireEvent.change(await screen.findByLabelText('فرمان'), { target: { value: text } });
  fireEvent.click(screen.getByRole('button', { name: 'بپرس' }));
  await waitFor(async () => expect(await db.assistantHistory.count()).toBe(count));
  await waitFor(() => expect(screen.getByLabelText('فرمان')).not.toBeDisabled());
}

describe('assistant prompt recall', () => {
  it('offers recent questions as chips and recalls them with ↑ ↓ and Esc', async () => {
    render(<AppProvider><CommandCenter /></AppProvider>);
    await ask('سلام', 1);
    await ask('امروز چه خبر؟', 2);

    const recent = await screen.findByRole('group', { name: 'پرسش‌های اخیر' });
    expect(within(recent).getAllByRole('button').map((button) => button.textContent)).toEqual(['امروز چه خبر؟', 'سلام']);

    const field = screen.getByLabelText('فرمان');
    fireEvent.keyDown(field, { key: 'ArrowUp' });
    expect(field).toHaveValue('امروز چه خبر؟');
    fireEvent.keyDown(field, { key: 'ArrowUp' });
    expect(field).toHaveValue('سلام');
    fireEvent.keyDown(field, { key: 'ArrowUp' });
    expect(field).toHaveValue('سلام');
    fireEvent.keyDown(field, { key: 'ArrowDown' });
    expect(field).toHaveValue('امروز چه خبر؟');
    fireEvent.keyDown(field, { key: 'Escape' });
    expect(field).toHaveValue('');
  });

  it('never overwrites a question the user is typing', async () => {
    render(<AppProvider><CommandCenter /></AppProvider>);
    await ask('سلام', 1);
    const field = screen.getByLabelText('فرمان');
    fireEvent.change(field, { target: { value: 'پیش‌نویس من' } });
    fireEvent.keyDown(field, { key: 'ArrowUp' });
    expect(field).toHaveValue('پیش‌نویس من');
  });

  it('asks a recent question again from its chip', async () => {
    render(<AppProvider><CommandCenter /></AppProvider>);
    await ask('سلام', 1);
    const recent = await screen.findByRole('group', { name: 'پرسش‌های اخیر' });
    fireEvent.click(within(recent).getByRole('button', { name: 'سلام' }));
    await waitFor(async () => expect(await db.assistantHistory.count()).toBe(2));
  });
});
