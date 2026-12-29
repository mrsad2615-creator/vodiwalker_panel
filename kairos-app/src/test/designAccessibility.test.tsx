import { beforeEach, describe, expect, it } from 'vitest';
import { openSettingsCategory } from '@/test/helpers/settings';
import { render, screen, within } from '@testing-library/react';
import { AppProvider } from '@/context/AppContext';
import { db, ensureSettings } from '@/lib/db';
import { SettingsPage } from '@/features/settings/SettingsPage';
import { ShareReportCard } from '@/components/analytics/ShareReportCard';

beforeEach(async () => {
  window.localStorage.clear();
  await db.transaction('rw', db.tables, () => Promise.all(db.tables.map((table) => table.clear())));
  await ensureSettings();
});

describe('accessibility of the measured problem areas', () => {
  it('gives each profile field and notification switch a programmatic name', async () => {
    render(<AppProvider><SettingsPage /></AppProvider>);
    await openSettingsCategory('روز من');
    await openSettingsCategory('روی گوشی');
    expect(await screen.findByLabelText('نام نمایشی در داشبورد')).toBeInTheDocument();
    expect(screen.getByLabelText('هدف تمرکز روزانه (دقیقه)')).toBeInTheDocument();
    expect(screen.getByLabelText('هدف وظایف روزانه')).toBeInTheDocument();
    expect(screen.getByRole('switch', { name: 'یادآوری وظایف و پایان تمرکز' })).toBeInTheDocument();
    expect(screen.getByRole('switch', { name: 'صدای زنگ آرام تمرکز' })).toBeInTheDocument();
    expect(screen.getByRole('switch', { name: 'بازخورد لمسی' })).toBeInTheDocument();
  });
  it('gives weekly report metrics valid definitions and keyboard access to the scrollable text', async () => {
    render(<AppProvider><ShareReportCard tasks={[]} habitLogs={[]} focusSessions={[]} /></AppProvider>);
    const section = await screen.findByRole('region', { name: 'گزارش قابل اشتراک' });
    expect(section.querySelectorAll('dt')).toHaveLength(4);
    expect(section.querySelectorAll('dd')).toHaveLength(4);
    expect(within(section).getByLabelText('متن گزارش این هفته')).toHaveAttribute('tabindex', '0');
  });
});
