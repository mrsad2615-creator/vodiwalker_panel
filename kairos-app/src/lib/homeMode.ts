import type { HomeMode } from '@/types/domain';

/**
 * Home board layout preference.
 *
 * The board reads a local copy first so the first paint never waits for the
 * database; the settings row carries it across reinstalls and restores. Every
 * writer (the board chips on Home and the layout control in Settings) must go
 * through `storeMode` + `updateSettings`, or the local copy would win on the
 * next visit and the change would look ignored.
 */
export const HOME_MODE_KEY = 'kairos:home-mode';

export const HOME_MODES: readonly { id: HomeMode; label: string }[] = [
  { id: 'cinematic', label: 'سینمایی' },
  { id: 'compact', label: 'فشرده' },
  { id: 'detailed', label: 'جزئی' },
];

export function isHomeMode(value: unknown): value is HomeMode {
  return value === 'cinematic' || value === 'compact' || value === 'detailed';
}

export function readStoredMode(fromSettings: HomeMode | undefined): HomeMode {
  try {
    const raw = window.localStorage.getItem(HOME_MODE_KEY);
    if (isHomeMode(raw)) return raw;
  } catch {
    // storage blocked: fall through to the settings row
  }
  return fromSettings ?? 'cinematic';
}

export function storeMode(mode: HomeMode): void {
  try {
    window.localStorage.setItem(HOME_MODE_KEY, mode);
  } catch {
    // the DB write still carries it
  }
}
