import { fireEvent, render, screen, within } from '@testing-library/react';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { AppProvider } from '@/context/AppContext';
import { SettingsPage } from '@/features/settings/SettingsPage';
import { SETTINGS_INDEX, settingRowId } from '@/features/settings/settingsIndex';
import { db, ensureSettings } from '@/lib/db';
import { openSettingsCategory } from '@/test/helpers/settings';

// The Android app: the widget rows exist only there (R19 «روی گوشی»).
vi.mock('@/lib/native', async (importOriginal) => ({
  ...(await importOriginal<typeof import('@/lib/native')>()),
  isNativeAndroid: () => true,
}));

describe('settings on Android', () => {
  beforeEach(async () => {
    localStorage.clear();
    await db.transaction('rw', db.tables, () => Promise.all(db.tables.map((table) => table.clear())));
    await ensureSettings();
  });

  it('shows the widget rows under «روی گوشی» and every Android-only row entry lands on its row', async () => {
    render(<AppProvider><SettingsPage /></AppProvider>);
    const device = await openSettingsCategory('روی گوشی');
    expect(within(device).getByRole('switch', { name: 'نمایش عنوان وظایف روی صفحهٔ اصلی' })).toBeInTheDocument();
    expect(within(device).getByRole('radiogroup', { name: 'فهرست ویجت وظایف' })).toBeInTheDocument();
    for (const entry of SETTINGS_INDEX) {
      if (!entry.nativeOnly || entry.route) continue;
      const row = document.getElementById(settingRowId(entry.id));
      expect(row, entry.id).not.toBeNull();
      expect(row!.closest(`#${entry.group}`), entry.id).not.toBeNull();
    }
  });

  it('finds the widget rows from the search box', async () => {
    render(<AppProvider><SettingsPage /></AppProvider>);
    const box = await screen.findByRole('searchbox', { name: 'جست‌وجوی تنظیمات' });
    fireEvent.change(box, { target: { value: 'ویجت' } });
    const results = within(screen.getByRole('list', { name: 'نتیجه‌های جست‌وجوی تنظیمات' })).getAllByRole('button');
    expect(results.map((result) => result.textContent)).toEqual(expect.arrayContaining([
      expect.stringContaining('عنوان کارها روی ویجت'),
      expect.stringContaining('فهرست ویجت وظایف'),
    ]));
  });
});
