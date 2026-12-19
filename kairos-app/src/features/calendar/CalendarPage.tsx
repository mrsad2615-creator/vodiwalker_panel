import { focusDurationMinutes, sumFocusMinutes } from '@/lib/focusDuration';
import { useEffect, useMemo, useRef, useState, type KeyboardEvent as ReactKeyboardEvent, type PointerEvent as ReactPointerEvent } from 'react';
import {
  ArrowLeftRight,
  CalendarCheck,
  CalendarDays,
  Check,
  ChevronLeft,
  ChevronRight,
  Clock,
  Flame,
  Plus,
  Timer,
  Upload,
} from '@/components/ui/icons';
import type { Task } from '@/types/domain';
import {
  addDays,
  dateKeyToJalaali,
  formatJalaaliFull,
  getDateKeysInJalaaliMonth,
  getJalaaliMonthDaysCount,
  getJalaaliMonthName,
  getPersianWeekdayIndex,
  getPersianWeekKeys,
  getTodayKey,
  jalaaliToDateKey,
  PERSIAN_WEEKDAYS_FULL,
  PERSIAN_WEEKDAYS_SHORT,
  shiftJalaaliMonth,
} from '@/lib/date';
import {
  clearHabitLog,
  setTaskStatus,
  updateTask,
  upsertHabitLog,
} from '@/lib/db';
import { useFocusSessions, useHabitLogs, useHabits, useTasks } from '@/lib/queries';
import { isHabitScheduledOnDate } from '@/lib/analytics';
import { CATEGORY_META, formatDurationShort } from '@/lib/format';
import { triggerHaptic } from '@/lib/native';
import { useApp } from '@/context/AppContext';
import { Numeric } from '@/components/ui/Numeric';
import { FlagshipHero } from '@/components/ui/FlagshipHero';
import { SmartLens } from '@/components/intel/SmartLens';
import { sectionEyebrow } from '@/lib/sections';
import { ModalSheet } from '@/components/ui/ModalSheet';
import { JalaliDatePicker } from '@/components/ui/JalaliDatePicker';
import { EmptyState } from '@/components/ui/EmptyState';
import { parseIcsWithDiagnostics, type IcsParseResult } from '@/lib/ics';
import { readFileText } from '@/lib/backup';
import { importCalendarEvents, planCalendarImport } from '@/lib/calendarImport';
import { YearOverview } from './YearOverview';
import { CalendarScene } from '@/components/scenes/CalendarScene';
import { useMinuteOfDay } from '@/components/scenes/useMinuteClock';

type CalendarViewMode = 'year' | 'month' | 'week' | 'day';

export function CalendarPage() {
  const { openCreateTask, openEditTask, pushToast, settings } = useApp();
  const todayKey = getTodayKey();
  const todayJ = dateKeyToJalaali(todayKey);

  const [viewMode, setViewMode] = useState<CalendarViewMode>('month');
  /** Direction of the last period change; drives the slide-in of the grid. */
  const [slide, setSlide] = useState<'next' | 'prev' | null>(null);
  const [selectedDateKey, setSelectedDateKey] = useState(todayKey);
  const [viewYear, setViewYear] = useState(todayJ.jy);
  const [viewMonth, setViewMonth] = useState(todayJ.jm);
  const [rescheduleTask, setRescheduleTask] = useState<Task | null>(null);
  const [pendingRescheduleDate, setPendingRescheduleDate] = useState<string | null>(null);
  const [rescheduling, setRescheduling] = useState(false);
  const [importing, setImporting] = useState(false);
  const [pendingCalendar, setPendingCalendar] = useState<IcsParseResult | null>(null);
  const icsInput = useRef<HTMLInputElement | null>(null);

  const tasks = useTasks();
  const habits = useHabits();
  const habitLogs = useHabitLogs();
  const focusSessions = useFocusSessions();

  const activeTasks = useMemo(() => tasks.filter((t) => !t.archived), [tasks]);
  const activeHabits = useMemo(() => habits.filter((h) => !h.archived), [habits]);

  // Index tasks count by dueDate for fast calendar dot markers
  const tasksByDate = useMemo(() => {
    const map = new Map<string, Task[]>();
    for (const t of activeTasks) {
      if (!t.dueDate) continue;
      const arr = map.get(t.dueDate);
      if (arr) arr.push(t);
      else map.set(t.dueDate, [t]);
    }
    return map;
  }, [activeTasks]);

  const completedHabitsByDate = useMemo(() => {
    const map = new Map<string, number>();
    for (const l of habitLogs) {
      if (l.status === 'completed') {
        map.set(l.dateKey, (map.get(l.dateKey) ?? 0) + 1);
      }
    }
    return map;
  }, [habitLogs]);

  const selectedDateTasks = useMemo(() => {
    return (tasksByDate.get(selectedDateKey) ?? []).slice().sort((a, b) => {
      if (a.status === 'completed' && b.status !== 'completed') return 1;
      if (a.status !== 'completed' && b.status === 'completed') return -1;
      return (a.dueTime ?? '99:99').localeCompare(b.dueTime ?? '99:99');
    });
  }, [tasksByDate, selectedDateKey]);

  const selectedDateHabits = useMemo(() => {
    const scheduled = activeHabits.filter((h) => isHabitScheduledOnDate(h, selectedDateKey));
    const logMap = new Map(
      habitLogs.filter((l) => l.dateKey === selectedDateKey).map((l) => [l.habitId, l])
    );
    return scheduled.map((habit) => ({ habit, log: logMap.get(habit.id) }));
  }, [activeHabits, habitLogs, selectedDateKey]);

  const focusMinutesByDate = useMemo(() => {
    const map = new Map<string, number>();
    for (const session of focusSessions) {
      map.set(session.dateKey, (map.get(session.dateKey) ?? 0) + focusDurationMinutes(session));
    }
    return map;
  }, [focusSessions]);

  const selectedDateFocusMinutes = useMemo(() => {
    return Math.round(
      sumFocusMinutes(focusSessions.filter((s) => s.dateKey === selectedDateKey))
    );
  }, [focusSessions, selectedDateKey]);

  const monthDaysCount = getJalaaliMonthDaysCount(viewYear, viewMonth);
  const firstDayKey = jalaaliToDateKey(viewYear, viewMonth, 1);
  const leadingBlanks = getPersianWeekdayIndex(firstDayKey);

  const weekKeys = useMemo(() => getPersianWeekKeys(selectedDateKey), [selectedDateKey]);
  const nowMinutes = useMinuteOfDay();
  const monthKeys = useMemo(() => getDateKeysInJalaaliMonth(viewYear, viewMonth), [viewYear, viewMonth]);
  // Roving tab stop: exactly one day of the visible month is tabbable.
  const tabbableKey = monthKeys.includes(selectedDateKey) ? selectedDateKey : monthKeys.includes(todayKey) ? todayKey : monthKeys[0];
  const skyDays = useMemo(() => monthKeys.map((key) => ({
    key,
    today: key === todayKey,
    past: key < todayKey,
    busy: (tasksByDate.get(key)?.length ?? 0) > 0,
  })), [monthKeys, todayKey, tasksByDate]);
  // Workload density, 0–3, relative to the busiest day on screen: tasks count
  // fully, focus adds one point per 30 minutes.
  const loadLevel = useMemo(() => {
    const keys = [...new Set([...monthKeys, ...weekKeys])];
    const raw = new Map(keys.map((key) => [key, (tasksByDate.get(key)?.length ?? 0) + (focusMinutesByDate.get(key) ?? 0) / 30]));
    const peak = Math.max(0, ...raw.values());
    return new Map(keys.map((key) => {
      const value = raw.get(key) ?? 0;
      return [key, value <= 0 || peak <= 0 ? 0 : Math.max(1, Math.ceil((value / peak) * 3))];
    }));
  }, [monthKeys, weekKeys, tasksByDate, focusMinutesByDate]);
  const selectedInfo = formatJalaaliFull(selectedDateKey);
  const todayInfo = formatJalaaliFull(todayKey);
  const monthStats = useMemo(() => {
    let tasks = 0;
    let habits = 0;
    let focus = 0;
    for (const key of getDateKeysInJalaaliMonth(viewYear, viewMonth)) {
      tasks += tasksByDate.get(key)?.length ?? 0;
      habits += completedHabitsByDate.get(key) ?? 0;
      focus += focusMinutesByDate.get(key) ?? 0;
    }
    return { tasks, habits, focus: Math.round(focus) };
  }, [viewYear, viewMonth, tasksByDate, completedHabitsByDate, focusMinutesByDate]);
  const todayOpen = (tasksByDate.get(todayKey) ?? []).filter((task) => task.status !== 'completed').length;

  const navigatePrev = () => {
    setSlide('prev');
    if (viewMode === 'year') {
      setViewYear((y) => y - 1);
      return;
    }
    if (viewMode === 'month') {
      const s = shiftJalaaliMonth(viewYear, viewMonth, -1);
      setViewYear(s.jy);
      setViewMonth(s.jm);
    } else if (viewMode === 'week') {
      const next = addDays(selectedDateKey, -7);
      setSelectedDateKey(next);
      const j = dateKeyToJalaali(next);
      setViewYear(j.jy);
      setViewMonth(j.jm);
    } else {
      const next = addDays(selectedDateKey, -1);
      setSelectedDateKey(next);
      const j = dateKeyToJalaali(next);
      setViewYear(j.jy);
      setViewMonth(j.jm);
    }
  };

  const navigateNext = () => {
    setSlide('next');
    if (viewMode === 'year') {
      setViewYear((y) => y + 1);
      return;
    }
    if (viewMode === 'month') {
      const s = shiftJalaaliMonth(viewYear, viewMonth, 1);
      setViewYear(s.jy);
      setViewMonth(s.jm);
    } else if (viewMode === 'week') {
      const next = addDays(selectedDateKey, 7);
      setSelectedDateKey(next);
      const j = dateKeyToJalaali(next);
      setViewYear(j.jy);
      setViewMonth(j.jm);
    } else {
      const next = addDays(selectedDateKey, 1);
      setSelectedDateKey(next);
      const j = dateKeyToJalaali(next);
      setViewYear(j.jy);
      setViewMonth(j.jm);
    }
  };

  // Swipe between periods on touch screens. RTL: the next period lives on the
  // left, so a finger moving right pulls it in. A swipe never also taps a day.
  const swipeStart = useRef<{ x: number; y: number; t: number; id: number } | null>(null);
  const swipedRef = useRef(false);
  const onSwipeStart = (event: ReactPointerEvent<HTMLElement>) => {
    if (event.pointerType === 'mouse') return;
    swipeStart.current = { x: event.clientX, y: event.clientY, t: event.timeStamp, id: event.pointerId };
  };
  const onSwipeEnd = (event: ReactPointerEvent<HTMLElement>) => {
    const start = swipeStart.current;
    swipeStart.current = null;
    if (!start || start.id !== event.pointerId) return;
    const dx = event.clientX - start.x;
    const dy = event.clientY - start.y;
    if (Math.abs(dx) < 56 || Math.abs(dx) < Math.abs(dy) * 1.6 || event.timeStamp - start.t > 800) return;
    swipedRef.current = true;
    window.setTimeout(() => { swipedRef.current = false; }, 400);
    if (dx > 0) navigateNext(); else navigatePrev();
    void triggerHaptic('light', settings.hapticsEnabled);
  };

  // Keyboard: arrows move the selected day (RTL: ← is the next day), PageUp/
  // PageDown change the month, Home returns to today. Focus follows the day.
  const pendingFocus = useRef<string | null>(null);
  const moveSelection = (next: string) => {
    const j = dateKeyToJalaali(next);
    if (j.jy !== viewYear || j.jm !== viewMonth) setSlide(j.jy * 12 + j.jm > viewYear * 12 + viewMonth ? 'next' : 'prev');
    setSelectedDateKey(next);
    setViewYear(j.jy);
    setViewMonth(j.jm);
    pendingFocus.current = next;
  };
  const onGridKey = (event: ReactKeyboardEvent<HTMLElement>) => {
    // Move from the day that has focus (it may differ from the selection after paging).
    const base = event.target instanceof HTMLElement ? event.target.closest<HTMLElement>('[data-date-key]')?.dataset.dateKey : undefined;
    if (!base) return;
    const steps: Record<string, number> = { ArrowLeft: 1, ArrowRight: -1, ArrowDown: 7, ArrowUp: -7 };
    if (event.key in steps) {
      event.preventDefault();
      moveSelection(addDays(base, steps[event.key]));
    } else if (event.key === 'Home') {
      event.preventDefault();
      moveSelection(todayKey);
    } else if (event.key === 'PageUp' || event.key === 'PageDown') {
      event.preventDefault();
      const j = dateKeyToJalaali(base);
      const shifted = shiftJalaaliMonth(j.jy, j.jm, event.key === 'PageDown' ? 1 : -1);
      moveSelection(jalaaliToDateKey(shifted.jy, shifted.jm, Math.min(j.jd, getJalaaliMonthDaysCount(shifted.jy, shifted.jm))));
    }
  };
  useEffect(() => {
    const key = pendingFocus.current;
    if (!key) return;
    pendingFocus.current = null;
    document.querySelector<HTMLElement>(`[data-date-key="${key}"]`)?.focus();
  }, [selectedDateKey, viewYear, viewMonth]);

  const jumpToToday = () => {
    setSlide(selectedDateKey > todayKey ? 'prev' : 'next');
    setSelectedDateKey(todayKey);
    setViewYear(todayJ.jy);
    setViewMonth(todayJ.jm);
  };

  const handleReschedule = async () => {
    if (!rescheduleTask || !pendingRescheduleDate || pendingRescheduleDate === rescheduleTask.dueDate || rescheduling) return;
    setRescheduling(true);
    try {
      await updateTask(rescheduleTask.id, { dueDate: pendingRescheduleDate });
      void triggerHaptic('success', settings.hapticsEnabled);
      const jInfo = formatJalaaliFull(pendingRescheduleDate);
      pushToast({
        title: 'برنامه جابه‌جا شد',
        description: `«${rescheduleTask.title}» به ${jInfo.day} ${jInfo.month} منتقل شد.`,
        tone: 'success',
      });
      setRescheduleTask(null);
      setPendingRescheduleDate(null);
    } catch {
      pushToast({ title: 'جابه‌جایی ذخیره نشد', description: 'تاریخ وظیفه ممکن است تغییر کرده باشد؛ دوباره بررسی کنید.', tone: 'warning' });
    } finally {
      setRescheduling(false);
    }
  };

  /** Preview first. No calendar data is written until the user confirms. */
  const handleIcsFile = async (file: File) => {
    setImporting(true);
    setPendingCalendar(null);
    try {
      if (file.size > 5 * 1024 * 1024) throw new Error('calendar-file-too-large');
      const parsed = parseIcsWithDiagnostics(await readFileText(file));
      if (!parsed.events.length && !parsed.skippedUnsupported && !parsed.skippedInvalid) {
        pushToast({ title: 'رویدادی پیدا نشد', description: 'فایل تقویم خالی بود یا فرمت آن خوانده نشد.', tone: 'warning' });
        return;
      }
      setPendingCalendar(parsed);
    } catch (error) {
      pushToast({
        title: 'فایل خوانده نشد',
        description: error instanceof Error && error.message === 'calendar-file-too-large'
          ? 'حجم فایل نباید بیشتر از ۵ مگابایت باشد.' : 'یک فایل ics معتبر انتخاب کنید.',
        tone: 'warning',
      });
    } finally {
      setImporting(false);
    }
  };

  const confirmCalendarImport = async () => {
    if (!pendingCalendar || importing) return;
    setImporting(true);
    try {
      // Recompute against IndexedDB in the transaction, not just this preview.
      const plan = await importCalendarEvents(pendingCalendar.events, tasks, getTodayKey());
      setPendingCalendar(null);
      const parts = [`${plan.toCreate.length} رویداد اضافه شد`];
      if (plan.duplicates) parts.push(`${plan.duplicates} تکراری رد شد`);
      if (plan.skippedPast) parts.push(`${plan.skippedPast} رویداد گذشته وارد نشد`);
      if (plan.truncated) parts.push(`${plan.truncated} مورد باقی ماند برای بار بعد`);
      if (pendingCalendar.skippedUnsupported || pendingCalendar.skippedInvalid) parts.push('بعضی رویدادها وارد نشدند؛ پیش‌نمایش را بررسی کنید');
      pushToast({ title: 'ورود تقویم انجام شد', description: parts.join(' · '),
        tone: pendingCalendar.skippedUnsupported || pendingCalendar.skippedInvalid ? 'warning' : 'success' });
    } catch {
      pushToast({ title: 'ورود تقویم انجام نشد', description: 'تغییرات ثبت نشد؛ دوباره تلاش کنید.', tone: 'warning' });
    } finally {
      setImporting(false);
    }
  };

  const calendarPreview = pendingCalendar ? planCalendarImport(pendingCalendar.events, tasks, todayKey) : null;

  return (
    <div className="space-y-4">
      <input
        ref={icsInput}
        type="file"
        accept=".ics,text/calendar"
        className="hidden"
        aria-label="انتخاب فایل تقویم"
        onChange={(event) => {
          const file = event.target.files?.[0];
          event.target.value = '';
          if (file) void handleIcsFile(file);
        }}
      />
      <FlagshipHero
        section="calendar"
        icon={CalendarDays}
        eyebrow={sectionEyebrow('calendar')}
        title="تقویم و برنامه‌ریزی"
        meta={<span>تقویم شمسی دقیق · جابه‌جایی سریع برنامه‌ها</span>}
        badge="شمسی"
        stats={[
          { label: 'باز امروز', value: <Numeric value={todayOpen} />, tone: 'accent' },
          { label: `وظیفهٔ ${getJalaaliMonthName(viewMonth)}`, value: <Numeric value={monthStats.tasks} /> },
          { label: 'عادت ماه', value: <Numeric value={monthStats.habits} /> },
          { label: 'تمرکز ماه', value: <Numeric value={formatDurationShort(monthStats.focus)} /> },
        ]}
        scene={<CalendarScene minutes={nowMinutes} days={skyDays} />}
      >
        <div className="calendar-hero-row">
          <div className="calendar-today-tile">
            <span className="calendar-today-tile__leaf" aria-hidden="true"><Numeric value={todayInfo.day} variant="display" /></span>
            <span className="calendar-today-tile__copy">
              <span className="calendar-today-tile__label">امروز · {todayInfo.weekday}</span>
              <span className="calendar-today-tile__date">{todayInfo.month} <Numeric value={todayInfo.year} className="text-[var(--text-2)]" /></span>
            </span>
          </div>
          <div className="calendar-hero-actions">
            <button
              type="button"
              onClick={() => icsInput.current?.click()}
              disabled={importing}
              aria-label="ورود ics از فایل تقویم"
              className="btn-ghost-luxury flagship-btn flagship-btn--tight disabled:opacity-50"
            >
              <Upload className="h-4 w-4" />
              <span>{importing ? 'در حال ورود' : 'ورود ics'}</span>
            </button>
            <button
              type="button"
              onClick={() => openCreateTask({ defaultDueDate: selectedDateKey })}
              className="btn-royal flagship-btn flagship-btn--tight"
            >
              <Plus className="h-4 w-4" />
              <span>رویداد جدید</span>
            </button>
          </div>
        </div>
      </FlagshipHero>

      <SmartLens section="calendar" />

      {pendingCalendar && calendarPreview && (
        <section role="region" aria-label="پیش‌نمایش ورود تقویم" className="flagship-panel flagship-panel--accent space-y-3 text-xs leading-6 text-[var(--text)]">
          <h2 className="text-sm font-bold">پیش‌نمایش ورود تقویم</h2>
          <p>تا تأیید شما هیچ وظیفه‌ای ساخته نمی‌شود. رویدادها به وظیفه تبدیل می‌شوند؛ یادآورها و زمان پایان منتقل نمی‌شوند.</p>
          <p>{calendarPreview.toCreate.length} آمادهٔ ورود · {calendarPreview.duplicates} تکراری · {calendarPreview.skippedPast} گذشته · {calendarPreview.truncated} بیش از سقف ۲۵۰ مورد</p>
          {(pendingCalendar.skippedUnsupported > 0 || pendingCalendar.skippedInvalid > 0) && (
            <p role="alert" className="text-[var(--danger-fg)]">{pendingCalendar.skippedUnsupported} رویداد با تکرار یا منطقهٔ زمانی و {pendingCalendar.skippedInvalid} رویداد نامعتبر وارد نمی‌شوند. آن‌ها را جداگانه بررسی و در صورت نیاز دستی ثبت کنید.</p>
          )}
          {calendarPreview.toCreate.length > 0 && <ul className="max-h-40 list-inside list-disc overflow-auto" aria-label="رویدادهای آمادهٔ ورود">
            {calendarPreview.toCreate.slice(0, 10).map(({ event }, index) => <li key={`${event.uid}-${index}`}><bdi>{event.title}</bdi> · <bdi dir="ltr">{event.dateKey}{event.startTime ? ` ${event.startTime}` : ''}</bdi></li>)}
          </ul>}
          {calendarPreview.toCreate.length > 10 && <p>و {calendarPreview.toCreate.length - 10} رویداد دیگر.</p>}
          <p className="text-[var(--text-2)]">در صورت تغییر داده‌ها، موارد تکراری هنگام تأیید دوباره بررسی می‌شوند.</p>
          <div className="flex flex-wrap gap-2">
            <button type="button" disabled={importing || !calendarPreview.toCreate.length} onClick={() => void confirmCalendarImport()} className="btn-royal flagship-btn disabled:opacity-50">{importing ? 'در حال ورود…' : 'تأیید و افزودن'}</button>
            <button type="button" disabled={importing} onClick={() => setPendingCalendar(null)} className="btn-ghost-luxury flagship-btn">انصراف</button>
          </div>
        </section>
      )}

      {/* View switcher: one segmented control plus a jump back to today. */}
      <div className="calendar-switcher">
        <div className="flagship-tabs" role="group" aria-label="نمای تقویم">
          {(
            [
              { id: 'year', label: 'سالانه' },
              { id: 'month', label: 'ماهانه' },
              { id: 'week', label: 'هفتگی' },
              { id: 'day', label: 'روزانه' },
            ] as const
          ).map((m) => (
            <button key={m.id} type="button" onClick={() => setViewMode(m.id)} aria-pressed={viewMode === m.id}>
              {m.label}
            </button>
          ))}
        </div>
        <button type="button" onClick={jumpToToday} className="calendar-today-btn">
          امروز
        </button>
      </div>

      {/* YEAR VIEW — the whole Jalali year, twelve full months */}
      {viewMode === 'year' && (
        <YearOverview
          year={viewYear}
          todayKey={todayKey}
          selectedDateKey={selectedDateKey}
          tasksByDate={tasksByDate}
          habitCountByDate={completedHabitsByDate}
          focusMinutesByDate={focusMinutesByDate}
          onShiftYear={(delta) => setViewYear((y) => y + delta)}
          onPickDate={(dateKey) => {
            setSelectedDateKey(dateKey);
            const j = dateKeyToJalaali(dateKey);
            setViewYear(j.jy);
            setViewMonth(j.jm);
            setViewMode('day');
          }}
          onPickMonth={(month) => {
            setViewMonth(month);
            setViewMode('month');
          }}
        />
      )}

      {/* Navigator */}
      {viewMode !== 'year' && (
      <section
        className="flagship-panel calendar-swipe"
        aria-label="پیمایش تقویم"
        onPointerDown={onSwipeStart}
        onPointerUp={onSwipeEnd}
        onPointerCancel={() => { swipeStart.current = null; }}
        onClickCapture={(event) => { if (swipedRef.current) { event.preventDefault(); event.stopPropagation(); } }}
      >
        <div className="calendar-nav">
          <button type="button" onClick={navigatePrev} aria-label="دوره قبل" className="calendar-nav__btn">
            <ChevronRight className="h-4 w-4" />
          </button>
          <h2 className="calendar-nav__title">
            <span className="calendar-nav__month">{getJalaaliMonthName(viewMonth)}</span>
            <Numeric value={viewYear} className="calendar-nav__year" />
          </h2>
          <button type="button" onClick={navigateNext} aria-label="دوره بعد" className="calendar-nav__btn">
            <ChevronLeft className="h-4 w-4" />
          </button>
        </div>

        {/* MONTHLY VIEW */}
        {viewMode === 'month' && (
          <>
            <div className="calendar-weekdays" aria-hidden="true">
              {PERSIAN_WEEKDAYS_SHORT.map((d) => (
                <div key={d}>{d}</div>
              ))}
            </div>
            <div className="calendar-grid" key={`${viewYear}-${viewMonth}`} data-slide={slide ?? undefined} onKeyDown={onGridKey}>
              {Array.from({ length: leadingBlanks }).map((_, i) => (
                <div key={`b_${i}`} />
              ))}
              {Array.from({ length: monthDaysCount }, (_, i) => {
                const day = i + 1;
                const dk = jalaaliToDateKey(viewYear, viewMonth, day);
                const isSelected = dk === selectedDateKey;
                const isToday = dk === todayKey;
                const dayTasks = tasksByDate.get(dk) ?? [];
                const habitCount = completedHabitsByDate.get(dk) ?? 0;

                return (
                  <button
                    key={dk}
                    type="button"
                    onClick={() => setSelectedDateKey(dk)}
                    aria-label={`${day} ${getJalaaliMonthName(viewMonth)} ${viewYear}${isToday ? '، امروز' : ''}`}
                    aria-pressed={isSelected}
                    data-today={isToday}
                    data-weekend={(leadingBlanks + i) % 7 === 6}
                    data-date-key={dk}
                    data-load={loadLevel.get(dk) ?? 0}
                    tabIndex={dk === tabbableKey ? 0 : -1}
                    className="calendar-day"
                  >
                    <Numeric value={day} className="text-sm font-semibold" />
                    <span className="calendar-day__dots" aria-hidden="true">
                      {dayTasks.length > 0 && <span className="calendar-day__dot" />}
                      {habitCount > 0 && <span className="calendar-day__dot calendar-day__dot--habit" />}
                    </span>
                  </button>
                );
              })}
            </div>
          </>
        )}

        {/* WEEKLY VIEW */}
        {viewMode === 'week' && (
          <div className="calendar-week" key={weekKeys[0]} data-slide={slide ?? undefined}>
            {weekKeys.map((dk, idx) => {
              const j = dateKeyToJalaali(dk);
              const isSelected = dk === selectedDateKey;
              const isToday = dk === todayKey;
              const dayTasksCount = (tasksByDate.get(dk) ?? []).length;

              return (
                <button
                  key={dk}
                  type="button"
                  onClick={() => setSelectedDateKey(dk)}
                  aria-pressed={isSelected}
                  aria-label={`${PERSIAN_WEEKDAYS_FULL[idx]} ${j.jd} ${getJalaaliMonthName(j.jm)}، ${dayTasksCount} وظیفه${isToday ? '، امروز' : ''}`}
                  data-today={isToday}
                  data-load={loadLevel.get(dk) ?? 0}
                  className="calendar-week__day"
                >
                  <span className="text-xs">{PERSIAN_WEEKDAYS_SHORT[idx]}</span>
                  <Numeric value={j.jd} variant="display" className="text-xl font-bold" />
                  <Numeric value={dayTasksCount} className="calendar-week__count" />
                </button>
              );
            })}
          </div>
        )}

        {/* DAILY VIEW HEADER SUMMARY */}
        {viewMode === 'day' && (
          <div className="calendar-dayhead">
            <div>
              <p className="text-sm font-bold text-[var(--text)]">
                {selectedInfo.weekday}،{' '}
                <Numeric value={selectedInfo.day} className="text-[var(--accent-fg)]" />{' '}
                {selectedInfo.month}
              </p>
              <p className="mt-0.5 text-xs text-[var(--text-2)]">
                <Numeric value={selectedDateTasks.length} className="text-[var(--text)]" /> وظیفه •{' '}
                <Numeric value={selectedDateHabits.length} className="text-[var(--text)]" /> عادت
              </p>
            </div>
            <div className="calendar-focus-pill">
              <Timer className="h-3.5 w-3.5" />
              <Numeric value={formatDurationShort(selectedDateFocusMinutes)} />
            </div>
          </div>
        )}
      </section>
      )}

      {/* SELECTED DAY AGENDA (Tasks + Habits + Reschedule) */}
      {viewMode !== 'year' && (
      <section className="space-y-3" aria-label="برنامهٔ روز انتخاب‌شده">
        <div className="calendar-agenda__head">
          <h2 className="calendar-agenda__title">
            برنامه {selectedInfo.weekday}،{' '}
            <Numeric value={selectedInfo.day} className="text-[var(--accent-fg)]" /> {selectedInfo.month}
          </h2>
          {selectedDateFocusMinutes > 0 && (
            <span className="calendar-focus-pill">
              تمرکز ثبت‌شده:{' '}
              <Numeric
                value={formatDurationShort(selectedDateFocusMinutes)}
                className="font-semibold"
              />
            </span>
          )}
        </div>

        {/* Tasks on Selected Date */}
        {selectedDateTasks.length === 0 ? (
          <EmptyState
            icon={<CalendarCheck className="h-5 w-5" />}
            title="برنامه‌ای در این تاریخ ثبت نشده است"
            description="برای این روز وظیفه یا رویداد جدیدی ثبت کنید."
            action={
              <button
                type="button"
                onClick={() => openCreateTask({ defaultDueDate: selectedDateKey })}
                className="btn-ghost-luxury flagship-btn text-[var(--accent-fg)]"
              >
                + افزودن به این روز
              </button>
            }
          />
        ) : (
          <div className="calendar-agenda">
            {selectedDateTasks.map((task) => {
              const isDone = task.status === 'completed';
              const cat = CATEGORY_META[task.category];
              return (
                <div key={task.id} className="calendar-agenda-item" data-done={isDone}>
                  <button
                    type="button"
                    onClick={async () => {
                      await setTaskStatus(task.id, isDone ? 'todo' : 'completed');
                      void triggerHaptic(isDone ? 'light' : 'success', settings.hapticsEnabled);
                    }}
                    aria-label="تغییر وضعیت وظیفه"
                    aria-pressed={isDone}
                    data-done={isDone}
                    className="calendar-check"
                  >
                    {isDone && <Check className="h-4 w-4" weight="bold" />}
                  </button>

                  <button
                    type="button"
                    onClick={() => openEditTask(task)}
                    className="min-h-11 min-w-0 flex-1 text-right"
                  >
                    <p
                      className={`truncate text-sm font-semibold ${
                        isDone ? 'text-[var(--text-2)] line-through' : 'text-[var(--text)]'
                      }`}
                    >
                      {task.title}
                    </p>
                    <div className="mt-1 flex items-center gap-2 text-xs">
                      <span
                        className="rounded-md px-1.5 py-0.5"
                        style={{ backgroundColor: cat.badgeBg, color: cat.badgeText }}
                      >
                        {cat.label}
                      </span>
                      {task.dueTime && (
                        <span className="inline-flex items-center gap-1 text-[var(--text-2)]">
                          <Clock className="h-3.5 w-3.5 text-[var(--text-3)]" />
                          <Numeric value={task.dueTime} />
                        </span>
                      )}
                    </div>
                  </button>

                  <button
                    type="button"
                    onClick={() => { setRescheduleTask(task); setPendingRescheduleDate(task.dueDate); }}
                    title="جابه‌جایی تاریخ"
                    aria-label="جابه‌جایی تاریخ"
                    className="calendar-move"
                  >
                    <ArrowLeftRight className="h-4 w-4" />
                  </button>
                </div>
              );
            })}
          </div>
        )}

        {/* Habits on Selected Date */}
        {selectedDateHabits.length > 0 && (
          <section className="flagship-panel space-y-2.5" aria-label="عادت‌های این روز">
            <div className="flagship-panel__head">
              <span className="flagship-panel__icon" aria-hidden="true"><Flame size={18} weight="duotone" /></span>
              <div className="flagship-panel__heading">
                <h3 className="flagship-panel__title">عادت‌های این روز</h3>
              </div>
            </div>

            <div className="space-y-2">
              {selectedDateHabits.map(({ habit, log }) => {
                const isDone = log?.status === 'completed';
                return (
                  <div key={habit.id} className="calendar-habit">
                    <div className="min-w-0">
                      <p className="truncate text-sm font-medium text-[var(--text)]">{habit.name}</p>
                      <p className="text-xs text-[var(--text-3)]">
                        {!log
                          ? 'ثبت‌نشده'
                          : log.status === 'completed'
                          ? 'انجام شده'
                          : log.status === 'partial'
                          ? `جزئی (${log.value}/${habit.targetValue})`
                          : 'انجام‌نشده'}
                      </p>
                    </div>
                    {selectedDateKey <= todayKey && (
                      <button
                        type="button"
                        onClick={async () => {
                          if (isDone) {
                            await clearHabitLog(habit.id, selectedDateKey);
                          } else {
                            await upsertHabitLog(
                              habit.id,
                              selectedDateKey,
                              'completed',
                              habit.targetValue
                            );
                          }
                          void triggerHaptic(isDone ? 'light' : 'success', settings.hapticsEnabled);
                        }}
                        className={`${isDone ? 'btn-royal' : 'btn-ghost-luxury'} flagship-btn flagship-btn--tight`}
                      >
                        {isDone ? 'انجام شد' : 'ثبت'}
                      </button>
                    )}
                  </div>
                );
              })}
            </div>
          </section>
        )}
      </section>
      )}

      {/* Reschedule Bottom Sheet */}
      <ModalSheet
        open={Boolean(rescheduleTask)}
        onClose={() => { setRescheduleTask(null); setPendingRescheduleDate(null); }}
        title="جابه‌جایی تاریخ برنامه"
        subtitle="تاریخ را انتخاب کن و سپس ثبت را تأیید کن"
        footer={(
          <div className="flex gap-2">
            <button type="button" disabled={rescheduling} onClick={() => { setRescheduleTask(null); setPendingRescheduleDate(null); }} className="btn-ghost-luxury min-h-12 flex-1 rounded-xl px-4 text-sm">انصراف</button>
            <button type="button" disabled={rescheduling || !pendingRescheduleDate || pendingRescheduleDate === rescheduleTask?.dueDate} onClick={() => void handleReschedule()} className="btn-royal min-h-12 flex-1 rounded-xl px-4 text-sm font-bold disabled:opacity-45">{rescheduling ? 'در حال ثبت…' : 'تأیید و جابه‌جایی'}</button>
          </div>
        )}
      >
        {rescheduleTask && (
          <JalaliDatePicker
            value={pendingRescheduleDate ?? rescheduleTask.dueDate}
            onChange={setPendingRescheduleDate}
            allowClear={false}
          />
        )}
      </ModalSheet>
    </div>
  );
}
