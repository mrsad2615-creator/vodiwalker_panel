import { render, screen, waitFor } from '@testing-library/react';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { AppProvider, useApp } from '@/context/AppContext';
import { db, ensureSettings } from '@/lib/db';
import { loadActiveRun } from '@/lib/chrono/persistence';

function ReadyStatus() {
  const { ready } = useApp();
  return <div data-testid="ready">{ready ? 'ready' : 'not-ready'}</div>;
}

beforeEach(async () => {
  await db.transaction('rw', db.tables, () => Promise.all(db.tables.map((table) => table.clear())));
  await ensureSettings();
});
afterEach(() => vi.restoreAllMocks());

describe('safe startup', () => {
  it('distinguishes an unreadable active run from an absent one', async () => {
    vi.spyOn(db.activeRun, 'get').mockRejectedValueOnce(new Error('storage unavailable'));
    await expect(loadActiveRun()).rejects.toThrow('storage unavailable');
  });

  it('does not mark the app ready or delete a recovery row when reading it fails', async () => {
    await db.activeRun.put({ id: 'active', mode: 'free', isRunning: true } as never);
    const get = vi.spyOn(db.activeRun, 'get').mockRejectedValueOnce(new Error('storage unavailable'));
    const remove = vi.spyOn(db.activeRun, 'delete');
    render(<AppProvider><ReadyStatus /></AppProvider>);
    await waitFor(() => expect(get).toHaveBeenCalled());
    expect(screen.getByTestId('ready')).toHaveTextContent('not-ready');
    expect(remove).not.toHaveBeenCalled();
    get.mockRestore();
    expect(await db.activeRun.get('active')).toMatchObject({ id: 'active', mode: 'free' });
  });
});
