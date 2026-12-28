import { completeFirstRun } from '@/test/helpers/firstRun';
import { openSettingsCategory } from '@/test/helpers/settings';
import { useState } from 'react';
import { afterAll, beforeAll, beforeEach, describe, expect, it } from 'vitest';
import { configure, fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import App from '@/App';
import { NumericInput } from '@/components/ui/NumericInput';
import { db } from '@/lib/db';
import { visibleRoom } from '@/test/helpers/rooms';

describe('KAIROS Full Application End-to-End Flow', () => {
  // One long flow through every room: each step waits on live queries, so on a
  // loaded CI runner the 1 s default is too tight. The assertions are unchanged.
  beforeAll(() => configure({ asyncUtilTimeout: 5000 }));
  afterAll(() => configure({ asyncUtilTimeout: 1000 }));

  beforeEach(async () => {
    window.localStorage.clear();
    await db.transaction(
      'rw',
      [db.tasks, db.habits, db.habitLogs, db.focusSessions, db.goals, db.settings],
      async () => {
        await Promise.all([
          db.tasks.clear(),
          db.habits.clear(),
          db.habitLogs.clear(),
          db.focusSessions.clear(),
          db.goals.clear(),
          db.settings.clear(),
        ]);
      }
    );
  });

  /** Secondary sections live in the "بیشتر" sheet now. */
  const openSecondary = async (name: RegExp) => {
    fireEvent.click(screen.getByRole('button', { name: 'بیشتر' }));
    fireEvent.click(await screen.findByRole('button', { name }));
  };

  it('runs optimized mrsad splash, pro vertical/horizontal habits, and cinematic focus sanctuary cleanly', async () => {
    render(<App />);

    // Minimal launch screen renders immediately and is skippable
    const splash = screen.getByRole('status', { name: /kairos/i });
    expect(splash).toBeInTheDocument();
    // The wordmark is animated letter by letter, so match the accessible name
    // and the live progress element instead of one text node.
    expect(splash).toHaveAttribute('aria-label', expect.stringContaining('KAIROS'));
    expect(screen.getByRole('progressbar', { name: /آماده‌سازی KAIROS/i })).toBeInTheDocument();

    // Tapping during database startup must not skip readiness into a blank shell.
    fireEvent.click(splash);
    expect(screen.getByRole('status', { name: /kairos/i })).toBeInTheDocument();
    await completeFirstRun();
    await waitFor(() => {
      expect(screen.getByText('پیشرفت امروز')).toBeInTheDocument();
    });

    // Default board mode is cinematic: the command center first (R32 — today's
    // numbers live once, in the orbit's legend), then cards driven by real rows.
    expect(screen.getByRole('search', { name: 'ثبت سریع' })).toBeInTheDocument();
    expect(screen.getByText('خط زمان امروز')).toBeInTheDocument();
    expect(screen.getByText('تمرکز امروز')).toBeInTheDocument();
    expect(screen.getByText('روند دو هفته')).toBeInTheDocument();

    // The detailed board is the same data with the full ledgers.
    fireEvent.click(screen.getByRole('button', { name: 'جزئی' }));
    await waitFor(() => {
      expect(screen.getByRole('button', { name: 'جزئی' })).toHaveAttribute('aria-pressed', 'true');
      expect(screen.getByText('کارهای مهم امروز')).toBeInTheDocument();
    });
    // Re-queried inside waitFor: the ledgers re-render as their live queries
    // settle, and a node found a moment earlier can already be replaced.
    await waitFor(() => {
      expect(screen.getByText('عادت‌های امروز')).toBeInTheDocument();
      expect(screen.getByText('اهداف فعال')).toBeInTheDocument();
    });

    // Back to the default board for the rest of the run.
    fireEvent.click(screen.getByRole('button', { name: 'سینمایی' }));

    // Navigate to Tasks -> Kanban -> Eisenhower -> create a real task & test typing/deleting
    fireEvent.click(screen.getByRole('button', { name: 'وظایف' }));
    await waitFor(() => {
      expect(screen.getByText('مدیریت وظایف')).toBeInTheDocument();
    });

    fireEvent.click(screen.getByRole('button', { name: 'کانبان' }));
    expect(screen.getByText('In Progress')).toBeInTheDocument();

    fireEvent.click(screen.getByRole('button', { name: 'آیزنهاور' }));
    expect(screen.getByText('مهم و فوری')).toBeInTheDocument();

    fireEvent.click(screen.getByRole('button', { name: 'لیست' }));
    fireEvent.click(screen.getByRole('button', { name: 'وظیفه جدید' }));

    const titleInput = (await screen.findByPlaceholderText(
      'چه کاری باید انجام شود؟'
    )) as HTMLInputElement;
    fireEvent.change(titleInput, { target: { value: 'متن اشتباه' } });
    expect(titleInput.value).toBe('متن اشتباه');
    fireEvent.change(titleInput, { target: { value: '' } });
    expect(titleInput.value).toBe('');
    fireEvent.change(titleInput, { target: { value: 'انتشار نسخه نهایی کایروس' } });
    fireEvent.click(screen.getByRole('button', { name: 'ثبت وظیفه' }));

    await waitFor(() => {
      // The list row, not only the priority field's pick (R21), shows the new task.
      expect(screen.getAllByText('انتشار نسخه نهایی کایروس').some((node) => !node.closest('.pf-field'))).toBe(true);
    });

    // Navigate to Pro Habits -> test Vertical/Horizontal Heatmap & Compact/Grid views
    fireEvent.click(screen.getByRole('button', { name: 'عادت‌ها' }));
    await waitFor(() => {
      expect(screen.getByText('مدیریت حرفه‌ای عادت‌ها')).toBeInTheDocument();
    }, { timeout: 10000 });
    expect(screen.getByText('تقویم حرارتی سالانه')).toBeInTheDocument();
    expect(screen.getByTestId('habit-day-status')).toBeInTheDocument();
    expect(screen.getByRole('img', { name: /0 از 0 عادت کامل شده/ })).toBeInTheDocument();
    expect(within(visibleRoom()).getByText('انجام‌شده')).toBeInTheDocument();

    // The touch-friendly portrait view is the upgraded default; panorama remains available.
    expect(screen.getByRole('button', { name: 'نمای عمودی تقویم' })).toHaveAttribute('aria-pressed', 'true');
    expect(screen.getByText('نمای عمودی (خوانا و لمسی)')).toBeInTheDocument();

    // Switch heatmap between Vertical & Horizontal orientations.
    fireEvent.click(screen.getByRole('button', { name: 'نمای افقی تقویم' }));
    expect(screen.getByText('نمای افقی سالانه (365 روز)')).toBeInTheDocument();
    fireEvent.click(screen.getByRole('button', { name: 'نمای عمودی تقویم' }));
    expect(screen.getByText('نمای عمودی (خوانا و لمسی)')).toBeInTheDocument();

    // Switch pro habit card layouts
    fireEvent.click(screen.getByRole('button', { name: 'نمای فشرده' }));
    fireEvent.click(screen.getByRole('button', { name: 'نمای کارتی' }));
    fireEvent.click(screen.getByRole('button', { name: 'نمای عمودی حرفه‌ای' }));

    // Navigate to Calendar (Jalali Shamsi) through the More sheet
    await openSecondary(/^بخش تقویم$/);
    expect(await screen.findByText('تقویم و برنامه‌ریزی')).toBeInTheDocument();

    // Navigate to Focus Mode -> test Cinematic Timer & Full-Screen Cinema Mode
    await openSecondary(/^بخش تمرکز$/);
    await waitFor(() => {
      expect(screen.getByText('محیط تمرکز')).toBeInTheDocument();
    });
    expect(screen.getByText('فضای صوتی تمرکز (آفلاین)')).toBeInTheDocument();

    fireEvent.click(screen.getByRole('button', { name: 'ورود به حالت سینمایی تمام‌صفحه' }));
    expect(screen.getByText('KAIROS CINEMA')).toBeInTheDocument();
    fireEvent.click(screen.getByRole('button', { name: 'خروج از نمای سینمایی' }));
    expect(screen.queryByText('KAIROS CINEMA')).not.toBeInTheDocument();

    // Navigate to Analytics (Monthly Review + Annual Review)
    await openSecondary(/^بخش تحلیل عملکرد$/);
    await waitFor(() => {
      expect(screen.getByText('تحلیل هوشمند داده‌های واقعی')).toBeInTheDocument();
    });
    fireEvent.click(screen.getByRole('button', { name: 'مرور سالانه' }));
    await waitFor(() => {
      expect(screen.getByText('گزارش سالانه شمسی')).toBeInTheDocument();
    });

    // Navigate to Settings
    await openSecondary(/^بخش تنظیمات$/);
    await openSettingsCategory('داده‌های من');

    // Appearance Studio is wired into the real settings page and recolours the
    // product through tokens (no layout change, no second palette).
    await openSettingsCategory('ظاهر');
    expect(screen.getByRole('heading', { name: /^ظاهر/ })).toBeInTheDocument();
    fireEvent.click(screen.getByRole('button', { name: 'فیروزه‌ای' }));
    await waitFor(() => {
      expect(document.documentElement.style.getPropertyValue('--accent')).toBe('#0FB5A6');
    });
    fireEvent.click(screen.getByRole('button', { name: 'بنفش کایروس' }));
    await waitFor(() => {
      expect(document.documentElement.style.getPropertyValue('--accent')).toBe('#6D4AFF');
    });
  // The longest flow in the suite: every room, start to finish. The limit only
  // guards against a hang. The flow takes about 45 s on a 2-core machine, the same
  // at fb35ee71 and now (45.1 s and 44.5 s). Under a full parallel run on a CI
  // runner it went over 60 s in 2 of 3 runs at c039442f.
  }, 120_000);

  it('NumericInput allows full backspace clearing and converts Persian digits cleanly', () => {
    let latest = 25;
    function Harness() {
      const [val, setVal] = useState(25);
      return (
        <NumericInput
          ariaLabel="focus-min"
          value={val}
          min={1}
          max={180}
          fallback={25}
          onChange={(v) => {
            latest = v;
            setVal(v);
          }}
        />
      );
    }
    render(<Harness />);
    const input = screen.getByLabelText('focus-min') as HTMLInputElement;
    fireEvent.focus(input);
    fireEvent.change(input, { target: { value: '' } });
    expect(input.value).toBe('');
    fireEvent.change(input, { target: { value: '۴۵' } });
    expect(input.value).toBe('45');
    expect(latest).toBe(45);
    fireEvent.blur(input);
    expect(input.value).toBe('45');
  });
});
