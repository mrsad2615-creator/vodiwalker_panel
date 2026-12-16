/**
 * Canonical duration policy for historical focus rows. Newer rows have exact
 * seconds; older backups may only have minutes. Do not alter stored records.
 */
export function focusDurationSeconds(row: { durationSeconds?: number; durationMinutes?: number }): number {
  if (typeof row.durationSeconds === 'number' && Number.isFinite(row.durationSeconds) && row.durationSeconds >= 0) {
    return row.durationSeconds;
  }
  if (typeof row.durationMinutes === 'number' && Number.isFinite(row.durationMinutes) && row.durationMinutes >= 0) {
    return row.durationMinutes * 60;
  }
  return 0;
}

export function focusDurationMinutes(row: { durationSeconds?: number; durationMinutes?: number }): number {
  return focusDurationSeconds(row) / 60;
}

/** Aggregate in seconds before rounding, so rounding error is not multiplied. */
export function sumFocusMinutes(rows: readonly { durationSeconds?: number; durationMinutes?: number }[]): number {
  return rows.reduce((sum, row) => sum + focusDurationSeconds(row), 0) / 60;
}
