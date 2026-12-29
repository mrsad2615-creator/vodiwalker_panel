import type { ReactNode } from 'react';
import { toEnDigits } from '@/lib/format';
import { fa } from '@/lib/persianDigits';
import { useNumeralScript } from '@/lib/numeralScript';

interface NumericProps {
  value: string | number;
  variant?: 'display' | 'geo';
  className?: string;
  suffix?: ReactNode;
  prefix?: ReactNode;
}

/**
 * Signature KAIROS numeral renderer:
 * Always renders crisp Western/English 0-9 tabular numerals using
 * Barlow Condensed (display) or Space Grotesk (geo), properly isolated in RTL Persian layouts.
 */
export function Numeric({
  value,
  variant = 'geo',
  className = '',
  suffix,
  prefix,
}: NumericProps) {
  // Home provides Persian digits (lib/numeralScript); the rooms keep the Latin signature.
  const persian = useNumeralScript() === 'persian';
  const formatted = persian ? fa(toEnDigits(value)) : toEnDigits(value);
  return (
    <span
      dir={persian ? 'rtl' : 'ltr'}
      className={`${variant === 'display' ? 'num-display' : 'num-geo'} inline-flex items-baseline ${className}`}
    >
      {prefix}
      <span>{formatted}</span>
      {suffix}
    </span>
  );
}
