import { readFileSync } from 'node:fs';
import { join } from 'node:path';
import { useState } from 'react';
import { act, fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { completeFirstRun } from '@/test/helpers/firstRun';
import { openSettingsCategory } from '@/test/helpers/settings';
import App from '@/App';
import { AppProvider } from '@/context/AppContext';
import { SettingsPage } from '@/features/settings/SettingsPage';
import { SETTINGS_INDEX, SETTINGS_SECTIONS, settingRowId } from '@/features/settings/settingsIndex';
import { NumberTile, Segmented, Stepper, type SegmentOption } from '@/components/settings/kit';
import { BACKUP_FRESH_DAYS, BACKUP_STALE_DAYS, describeBackupAge } from '@/lib/backupHealth';
import { restorableSettings } from '@/lib/backupSettings';
import { clearAllUserData, createTask, db, ensureSettings, updateSettings } from '@/lib/db';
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
   The room (R19): four purpose categories, a troubleshooting fold, one about line
   --------------------------------------------------------------------------- */
const CATEGORY_TITLES = ['روز من', 'روی گوشی', 'ظاهر', 'داده‌های من', 'عیب‌یابی'];

async function makeTask(title: string) {
  return createTask({
    title, description: '', dueDate: null, dueTime: null, priority: 'medium', quadrant: 'q2',
    category: 'work', tags: [], status: 'todo', subtasks: [], recurrence: 'none',
    reminderEnabled: false, reminderOffsetMin: 0,
  });
}

describe('settings room', () => {
  beforeEach(async () => {
    window.localStorage.clear();
    await db.transaction('rw', db.tables, () => Promise.all(db.tables.map((table) => table.clear())));
    await ensureSettings();
  });
  afterEach(() => vi.unstubAllGlobals());

  it('opens as one short page: every category closed, in reading order, each saying what it holds', async () => {
    render(<AppProvider><SettingsPage /></AppProvider>);
    await screen.findByRole('searchbox', { name: 'جست‌وجوی تنظیمات' });
    const toggles = CATEGORY_TITLES.map((title) => screen.getByRole('button', { name: new RegExp(`^${title}(\\s|$)`) }));
    expect(toggles.map((toggle) => toggle.closest('section')?.id)).toEqual(SETTINGS_SECTIONS.filter((section) => section.id !== 'settings-about').map((section) => section.id));
    for (const toggle of toggles) {
      expect(toggle).toHaveAttribute('aria-expanded', 'false');
      expect(document.getElementById(toggle.getAttribute('aria-controls') ?? '')).toHaveAttribute('hidden');
    }
    // Closed means closed: no control is mounted, only the about line.
    expect([...document.querySelectorAll('[data-setting-row]')].map((row) => row.getAttribute('data-setting-row'))).toEqual(['about']);
    // The button's name is its visible text: the title first, then the summary (WCAG 2.5.3).
    await waitFor(() => expect(toggles[0]).toHaveAccessibleName('روز من کاربر کایروس، ۱۲۰ دقیقه تمرکز، ۶ کار'));
    expect(toggles[1]).toHaveAccessibleName('روی گوشی یادآوری روشن، صدا روشن، لرزش روشن');
    expect(toggles[2]).toHaveAccessibleName(/^ظاهر بنفش کایروس، .+، موشن .+$/);
    await waitFor(() => expect(toggles[3]).toHaveAccessibleName('داده‌های من ۰ رکورد، آخرین پشتیبان: هنوز گرفته نشده'));
    // A «·» beside a Persian digit reads as one more ۰ in Estedad («۱۲۰ ·» looks like ۱۲۰۰), so summaries use «،».
    for (const toggle of toggles) expect(toggle.textContent ?? '').not.toMatch(/[۰-۹]\s*·|·\s*[۰-۹]/);
    expect(screen.getByRole('region', { name: 'روز من' })).toBe(document.getElementById('settings-day'));
    // The removed decoration stays removed.
    expect(document.querySelector('.room-scene, .kz-index, .kz-preview, .flagship-hero__stats')).toBeNull();
  });

  it('lands every row entry on a real row inside its own category once it is open', async () => {
    render(<AppProvider><SettingsPage /></AppProvider>);
    await screen.findByRole('searchbox', { name: 'جست‌وجوی تنظیمات' });
    for (const title of CATEGORY_TITLES) fireEvent.click(screen.getByRole('button', { name: new RegExp(`^${title}(\\s|$)`) }));
    await screen.findByRole('button', { name: 'پاک‌سازی داده‌های ثبت‌شده' });
    for (const entry of SETTINGS_INDEX) {
      if (entry.route || entry.nativeOnly) continue; // routed: settingsSearch + settingsRoutes; Android-only: settingsNative
      const row = document.getElementById(settingRowId(entry.id));
      expect(row, entry.id).not.toBeNull();
      expect(row!.closest(`#${entry.group}`), entry.id).not.toBeNull();
    }
  });

  it('closes again and keeps the summary current after an edit', async () => {
    render(<AppProvider><SettingsPage /></AppProvider>);
    const day = await openSettingsCategory('روز من');
    const toggle = screen.getByRole('button', { name: /^روز من/ });
    expect(toggle).toHaveAttribute('aria-expanded', 'true');
    fireEvent.click(within(day).getByRole('button', { name: 'افزایش هدف وظایف روزانه' }));
    await waitFor(async () => expect((await db.settings.get('default'))?.dailyTaskGoal).toBe(7), { timeout: 3000 });
    await waitFor(() => expect(toggle).toHaveAccessibleName(/، ۷ کار$/));
    fireEvent.click(toggle);
    expect(toggle).toHaveAttribute('aria-expanded', 'false');
    expect(within(screen.getByRole('region', { name: 'روز من' })).queryByRole('textbox')).toBeNull();
  });

  it('raises a category only when something needs the user', async () => {
    vi.stubGlobal('Notification', { permission: 'granted', requestPermission: vi.fn() });
    const { unmount } = render(<AppProvider><SettingsPage /></AppProvider>);
    await screen.findByRole('searchbox', { name: 'جست‌وجوی تنظیمات' });
    // Nothing to lose yet and reminders allowed: no pill anywhere.
    await waitFor(() => expect(screen.getByRole('button', { name: /^داده‌های من/ })).toHaveAccessibleName(/^داده‌های من ۰ رکورد/));
    expect(screen.getByRole('button', { name: /^روی گوشی/ })).toHaveAccessibleName(/^روی گوشی یادآوری روشن/);
    expect(document.querySelector('.kz-cat__attention')).toBeNull();

    // Data that was never backed up, and reminders the system blocks.
    await makeTask('کار بدون پشتیبان');
    await waitFor(() => expect(screen.getByRole('button', { name: /^داده‌های من/ })).toHaveAccessibleName(/^داده‌های من بدون پشتیبان ۱ رکورد/), { timeout: 5000 });
    unmount();
    vi.stubGlobal('Notification', { permission: 'denied', requestPermission: vi.fn() });
    render(<AppProvider><SettingsPage /></AppProvider>);
    await waitFor(() => expect(screen.getByRole('button', { name: /^روی گوشی/ })).toHaveAccessibleName(/^روی گوشی اعلان مسدود است یادآوری روشن/));

    // A fresh backup clears the data pill.
    await updateSettings({ lastBackupAt: new Date().toISOString() });
    await waitFor(() => expect(screen.getByRole('button', { name: /^داده‌های من/ })).toHaveAccessibleName(/^داده‌های من ۱ رکورد، آخرین پشتیبان: امروز$/));
    // …while the blocked reminders keep theirs.
    expect(document.querySelector('#settings-data .kz-cat__attention')).toBeNull();
    expect(document.querySelector('#settings-device .kz-cat__attention')).toHaveTextContent('اعلان مسدود است');
  });

  it('keeps the troubleshooting tools together in their own fold', async () => {
    render(<AppProvider><SettingsPage /></AppProvider>);
    const fold = await openSettingsCategory('عیب‌یابی');
    expect(within(fold).getByRole('button', { name: 'ارسال اعلان آزمایشی' })).toBeInTheDocument();
    expect(within(fold).getByRole('button', { name: 'افزودن داده‌های نمونه' })).toBeInTheDocument();
    for (const id of ['test-notification', 'storage', 'sample', 'diagnostics']) {
      expect(fold.querySelector(`#${settingRowId(id)}`), id).not.toBeNull();
    }
    // Moved out of «داده‌های من»: the backup card no longer carries them.
    const data = await openSettingsCategory('داده‌های من');
    expect(data.querySelector('#setting-storage, #setting-sample')).toBeNull();
  });
});

/* ---------------------------------------------------------------------------
   Controls that live in their own room (R19)
   --------------------------------------------------------------------------- */
describe('controls that moved to their room', () => {
  beforeEach(async () => {
    window.localStorage.clear();
    await db.activeRun.clear();
    await clearAllUserData();
  });

  it('has a landing point for every routed search entry', () => {
    const read = (path: string) => readFileSync(join(process.cwd(), 'src', path), 'utf8');
    const focus = read('features/focus/FocusPage.tsx');
    const home = read('features/dashboard/DashboardPage.tsx');
    const shell = read('components/layout/AppShell.tsx');
    const reminders = read('features/reminders/RemindersPage.tsx');
    const landings: Record<string, () => void> = {
      'focus-timers': () => { expect(focus).toContain('id="focus-config"'); expect(focus).toContain('id="focus-config-toggle"'); },
      'focus-auto-advance': () => expect(focus).toContain('id="focus-auto-advance"'),
      'focus-dnd': () => expect(focus).toContain('id="focus-dnd"'),
      'home-layout': () => expect(home).toContain('id="home-layout-switch"'),
      dock: () => expect(shell).toContain('id="shell-shortcut-editor"'),
      'reminder-voice': () => { expect(reminders).toContain('id="rm-voice"'); expect(reminders).toContain("revealLinkedControl('rm-voice')"); },
    };
    for (const entry of SETTINGS_INDEX) {
      if (!entry.route) continue;
      expect(landings[entry.route], entry.id).toBeDefined();
      landings[entry.route]();
      expect([focus, home, shell, reminders].some((text) => text.includes(`'${entry.route}'`)), entry.route).toBe(true);
    }
  });

  it('routes «پومودورو», «نوار پایین» and «چیدمان خانه» to the control itself', async () => {
    render(<App />);
    fireEvent.click(screen.getByRole('status', { name: /kairos/i }));
    await completeFirstRun();
    await screen.findByTestId('home-ready', {}, { timeout: 20000 });
    const search = async (query: string) => {
      fireEvent.click(within(screen.getByRole('navigation', { name: 'ناوبری اصلی' })).getByRole('button', { name: 'بیشتر' }));
      fireEvent.click(await screen.findByRole('button', { name: /^بخش تنظیمات$/ }));
      const box = await screen.findByRole('searchbox', { name: 'جست‌وجوی تنظیمات' }, { timeout: 20000 });
      fireEvent.change(box, { target: { value: query } });
      fireEvent.keyDown(box, { key: 'Enter' });
    };

    // The focus room opens with the timer lengths showing, including the cycles that were Settings-only before.
    await search('پومودورو');
    const cycles = await screen.findByRole('textbox', { name: 'دور تا استراحت بلند' }, { timeout: 20000 });
    expect(screen.getByRole('button', { name: 'تنظیم زمان‌های تمرکز' })).toHaveAttribute('aria-pressed', 'true');
    await waitFor(() => expect(document.getElementById('focus-config')).toHaveAttribute('data-link-hit', 'true'));
    fireEvent.focus(cycles);
    fireEvent.change(cycles, { target: { value: '6' } });
    fireEvent.blur(cycles);
    await waitFor(async () => expect((await db.settings.get('default'))?.pomodoroCyclesBeforeLong).toBe(6));

    // The dock: the «همهٔ بخش‌ها» sheet opens straight into the shortcut editor.
    await search('نوار پایین');
    const dialog = await screen.findByRole('dialog', {}, { timeout: 20000 });
    expect(within(dialog).getByLabelText('میان‌بر 1')).toBeInTheDocument();
    expect(within(dialog).getByRole('button', { name: 'شخصی‌سازی' })).toHaveAttribute('aria-expanded', 'true');
    fireEvent.click(within(dialog).getByRole('button', { name: 'انصراف' }));
    fireEvent.keyDown(document, { key: 'Escape' });
    await waitFor(() => expect(screen.queryByRole('dialog')).toBeNull());

    // The home layout: home opens with its layout switch marked.
    await search('چیدمان خانه');
    await waitFor(() => expect(document.getElementById('home-layout-switch')).toHaveAttribute('data-link-hit', 'true'), { timeout: 20000 });
    expect(screen.getByRole('group', { name: 'چیدمان خانه' })).toBeInTheDocument();
  }, 90000);

  it('never offers to change the timer lengths of a session in progress', async () => {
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
    const box = await screen.findByRole('searchbox', { name: 'جست‌وجوی تنظیمات' }, { timeout: 20000 });
    fireEvent.change(box, { target: { value: 'پومودورو' } });
    fireEvent.keyDown(box, { key: 'Enter' });
    await screen.findByText(/برای تغییر زمان‌ها ابتدا جلسه را ثبت/, {}, { timeout: 20000 });
    expect(document.getElementById('focus-config')).toBeNull();
    await waitFor(() => expect(document.getElementById('focus-config-toggle')).toHaveAttribute('data-link-hit', 'true'));
  }, 60000);
});
