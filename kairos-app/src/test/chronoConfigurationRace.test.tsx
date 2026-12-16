import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import { beforeEach, afterEach, expect, it, vi } from 'vitest';
import { AppProvider, useApp } from '@/context/AppContext';
import * as database from '@/lib/db';

function Harness() {
  const { ready, focus, setChronoConfig, setFocusMode } = useApp();
  return <div>
    <span data-testid="state">{`${ready}:${focus.mode}:${focus.remainingSeconds}`}</span>
    <button onClick={() => setChronoConfig({ blocks: 2, blockMinutes: 2, restMinutes: 1 })}>configure</button>
    <button onClick={() => setFocusMode('interval')}>interval</button>
  </div>;
}

beforeEach(async () => {
  await database.db.transaction('rw', database.db.tables, () => Promise.all(database.db.tables.map((table) => table.clear())));
});
afterEach(() => vi.restoreAllMocks());

it('keeps the latest focus configuration if the user switches mode before settings finish saving', async () => {
  let finishWrite!: () => void;
  const original = database.updateSettings;
  vi.spyOn(database, 'updateSettings').mockImplementation((patch) => {
    if ('intervalBlockMin' in patch) return new Promise((resolve, reject) => {
      finishWrite = () => { void original(patch).then(resolve, reject); };
    });
    return original(patch);
  });
  render(<AppProvider><Harness /></AppProvider>);
  await waitFor(() => expect(screen.getByTestId('state')).toHaveTextContent('true:pomodoro'));
  fireEvent.click(screen.getByText('configure'));
  fireEvent.click(screen.getByText('interval'));
  expect(screen.getByTestId('state')).toHaveTextContent('true:interval:120');
  finishWrite();
  await waitFor(async () => expect((await database.db.settings.get('default'))?.intervalBlockMin).toBe(2));
});
