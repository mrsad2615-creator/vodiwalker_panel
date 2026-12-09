import { useMemo, useState, type ReactNode } from 'react';
import { motion } from 'framer-motion';
import { useLiveQuery } from 'dexie-react-hooks';
import { CalendarDays, CheckCircle2, ChevronLeft, ChevronRight, Clock, Plus, Sparkles, Target } from '@/components/ui/icons';
import { useApp } from '@/context/AppContext';
import { db } from '@/lib/db';
import { addDays, formatJalaaliFull, getTodayKey } from '@/lib/date';
import { buildDayPlan } from '@/lib/planner';

const faDay = new Intl.DateTimeFormat('fa-IR', { weekday: 'long' });
const faNumber = (value: number) => value.toLocaleString('fa-IR');
const startOfWeek = (key: string) => {
  const date = new Date(`${key}T12:00:00`);
  const weekday = (date.getDay() + 6) % 7;
  return addDays(key, -weekday);
};

export function PlannerPage() {
  const today = getTodayKey();
  const [selectedDay, setSelectedDay] = useState(today);
  const [weekOffset, setWeekOffset] = useState(0);
  const { openCreateTask, openEditTask, setActiveTab } = useApp();
  const snapshot = useLiveQuery(async () => {
    const [tasks, sessions, settings] = await Promise.all([db.tasks.toArray(), db.focusSessions.toArray(), db.settings.get('default')]);
    return { tasks, sessions, settings };
  });
  const tasks = snapshot?.tasks ?? [];
  const sessions = snapshot?.sessions ?? [];
  const settings = snapshot?.settings;
  const weekStart = addDays(startOfWeek(today), weekOffset * 7);
  const days = useMemo(() => Array.from({ length: 7 }, (_, index) => addDays(weekStart, index)), [weekStart]);
  const plan = useMemo(() => buildDayPlan({
    tasks: tasks.filter((task) => !task.sample || settings?.sampleVisible === true),
    sessions: sessions.filter((session) => !session.sample || settings?.sampleVisible === true),
    todayKey: selectedDay,
    goalMinutes: settings?.dailyFocusGoalMinutes ?? 0,
  }), [tasks, sessions, selectedDay, settings?.dailyFocusGoalMinutes, settings?.sampleVisible]);
  const selectedTasks = tasks.filter((task) => !task.archived && task.dueDate === selectedDay && (!task.sample || settings?.sampleVisible === true));
  const doneCount = selectedTasks.filter((task) => task.status === 'completed').length;
  const openTasks = selectedTasks.filter((task) => task.status !== 'completed').sort((a, b) => {
    const order = { high: 0, medium: 1, low: 2 };
    return order[a.priority] - order[b.priority];
  });
  const plannedIds = new Set(plan.blocks.map((block) => block.taskId));
  const overflowIds = new Set(plan.overflow.map((block) => block.taskId));
  const tasksForDay = (day: string) => tasks.filter((task) => !task.archived && task.dueDate === day && task.status !== 'completed' && (!task.sample || settings?.sampleVisible === true));
  const totalMinutes = plan.blocks.reduce((sum, block) => sum + block.minutes, 0);

  return <main className="planner-page space-y-5 pb-8" aria-label="برنامه‌ریز هوشمند" data-testid="planner-page">
    <motion.header initial={{ opacity: 0, y: 12 }} animate={{ opacity: 1, y: 0 }} className="relative overflow-hidden rounded-[28px] border border-[var(--border-strong)] bg-[linear-gradient(140deg,var(--surface-2),var(--surface-1)_62%,var(--bg))] p-5">
      <div aria-hidden="true" className="pointer-events-none absolute -left-8 -top-12 h-40 w-40 rounded-full border border-[var(--border-strong)] opacity-40" />
      <div aria-hidden="true" className="pointer-events-none absolute -left-1 top-5 h-28 w-28 rounded-full border border-[var(--border)] opacity-60" />
      <div className="relative flex items-start justify-between gap-3">
        <div><span className="inline-flex items-center gap-1.5 rounded-full border border-[var(--border-strong)] bg-[var(--surface-1)] px-2.5 py-1 text-[10px] text-[var(--text-2)]"><Sparkles size={13} /> برنامه‌ریزی بر پایهٔ دادهٔ واقعی</span>
          <h1 className="mt-3 text-2xl font-bold tracking-tight text-[var(--text)]">برنامه‌ریز هوشمند</h1>
          <p className="mt-1 max-w-[29rem] text-xs leading-6 text-[var(--text-2)]">کارها را با ظرفیت تمرکز و موعدها کنار هم ببین؛ پیشنهادها قابل‌تغییرند و هیچ کاری بی‌اجازه زمان‌بندی نمی‌شود.</p>
        </div>
        <button type="button" onClick={() => openCreateTask({ defaultDueDate: selectedDay })} aria-label="افزودن کار به روز انتخاب‌شده" className="grid h-11 w-11 shrink-0 place-items-center rounded-2xl border border-[var(--border-strong)] bg-[var(--text)] text-[var(--bg)]"><Plus size={20} /></button>
      </div>
      <div className="relative mt-5 grid grid-cols-3 gap-2">
        <Metric icon={<Target size={15} />} label="ظرفیت روز" value={plan.capacityUnknown ? 'نامشخص' : `${faNumber(plan.capacityMinutes)} دقیقه`} />
        <Metric icon={<Clock size={15} />} label="پیشنهادشده" value={`${faNumber(totalMinutes)} دقیقه`} />
        <Metric icon={<CheckCircle2 size={15} />} label="انجام‌شده" value={`${faNumber(doneCount)} از ${faNumber(selectedTasks.length)}`} />
      </div>
    </motion.header>

    <section className="rounded-[24px] border border-[var(--border)] bg-[var(--surface-1)] p-4" aria-label="انتخاب هفته">
      <div className="mb-3 flex items-center justify-between">
        <div><p className="text-sm font-semibold text-[var(--text)]">نقشهٔ هفته</p><p className="mt-0.5 text-[10px] text-[var(--text-3)]">برای دیدن جزئیات، یک روز را انتخاب کن</p></div>
        <div className="flex gap-1">
          <button type="button" aria-label="هفتهٔ قبل" onClick={() => { setWeekOffset((value) => value - 1); setSelectedDay((day) => addDays(day, -7)); }} className="grid h-9 w-9 place-items-center rounded-xl border border-[var(--border)] text-[var(--text-2)]"><ChevronRight size={17} /></button>
          <button type="button" aria-label="هفتهٔ بعد" onClick={() => { setWeekOffset((value) => value + 1); setSelectedDay((day) => addDays(day, 7)); }} className="grid h-9 w-9 place-items-center rounded-xl border border-[var(--border)] text-[var(--text-2)]"><ChevronLeft size={17} /></button>
        </div>
      </div>
      <div className="grid grid-cols-7 gap-1.5">
        {days.map((day) => {
          const date = new Date(`${day}T12:00:00`);
          const count = tasksForDay(day).length;
          const active = selectedDay === day;
          return <button key={day} type="button" aria-pressed={active} onClick={() => setSelectedDay(day)} className="flex min-h-[78px] flex-col items-center justify-center gap-1 rounded-2xl border px-1 transition-colors" style={{ borderColor: active ? 'var(--text)' : 'var(--border)', background: active ? 'var(--surface-3)' : 'var(--surface-1)', color: active ? 'var(--text)' : 'var(--text-2)' }}>
            <span className="text-[9px]">{faDay.format(date).replace('شنبه','ش').replace('یکشنبه','ی').replace('دوشنبه','د').replace('سه‌شنبه','س').replace('چهارشنبه','چ').replace('پنجشنبه','پ').replace('جمعه','ج')}</span>
            <span className="text-sm font-bold">{new Intl.DateTimeFormat('fa-IR', { day: 'numeric' }).format(date)}</span>
            <span className="h-1.5 min-w-1.5 rounded-full" style={{ background: count ? 'var(--text-2)' : 'transparent' }} aria-label={count ? `${faNumber(count)} کار باز` : undefined} />
          </button>;
        })}
      </div>
      <div className="mt-3 flex items-center justify-between border-t border-[var(--border)] pt-3 text-[10px] text-[var(--text-3)]"><span className="inline-flex items-center gap-1"><CalendarDays size={13} />{formatJalaaliFull(selectedDay).compact}</span><button type="button" onClick={() => { setWeekOffset(0); setSelectedDay(today); }} className="min-h-9 rounded-lg px-2 text-[var(--text)]">رفتن به امروز</button></div>
    </section>

    <section className="space-y-3" aria-label="برنامهٔ روز انتخاب‌شده">
      <div className="flex items-end justify-between gap-2"><div><p className="text-sm font-semibold text-[var(--text)]">قدم‌های این روز</p><p className="mt-1 text-[10px] text-[var(--text-3)]">{plan.capacityNote}</p></div><button type="button" onClick={() => openCreateTask({ defaultDueDate: selectedDay })} className="inline-flex min-h-10 items-center gap-1 rounded-xl border border-[var(--border)] px-3 text-[10px] text-[var(--text)]"><Plus size={14} /> کار تازه</button></div>
      {openTasks.length ? <div className="space-y-2">{openTasks.map((task, index) => {
        const inPlan = plannedIds.has(task.id);
        const over = overflowIds.has(task.id);
        return <motion.button key={task.id} type="button" initial={{ opacity: 0, y: 8 }} animate={{ opacity: 1, y: 0 }} transition={{ delay: Math.min(index * .035, .2) }} onClick={() => openEditTask(task)} className="flex w-full items-center gap-3 rounded-2xl border border-[var(--border)] bg-[var(--surface-1)] p-3 text-right hover:bg-[var(--surface-2)]">
          <span className="grid h-9 w-9 shrink-0 place-items-center rounded-xl border border-[var(--border)] text-[var(--text-2)]">{inPlan ? <Clock size={16} /> : <CalendarDays size={16} />}</span>
          <span className="min-w-0 flex-1"><span className="block truncate text-xs font-semibold text-[var(--text)]">{task.title}</span><span className="mt-1 block text-[10px] text-[var(--text-3)]">{inPlan ? `${faNumber(plan.blocks.find((block) => block.taskId === task.id)?.minutes ?? 0)} دقیقه · پیشنهاد بر پایهٔ ${plan.blocks.find((block) => block.taskId === task.id)?.estimateSource === 'history' ? 'سابقهٔ تمرکز' : plan.blocks.find((block) => block.taskId === task.id)?.estimateSource === 'self' ? 'تخمین خودت' : 'تخمین اولیه'}` : over ? 'فراتر از ظرفیت تخمینی؛ جابه‌جایی با تصمیم تو' : 'در برنامهٔ پیشنهادی جا نشده'}</span></span>
          <span className="rounded-full border border-[var(--border)] px-2 py-1 text-[9px] text-[var(--text-2)]">{task.priority === 'high' ? 'بالا' : task.priority === 'medium' ? 'میانه' : 'کم'}</span>
        </motion.button>;
      })}</div> : <div className="rounded-2xl border border-dashed border-[var(--border-strong)] bg-[var(--surface-1)] p-5 text-center"><p className="text-xs font-medium text-[var(--text)]">این روز فعلاً خلوت است</p><p className="mt-1 text-[10px] leading-5 text-[var(--text-3)]">می‌توانی کار تازه‌ای اضافه کنی یا روز دیگری را در نقشهٔ هفته ببینی.</p><button type="button" onClick={() => openCreateTask({ defaultDueDate: selectedDay })} className="mt-3 min-h-10 rounded-xl bg-[var(--text)] px-4 text-[10px] font-semibold text-[var(--bg)]">ساخت کار برای این روز</button></div>}
      {plan.capacityUnknown && <aside className="rounded-xl border border-[var(--border)] bg-[var(--surface-2)] p-3 text-[10px] leading-5 text-[var(--text-2)]">ظرفیت هنوز با دادهٔ کافی اندازه‌گیری نشده؛ این پیشنهاد قطعی نیست. با ثبت چند جلسهٔ تمرکز، برآورد شخصی‌تر می‌شود.<button type="button" onClick={() => setActiveTab('focus')} className="mr-1 font-semibold text-[var(--text)]">شروع تمرکز</button></aside>}
    </section>
  </main>;
}

function Metric({ icon, label, value }: { icon: ReactNode; label: string; value: string }) {
  return <div className="rounded-2xl border border-[var(--border)] bg-[var(--surface-1)] px-2 py-3 text-center"><span className="mx-auto grid h-7 w-7 place-items-center rounded-lg bg-[var(--surface-3)] text-[var(--text-2)]">{icon}</span><span className="mt-1 block text-[9px] text-[var(--text-3)]">{label}</span><span className="mt-1 block text-[10px] font-semibold text-[var(--text)]">{value}</span></div>;
}
