import { fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import { beforeEach, describe, expect, it } from 'vitest';
import { AppProvider } from '@/context/AppContext';
import { CalendarPage } from '@/features/calendar/CalendarPage';
import { db } from '@/lib/db';

const calendar = [
  'BEGIN:VCALENDAR',
  'BEGIN:VEVENT', 'DTSTART:20990101T090000', 'SUMMARY:جلسهٔ امن', 'END:VEVENT',
  'BEGIN:VEVENT', 'DTSTART;TZID=Asia/Tehran:20990101T100000', 'SUMMARY:نباید وارد شود', 'END:VEVENT',
  'BEGIN:VEVENT', 'DTSTART:20990101T110000', 'RRULE:FREQ=DAILY', 'SUMMARY:تکراری', 'END:VEVENT',
  'END:VCALENDAR',
].join('\r\n');

beforeEach(async () => {
  localStorage.clear();
  await db.transaction('rw', db.tables, () => Promise.all(db.tables.map((table) => table.clear())));
});

describe('calendar import safety', () => {
  it('previews unsupported events and writes nothing when cancelled', async () => {
    render(<AppProvider><CalendarPage /></AppProvider>);
    fireEvent.change(screen.getByLabelText('انتخاب فایل تقویم'), { target: { files: [new File([calendar], 'calendar.ics', { type: 'text/calendar' })] } });
    const preview = await screen.findByRole('region', { name: 'پیش‌نمایش ورود تقویم' });
    expect(within(preview).getByRole('alert')).toHaveTextContent('2 رویداد');
    expect(within(preview).getByText(/جلسهٔ امن/)).toBeInTheDocument();
    expect(await db.tasks.count()).toBe(0);
    fireEvent.click(within(preview).getByRole('button', { name: 'انصراف' }));
    expect(screen.queryByRole('region', { name: 'پیش‌نمایش ورود تقویم' })).not.toBeInTheDocument();
    expect(await db.tasks.count()).toBe(0);
  });

  it('imports supported events only after confirmation', async () => {
    render(<AppProvider><CalendarPage /></AppProvider>);
    fireEvent.change(screen.getByLabelText('انتخاب فایل تقویم'), { target: { files: [new File([calendar], 'calendar.ics', { type: 'text/calendar' })] } });
    const preview = await screen.findByRole('region', { name: 'پیش‌نمایش ورود تقویم' });
    fireEvent.click(within(preview).getByRole('button', { name: 'تأیید و افزودن' }));
    await waitFor(async () => expect(await db.tasks.count()).toBe(1));
    expect((await db.tasks.toArray())[0]).toMatchObject({ title: 'جلسهٔ امن', dueDate: '2099-01-01', dueTime: '09:00' });
  });
});
