import { readFileSync } from 'node:fs';
import { join } from 'node:path';
import { useState } from 'react';
import { act, fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { completeFirstRun } from '@/test/helpers/firstRun';
import App from '@/App';
import { AppProvider } from '@/context/AppContext';
import { SettingsPage } from '@/features/settings/SettingsPage';
import { SETTINGS_INDEX, SETTINGS_SECTIONS, settingRowId } from '@/features/settings/settingsIndex';
import { NumberTile, Segmented, Stepper, type SegmentOption } from '@/components/settings/kit';
import { BACKUP_FRESH_DAYS, BACKUP_STALE_DAYS, describeBackupAge } from '@/lib/backupHealth';
import { restorableSettings } from '@/lib/backupSettings';
import { clearAllUserData, db, ensureSettings } from '@/lib/db';
import { HOME_MODE_KEY, isHomeMode, readStoredMode, storeMode } from '@/lib/homeMode';
import { ACCENT_PRESETS, MOTION_LABELS, SURFACE_TOKENS, contrastRatio, deriveAccent, normalizeHex, worstSurfaceContrast } from '@/lib/theme';

afterEach(() => vi.restoreAllMocks());

/* ---------------------------------------------------------------------------
   Backup freshness
   --------------------------------------------------------------------------- */
describe('backup freshness', () => {
  const now = new Date(2026, 11, 18, 0, 10); // 18 Dec 2026, 00:10 local time

  it('says «never» honestly and raises it only when there is data to lose', () => {
    expect(describeBackupAge(undefined, true, now)).toMatchObject({ days: null, label: 'هنوز گرفته نشده', tone: 'danger' });
    expect(describeBackupAge(null, false, now)).toMatchObject({ days: null, tone: 'neutral' });
    expect(describeBackupAge('not a date', true, now)).toMatchObject({ days: null, tone: 'danger' });
  });

  it('counts calendar days in local time, never negative', () => {
    // 23:50 the evening before is «yesterday» twenty minutes later, not «today».
    expect(describeBackupAge(new Date(2026, 11, 17, 23, 50).toISOString(), true, now)).toMatchObject({ days: 1, label: 'دیروز', tone: 'ok' });
    expect(describeBackupAge(new Date(2026, 11, 18, 0, 1).toISOString(), true, now)).toMatchObject({ days: 0, label: 'امروز' });
    // A clock moved back must not produce «-2 days ago».
    expect(describeBackupAge(new Date(2026, 11, 20, 9, 0).toISOString(), true, now)).toMatchObject({ days: 0, label: 'امروز' });
  });

  it('turns from fresh to a nudge to a risk at one week and one month', () => {
    const daysAgo = (days: number) => new Date(2026, 11, 18 - days, 12, 0).toISOString();
    expect(describeBackupAge(daysAgo(BACKUP_FRESH_DAYS), true, now).tone).toBe('ok');
    expect(describeBackupAge(daysAgo(BACKUP_FRESH_DAYS + 1), true, now).tone).toBe('warn');
    expect(describeBackupAge(daysAgo(BACKUP_STALE_DAYS), true, now).tone).toBe('warn');
    const old = describeBackupAge(daysAgo(BACKUP_STALE_DAYS + 1), true, now);
    expect(old.tone).toBe('danger');
    expect(old.label).toBe(`${(BACKUP_STALE_DAYS + 1).toLocaleString('fa-IR')} روز پیش`);
  });

  it('keeps the last-backup date on the device: a backup file cannot overwrite it', () => {
    const restored = restorableSettings({ displayName: 'نام', homeMode: 'compact', lastBackupAt: '2020-01-01T00:00:00.000Z' });
    expect(restored).toEqual({ displayName: 'نام', homeMode: 'compact' });
    expect(restored).not.toHaveProperty('lastBackupAt');
  });
});

/* ---------------------------------------------------------------------------
   Home layout preference
   --------------------------------------------------------------------------- */
describe('home layout preference', () => {
  beforeEach(() => window.localStorage.clear());

  it('prefers a valid local copy, then the settings row, then «cinematic»', () => {
    expect(readStoredMode(undefined)).toBe('cinematic');
    expect(readStoredMode('detailed')).toBe('detailed');
    storeMode('compact');
    expect(window.localStorage.getItem(HOME_MODE_KEY)).toBe('compact');
    expect(readStoredMode('detailed')).toBe('compact');
    window.localStorage.setItem(HOME_MODE_KEY, 'giant');
    expect(readStoredMode('detailed')).toBe('detailed');
    expect(isHomeMode('giant')).toBe(false);
  });

  it('survives blocked storage', () => {
    vi.spyOn(Storage.prototype, 'getItem').mockImplementation(() => { throw new Error('blocked'); });
    vi.spyOn(Storage.prototype, 'setItem').mockImplementation(() => { throw new Error('blocked'); });
    expect(() => storeMode('compact')).not.toThrow();
    expect(readStoredMode('detailed')).toBe('detailed');
  });
});

/* ---------------------------------------------------------------------------
   Colour readout
   --------------------------------------------------------------------------- */
describe('appearance contrast readout', () => {
  it('measures against the real surface colours of design-system.css', () => {
    const css = readFileSync(join(process.cwd(), 'src/styles/design-system.css'), 'utf8');
    const root = css.slice(css.indexOf(':root'), css.indexOf('}', css.indexOf(':root')));
    for (const [token, hex] of Object.entries(SURFACE_TOKENS)) {
      const match = root.match(new RegExp(`--${token}:\\s*(#[0-9a-fA-F]{6})`));
      expect(match, `--${token} in :root`).not.toBeNull();
      expect(match![1].toLowerCase()).toBe(hex.toLowerCase());
    }
  });

  it('never measures a CSS variable string (that silently fell back to the default accent)', () => {
    expect(normalizeHex('var(--bg)')).toBeNull();
    expect(normalizeHex('#0a0a0c')).toBe('#0A0A0C');
    // White on the darkest surface is far above AA; the old var() readout showed 1.6:1 here.
    expect(contrastRatio('#FFFFFF', SURFACE_TOKENS.bg)).toBeGreaterThan(18);
  });

  it('keeps every preset readable as text on every surface and as a fill under its own text', () => {
    for (const preset of ACCENT_PRESETS) {
      const accent = deriveAccent(preset.hex);
      expect(worstSurfaceContrast(accent.fg), `${preset.id} text`).toBeGreaterThanOrEqual(4.5);
      expect(contrastRatio(accent.on, accent.accent), `${preset.id} on fill`).toBeGreaterThanOrEqual(4.5);
    }
  });

  it('labels the motion levels in Persian', () => {
    for (const { label, hint } of Object.values(MOTION_LABELS)) {
      expect(label).not.toMatch(/[A-Za-z]/);
      expect(hint).not.toMatch(/[A-Za-z]/);
    }
  });
});

/* ---------------------------------------------------------------------------
   Controls
   --------------------------------------------------------------------------- */
type Size = 's' | 'm' | 'l';
const SIZES: SegmentOption<Size>[] = [
  { id: 's', label: 'کوچک' },
  { id: 'm', label: 'متوسط' },
  { id: 'l', label: 'بزرگ' },
];

function SegmentedHarness({ onChange }: { onChange?: (next: Size) => void }) {
  const [value, setValue] = useState<Size>('m');
  return <Segmented label="اندازه" options={SIZES} value={value} onChange={(next) => { setValue(next); onChange?.(next); }} />;
}

describe('segmented choice', () => {
  it('is one radio group with a single tab stop on the chosen option', () => {
    render(<SegmentedHarness />);
    const group = screen.getByRole('radiogroup', { name: 'اندازه' });
    const radios = within(group).getAllByRole('radio');
    expect(radios.map((radio) => radio.getAttribute('aria-checked'))).toEqual(['false', 'true', 'false']);
    expect(radios.map((radio) => radio.tabIndex)).toEqual([-1, 0, -1]);
  });

  it('moves and selects with the arrows, mirrored for right-to-left, and jumps with Home/End', () => {
    const changes: Size[] = [];
    const real = window.getComputedStyle.bind(window);
    // jsdom does not resolve `direction`; report RTL for the group only, keep everything else real.
    vi.spyOn(window, 'getComputedStyle').mockImplementation((element, pseudo) => {
      const style = real(element, pseudo);
      if ((element as HTMLElement).getAttribute?.('role') !== 'radiogroup') return style;
      return new Proxy(style, {
        get(target, key) {
          if (key === 'direction') return 'rtl';
          const value = Reflect.get(target, key, target);
          return typeof value === 'function' ? value.bind(target) : value;
        },
      });
    });
    render(<SegmentedHarness onChange={(next) => changes.push(next)} />);
    const group = screen.getByRole('radiogroup', { name: 'اندازه' });
    fireEvent.keyDown(group, { key: 'ArrowLeft' }); // forward in RTL
    expect(changes.at(-1)).toBe('l');
    expect(screen.getByRole('radio', { name: 'بزرگ' })).toHaveFocus();
    fireEvent.keyDown(group, { key: 'ArrowLeft' }); // wraps
    expect(changes.at(-1)).toBe('s');
    fireEvent.keyDown(group, { key: 'ArrowRight' }); // back in RTL
    expect(changes.at(-1)).toBe('l');
    fireEvent.keyDown(group, { key: 'Home' });
    expect(changes.at(-1)).toBe('s');
    fireEvent.keyDown(group, { key: 'End' });
    expect(changes.at(-1)).toBe('l');
    fireEvent.keyDown(group, { key: 'ArrowUp' });
    expect(changes.at(-1)).toBe('m');
    expect(screen.getByRole('radio', { name: 'متوسط' })).toHaveAttribute('aria-checked', 'true');
    const count = changes.length;
    fireEvent.keyDown(group, { key: 'a' });
    expect(changes).toHaveLength(count);
  });
});

describe('stepper', () => {
  it('snaps to its step from an off-grid value and clamps at the ends', () => {
    const onChange = vi.fn();
    const { rerender } = render(<Stepper label="مدت" value={47} min={5} max={50} step={5} onChange={onChange} />);
    fireEvent.click(screen.getByRole('button', { name: 'افزایش مدت' }));
    expect(onChange).toHaveBeenLastCalledWith(50);
    fireEvent.click(screen.getByRole('button', { name: 'کاهش مدت' }));
    expect(onChange).toHaveBeenLastCalledWith(45);
    rerender(<Stepper label="مدت" value={50} min={5} max={50} step={5} onChange={onChange} />);
    expect(screen.getByRole('button', { name: 'افزایش مدت' })).toBeDisabled();
    rerender(<Stepper label="مدت" value={5} min={5} max={50} step={5} onChange={onChange} />);
    expect(screen.getByRole('button', { name: 'کاهش مدت' })).toBeDisabled();
  });

  it('leaves an out-of-range stored value alone until the user changes it', () => {
    const onChange = vi.fn();
    render(<Stepper label="تعداد" value={20} min={1} max={12} onChange={onChange} unit="بلوک" />);
    expect(onChange).not.toHaveBeenCalled();
    expect(screen.getByRole('button', { name: 'افزایش تعداد' })).toBeDisabled();
    fireEvent.click(screen.getByRole('button', { name: 'کاهش تعداد' }));
    expect(onChange).toHaveBeenLastCalledWith(12);
    expect(screen.getByRole('textbox', { name: 'تعداد' })).toHaveAccessibleDescription('از ۱ تا ۱۲ بلوک');
  });

  it('saves once after a pause, and still saves an edit made just before leaving', () => {
    vi.useFakeTimers();
    try {
      const onCommit = vi.fn();
      const { unmount } = render(<NumberTile title="هدف" label="هدف روزانه" value={10} min={1} max={20} onCommit={onCommit} />);
      const up = screen.getByRole('button', { name: 'افزایش هدف روزانه' });
      fireEvent.click(up);
      fireEvent.click(up);
      expect(screen.getByRole('textbox', { name: 'هدف روزانه' })).toHaveValue('12');
      expect(onCommit).not.toHaveBeenCalled();
      act(() => { vi.advanceTimersByTime(500); });
      expect(onCommit).toHaveBeenCalledTimes(1);
      expect(onCommit).toHaveBeenLastCalledWith(12);
      fireEvent.click(up);
      unmount();
      expect(onCommit).toHaveBeenCalledTimes(2);
      expect(onCommit).toHaveBeenLastCalledWith(13);
    } finally {
      vi.useRealTimers();
    }
  });
});

/* ---------------------------------------------------------------------------
   The room
   --------------------------------------------------------------------------- */
describe('settings room', () => {
  beforeEach(async () => {
    window.localStorage.clear();
    await db.transaction('rw', db.tables, () => Promise.all(db.tables.map((table) => table.clear())));
    await ensureSettings();
  });

  it('lands every search entry on a real row inside its own section', async () => {
    render(<AppProvider><SettingsPage /></AppProvider>);
    await screen.findByRole('searchbox', { name: 'جست‌وجوی تنظیمات' });
    await screen.findByText('ذخیره‌سازی آفلاین و پشتیبان‌گیری');
    for (const entry of SETTINGS_INDEX) {
      const row = document.getElementById(settingRowId(entry.id));
      expect(row, entry.id).not.toBeNull();
      expect(row!.closest('section')?.id, entry.id).toBe(entry.group);
    }
  });

  it('offers one index chip per section, in page order, with the section it reads marked', async () => {
    render(<AppProvider><SettingsPage /></AppProvider>);
    const index = await screen.findByRole('navigation', { name: 'بخش‌های تنظیمات' });
    const chips = within(index).getAllByRole('button');
    expect(chips).toHaveLength(SETTINGS_SECTIONS.length);
    expect(chips.map((chip) => chip.dataset.section)).toEqual(SETTINGS_SECTIONS.map((section) => section.id));
    expect(chips.map((chip) => chip.textContent)).toEqual(SETTINGS_SECTIONS.map((section) => section.label));
    const sections = [...document.querySelectorAll('section.kz-section')].map((section) => section.id);
    expect(sections).toEqual(SETTINGS_SECTIONS.map((section) => section.id));
    expect(chips.filter((chip) => chip.getAttribute('aria-current') === 'true')).toHaveLength(1);
  });
});

describe('focus defaults while a session runs', () => {
  beforeEach(async () => {
    window.localStorage.clear();
    await db.activeRun.clear();
    await clearAllUserData();
  });

  it('locks the timer lengths instead of resetting the running session', async () => {
    render(<App />);
    fireEvent.click(screen.getByRole('status', { name: /kairos/i }));
    await completeFirstRun();
    await screen.findByTestId('home-ready', {}, { timeout: 20000 });
    fireEvent.click(screen.getByRole('button', { name: 'بیشتر' }));
    fireEvent.click(await screen.findByRole('button', { name: 'بخش تمرکز' }));
    const stage = await screen.findByRole('region', { name: 'صحنهٔ تمرکز' });
    fireEvent.click(within(stage).getByRole('button', { name: 'شروع تمرکز' }));
    fireEvent.click(screen.getByRole('button', { name: 'بیشتر' }));
    fireEvent.click(await screen.findByRole('button', { name: /^بخش تنظیمات$/ }));
    const section = await screen.findByRole('region', { name: 'پیش‌فرض‌های تمرکز' }, { timeout: 20000 });
    expect(within(section).getByText(/یک جلسهٔ تمرکز در جریان است/)).toBeInTheDocument();
    expect(within(section).getByRole('textbox', { name: 'مدت تمرکز پومودورو' })).toBeDisabled();
    expect(within(section).getByRole('button', { name: 'افزایش مدت تمرکز پومودورو' })).toBeDisabled();
    expect(within(section).getByRole('button', { name: 'باز کردن صفحهٔ تمرکز' })).toBeEnabled();
  }, 60000);
});

/* ---------------------------------------------------------------------------
   Compact layout (R17 revision «denser»): folds and the on-demand dock picker
   --------------------------------------------------------------------------- */

describe('compact layout', () => {
  beforeEach(async () => {
    window.localStorage.clear();
    await db.transaction('rw', db.tables, () => Promise.all(db.tables.map((table) => table.clear())));
    await ensureSettings();
  });

  it('folds the block and countdown lengths with their values in the summary, and a search hit opens the fold', async () => {
    render(<AppProvider><SettingsPage /></AppProvider>);
    const box = await screen.findByRole('searchbox', { name: 'جست‌وجوی تنظیمات' });
    await screen.findByText('ذخیره‌سازی آفلاین و پشتیبان‌گیری');
    const fold = document.getElementById(settingRowId('focus-modes')) as HTMLDetailsElement;
    expect(fold.tagName).toBe('DETAILS');
    expect(fold.open).toBe(false);
    expect(fold.querySelector('summary')).toHaveTextContent('بلوک: ۴ × ۴۵ دقیقه · شمارش معکوس: ۳۰ دقیقه');

    fireEvent.change(box, { target: { value: 'شمارش معکوس' } });
    const results = screen.getByRole('list', { name: 'نتیجه‌های جست‌وجوی تنظیمات' });
    fireEvent.click(within(results).getByRole('button', { name: /زمان حالت بلوکی و شمارش معکوس/ }));
    expect(fold.open).toBe(true);
    expect(within(fold).getByRole('textbox', { name: 'مدت شمارش معکوس' })).toBeInTheDocument();
  });

  it('opens the room picker only while a dock slot is edited, and hands focus back when done', async () => {
    render(<AppProvider><SettingsPage /></AppProvider>);
    const section = await screen.findByRole('region', { name: 'ناوبری و صفحهٔ خانه' });
    const slot = within(section).getByRole('button', { name: /^جای ۱ نوار پایین/ });
    expect(slot).toHaveAttribute('aria-expanded', 'false');
    expect(within(section).queryByRole('radiogroup', { name: 'بخش جای ۱ نوار پایین' })).toBeNull();

    fireEvent.click(slot);
    expect(slot).toHaveAttribute('aria-expanded', 'true');
    const picker = within(section).getByRole('radiogroup', { name: 'بخش جای ۱ نوار پایین' });
    expect(slot.getAttribute('aria-controls')).toBe(picker.parentElement?.id);
    const current = within(picker).getByRole('radio', { checked: true });
    const other = within(picker).getAllByRole('radio').find((radio) => radio !== current)!;
    fireEvent.click(other);
    await waitFor(() => expect(other).toHaveAttribute('aria-checked', 'true'));
    expect(slot).toHaveAccessibleName(`جای ۱ نوار پایین: ${other.textContent}`);

    fireEvent.click(within(section).getByRole('button', { name: 'تمام' }));
    expect(within(section).queryByRole('radiogroup', { name: 'بخش جای ۱ نوار پایین' })).toBeNull();
    expect(slot).toHaveAttribute('aria-expanded', 'false');
    expect(slot).toHaveFocus();

    const second = within(section).getByRole('button', { name: /^جای ۲ نوار پایین/ });
    fireEvent.click(second);
    const secondPicker = within(section).getByRole('radiogroup', { name: 'بخش جای ۲ نوار پایین' });
    fireEvent.keyDown(within(secondPicker).getByRole('radio', { checked: true }), { key: 'Escape' });
    expect(within(section).queryByRole('radiogroup', { name: 'بخش جای ۲ نوار پایین' })).toBeNull();
    expect(second).toHaveFocus();
  });
});
