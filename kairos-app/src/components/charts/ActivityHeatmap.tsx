import { useEffect, useMemo, useRef, useState, type KeyboardEvent } from 'react';
import { Columns3, Rows3 } from '@/components/ui/icons';
import type { HeatmapCellState, HeatmapDayCell } from '@/lib/analytics';
import { getJalaaliMonthName, PERSIAN_WEEKDAYS_SHORT } from '@/lib/date';
import { Numeric } from '@/components/ui/Numeric';

export type HeatmapOrientation = 'vertical' | 'horizontal';

interface ActivityHeatmapProps {
  cells: HeatmapDayCell[];
  selectedDateKey: string | null;
  onSelectDay: (cell: HeatmapDayCell) => void;
  todayKey: string;
  orientation?: HeatmapOrientation;
  onOrientationChange?: (next: HeatmapOrientation) => void;
  showOrientationToggle?: boolean;
}

const STATE_STYLES: Record<
  HeatmapCellState,
  { bg: string; border: string; text: string; glow?: string }
> = {
  future: {
    bg: 'color-mix(in srgb, var(--surface-1) 34%, transparent)',
    border: 'color-mix(in srgb, var(--accent-fg) 4%, transparent)',
    text: 'color-mix(in srgb, var(--text-3) 60%, transparent)',
  },
  unlogged: {
    bg: 'var(--surface-input)',
    border: 'color-mix(in srgb, var(--accent-fg) 10%, transparent)',
    text: 'var(--text-3)',
  },
  missed: {
    bg: 'var(--surface-3)',
    border: 'color-mix(in srgb, var(--danger) 40%, transparent)',
    text: 'var(--danger-fg)',
  },
  level1: {
    bg: 'var(--surface-3)',
    border: 'color-mix(in srgb, var(--accent) 38%, transparent)',
    text: 'var(--text)',
  },
  level2: {
    bg: 'color-mix(in srgb, var(--accent) 62%, var(--surface-3))',
    border: 'color-mix(in srgb, var(--accent) 56%, transparent)',
    text: 'var(--text)',
  },
  level3: {
    bg: 'var(--accent)',
    border: 'color-mix(in srgb, var(--accent-fg) 50%, transparent)',
    text: 'var(--text)',
    glow: '0 0 8px color-mix(in srgb, var(--accent) 32%, transparent)',
  },
  level4: {
    bg: 'var(--accent-fg)',
    border: 'color-mix(in srgb, var(--text) 62%, transparent)',
    text: 'var(--bg)',
    glow: '0 0 10px color-mix(in srgb, var(--accent-fg) 45%, transparent)',
  },
};

export function ActivityHeatmap({
  cells,
  selectedDateKey,
  onSelectDay,
  todayKey,
  orientation: controlledOrientation,
  onOrientationChange,
  showOrientationToggle = true,
}: ActivityHeatmapProps) {
  const [internalOrientation, setInternalOrientation] = useState<HeatmapOrientation>('vertical');
  const heatmapRootRef = useRef<HTMLDivElement>(null);
  const orientation = controlledOrientation ?? internalOrientation;

  const setOrientation = (next: HeatmapOrientation) => {
    if (onOrientationChange) onOrientationChange(next);
    else setInternalOrientation(next);
  };

  // Keep the annual calendar to one Tab stop; arrow keys move by day/week.
  const moveDayFocus = (event: KeyboardEvent<HTMLButtonElement>, cell: HeatmapDayCell) => {
    const delta = event.key === 'ArrowLeft' ? -1 : event.key === 'ArrowRight' ? 1 : event.key === 'ArrowUp' ? -7 : event.key === 'ArrowDown' ? 7 : 0;
    if (!delta) return;
    const index = cells.findIndex((candidate) => candidate.dateKey === cell.dateKey);
    const next = cells[index + delta];
    if (!next) return;
    event.preventDefault();
    onSelectDay(next);
    requestAnimationFrame(() => {
      [...(heatmapRootRef.current?.querySelectorAll<HTMLButtonElement>('[data-heatmap-date]') ?? [])]
        .find((button) => button.dataset.heatmapDate === next.dateKey)?.focus();
    });
  };

  const horizontalScrollRef = useRef<HTMLDivElement>(null);
  const verticalMonthRefs = useRef<Record<number, HTMLDivElement | null>>({});

  // Horizontal 53-week columns (classic GitHub panorama)
  const { columns, monthHeaders, todayColIndex } = useMemo(() => {
    if (cells.length === 0) {
      return { columns: [], monthHeaders: [], todayColIndex: 0 };
    }
    const cols: (HeatmapDayCell | null)[][] = [];
    let currentCol: (HeatmapDayCell | null)[] = Array(7).fill(null);

    let currentMonthSeen = -1;
    const headers: { colIndex: number; label: string }[] = [];
    let todayCol = 0;

    cells.forEach((cell, idx) => {
      if (idx > 0 && cell.weekdayIdx === 0) {
        cols.push(currentCol);
        currentCol = Array(7).fill(null);
      }
      currentCol[cell.weekdayIdx] = cell;

      if (cell.jm !== currentMonthSeen && cell.jd <= 7) {
        currentMonthSeen = cell.jm;
        headers.push({ colIndex: cols.length, label: getJalaaliMonthName(cell.jm) });
      }
      if (cell.dateKey === todayKey) {
        todayCol = cols.length;
      }
    });
    cols.push(currentCol);

    return { columns: cols, monthHeaders: headers, todayColIndex: todayCol };
  }, [cells, todayKey]);

  // Vertical 12-month structured calendar blocks (thumb-friendly portrait layout)
  const verticalMonths = useMemo(() => {
    const groups = new Map<
      number,
      {
        jm: number;
        jy: number;
        name: string;
        activeCount: number;
        days: HeatmapDayCell[];
        leadingBlanks: number;
      }
    >();

    for (const cell of cells) {
      let g = groups.get(cell.jm);
      if (!g) {
        g = {
          jm: cell.jm,
          jy: cell.jy,
          name: getJalaaliMonthName(cell.jm),
          activeCount: 0,
          days: [],
          leadingBlanks: cell.weekdayIdx,
        };
        groups.set(cell.jm, g);
      }
      g.days.push(cell);
      if (
        cell.state === 'level1' ||
        cell.state === 'level2' ||
        cell.state === 'level3' ||
        cell.state === 'level4'
      ) {
        g.activeCount += 1;
      }
    }

    return Array.from(groups.values()).sort((a, b) => a.jm - b.jm);
  }, [cells]);

  const activeFocusMonth = useMemo(() => {
    const selected = cells.find((c) => c.dateKey === selectedDateKey);
    if (selected) return selected.jm;
    const today = cells.find((c) => c.dateKey === todayKey);
    if (today) return today.jm;
    return verticalMonths[verticalMonths.length - 1]?.jm ?? 1;
  }, [cells, selectedDateKey, todayKey, verticalMonths]);

  // Month pill / cell selection is a user override; the derived month from the
  // data (selected day or today) is the fallback. Kept in state only when the
  // user has actually picked a month, so the fallback can't go stale.
  const [userMonth, setUserMonth] = useState<{ jm: number; for: number } | null>(null);
  const focusedMonth = userMonth && userMonth.for === activeFocusMonth ? userMonth.jm : activeFocusMonth;
  const setFocusedMonth = (jm: number) => setUserMonth({ jm, for: activeFocusMonth });

  // Smoothly scroll horizontal grid near today
  useEffect(() => {
    if (orientation !== 'horizontal') return;
    const el = horizontalScrollRef.current;
    if (!el || columns.length === 0) return;
    const cellPitch = 17;
    const targetLeft = Math.max(0, todayColIndex * cellPitch - el.clientWidth * 0.68);
    el.scrollLeft = targetLeft;
  }, [orientation, columns.length, todayColIndex]);

  // Scroll vertical month into view when user taps a month pill
  const scrollToMonth = (jm: number) => {
    setFocusedMonth(jm);
    const node = verticalMonthRefs.current[jm];
    if (node && typeof node.scrollIntoView === 'function') {
      node.scrollIntoView({ behavior: 'smooth', block: 'nearest' });
    }
  };

  const monthByCol = useMemo(() => {
    const map = new Map<number, string>();
    monthHeaders.forEach((h) => map.set(h.colIndex, h.label));
    return map;
  }, [monthHeaders]);

  return (
    <div ref={heatmapRootRef} className="annual-heatmap space-y-3">
      {/* Panoramic annual view is the default; portrait remains available as an intentional alternative. */}
      {showOrientationToggle && (
        <div className="annual-heatmap__toolbar">
          <div className="annual-heatmap__toolbar-copy">
            <span className="annual-heatmap__eyebrow">ANNUAL · HABIT RHYTHM</span>
            <span className="annual-heatmap__view-label">
              {orientation === 'vertical'
                ? 'نمای عمودی (خوانا و لمسی)'
                : 'نمای افقی سالانه (365 روز)'}
            </span>
            <span className="annual-heatmap__hint">یک نگاه به ریتم ثبت‌ها در سراسر سال</span>
          </div>
          <div role="group" aria-label="چیدمان تقویم حرارتی" className="annual-heatmap__switch">
            <button
              type="button"
              onClick={() => setOrientation('vertical')}
              aria-label="نمای عمودی تقویم"
              aria-pressed={orientation === 'vertical'}
              className={`annual-heatmap__switch-button flex min-h-11 items-center gap-1 rounded-[11px] px-2.5 py-2 text-xs font-semibold transition ${
                orientation === 'vertical'
                  ? 'bg-[var(--accent)] text-[var(--accent-on)]'
                  : 'text-[var(--text-2)] hover:text-[var(--text)]'
              }`}
            >
              <Rows3 className="h-3 w-3" />
              <span>عمودی</span>
            </button>
            <button
              type="button"
              onClick={() => setOrientation('horizontal')}
              aria-label="نمای افقی تقویم"
              aria-pressed={orientation === 'horizontal'}
              className={`annual-heatmap__switch-button flex min-h-11 items-center gap-1 rounded-[11px] px-2.5 py-2 text-xs font-semibold transition ${
                orientation === 'horizontal'
                  ? 'bg-[var(--accent)] text-[var(--accent-on)]'
                  : 'text-[var(--text-2)] hover:text-[var(--text)]'
              }`}
            >
              <Columns3 className="h-3 w-3" />
              <span>افقی</span>
            </button>
          </div>
        </div>
      )}

      {/* ===================== VERTICAL PORTRAIT MODE ===================== */}
      {orientation === 'vertical' ? (
        <div className="space-y-2.5">
          {/* Quick Month Jump Strip */}
          <div className="no-scrollbar flex items-center gap-1 overflow-x-auto pb-0.5">
            {verticalMonths.map((m) => (
              <button
                key={m.jm}
                type="button"
                onClick={() => scrollToMonth(m.jm)}
                className={`min-h-11 min-w-11 shrink-0 rounded-lg border px-3 py-2 text-xs font-medium transition ${
                  focusedMonth === m.jm
                    ? 'border-[var(--accent-fg)]/50 bg-[var(--surface-3)] text-[var(--text)]'
                    : 'border-[var(--accent-fg)]/10 bg-[var(--bg)] text-[var(--text-2)] hover:text-[var(--text)]'
                }`}
              >
                {m.name}
              </button>
            ))}
          </div>

          {/* Sticky Weekday Header + Vertical Scrollable Months */}
          <div className="overflow-hidden rounded-2xl border border-[var(--accent-fg)]/12 bg-[var(--bg)]/90">
            <div className="grid grid-cols-7 border-b border-[var(--accent-fg)]/10 bg-[var(--surface-2)] px-2.5 py-2 text-center text-xs font-semibold text-[var(--text-2)]">
              {PERSIAN_WEEKDAYS_SHORT.map((dayLabel) => (
                <span key={dayLabel}>{dayLabel}</span>
              ))}
            </div>

            <div className="max-h-[292px] space-y-4 overflow-y-auto p-2">
              {verticalMonths.map((month) => (
                <div
                  key={month.jm}
                  ref={(el) => {
                    verticalMonthRefs.current[month.jm] = el;
                  }}
                  className="space-y-2"
                >
                  <div className="flex items-center justify-between px-0.5">
                    <span className="text-[11px] font-bold text-[var(--text)]">
                      {month.name}{' '}
                      <Numeric value={month.jy} className="font-normal text-[var(--text-3)]" />
                    </span>
                    <span className="text-xs text-[var(--text-2)]">
                      <Numeric
                        value={month.activeCount}
                        className="font-semibold text-[var(--accent-fg)]"
                      />{' '}
                      روز فعال
                    </span>
                  </div>

                  <div className="grid grid-cols-7 gap-0.5">
                    {Array.from({ length: month.leadingBlanks }).map((_, idx) => (
                      <div key={`blank_${month.jm}_${idx}`} className="h-11 min-w-11" />
                    ))}

                    {month.days.map((cell) => {
                      const style = STATE_STYLES[cell.state];
                      const isSelected = cell.dateKey === selectedDateKey;
                      const isToday = cell.dateKey === todayKey;

                      return (
                        <button
                          key={cell.dateKey}
                          type="button"
                          data-heatmap-date={cell.dateKey}
                          tabIndex={cell.dateKey === (selectedDateKey ?? todayKey) ? 0 : -1}
                          onKeyDown={(event) => moveDayFocus(event, cell)}
                          onClick={() => {
                            setFocusedMonth(cell.jm);
                            onSelectDay(cell);
                          }}
                          title={`${cell.jd} ${month.name} ${cell.jy} — امتیاز ${cell.score}%`}
                          aria-label={`${cell.jd} ${month.name} ${cell.jy}`}
                          className={`relative flex h-11 min-w-11 items-center justify-center rounded-lg transition-transform duration-100 active:scale-[.98] focus-visible:z-10 focus-visible:outline focus-visible:outline-2 focus-visible:outline-offset-1 focus-visible:outline-[var(--accent-fg)] ${
                            isSelected
                              ? 'z-10 ring-2 ring-[var(--text)]'
                              : isToday
                              ? 'ring-1.5 ring-[var(--accent-fg)]'
                              : ''
                          }`}
                          style={{
                            backgroundColor: style.bg,
                            border: `1px solid ${style.border}`,
                            boxShadow: style.glow,
                          }}
                        >
                          <span
                            className="num-geo text-xs font-semibold leading-none"
                            style={{ color: style.text }}
                          >
                            {cell.jd}
                          </span>
                          {cell.state === 'missed' && (
                            <span className="absolute bottom-1 h-[3px] w-[3px] rounded-full bg-[var(--danger)]" />
                          )}
                        </button>
                      );
                    })}
                  </div>
                </div>
              ))}
            </div>
          </div>
        </div>
      ) : (
        /* ===================== HORIZONTAL 365-DAY PANORAMA ===================== */
        <div className="annual-heatmap__panorama flex items-start gap-2">
          {/* Weekday axis keeps the seven-day rhythm readable at a glance. */}
          <div className="annual-heatmap__weekday-axis flex flex-col gap-[3px] pt-[25px] text-[8px] font-medium text-[var(--text-3)]">
            {PERSIAN_WEEKDAYS_SHORT.map((label) => (
              <div
                key={label}
                className="flex h-[14px] w-5 items-center justify-center leading-none"
                aria-label={label}
              >
                {label}
              </div>
            ))}
          </div>

          <div ref={horizontalScrollRef} dir="ltr" className="annual-heatmap__scroll flex-1 overflow-x-auto pb-2">
            <div className="annual-heatmap__grid inline-flex gap-[3px]">
              {columns.map((col, colIdx) => {
                const monthName = monthByCol.get(colIdx);
                return (
                  <div key={colIdx} className="flex flex-col gap-[3px]">
                    <div className="relative h-5 w-[14px]">
                      {monthName && (
                        <span
                          dir="rtl"
                          className="absolute top-0 left-0 whitespace-nowrap text-[9px] font-semibold text-[var(--text-2)]"
                        >
                          {monthName}
                        </span>
                      )}
                    </div>

                    {col.map((cell, rowIdx) => {
                      if (!cell) {
                        return <div key={`empty_${rowIdx}`} className="h-[14px] w-[14px]" />;
                      }
                      const style = STATE_STYLES[cell.state];
                      const isSelected = cell.dateKey === selectedDateKey;
                      const isToday = cell.dateKey === todayKey;

                      return (
                        <button
                          key={cell.dateKey}
                          type="button"
                          data-heatmap-date={cell.dateKey}
                          tabIndex={cell.dateKey === (selectedDateKey ?? todayKey) ? 0 : -1}
                          onKeyDown={(event) => moveDayFocus(event, cell)}
                          onClick={() => onSelectDay(cell)}
                          title={`${cell.jd} ${getJalaaliMonthName(cell.jm)} ${cell.jy} — امتیاز ${cell.score}%`}
                          aria-label={`${cell.jd} ${getJalaaliMonthName(cell.jm)} ${cell.jy}؛ ${cell.state === 'future' ? 'آینده' : cell.state === 'unlogged' ? 'ثبت‌نشده' : cell.state === 'missed' ? 'انجام‌نشده' : `امتیاز ${cell.score} درصد`}`}
                          data-heatmap-cell="true"
                          data-today={isToday || undefined}
                          data-selected={isSelected || undefined}
                          data-state={cell.state}
                          className={`annual-heatmap__cell relative h-[14px] w-[14px] rounded-[4px] transition-[transform,box-shadow,border-color] duration-200 hover:scale-[1.22] focus:outline-none ${
                            isSelected
                              ? 'z-10 scale-125 ring-2 ring-[var(--text)]'
                              : isToday
                              ? 'ring-1 ring-[var(--accent-fg)]'
                              : ''
                          }`}
                          style={{
                            backgroundColor: style.bg,
                            border: `1px solid ${style.border}`,
                            boxShadow: style.glow,
                          }}
                        >
                          {cell.state === 'missed' && (
                            <span className="absolute inset-0 m-auto h-[3px] w-[3px] rounded-full bg-[var(--danger)]" />
                          )}
                        </button>
                      );
                    })}
                  </div>
                );
              })}
            </div>
          </div>
        </div>
      )}

      {/* Explicit Legend Separating Unlogged vs Missed vs Purple Mastery Scale */}
      <div className="flex flex-wrap items-center justify-between gap-2 border-t border-[var(--accent-fg)]/10 pt-2.5 text-xs text-[var(--text-2)]">
        <div className="flex items-center gap-3">
          <span className="inline-flex items-center gap-1.5">
            <span
              className="inline-block h-[10px] w-[10px] rounded-[2.5px]"
              style={{
                backgroundColor: STATE_STYLES.unlogged.bg,
                border: `1px solid ${STATE_STYLES.unlogged.border}`,
              }}
            />
            ثبت‌نشده
          </span>
          <span className="inline-flex items-center gap-1.5">
            <span
              className="relative inline-flex h-[10px] w-[10px] items-center justify-center rounded-[2.5px]"
              style={{
                backgroundColor: STATE_STYLES.missed.bg,
                border: `1px solid ${STATE_STYLES.missed.border}`,
              }}
            >
              <span className="h-[3px] w-[3px] rounded-full bg-[var(--danger)]" />
            </span>
            انجام‌نشده
          </span>
        </div>

        <div className="flex items-center gap-1.5">
          <span className="text-[var(--text-3)]">کم</span>
          {(['level1', 'level2', 'level3', 'level4'] as const).map((lvl) => (
            <span
              key={lvl}
              className="inline-block h-[10px] w-[10px] rounded-[2.5px]"
              style={{
                backgroundColor: STATE_STYLES[lvl].bg,
                border: `1px solid ${STATE_STYLES[lvl].border}`,
              }}
            />
          ))}
          <span className="text-[var(--accent-fg)]">کامل</span>
          <span className="mr-1 text-[var(--text-3)]">
            (<Numeric value={cells.length} variant="geo" className="text-xs" /> روز)
          </span>
        </div>
      </div>
    </div>
  );
}
