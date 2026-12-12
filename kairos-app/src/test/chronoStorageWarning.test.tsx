import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import { afterEach, beforeEach, expect, it, vi } from 'vitest';
import { AppProvider, useApp } from '@/context/AppContext';
import { db } from '@/lib/db';
import { loadActiveRun } from '@/lib/chrono/persistence';

function Harness() {
  const { ready, startOrResumeFocus, toasts } = useApp();
  return <div><div>{ready ? 'ready' : 'loading'}</div><button onClick={startOrResumeFocus}>start</button>
    {toasts.map((toast) => <div key={toast.id}>{toast.title}</div>)}
  </div>;
}
beforeEach(async () => {
  await db.transaction('rw', db.tables, () => Promise.all(db.tables.map((table) => table.clear())));
});
afterEach(() => vi.restoreAllMocks());

it('warns when a running timer cannot write a recovery checkpoint', async () => {
  render(<AppProvider><Harness /></AppProvider>);
  await screen.findByText('ready');
  await loadActiveRun();
  const put = vi.spyOn(db.activeRun, 'put').mockRejectedValue(new Error('disk full'));
  fireEvent.click(screen.getByText('start'));
  expect(await screen.findByText('ذخیرهٔ وضعیت تمرکز ناموفق بود')).toBeInTheDocument();
  await waitFor(() => expect(put).toHaveBeenCalled());
});
