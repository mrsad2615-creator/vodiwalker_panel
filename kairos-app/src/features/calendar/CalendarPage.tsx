import { focusDurationMinutes, sumFocusMinutes } from '@/lib/focusDuration';
import { useMemo, useRef, useState } from 'react';
import {
  ArrowLeftRight,
  CalendarDays,
  Check,
  ChevronLeft,
  ChevronRight,
  Clock,
  Flame,
  Plus,
  Timer,
} from '@/components/ui/icons';
import type { Task } from '@/types/domain';
import {
  addDays,
  dateKeyToJalaali,
  formatJalaaliFull,
  getJalaaliMonthDaysCount,
  getJalaaliMonthName,
  getPersianWeekdayIndex,
  getPersianWeekKeys,
  getTodayKey,
  jalaaliToDateKey,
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
import { LuxuryCard } from '@/components/ui/LuxuryCard';
import { Numeric } from '@/components/ui/Numeric';
import { SectionHeader } from '@/components/ui/SectionHeader';
import { sectionEyebrow } from '@/lib/sections';
import { ModalSheet } from '@/components/ui/ModalSheet';
import { JalaliDatePicker } from '@/components/ui/JalaliDatePicker';
import { EmptyState } from '@/components/ui/EmptyState';
import { Upload } from '@/components/ui/icons';
import { parseIcsWithDiagnostics, type IcsParseResult } from '@/lib/ics';
import { readFileText } from '@/lib/backup';
import { importCalendarEvents, planCalendarImport } from '@/lib/calendarImport';
import { YearOverview } from './YearOverview';

type CalendarViewMode = 'year' | 'month' | 'week' | 'day';

export function CalendarPage() {
  const { openCreateTask, openEditTask, pushToast, settings } = useApp();
  const todayKey = getTodayKey();
  const todayJ = dateKeyToJalaali(todayKey);

  const [viewMode, setViewMode] = useState<CalendarViewMode>('month');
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
  const selectedInfo = formatJalaaliFull(selectedDateKey);

  const navigatePrev = () => {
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

  const jumpToToday = () => {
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
      <SectionHeader
        eyebrow={sectionEyebrow('calendar')}
        title="تقویم و برنامه‌ریزی"
        meta={<span>تقویم شمسی دقیق · جابه‌جایی سریع برنامه‌ها</span>}
        action={
          <div className="flex items-center gap-1.5">
            <button
              type="button"
              onClick={() => icsInput.current?.click()}
              disabled={importing}
              aria-label="ورود ics از فایل تقویم"
              className="flex items-center gap-1.5 rounded-[var(--r-field)] border border-[var(--border)] px-2.5 py-2 text-[11px] font-semibold text-[var(--text-2)] disabled:opacity-50"
            >
              <Upload className="h-3.5 w-3.5" />
              <span>{importing ? 'در حال ورود' : 'ورود ics'}</span>
            </button>
            <button
              type="button"
              onClick={() => openCreateTask({ defaultDueDate: selectedDateKey })}
              className="btn-royal flex items-center gap-1.5 rounded-[var(--r-field)] px-3 py-2 text-[11px] font-semibold"
            >
              <Plus className="h-3.5 w-3.5" />
              <span>رویداد جدید</span>
            </button>
          </div>
        }
      />

      {pendingCalendar && calendarPreview && (
        <section role="region" aria-label="پیش‌نمایش ورود تقویم" className="space-y-3 rounded-2xl border border-[var(--border-strong)] bg-[var(--surface-1)] p-4 text-xs leading-6 text-[var(--text)]">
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
            <button type="button" disabled={importing || !calendarPreview.toCreate.length} onClick={() => void confirmCalendarImport()} className="btn-royal min-h-11 rounded-xl px-4 disabled:opacity-50">{importing ? 'در حال ورود…' : 'تأیید و افزودن'}</button>
            <button type="button" disabled={importing} onClick={() => setPendingCalendar(null)} className="btn-ghost-luxury min-h-11 rounded-xl px-4">انصراف</button>
          </div>
        </section>
      )}

      {/* View switcher — editorial tabs on a rule (same rhythm as Tasks) */}
      <div className="flex items-center gap-3 border-b border-[var(--border)]">
        {(
          [
            { id: 'year', label: 'سالانه' },
            { id: 'month', label: 'ماهانه' },
            { id: 'week', label: 'هفتگی' },
            { id: 'day', label: 'روزانه' },
          ] as const
        ).map((m) => {
          const active = viewMode === m.id;
          return (
            <button
              key={m.id}
              type="button"
              onClick={() => setViewMode(m.id)}
              aria-pressed={active}
              className="relative min-h-12 min-w-11 flex-1 pb-2.5 pt-1"
            >
              <span
                className={`text-[11.5px] font-semibold transition-colors ${
                  active ? 'text-[var(--text)]' : 'text-[var(--text-3)] hover:text-[var(--text-2)]'
                }`}
              >
                {m.label}
              </span>
              {active && (
                <span
                  aria-hidden="true"
                  className="absolute inset-x-0 -bottom-px h-[2px] rounded-full"
                  style={{ background: 'var(--accent)' }}
                />
              )}
            </button>
          );
        })}

        <button
          type="button"
          onClick={jumpToToday}
          className="ms-auto mb-1 min-h-11 min-w-11 px-2 text-[10.5px] font-medium text-[var(--accent-fg)]"
        >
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

      {/* Navigator Bar */}
      {viewMode !== 'year' && (
      <LuxuryCard className="p-4">
        <div className="mb-3 flex items-center justify-between">
          <button
            type="button"
            onClick={navigatePrev}
            aria-label="دوره قبل"
            className="flex h-11 w-11 items-center justify-center rounded-xl bg-[var(--surface-input)] text-[var(--text-2)] hover:text-[var(--text)]"
          >
            <ChevronRight className="h-4 w-4" />
          </button>

          <div className="text-center">
            <h2 className="flex items-center justify-center gap-1.5 text-sm font-bold text-[var(--text)]">
              <span>{getJalaaliMonthName(viewMonth)}</span>
              <Numeric value={viewYear} className="text-[var(--accent-fg)]" />
            </h2>
          </div>

          <button
            type="button"
            onClick={navigateNext}
            aria-label="دوره بعد"
            className="flex h-11 w-11 items-center justify-center rounded-xl bg-[var(--surface-input)] text-[var(--text-2)] hover:text-[var(--text)]"
          >
            <ChevronLeft className="h-4 w-4" />
          </button>
        </div>

        {/* MONTHLY VIEW */}
        {viewMode === 'month' && (
          <>
            <div className="mb-1.5 grid grid-cols-7 text-center text-[10.5px] font-medium text-[var(--text-3)]">
              {PERSIAN_WEEKDAYS_SHORT.map((d) => (
                <div key={d} className="py-1">
                  {d}
                </div>
              ))}
            </div>
            <div className="grid grid-cols-7 gap-0.5">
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
                    className={`flex h-12 min-w-11 flex-col items-center justify-center rounded-xl border transition ${
                      isSelected
                        ? 'border-[var(--accent-fg)]/60 bg-[var(--accent)] text-[var(--accent-on)] shadow-[0_0_14px_color-mix(in_srgb,var(--accent)_48%,transparent)]'
                        : isToday
                        ? 'border-[var(--accent)]/60 bg-[var(--surface-3)] text-[var(--text)]'
                        : 'border-transparent bg-[var(--surface-input)]/60 text-[var(--text)]/85 hover:border-[var(--accent-fg)]/20'
                    }`}
                  >
                    <Numeric value={day} className="text-xs font-semibold" />
                    <div className="mt-1 flex items-center gap-0.5">
                      {dayTasks.length > 0 && (
                        <span
                          className={`h-1 w-1 rounded-full ${
                            isSelected ? 'bg-[var(--text)]' : 'bg-[var(--accent-fg)]'
                          }`}
                        />
                      )}
                      {habitCount > 0 && (
                        <span
                          className={`h-1 w-1 rounded-full ${
                            isSelected ? 'bg-[var(--text)]/70' : 'bg-[var(--accent)]'
                          }`}
                        />
                      )}
                    </div>
                  </button>
                );
              })}
            </div>
          </>
        )}

        {/* WEEKLY VIEW */}
        {viewMode === 'week' && (
          <div className="grid grid-cols-7 gap-1.5">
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
                  className={`flex flex-col items-center gap-1.5 rounded-2xl border py-3 transition ${
                    isSelected
                      ? 'border-[var(--accent-fg)]/60 bg-[var(--accent)] text-[var(--accent-on)] shadow-[0_0_16px_color-mix(in_srgb,var(--accent)_45%,transparent)]'
                      : isToday
                      ? 'border-[var(--accent)]/50 bg-[var(--surface-3)] text-[var(--text)]'
                      : 'border-[var(--accent-fg)]/10 bg-[var(--surface-input)] text-[var(--text-2)]'
                  }`}
                >
                  <span className="text-[10px]">{PERSIAN_WEEKDAYS_SHORT[idx]}</span>
                  <Numeric value={j.jd} variant="display" className="text-xl font-bold text-[var(--text)]" />
                  <Numeric
                    value={dayTasksCount}
                    className={`rounded-md px-1.5 py-0.5 text-[9.5px] ${
                      isSelected ? 'bg-[var(--bg)]/30 text-[var(--text)]' : 'bg-[var(--surface-2)] text-[var(--accent-fg)]'
                    }`}
                  />
                </button>
              );
            })}
          </div>
        )}

        {/* DAILY VIEW HEADER SUMMARY */}
        {viewMode === 'day' && (
          <div className="flex items-center justify-between rounded-2xl border border-[var(--accent-fg)]/12 bg-[var(--surface-input)] p-3.5">
            <div>
              <p className="text-sm font-bold text-[var(--text)]">
                {selectedInfo.weekday}،{' '}
                <Numeric value={selectedInfo.day} className="text-[var(--accent-fg)]" />{' '}
                {selectedInfo.month}
              </p>
              <p className="mt-0.5 text-[11px] text-[var(--text-2)]">
                <Numeric value={selectedDateTasks.length} className="text-[var(--text)]" /> وظیفه •{' '}
                <Numeric value={selectedDateHabits.length} className="text-[var(--text)]" /> عادت
              </p>
            </div>
            <div className="flex items-center gap-1.5 rounded-xl bg-[var(--surface-3)] px-3 py-1.5 text-xs text-[var(--accent-fg)]">
              <Timer className="h-3.5 w-3.5" />
              <Numeric value={formatDurationShort(selectedDateFocusMinutes)} />
            </div>
          </div>
        )}
      </LuxuryCard>
      )}

      {/* SELECTED DAY AGENDA (Tasks + Habits + Reschedule) */}
      {viewMode !== 'year' && (
      <section className="space-y-3">
        <div className="flex items-center justify-between px-0.5">
          <h2 className="text-xs font-bold text-[var(--text)]">
            برنامه {selectedInfo.weekday}،{' '}
            <Numeric value={selectedInfo.day} className="text-[var(--accent-fg)]" /> {selectedInfo.month}
          </h2>
          {selectedDateFocusMinutes > 0 && (
            <span className="text-[11px] text-[var(--text-2)]">
              تمرکز ثبت‌شده:{' '}
              <Numeric
                value={formatDurationShort(selectedDateFocusMinutes)}
                className="font-semibold text-[var(--accent-fg)]"
              />
            </span>
          )}
        </div>

        {/* Tasks on Selected Date */}
        {selectedDateTasks.length === 0 ? (
          <EmptyState
            icon={<CalendarDays className="h-5 w-5" />}
            title="برنامه‌ای در این تاریخ ثبت نشده است"
            description="برای این روز وظیفه یا رویداد جدیدی ثبت کنید."
            action={
              <button
                type="button"
                onClick={() => openCreateTask({ defaultDueDate: selectedDateKey })}
                className="btn-ghost-luxury rounded-xl px-4 py-2 text-xs font-medium text-[var(--accent-fg)]"
              >
                + افزودن به این روز
              </button>
            }
          />
        ) : (
          <div className="space-y-2">
            {selectedDateTasks.map((task) => {
              const isDone = task.status === 'completed';
              const cat = CATEGORY_META[task.category];
              return (
                <LuxuryCard key={task.id} className="flex items-center gap-2.5 px-3.5 py-3">
                  <button
                    type="button"
                    onClick={async () => {
                      await setTaskStatus(task.id, isDone ? 'todo' : 'completed');
                      void triggerHaptic(isDone ? 'light' : 'success', settings.hapticsEnabled);
                    }}
                    aria-label="تغییر وضعیت وظیفه"
                    className={`flex h-11 w-11 shrink-0 items-center justify-center rounded-lg border transition ${
                      isDone
                        ? 'border-[var(--accent)] bg-[var(--accent)] text-[var(--accent-on)]'
                        : 'border-[var(--accent-fg)]/28 bg-[var(--surface-input)]'
                    }`}
                  >
                    {isDone && <Check className="h-3.5 w-3.5" />}
                  </button>

                  <button
                    type="button"
                    onClick={() => openEditTask(task)}
                    className="min-h-11 min-w-0 flex-1 text-right"
                  >
                    <p
                      className={`truncate text-xs font-medium ${
                        isDone ? 'text-[var(--text-2)] line-through' : 'text-[var(--text)]'
                      }`}
                    >
                      {task.title}
                    </p>
                    <div className="mt-1 flex items-center gap-2 text-[10px]">
                      <span
                        className="rounded px-1.5 py-0.5"
                        style={{ backgroundColor: cat.badgeBg, color: cat.badgeText }}
                      >
                        {cat.label}
                      </span>
                      {task.dueTime && (
                        <span className="inline-flex items-center gap-1 text-[var(--text-2)]">
                          <Clock className="h-3 w-3 text-[var(--text-3)]" />
                          <Numeric value={task.dueTime} className="text-[10px]" />
                        </span>
                      )}
                    </div>
                  </button>

                  <button
                    type="button"
                    onClick={() => { setRescheduleTask(task); setPendingRescheduleDate(task.dueDate); }}
                    title="جابه‌جایی تاریخ"
                    aria-label="جابه‌جایی تاریخ"
                    className="flex h-11 w-11 shrink-0 items-center justify-center rounded-xl border border-[var(--accent-fg)]/12 bg-[var(--surface-input)] text-[var(--text-2)] transition hover:border-[var(--accent-fg)]/35 hover:text-[var(--accent-fg)]"
                  >
                    <ArrowLeftRight className="h-3.5 w-3.5" />
                  </button>
                </LuxuryCard>
              );
            })}
          </div>
        )}

        {/* Habits on Selected Date */}
        {selectedDateHabits.length > 0 && (
          <LuxuryCard className="space-y-2.5 p-4">
            <div className="flex items-center gap-1.5 text-xs font-bold text-[var(--text)]">
              <Flame className="h-3.5 w-3.5 text-[var(--accent)]" />
              <span>عادت‌های این روز</span>
            </div>

            <div className="space-y-2">
              {selectedDateHabits.map(({ habit, log }) => {
                const isDone = log?.status === 'completed';
                return (
                  <div
                    key={habit.id}
                    className="flex items-center justify-between rounded-xl border border-[var(--accent-fg)]/10 bg-[var(--surface-input)] px-3 py-2"
                  >
                    <div>
                      <p className="text-xs font-medium text-[var(--text)]">{habit.name}</p>
                      <p className="text-[10px] text-[var(--text-3)]">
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
                        className={`min-h-11 min-w-11 rounded-lg px-3 py-2 text-[11px] font-medium transition ${
                          isDone
                            ? 'bg-[var(--accent)] text-[var(--accent-on)]'
                            : 'bg-[var(--surface-2)] text-[var(--text-2)] hover:text-[var(--text)]'
                        }`}
                      >
                        {isDone ? 'انجام شد' : 'ثبت'}
                      </button>
                    )}
                  </div>
                );
              })}
            </div>
          </LuxuryCard>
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
