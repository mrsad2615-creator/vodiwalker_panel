const FA_DIGITS = '۰۱۲۳۴۵۶۷۸۹';

/** Persian digits for text a person reads (numbers parsed by code stay Latin). */
export function fa(value: string | number): string {
  return String(value).replace(/\d/g, (digit) => FA_DIGITS[Number(digit)]).replace(/\./g, '٫');
}

/** Rounded whole percent in Persian digits, without the sign. */
export function faPercent(ratio: number): string {
  if (!Number.isFinite(ratio)) return fa(0);
  return fa(Math.round(Math.min(1, Math.max(0, ratio)) * 100));
}

/** Two-digit Persian clock time from minutes after midnight. */
export function faClock(minutes: number): string {
  const total = Math.max(0, Math.min(24 * 60 - 1, Math.round(minutes)));
  const h = Math.floor(total / 60);
  const m = total % 60;
  return fa(`${String(h).padStart(2, '0')}:${String(m).padStart(2, '0')}`);
}
