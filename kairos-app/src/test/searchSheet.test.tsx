import { act, fireEvent, render, screen, waitFor } from '@testing-library/react';
import { useState } from 'react';
import { beforeEach, describe, expect, it, vi } from 'vitest';

const queries = vi.hoisted(() => ({
  useTasks: vi.fn(() => []),
  useHabits: vi.fn(() => []),
  useGoals: vi.fn(() => []),
}));
const liveQuery = vi.hoisted(() => vi.fn((_query: unknown, _deps: unknown, fallback: unknown) => fallback));
const actions = vi.hoisted(() => ({ setActiveTab: vi.fn() }));

vi.mock('@/lib/queries', () => queries);
vi.mock('dexie-react-hooks', () => ({ useLiveQuery: liveQuery }));
vi.mock('@/context/AppContext', () => ({ useAppActions: () => actions }));

import { SearchSheet } from '@/components/search/SearchSheet';

function Harness() {
  const [open, setOpen] = useState(false);
  return (
    <>
      <button type="button" onClick={() => setOpen(true)}>باز کردن جست‌وجو</button>
      <SearchSheet open={open} onClose={() => setOpen(false)} />
    </>
  );
}

const dialog = () => screen.getByRole('dialog', { name: 'جست‌وجوی سراسری' });
const box = () => screen.getByRole('combobox', { name: /جست‌وجو در وظایف/ });

describe('global search sheet', () => {
  beforeEach(() => {
    vi.clearAllMocks();
  });

  it('costs nothing while closed: no live queries, no index', () => {
    render(<SearchSheet open={false} onClose={() => undefined} />);
    expect(screen.queryByRole('dialog')).toBeNull();
    expect(queries.useTasks).not.toHaveBeenCalled();
    expect(queries.useHabits).not.toHaveBeenCalled();
    expect(queries.useGoals).not.toHaveBeenCalled();
    expect(liveQuery).not.toHaveBeenCalled();
  });

  it('focuses the box on open and hands focus back to the opener on close', async () => {
    render(<Harness />);
    const opener = screen.getByRole('button', { name: 'باز کردن جست‌وجو' });
    opener.focus();
    fireEvent.click(opener);
    await waitFor(() => expect(box()).toHaveFocus());

    fireEvent.keyDown(box(), { key: 'Escape' });
    expect(screen.queryByRole('dialog')).toBeNull();
    expect(opener).toHaveFocus();
  });

  it('hears Escape from the first frame, before the box has taken focus', () => {
    render(<Harness />);
    const opener = screen.getByRole('button', { name: 'باز کردن جست‌وجو' });
    opener.focus();
    fireEvent.click(opener);
    expect(dialog()).toBeInTheDocument();
    // Focus is still on the opener (the box is focused 40 ms later).
    fireEvent.keyDown(opener, { key: 'Escape' });
    expect(screen.queryByRole('dialog')).toBeNull();
    expect(opener).toHaveFocus();
  });

  it('closes on Escape wherever focus is inside, and keeps Tab inside', async () => {
    render(<Harness />);
    const opener = screen.getByRole('button', { name: 'باز کردن جست‌وجو' });
    opener.focus();
    fireEvent.click(opener);
    await waitFor(() => expect(box()).toHaveFocus());

    const close = screen.getByRole('button', { name: 'بستن جست‌وجو' });
    // Tab from the last control wraps to the first; Shift+Tab from the first wraps back.
    close.focus();
    fireEvent.keyDown(close, { key: 'Tab' });
    expect(box()).toHaveFocus();
    fireEvent.keyDown(box(), { key: 'Tab', shiftKey: true });
    expect(close).toHaveFocus();

    fireEvent.keyDown(close, { key: 'Escape' });
    expect(screen.queryByRole('dialog')).toBeNull();
    expect(opener).toHaveFocus();
  });

  it('is a combobox: the arrows move the active option and Enter opens it', async () => {
    render(<Harness />);
    fireEvent.click(screen.getByRole('button', { name: 'باز کردن جست‌وجو' }));
    await waitFor(() => expect(box()).toHaveFocus());

    fireEvent.change(box(), { target: { value: 'ت' } });
    const options = await screen.findAllByRole('option');
    expect(options.length).toBeGreaterThan(1);
    expect(box()).toHaveAttribute('aria-expanded', 'true');
    expect(box()).toHaveAttribute('aria-activedescendant', options[0].id);
    expect(options[0]).toHaveAttribute('aria-selected', 'true');

    fireEvent.keyDown(box(), { key: 'ArrowDown' });
    const moved = screen.getAllByRole('option');
    expect(box()).toHaveAttribute('aria-activedescendant', moved[1].id);
    expect(moved[1]).toHaveAttribute('aria-selected', 'true');

    act(() => {
      fireEvent.keyDown(box(), { key: 'Enter' });
    });
    expect(actions.setActiveTab).toHaveBeenCalledTimes(1);
    expect(screen.queryByRole('dialog')).toBeNull();
  });

  it('opens a result with a tap, exactly once', async () => {
    render(<Harness />);
    fireEvent.click(screen.getByRole('button', { name: 'باز کردن جست‌وجو' }));
    await waitFor(() => expect(dialog()).toBeInTheDocument());
    fireEvent.change(box(), { target: { value: 'تقویم' } });
    const [first] = await screen.findAllByRole('option');
    fireEvent.click(first);
    expect(actions.setActiveTab).toHaveBeenCalledTimes(1);
    expect(actions.setActiveTab).toHaveBeenCalledWith('calendar');
  });
});
