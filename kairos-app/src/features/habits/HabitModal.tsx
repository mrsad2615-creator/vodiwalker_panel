import { useEffect, useRef, useState } from 'react';
import { Trash2 } from '@/components/ui/icons';
import type {
  Habit,
  HabitIconName,
  HabitScheduleType,
  HabitTrackingMode,
  TaskCategory,
} from '@/types/domain';
import { CATEGORY_META } from '@/lib/format';
import { useGoals } from '@/lib/queries';
import { createHabit, deleteHabit, updateHabit } from '@/lib/db';
import { getTodayKey, PERSIAN_WEEKDAYS_SHORT } from '@/lib/date';
import {
  HABIT_ACCENT_SWATCHES,
  HABIT_ICON_OPTIONS,
  HabitIcon,
} from '@/components/ui/KairosMark';
import { ModalSheet } from '@/components/ui/ModalSheet';
import { ConfirmDeleteButton } from '@/components/ui/ConfirmDeleteButton';
import { NumericInput } from '@/components/ui/NumericInput';
import { useAppActions } from '@/context/AppContext';

interface HabitModalProps {
  open: boolean;
  habit?: Habit | null;
  onClose: () => void;
  onDeleted?: () => void;
}

export function HabitModal({ open, habit, onClose, onDeleted }: HabitModalProps) {
  const { pushToast } = useAppActions();
  const openGoals = useGoals().filter((goal) => !goal.completed);
  const [name, setName] = useState('');
  const [description, setDescription] = useState('');
  const [icon, setIcon] = useState<HabitIconName>('brain');
  const [accentColor, setAccentColor] = useState<string>(HABIT_ACCENT_SWATCHES[0]);
  const [scheduleType, setScheduleType] = useState<HabitScheduleType>('daily');
  const [scheduledDays, setScheduledDays] = useState<number[]>([0, 1, 2, 3, 4, 5, 6]);
  const [weeklyTarget, setWeeklyTarget] = useState(5);
  const [trackingMode, setTrackingMode] = useState<HabitTrackingMode>('boolean');
  const [targetValue, setTargetValue] = useState(30);
  const [unit, setUnit] = useState('دقیقه');
  const [reminderTime, setReminderTime] = useState<string | null>(null);
  const [category, setCategory] = useState<TaskCategory | ''>('');
  const [goalId, setGoalId] = useState('');
  const [actionDockVisible, setActionDockVisible] = useState(true);
  const actionDockRef = useRef<HTMLDivElement>(null);

  useEffect(() => {
    if (!open) return;
    setActionDockVisible(true);
    const scrollArea = actionDockRef.current?.closest('.luxury-glass-sheet')?.querySelector<HTMLElement>('.overflow-y-auto');
    if (!scrollArea) return;
    let previousTop = scrollArea.scrollTop;
    const handleScroll = () => {
      const currentTop = scrollArea.scrollTop;
      const delta = currentTop - previousTop;
      if (currentTop <= 8) setActionDockVisible(true);
      else if (Math.abs(delta) >= 6) setActionDockVisible(delta < 0);
      previousTop = currentTop;
    };
    scrollArea.addEventListener('scroll', handleScroll, { passive: true });
    return () => scrollArea.removeEventListener('scroll', handleScroll);
  }, [open]);

  useEffect(() => {
    if (!open) return;
    if (habit) {
      setName(habit.name);
      setDescription(habit.description);
      setIcon(habit.icon);
      setAccentColor(habit.accentColor);
      setScheduleType(habit.scheduleType);
      setScheduledDays([...habit.scheduledDays]);
      setWeeklyTarget(habit.weeklyTarget);
      setTrackingMode(habit.trackingMode);
      setTargetValue(habit.targetValue);
      setUnit(habit.unit);
      setReminderTime(habit.reminderTime);
      setCategory(habit.category ?? '');
      setGoalId(habit.goalId ?? '');
    } else {
      setName('');
      setDescription('');
      setIcon('brain');
      setAccentColor(HABIT_ACCENT_SWATCHES[0]);
      setScheduleType('daily');
      setScheduledDays([0, 1, 2, 3, 4, 5, 6]);
      setWeeklyTarget(5);
      setTrackingMode('boolean');
      setTargetValue(30);
      setUnit('دقیقه');
      setReminderTime(null);
      setCategory('');
      setGoalId('');
    }
  }, [open, habit]);

  const toggleDay = (dayIdx: number) => {
    setScheduledDays((prev) => {
      if (prev.includes(dayIdx)) {
        if (prev.length === 1) return prev;
        return prev.filter((d) => d !== dayIdx);
      }
      return [...prev, dayIdx].sort((a, b) => a - b);
    });
  };

  const handleSave = async () => {
    if (!name.trim()) {
      pushToast({ title: 'نام عادت را وارد کنید', tone: 'warning' });
      return;
    }

    const finalTarget = trackingMode === 'boolean' ? 1 : Math.max(1, Number(targetValue) || 1);
    const finalUnit = trackingMode === 'boolean' ? 'بار' : unit.trim() || 'واحد';
    const finalDays =
      scheduleType === 'specific_days' ? scheduledDays : [0, 1, 2, 3, 4, 5, 6];

    try {
      if (habit) {
        await updateHabit(habit.id, {
          name: name.trim(),
          description: description.trim(),
          icon,
          accentColor,
          scheduleType,
          scheduledDays: finalDays,
          weeklyTarget: scheduleType === 'weekly_target' ? weeklyTarget : finalDays.length,
          trackingMode,
          targetValue: finalTarget,
          unit: finalUnit,
          reminderTime: scheduleType === 'weekly_target' ? null : reminderTime,
          category: category || null,
          goalId: goalId || null,
        }, habit);
        pushToast({ title: 'عادت به‌روزرسانی شد', tone: 'success' });
      } else {
        await createHabit({
          name: name.trim(),
          description: description.trim(),
          icon,
          accentColor,
          scheduleType,
          scheduledDays: finalDays,
          weeklyTarget: scheduleType === 'weekly_target' ? weeklyTarget : finalDays.length,
          trackingMode,
          targetValue: finalTarget,
          unit: finalUnit,
          reminderTime: scheduleType === 'weekly_target' ? null : reminderTime,
          startDate: getTodayKey(),
          category: category || null,
          goalId: goalId || null,
        });
        pushToast({ title: 'عادت جدید ساخته شد', tone: 'success' });
      }
      onClose();
    } catch {
      pushToast({ title: 'ذخیره انجام نشد', description: 'رکورد ممکن است تغییر کرده باشد؛ متن فرم باقی مانده است.', tone: 'warning' });
    }
  };

  const handleDelete = async () => {
    if (!habit) return;
    await deleteHabit(habit.id, habit);
    pushToast({ title: 'عادت و تاریخچه آن حذف شد', tone: 'default' });
    onClose();
    onDeleted?.();
  };

  return (
    <ModalSheet
      open={open}
      onClose={onClose}
      title={habit ? 'ویرایش عادت' : 'ایجاد عادت جدید'}
      subtitle="ساختار دقیق روزانه یا هفتگی برای ثبت در تقویم حرارتی 365 روزه"
    >
      <div className="space-y-4">
        <div>
          <label className="mb-1.5 block text-xs font-medium text-[var(--text-2)]">نام عادت</label>
          <input
            type="text"
            dir="auto"
            value={name}
            onChange={(e) => setName(e.target.value)}
            placeholder="مثلاً: مطالعه روزانه، مدیتیشن، تمرین قدرتی"
            className="luxury-input"
          />
        </div>

        <div>
          <label className="mb-1.5 block text-xs font-medium text-[var(--text-2)]">توضیحات</label>
          <textarea
            rows={2}
            dir="auto"
            value={description}
            onChange={(e) => setDescription(e.target.value)}
            placeholder="معیار دقیق انجام عادت..."
            className="luxury-input resize-none"
          />
        </div>

        {/* Icon Picker */}
        <div>
          <label className="mb-1.5 block text-xs font-medium text-[var(--text-2)]">آیکون اختصاصی</label>
          <div className="grid grid-cols-8 gap-1.5">
            {HABIT_ICON_OPTIONS.map((opt) => (
              <button
                key={opt.name}
                type="button"
                title={opt.label}
                onClick={() => setIcon(opt.name)}
                className={`flex h-9 items-center justify-center rounded-xl border transition ${
                  icon === opt.name
                    ? 'border-[var(--accent-fg)] bg-[var(--surface-3)]'
                    : 'border-[var(--accent-fg)]/10 bg-[var(--surface-input)] hover:border-[var(--accent-fg)]/28'
                }`}
              >
                <HabitIcon name={opt.name} color={icon === opt.name ? accentColor : 'var(--text-2)'} />
              </button>
            ))}
          </div>
        </div>

        {/* Accent Swatch */}
        <div>
          <label className="mb-1.5 block text-xs font-medium text-[var(--text-2)]">رنگ شاخص</label>
          <div className="flex items-center gap-2.5">
            {HABIT_ACCENT_SWATCHES.map((hex) => (
              <button
                key={hex}
                type="button"
                onClick={() => setAccentColor(hex)}
                className={`h-7 w-7 rounded-full transition ${
                  accentColor === hex ? 'scale-110 ring-2 ring-[var(--text)] ring-offset-2 ring-offset-[var(--surface-2)]' : ''
                }`}
                style={{ backgroundColor: hex }}
                aria-label={hex}
              />
            ))}
          </div>
        </div>

        {/* Schedule Type */}
        <div>
          <label className="mb-1.5 block text-xs font-medium text-[var(--text-2)]">برنامه زمانی</label>
          <div className="grid grid-cols-3 gap-2">
            {(
              [
                { id: 'daily', label: 'هر روز' },
                { id: 'specific_days', label: 'روزهای خاص' },
                { id: 'weekly_target', label: 'هدف هفتگی' },
              ] as const
            ).map((sc) => (
              <button
                key={sc.id}
                type="button"
                onClick={() => setScheduleType(sc.id)}
                className={`rounded-xl border py-2 text-xs font-medium transition ${
                  scheduleType === sc.id
                    ? 'border-[var(--accent)] bg-[var(--surface-3)] text-[var(--text)]'
                    : 'border-[var(--accent-fg)]/10 bg-[var(--surface-input)] text-[var(--text-2)]'
                }`}
              >
                {sc.label}
              </button>
            ))}
          </div>

          {scheduleType === 'specific_days' && (
            <div className="mt-2.5 grid grid-cols-7 gap-1.5">
              {PERSIAN_WEEKDAYS_SHORT.map((w, idx) => {
                const active = scheduledDays.includes(idx);
                return (
                  <button
                    key={w}
                    type="button"
                    onClick={() => toggleDay(idx)}
                    className={`h-9 rounded-xl border text-xs font-semibold transition ${
                      active
                        ? 'border-[var(--accent-fg)]/50 bg-[var(--accent)] text-[var(--accent-on)]'
                        : 'border-[var(--accent-fg)]/12 bg-[var(--surface-input)] text-[var(--text-3)]'
                    }`}
                  >
                    {w}
                  </button>
                );
              })}
            </div>
          )}

          {scheduleType === 'weekly_target' && (
            <div className="mt-2.5 flex items-center justify-between rounded-xl border border-[var(--accent-fg)]/12 bg-[var(--surface-input)] px-3.5 py-2.5 text-xs">
              <span className="text-[var(--text-2)]">تعداد روز هدف در هفته:</span>
              <NumericInput
                min={1}
                max={7}
                fallback={5}
                value={weeklyTarget}
                onChange={setWeeklyTarget}
                className="num-geo w-14 rounded-lg border border-[var(--accent-fg)]/20 bg-[var(--surface-2)] py-1 text-center text-[var(--text)] outline-none"
              />
            </div>
          )}
        </div>

        <div className="rounded-2xl border border-[var(--accent-fg)]/12 bg-[var(--surface-input)] p-3.5">
          <label htmlFor="habit-reminder-time" className="mb-1.5 block text-xs font-medium text-[var(--text-2)]">یادآور محلی</label>
          <div className="flex items-center gap-2">
            <input
              id="habit-reminder-time"
              type="time"
              value={reminderTime ?? ''}
              disabled={scheduleType === 'weekly_target'}
              onChange={(event) => setReminderTime(event.target.value || null)}
              className="luxury-input min-h-11 flex-1"
              aria-describedby="habit-reminder-help"
            />
            {reminderTime && (
              <button type="button" onClick={() => setReminderTime(null)} className="btn-ghost-luxury min-h-11 rounded-xl px-3 text-xs">خاموش</button>
            )}
          </div>
          <p id="habit-reminder-help" className="mt-2 text-[10px] leading-5 text-[var(--text-3)]">
            {scheduleType === 'weekly_target'
              ? 'برای هدف هفتگی روز ثابتی تعیین نشده؛ روزهای مشخص یا روزانه را انتخاب کنید تا یادآور زمان‌بندی شود.'
              : 'یادآور روی دستگاه و در روزهای برنامه‌ریزی‌شده تنظیم می‌شود؛ ثبت عادت برای همان روز، اعلان را لغو می‌کند.'}
          </p>
        </div>

        {/* Category and goal (optional): the rhythm view groups by category; the goal is shown, never auto-counted. */}
        <div className="grid grid-cols-2 gap-2.5">
          <div>
            <label htmlFor="habit-category" className="mb-1.5 block text-xs font-medium text-[var(--text-2)]">دسته</label>
            <select id="habit-category" value={category} onChange={(event) => setCategory(event.target.value as TaskCategory | '')} className="luxury-input min-h-11 py-2 text-xs">
              <option value="" className="bg-[var(--surface-2)] text-[var(--text)]">بدون دسته</option>
              {(Object.keys(CATEGORY_META) as TaskCategory[]).map((id) => (
                <option key={id} value={id} className="bg-[var(--surface-2)] text-[var(--text)]">{CATEGORY_META[id].label}</option>
              ))}
            </select>
          </div>
          {(openGoals.length > 0 || goalId) && (
            <div>
              <label htmlFor="habit-goal" className="mb-1.5 block text-xs font-medium text-[var(--text-2)]">برای هدف</label>
              <select id="habit-goal" value={goalId} onChange={(event) => setGoalId(event.target.value)} className="luxury-input min-h-11 py-2 text-xs">
                <option value="" className="bg-[var(--surface-2)] text-[var(--text)]">بدون هدف</option>
                {openGoals.map((goal) => (
                  <option key={goal.id} value={goal.id} className="bg-[var(--surface-2)] text-[var(--text)]">{goal.title}</option>
                ))}
              </select>
            </div>
          )}
        </div>

        {/* Tracking Mode */}
        <div>
          <label className="mb-1.5 block text-xs font-medium text-[var(--text-2)]">نوع ثبت پیشرفت</label>
          <div className="grid grid-cols-2 gap-2">
            <button
              type="button"
              onClick={() => setTrackingMode('boolean')}
              className={`rounded-xl border py-2 text-xs font-medium transition ${
                trackingMode === 'boolean'
                  ? 'border-[var(--accent)] bg-[var(--surface-3)] text-[var(--text)]'
                  : 'border-[var(--accent-fg)]/10 bg-[var(--surface-input)] text-[var(--text-2)]'
              }`}
            >
              تکمیلی (انجام شد / نشد)
            </button>
            <button
              type="button"
              onClick={() => setTrackingMode('quantitative')}
              className={`rounded-xl border py-2 text-xs font-medium transition ${
                trackingMode === 'quantitative'
                  ? 'border-[var(--accent)] bg-[var(--surface-3)] text-[var(--text)]'
                  : 'border-[var(--accent-fg)]/10 bg-[var(--surface-input)] text-[var(--text-2)]'
              }`}
            >
              مقداری (دقیقه / صفحه / لیوان)
            </button>
          </div>

          {trackingMode === 'quantitative' && (
            <div className="mt-2.5 grid grid-cols-2 gap-2.5">
              <div>
                <label className="mb-1 block text-[11px] text-[var(--text-2)]">هدف روزانه</label>
                <NumericInput
                  min={1}
                  max={9999}
                  fallback={30}
                  value={targetValue}
                  onChange={setTargetValue}
                  className="luxury-input num-geo text-center text-xs"
                />
              </div>
              <div>
                <label className="mb-1 block text-[11px] text-[var(--text-2)]">واحد اندازه‌گیری</label>
                <input
                  type="text"
                  dir="auto"
                  value={unit}
                  onChange={(e) => setUnit(e.target.value)}
                  placeholder="دقیقه / صفحه / لیوان"
                  className="luxury-input text-center text-xs"
                />
              </div>
            </div>
          )}
        </div>
        <div ref={actionDockRef} className="habit-modal__action-dock flex items-center gap-2.5" data-visible={actionDockVisible} aria-hidden={!actionDockVisible} inert={!actionDockVisible}>
          {habit && (
            <ConfirmDeleteButton label="حذف عادت" description={`عادت «${habit.name}» و همهٔ ثبت‌های روزانهٔ آن حذف می‌شوند و بازگردانی ندارند. پشتیبان‌های قبلی باقی می‌مانند. ادامه می‌دهید؟`} onConfirm={handleDelete}
              onError={() => pushToast({ title: 'حذف انجام نشد', description: 'عادت ممکن است تغییر کرده باشد؛ آن را دوباره بررسی کنید.', tone: 'warning' })}
              className="flex h-11 w-11 items-center justify-center rounded-xl border border-[var(--danger)]/25 bg-[var(--danger)]/10 text-[var(--danger-fg)] hover:bg-[var(--danger)]/20">
              <Trash2 className="h-4 w-4" />
            </ConfirmDeleteButton>
          )}
          <button
            type="button"
            onClick={handleSave}
            className="btn-royal min-h-12 flex-1 rounded-xl px-4 py-3 text-sm font-bold shadow-[0_10px_28px_-16px_var(--accent)]"
          >
            {habit ? 'ذخیره تغییرات عادت' : 'تأیید و افزودن عادت'}
          </button>
        </div>
      </div>
    </ModalSheet>
  );
}
