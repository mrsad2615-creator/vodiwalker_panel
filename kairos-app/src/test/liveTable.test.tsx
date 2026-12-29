import { act, render, renderHook, screen, waitFor } from '@testing-library/react';
import Dexie, { type Table } from 'dexie';
import { Component, type ReactNode } from 'react';
import { afterAll, beforeEach, describe, expect, it, vi } from 'vitest';
import { isLiveTableReady, resetLiveTablesForTests, useLiveTable } from '@/lib/liveTable';
import { createStore, useStore, useStoreSelector } from '@/context/store';

/**
 * Shared live tables (R24): one query per data set, rows that keep their
 * identity when nothing changed, rows that survive a room being hidden (no
 * false empty state on return), and query failures that reach the room's
 * error boundary instead of failing silently.
 */

interface Row { id: string; title: string; tags: string[] }

class TestDb extends Dexie {
  rows!: Table<Row, string>;
  constructor() {
    super('live-table-test');
    this.version(1).stores({ rows: 'id' });
  }
}

const db = new TestDb();
const EMPTY: Row[] = [];
const readRows = vi.fn(() => db.rows.orderBy('id').toArray());

beforeEach(async () => {
  resetLiveTablesForTests();
  readRows.mockClear();
  await db.rows.clear();
  await db.rows.bulkAdd([{ id: 'a', title: 'یک', tags: ['x'] }, { id: 'b', title: 'دو', tags: [] }]);
});

afterAll(async () => {
  db.close();
  await Dexie.delete('live-table-test');
});

describe('useLiveTable', () => {
  it('serves every reader from one query and reports readiness', async () => {
    expect(isLiveTableReady('rows')).toBe(false);
    const first = renderHook(() => useLiveTable('rows', readRows, EMPTY));
    const second = renderHook(() => useLiveTable('rows', readRows, EMPTY));
    expect(first.result.current).toBe(EMPTY);
    await waitFor(() => expect(first.result.current).toHaveLength(2));
    expect(second.result.current).toBe(first.result.current);
    expect(isLiveTableReady('rows')).toBe(true);
    expect(readRows).toHaveBeenCalledTimes(1);
  });

  it('keeps the same array (and renders nothing) when a write leaves the content equal, and updates on a real change', async () => {
    let renders = 0;
    const { result } = renderHook(() => {
      renders += 1;
      return useLiveTable('rows', readRows, EMPTY);
    });
    await waitFor(() => expect(result.current).toHaveLength(2));
    const before = result.current;
    const reads = readRows.mock.calls.length;
    const rendersBefore = renders;

    await act(async () => { await db.rows.put({ id: 'a', title: 'یک', tags: ['x'] }); });
    await waitFor(() => expect(readRows.mock.calls.length).toBeGreaterThan(reads));
    expect(result.current).toBe(before);
    expect(renders).toBe(rendersBefore);

    await act(async () => { await db.rows.put({ id: 'a', title: 'یکم', tags: ['x'] }); });
    await waitFor(() => expect(result.current[0].title).toBe('یکم'));
    expect(result.current).not.toBe(before);
  });

  it('gives a reader that comes back the last rows at once, never the empty default', async () => {
    const first = renderHook(() => useLiveTable('rows', readRows, EMPTY));
    await waitFor(() => expect(first.result.current).toHaveLength(2));
    first.unmount(); // like a room hidden behind <Activity>: its subscription is released

    // A change made while nobody reads (another device, a backup restore).
    await db.rows.add({ id: 'c', title: 'سه', tags: [] });

    const back = renderHook(() => useLiveTable('rows', readRows, EMPTY));
    // The first render already has the previous rows (no empty flash)…
    expect(back.result.current).toHaveLength(2);
    // …and the restarted query brings the change.
    await waitFor(() => expect(back.result.current).toHaveLength(3));
  });

  it('throws a failed query to the nearest error boundary', async () => {
    vi.spyOn(console, 'error').mockImplementation(() => {});
    class Boundary extends Component<{ children: ReactNode }, { failed: boolean }> {
      state = { failed: false };
      static getDerivedStateFromError() { return { failed: true }; }
      render() { return this.state.failed ? <p>خواندن داده انجام نشد</p> : this.props.children; }
    }
    function Reader() {
      const rows = useLiveTable<Row[]>('broken', () => Promise.reject(new Error('disk')), EMPTY);
      return <p>{rows.length} ردیف</p>;
    }
    render(<Boundary><Reader /></Boundary>);
    expect(await screen.findByText('خواندن داده انجام نشد')).toBeInTheDocument();
    vi.mocked(console.error).mockRestore();
  });
});

describe('app store', () => {
  it('re-renders a selector reader only when its value changes', () => {
    const store = createStore({ tab: 'dashboard', seconds: 0 });
    const selectTab = (value: { tab: string }) => value.tab;
    let renders = 0;
    const { result } = renderHook(() => {
      renders += 1;
      return useStoreSelector(store, selectTab);
    });
    const baseline = renders;
    act(() => store.set((value) => ({ ...value, seconds: value.seconds + 1 })));
    act(() => store.set((value) => ({ ...value, seconds: value.seconds + 1 })));
    expect(renders).toBe(baseline);
    act(() => store.set((value) => ({ ...value, tab: 'tasks' })));
    expect(result.current).toBe('tasks');
    expect(renders).toBe(baseline + 1);
  });

  it('ignores a write of the same value and lets a listener unsubscribe while notified', () => {
    const store = createStore(1);
    const calls: string[] = [];
    const stopA = store.subscribe(() => { calls.push('a'); stopA(); });
    store.subscribe(() => calls.push('b'));
    store.set(1);
    expect(calls).toEqual([]);
    store.set(2);
    store.set(3);
    expect(calls).toEqual(['a', 'b', 'b']);
    const { result } = renderHook(() => useStore(store));
    expect(result.current).toBe(3);
  });
});
