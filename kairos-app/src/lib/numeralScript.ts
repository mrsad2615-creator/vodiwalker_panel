import { createContext, useContext } from 'react';
import { formatDurationShort } from './format';
import { fa } from './persianDigits';

/**
 * Which digits a number is drawn with.
 *
 * The rooms keep the Latin signature numerals (Numeric); Home (R32) reads as
 * one Persian page, so it provides 'persian' and every Numeric inside it —
 * cards, overview, journal sheet — switches with it, while a card rendered on
 * its own keeps the default.
 */
export type NumeralScript = 'latin' | 'persian';

export const NumeralScriptContext = createContext<NumeralScript>('latin');

export function useNumeralScript(): NumeralScript {
  return useContext(NumeralScriptContext);
}

/** Digits in the given script (a Latin value is left to its caller's formatting). */
export function digitsFor(script: NumeralScript, value: string | number): string {
  return script === 'persian' ? fa(value) : String(value);
}

export interface DurationParts {
  /** The number as shown («۴۵», «۱:۱۰» or «45m», «1h 10m»). */
  value: string;
  /** Persian unit to read after the value; empty for the Latin compact form. */
  unit: string;
}

/** A duration for display: Persian minutes or hours:minutes, or the Latin compact form. */
export function durationParts(script: NumeralScript, totalMinutes: number): DurationParts {
  const mins = Math.max(0, Math.round(totalMinutes));
  if (script === 'latin') return { value: formatDurationShort(mins), unit: '' };
  if (mins < 60) return { value: fa(mins), unit: 'دقیقه' };
  const hours = Math.floor(mins / 60);
  const rest = mins % 60;
  return { value: rest === 0 ? fa(hours) : `${fa(hours)}:${fa(String(rest).padStart(2, '0'))}`, unit: 'ساعت' };
}
