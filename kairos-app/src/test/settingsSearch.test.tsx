import { readFileSync } from 'node:fs';
import { join } from 'node:path';
import { fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import { beforeEach, describe, expect, it } from 'vitest';
import { AppProvider } from '@/context/AppContext';
import { SettingsPage } from '@/features/settings/SettingsPage';
import { SETTINGS_GROUP_LABELS, SETTINGS_INDEX, SETTINGS_ROUTE_LABELS, normalizeSearch, searchSettings } from '@/features/settings/settingsIndex';
import { db, ensureSettings } from '@/lib/db';

describe('settings index', () => {
  it('points every entry at a real group or at the room that owns the control', () => {
    const page = readFileSync(join(process.cwd(), 'src/features/settings/SettingsPage.tsx'), 'utf8');
    for (const entry of SETTINGS_INDEX) {
      if (entry.route) {
        expect(SETTINGS_ROUTE_LABELS[entry.route], entry.id).toBeTruthy();
      } else {
        expect(page, entry.id).toContain(`id="${entry.group}"`);
        expect(SETTINGS_GROUP_LABELS[entry.group], entry.id).toBeTruthy();
      }
    }
    expect(new Set(SETTINGS_INDEX.map((entry) => entry.id)).size).toBe(SETTINGS_INDEX.length);
  });

  it('folds Arabic letters, half-spaces and diacritics', () => {
    expect(normalizeSearch('پشتيبان‌گيري')).toBe(normalizeSearch('پشتیبان گیری'));
    expect(normalizeSearch('كاربر')).toBe('کاربر');
    expect(normalizeSearch('  اعلانِ   صبح ')).toBe('اعلان صبح');
  });

  it('ranks label matches above keyword matches and ignores empty queries', () => {
    expect(searchSettings('')).toEqual([]);
    expect(searchSettings('   ')).toEqual([]);
    const colour = searchSettings('رنگ');
    expect(colour[0].group).toBe('settings-appearance');
    expect(colour[0].label).toContain('رنگ');
    expect(searchSettings('backup').some((entry) => entry.group === 'settings-data')).toBe(true);
    expect(searchSettings('پشتيبان').some((entry) => entry.group === 'settings-data')).toBe(true);
    expect(searchSettings('zzzz-no-such-setting')).toEqual([]);
    expect(searchSettings('ا', { limit: 3 }).length).toBeLessThanOrEqual(3);
  });

  it('finds controls that live in their own room, and Android-only ones only on Android', () => {
    expect(searchSettings('پومودورو')[0]).toMatchObject({ id: 'pomodoro', route: 'focus-timers' });
    expect(searchSettings('نوار پایین')[0]).toMatchObject({ id: 'dock', route: 'dock' });
    expect(searchSettings('چیدمان')[0]).toMatchObject({ id: 'home-layout', route: 'home-layout' });
    expect(searchSettings('ویجت')).toEqual([]);
    expect(searchSettings('ویجت', { native: true }).map((entry) => entry.id)).toEqual(expect.arrayContaining(['widget-titles', 'widget-filter']));
    expect(searchSettings('مزاحمت')).toEqual([]);
    expect(searchSettings('مزاحمت', { native: true })[0]).toMatchObject({ id: 'dnd', route: 'focus-dnd' });
  });
});

describe('settings search', () => {
  beforeEach(async () => {
    localStorage.clear();
    await db.transaction('rw', db.tables, () => Promise.all(db.tables.map((table) => table.clear())));
    await ensureSettings();
  });

  it('finds a setting, opens its category with focus and an arrival glow, lands on the row, then clears itself', async () => {
    render(<AppProvider><SettingsPage /></AppProvider>);
    const box = await screen.findByRole('searchbox', { name: 'جست‌وجوی تنظیمات' });
    const toggle = screen.getByRole('button', { name: /^داده‌های من/ });
    expect(toggle).toHaveAttribute('aria-expanded', 'false');
    expect(document.getElementById('setting-backup')).toBeNull();

    fireEvent.change(box, { target: { value: 'پشتیبان' } });
    const results = screen.getByRole('list', { name: 'نتیجه‌های جست‌وجوی تنظیمات' });
    fireEvent.click(within(results).getAllByRole('button')[0]);
    const group = document.getElementById('settings-data');
    await waitFor(() => expect(document.activeElement).toBe(group));
    expect(toggle).toHaveAttribute('aria-expanded', 'true');
    expect(group).toHaveAttribute('data-flash', 'true');
    expect(document.getElementById('setting-backup')).toHaveAttribute('data-hit', 'true');
    expect(box).toHaveValue('');
    expect(screen.queryByRole('list', { name: 'نتیجه‌های جست‌وجوی تنظیمات' })).toBeNull();
  });

  it('opens the best match with Enter, clears with Escape and says when nothing matches', async () => {
    render(<AppProvider><SettingsPage /></AppProvider>);
    const box = await screen.findByRole('searchbox', { name: 'جست‌وجوی تنظیمات' });
    fireEvent.change(box, { target: { value: 'رنگ' } });
    fireEvent.keyDown(box, { key: 'Enter' });
    await waitFor(() => expect(document.activeElement).toBe(document.getElementById('settings-appearance')));
    expect(screen.getByRole('button', { name: /^ظاهر/ })).toHaveAttribute('aria-expanded', 'true');

    fireEvent.change(box, { target: { value: 'zzzz' } });
    expect(screen.getByText('تنظیمی با این نام پیدا نشد.')).toBeInTheDocument();
    fireEvent.keyDown(box, { key: 'Escape' });
    expect(box).toHaveValue('');
    expect(screen.queryByText('تنظیمی با این نام پیدا نشد.')).toBeNull();
  });

  it('says where a routed result opens', async () => {
    render(<AppProvider><SettingsPage /></AppProvider>);
    const box = await screen.findByRole('searchbox', { name: 'جست‌وجوی تنظیمات' });
    fireEvent.change(box, { target: { value: 'پومودورو' } });
    const results = screen.getByRole('list', { name: 'نتیجه‌های جست‌وجوی تنظیمات' });
    expect(within(results).getAllByRole('button')[0]).toHaveTextContent(/زمان‌های پومودورو\s*در بخش تمرکز/);
  });
});
