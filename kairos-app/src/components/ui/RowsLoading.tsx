/**
 * Placeholder rows while a list's first read is in flight (lib/queries
 * rowsReady). Loading is not "empty": an empty state shown for the few frames
 * before the rows arrive reads as content disappearing and coming back.
 */
export function RowsLoading({ rows = 3, label = 'در حال خواندن داده‌ها' }: { rows?: number; label?: string }) {
  return (
    <div role="status" aria-busy="true" aria-label={label} className="rows-loading">
      {Array.from({ length: rows }, (_, index) => (
        <div key={index} className="rows-loading__row" aria-hidden="true" />
      ))}
    </div>
  );
}
