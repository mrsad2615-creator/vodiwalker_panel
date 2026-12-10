import { useMemo, useState, type ReactNode } from 'react';
import { motion } from 'framer-motion';
import { useLiveQuery } from 'dexie-react-hooks';
import { BookOpen, CalendarDays, CheckCircle2, ChevronLeft, ChevronRight, Clock, Plus, Sparkles, Target } from '@/components/ui/icons';
import { useApp } from '@/context/AppContext';
import { db, updateSettings } from '@/lib/db';
import { addDays, formatJalaaliFull, getTodayKey } from '@/lib/date';
import { buildDayPlan } from '@/lib/planner';
import type { FocusSession, StudyCard, StudyCourse, StudyRoutine, Task } from '@/types/domain';
import { dueStudyCards, gradeStudyCard, type ReviewRating } from '@/lib/studyReview';

const EMPTY_TASKS: Task[] = [];
const EMPTY_SESSIONS: FocusSession[] = [];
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
  const [routineTitle, setRoutineTitle] = useState('');
  const [routineMinutes, setRoutineMinutes] = useState(25);
  const [routineDays, setRoutineDays] = useState<number[]>([0, 1, 2, 3, 4, 5, 6]);
  const [routineSaving, setRoutineSaving] = useState(false);
  const [view, setView] = useState<'overview' | 'review' | 'library'>('overview');
  const [courseTitle, setCourseTitle] = useState('');
  const [examDate, setExamDate] = useState('');
  const [cardCourseId, setCardCourseId] = useState('');
  const [cardQuestion, setCardQuestion] = useState('');
  const [cardAnswer, setCardAnswer] = useState('');
  const [cardRevealed, setCardRevealed] = useState(false);
  const [reviewedThisVisit, setReviewedThisVisit] = useState(0);
  const { openCreateTask, openEditTask, setActiveTab, setFocusDurations, setFocusMode } = useApp();
  const snapshot = useLiveQuery(async () => {
    const [tasks, sessions, settings] = await Promise.all([db.tasks.toArray(), db.focusSessions.toArray(), db.settings.get('default')]);
    return { tasks, sessions, settings };
  });
  const tasks = snapshot?.tasks ?? EMPTY_TASKS;
  const sessions = snapshot?.sessions ?? EMPTY_SESSIONS;
  const settings = snapshot?.settings;
  const studyCourses = settings?.studyCourses ?? [];
  const studyCards = settings?.studyCards ?? [];
  const dueCards = dueStudyCards(studyCards, today);
  const activeCard = dueCards[0];
  const cardsDueToday = dueCards.length;
  const reviewToday = studyCards.filter((card) => card.lastReviewedDate === today).length;
  const upcomingExams = studyCourses.filter((course) => course.examDate && course.examDate >= today).sort((a, b) => (a.examDate ?? '').localeCompare(b.examDate ?? ''));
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
  const selectedDate = new Date(`${selectedDay}T12:00:00`);
  const weekday = (selectedDate.getDay() + 6) % 7;
  const studyRoutines = settings?.studyRoutines ?? [];
  const todaysRoutines = studyRoutines.filter((routine) => routine.enabled && routine.days.includes(weekday));
  const studyMinutes = sessions.filter((session) => session.dateKey === selectedDay && (!session.sample || settings?.sampleVisible === true)).reduce((sum, session) => sum + session.durationMinutes, 0);
  const addStudyRoutine = async () => {
    const title = routineTitle.trim();
    if (!title || !routineDays.length) return;
    setRoutineSaving(true);
    const routine: StudyRoutine = { id: `study-${crypto.randomUUID()}`, title, subject: '', minutes: routineMinutes, days: routineDays, enabled: true };
    try {
      const latest = await db.settings.get('default');
      await updateSettings({ studyRoutines: [...(latest?.studyRoutines ?? []), routine] });
      setRoutineTitle('');
    } finally { setRoutineSaving(false); }
  };
  const toggleRoutine = async (routine: StudyRoutine) => {
    await updateSettings({ studyRoutines: studyRoutines.map((item) => item.id === routine.id ? { ...item, enabled: !item.enabled } : item) });
  };
  const startStudySession = (minutes: number) => {
    setFocusMode('pomodoro');
    setFocusDurations(minutes, 5, 15);
    setActiveTab('focus');
  };
  const saveCourses = async (next: StudyCourse[]) => updateSettings({ studyCourses: next });
  const saveCards = async (next: StudyCard[]) => updateSettings({ studyCards: next });
  const addCourse = async () => {
    const title = courseTitle.trim();
    if (!title) return;
    const course: StudyCourse = { id: `course-${crypto.randomUUID()}`, title, examDate: examDate || null, createdAt: new Date().toISOString() };
    const latest = await db.settings.get('default');
    await saveCourses([...(latest?.studyCourses ?? []), course]);
    setCourseTitle(''); setExamDate('');
  };
  const addCard = async () => {
    const question = cardQuestion.trim(); const answer = cardAnswer.trim();
    if (!question || !answer) return;
    const card: StudyCard = { id: `card-${crypto.randomUUID()}`, courseId: cardCourseId || null, question, answer, dueDate: today, intervalDays: 0, repetitions: 0, lastReviewedDate: null, createdAt: new Date().toISOString() };
    const latest = await db.settings.get('default');
    await saveCards([...(latest?.studyCards ?? []), card]);
    setCardQuestion(''); setCardAnswer(''); setView('review'); setCardRevealed(false);
  };
  const rateCard = async (rating: ReviewRating) => {
    if (!activeCard) return;
    const latest = await db.settings.get('default');
    const cards = latest?.studyCards ?? [];
    await saveCards(cards.map((card) => card.id === activeCard.id ? gradeStudyCard(card, rating, today) : card));
    setReviewedThisVisit((count) => count + 1); setCardRevealed(false);
  };
  const removeCourse = async (course: StudyCourse) => {
    const latest = await db.settings.get('default');
    await saveCourses((latest?.studyCourses ?? []).filter((item) => item.id !== course.id));
    await saveCards((latest?.studyCards ?? []).map((card) => card.courseId === course.id ? { ...card, courseId: null } : card));
  };
  const removeCard = async (card: StudyCard) => {
    const latest = await db.settings.get('default');
    await saveCards((latest?.studyCards ?? []).filter((item) => item.id !== card.id));
  };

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

    <nav className="grid grid-cols-3 gap-1 rounded-2xl border border-[var(--border)] bg-[var(--surface-1)] p-1" aria-label="ابزارهای برنامه‌ریزی">
      {([{ id: 'overview', label: 'روز و روتین' }, { id: 'review', label: `مرور ${cardsDueToday ? `· ${faNumber(cardsDueToday)}` : ''}` }, { id: 'library', label: 'درس‌ها و کارت‌ها' }] as const).map((item) => <button key={item.id} type="button" aria-current={view === item.id ? 'page' : undefined} onClick={() => { setView(item.id); setCardRevealed(false); }} className="min-h-11 rounded-xl px-2 text-[10px] font-semibold transition-colors" style={{ background: view === item.id ? 'var(--surface-3)' : 'transparent', color: view === item.id ? 'var(--text)' : 'var(--text-3)' }}>{item.label}</button>)}
    </nav>
    {view === 'overview' && <>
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

    <section className="relative overflow-hidden rounded-[26px] border border-[var(--border-strong)] bg-[linear-gradient(145deg,var(--surface-2),var(--surface-1)_70%)] p-4" aria-label="مطالعه و تکرار روزانه">
      <div className="flex items-center justify-between gap-3"><div className="flex items-center gap-3"><span className="grid h-11 w-11 place-items-center rounded-2xl border border-[var(--border-strong)] bg-[var(--surface-1)] text-[var(--text)]"><BookOpen size={20} /></span><div><p className="text-sm font-bold text-[var(--text)]">مسیر مطالعه</p><p className="mt-1 text-[10px] text-[var(--text-3)]">روتین‌های تکرارشونده، جلسهٔ تمرکز و پیشرفت واقعی</p></div></div><span className="rounded-full border border-[var(--border)] px-2.5 py-1 text-[10px] text-[var(--text-2)]">تمرکز ثبت‌شده · {faNumber(studyMinutes)} دقیقه</span></div>
      <div className="mt-4 grid grid-cols-3 gap-2">{[25, 45, 60].map((minutes) => <button key={minutes} type="button" onClick={() => startStudySession(minutes)} className="group min-h-[70px] rounded-2xl border border-[var(--border)] bg-[var(--surface-1)] px-2 py-2 text-center transition-transform active:scale-[.98]"><span className="block text-sm font-bold text-[var(--text)]">{faNumber(minutes)}</span><span className="mt-1 block text-[9px] text-[var(--text-3)]">دقیقه مطالعه</span></button>)}</div>
      <p className="mt-2 text-[10px] leading-5 text-[var(--text-3)]">با انتخاب مدت، تایمر تمرکز آماده می‌شود؛ شروع آن با لمس دکمهٔ شروع در بخش تمرکز است.</p>
      <div className="mt-4 border-t border-[var(--border)] pt-4"><p className="text-xs font-semibold text-[var(--text)]">تکرار روزانه و هفتگی</p><p className="mt-1 text-[10px] leading-5 text-[var(--text-3)]">یک روتین بساز تا در روزهای انتخابی اینجا یادآوری شود. این بخش اعلان خودکار نمی‌فرستد.</p>
        <div className="mt-3 flex gap-2"><input aria-label="نام روتین مطالعه" value={routineTitle} onChange={(event) => setRoutineTitle(event.target.value)} placeholder="مثلاً مرور واژگان انگلیسی" maxLength={70} className="luxury-input min-h-11 min-w-0 flex-1 text-xs" /><select aria-label="مدت روتین مطالعه" value={routineMinutes} onChange={(event) => setRoutineMinutes(Number(event.target.value))} className="luxury-input w-[6.5rem] text-xs"><option value={15}>۱۵ دقیقه</option><option value={25}>۲۵ دقیقه</option><option value={45}>۴۵ دقیقه</option><option value={60}>۶۰ دقیقه</option></select></div>
        <div className="mt-3 flex flex-wrap gap-1.5" role="group" aria-label="روزهای تکرار روتین">{['د', 'س', 'چ', 'پ', 'ج', 'ش', 'ی'].map((label, index) => { const checked = routineDays.includes(index); return <button key={label} type="button" aria-pressed={checked} aria-label={`تکرار ${['دوشنبه', 'سه‌شنبه', 'چهارشنبه', 'پنجشنبه', 'جمعه', 'شنبه', 'یکشنبه'][index]}`} onClick={() => setRoutineDays((days) => checked ? days.filter((day) => day !== index) : [...days, index].sort())} className="grid h-9 w-9 place-items-center rounded-xl border text-[10px]" style={{ borderColor: checked ? 'var(--text)' : 'var(--border)', background: checked ? 'var(--surface-3)' : 'var(--surface-1)', color: 'var(--text)' }}>{label}</button>; })}</div>
        <button type="button" disabled={!routineTitle.trim() || !routineDays.length || routineSaving} onClick={() => void addStudyRoutine()} className="mt-3 min-h-11 w-full rounded-xl bg-[var(--text)] px-4 text-xs font-semibold text-[var(--bg)] disabled:opacity-45">{routineSaving ? 'در حال ذخیره…' : 'افزودن روتین تکرارشونده'}</button>
      </div>
      {todaysRoutines.length > 0 && <div className="mt-4 space-y-2" aria-label="روتین‌های مطالعهٔ امروز">{todaysRoutines.map((routine) => <div key={routine.id} className="flex items-center gap-3 rounded-2xl border border-[var(--border)] bg-[var(--surface-1)] p-3"><span className="grid h-9 w-9 place-items-center rounded-xl bg-[var(--surface-3)] text-[var(--text-2)]"><BookOpen size={16} /></span><span className="min-w-0 flex-1"><span className="block truncate text-xs font-semibold text-[var(--text)]">{routine.title}</span><span className="mt-1 block text-[10px] text-[var(--text-3)]">تکرار امروز · {faNumber(routine.minutes)} دقیقه</span></span><button type="button" onClick={() => startStudySession(routine.minutes)} className="min-h-10 rounded-xl border border-[var(--border-strong)] px-3 text-[10px] font-semibold text-[var(--text)]">آماده‌سازی</button><button type="button" aria-label={`خاموش‌کردن روتین ${routine.title}`} onClick={() => void toggleRoutine(routine)} className="grid h-9 w-9 place-items-center rounded-xl border border-[var(--border)] text-[var(--text-2)]"><CheckCircle2 size={16} /></button></div>)}</div>}
      {studyRoutines.length > 0 && <details className="mt-3 rounded-xl border border-[var(--border)] bg-[var(--surface-1)] p-3"><summary className="cursor-pointer text-[10px] font-medium text-[var(--text-2)]">مدیریت روتین‌ها ({faNumber(studyRoutines.length)})</summary><div className="mt-2 space-y-2">{studyRoutines.map((routine) => <div key={routine.id} className="flex items-center justify-between gap-2 text-[10px] text-[var(--text-2)]"><span>{routine.title} · {faNumber(routine.minutes)} دقیقه</span><button type="button" aria-pressed={routine.enabled} onClick={() => void toggleRoutine(routine)} className="min-h-9 rounded-lg border border-[var(--border)] px-2">{routine.enabled ? 'فعال' : 'خاموش'}</button></div>)}</div></details>}
    </section>
    </>}

    {view === 'review' && <section className="space-y-4" aria-label="مرور فاصله‌دار">
      <div className="rounded-[26px] border border-[var(--border-strong)] bg-[linear-gradient(145deg,var(--surface-2),var(--surface-1))] p-5"><span className="text-[10px] text-[var(--text-3)]">تمرین بازیابی از حافظه</span><h2 className="mt-2 text-lg font-bold text-[var(--text)]">مرور فاصله‌دار</h2><p className="mt-1 text-xs leading-6 text-[var(--text-2)]">اول پاسخ را بدون نگاه‌کردن به کتاب به یاد بیاور؛ سپس کارت را برگردان و میزان یادآوری را صادقانه ثبت کن.</p><div className="mt-4 flex justify-between text-[10px] text-[var(--text-3)]"><span>ماندهٔ امروز: {faNumber(dueCards.length)}</span><span>مرورشده امروز: {faNumber(reviewToday)} · این نشست: {faNumber(reviewedThisVisit)}</span></div><div className="mt-2 h-2 overflow-hidden rounded-full bg-[var(--surface-3)]"><div className="h-full rounded-full bg-[var(--text)] transition-all" style={{ width: `${studyCards.length ? Math.min(100, reviewToday / studyCards.length * 100) : 0}%` }} /></div><details className="mt-4 border-t border-[var(--border)] pt-3"><summary className="cursor-pointer text-[10px] font-medium text-[var(--text-2)]">مبنای آموزشی این روش</summary><p className="mt-2 text-[10px] leading-6 text-[var(--text-3)]">مرور پژوهش Dunlosky و همکاران، آزمون‌گیری از خود و پخش‌کردن مرورها در زمان را از روش‌های با پشتوانهٔ قوی‌تر گزارش می‌کند. فاصله‌های این ابزار برنامهٔ ساده و شفاف‌اند، نه پیش‌بینی هوش مصنوعی یا تضمین نمره.</p><a href="https://pubmed.ncbi.nlm.nih.gov/26173288/" target="_blank" rel="noreferrer" className="mt-1 inline-block min-h-9 text-[10px] font-semibold text-[var(--text)]">مشاهدهٔ مرور پژوهشی PubMed</a></details></div>
      {activeCard ? <motion.article key={activeCard.id} initial={{ opacity: 0, y: 8 }} animate={{ opacity: 1, y: 0 }} className="rounded-[26px] border border-[var(--border-strong)] bg-[var(--surface-1)] p-5"><div className="flex items-center justify-between gap-2"><span className="rounded-full border border-[var(--border)] px-2.5 py-1 text-[10px] text-[var(--text-2)]">{studyCourses.find((course) => course.id === activeCard.courseId)?.title ?? 'یادداشت آزاد'}</span><span className="text-[10px] text-[var(--text-3)]">مرحلهٔ {faNumber(activeCard.repetitions + 1)}</span></div><p className="mt-5 text-[10px] text-[var(--text-3)]">پرسش</p><h3 className="mt-2 text-base font-semibold leading-8 text-[var(--text)]">{activeCard.question}</h3>{cardRevealed ? <div className="mt-5 rounded-2xl border border-[var(--border)] bg-[var(--surface-2)] p-4"><p className="text-[10px] text-[var(--text-3)]">پاسخ</p><p className="mt-2 whitespace-pre-wrap text-sm leading-7 text-[var(--text)]">{activeCard.answer}</p></div> : <button type="button" onClick={() => setCardRevealed(true)} className="mt-5 min-h-12 w-full rounded-xl bg-[var(--text)] px-4 text-xs font-semibold text-[var(--bg)]">نمایش پاسخ</button>}{cardRevealed && <div className="mt-4 grid grid-cols-3 gap-2"><RateButton label="سخت بود" note="فردا دوباره" onClick={() => void rateCard('again')} /><RateButton label="به‌زحمت" note="فاصلهٔ کوتاه" onClick={() => void rateCard('hard')} /><RateButton label="بلد بودم" note="فاصلهٔ بیشتر" onClick={() => void rateCard('good')} /></div>}<p className="mt-3 text-[9px] leading-5 text-[var(--text-3)]">برنامهٔ مرور شفاف و قابل‌پیش‌بینی است؛ پاسخ‌ها و کارت‌ها فقط روی همین دستگاه ذخیره می‌شوند.</p></motion.article> : <div className="rounded-[26px] border border-dashed border-[var(--border-strong)] bg-[var(--surface-1)] p-6 text-center"><CheckCircle2 className="mx-auto text-[var(--text-2)]" size={26} /><h3 className="mt-3 text-sm font-semibold text-[var(--text)]">مرورهای سررسیدشده تمام شد</h3><p className="mt-1 text-xs leading-6 text-[var(--text-3)]">مرورهای بعدی طبق فاصلهٔ انتخابی برای روزهای آینده برنامه‌ریزی شده‌اند.</p><button type="button" onClick={() => setView('library')} className="mt-4 min-h-11 rounded-xl border border-[var(--border-strong)] px-4 text-xs text-[var(--text)]">ساخت کارت یادآوری</button></div>}
    </section>}

    {view === 'library' && <section className="space-y-4" aria-label="درس‌ها و کارت‌های یادآوری">
      <div className="rounded-[26px] border border-[var(--border-strong)] bg-[var(--surface-1)] p-4"><h2 className="text-sm font-bold text-[var(--text)]">درس‌ها و آزمون‌ها</h2><p className="mt-1 text-[10px] leading-5 text-[var(--text-3)]">درس‌ها را اضافه کن؛ تاریخ آزمون برای شمارش معکوس محلی استفاده می‌شود.</p><div className="mt-3 grid grid-cols-1 gap-2 sm:grid-cols-[1fr_auto]"><input aria-label="نام درس" value={courseTitle} onChange={(event) => setCourseTitle(event.target.value)} placeholder="مثلاً فیزیولوژی" maxLength={60} className="luxury-input min-h-11 text-xs" /><div className="flex gap-2"><input aria-label="تاریخ آزمون" type="date" min={today} value={examDate} onChange={(event) => setExamDate(event.target.value)} className="luxury-input min-h-11 min-w-0 flex-1 text-xs" /><button type="button" disabled={!courseTitle.trim()} onClick={() => void addCourse()} className="min-h-11 rounded-xl bg-[var(--text)] px-4 text-xs font-semibold text-[var(--bg)] disabled:opacity-40">افزودن درس</button></div></div>
        {studyCourses.length > 0 ? <div className="mt-3 space-y-2">{upcomingExams.map((course) => { const daysLeft = Math.max(0, Math.round((new Date(`${course.examDate}T12:00:00`).getTime() - new Date(`${today}T12:00:00`).getTime()) / 86400000)); return <CourseRow key={course.id} course={course} dueCards={studyCards.filter((card) => card.courseId === course.id).length} daysLeft={daysLeft} onRemove={() => void removeCourse(course)} />; })}{studyCourses.filter((course) => !course.examDate || course.examDate < today).map((course) => <CourseRow key={course.id} course={course} dueCards={studyCards.filter((card) => card.courseId === course.id).length} onRemove={() => void removeCourse(course)} />)}</div> : <p className="mt-3 rounded-xl bg-[var(--surface-2)] p-3 text-[10px] text-[var(--text-3)]">هنوز درسی اضافه نشده؛ کارت‌ها را هم می‌توانی بدون درس بسازی.</p>}
      </div>
      <div className="rounded-[26px] border border-[var(--border-strong)] bg-[var(--surface-1)] p-4"><h2 className="text-sm font-bold text-[var(--text)]">کارت پرسش و پاسخ</h2><p className="mt-1 text-[10px] leading-5 text-[var(--text-3)]">به‌جای دوباره‌خوانی، خودت را امتحان کن. کارت‌ها با فاصلهٔ زمانی مرور می‌شوند.</p><div className="mt-3 space-y-2"><select aria-label="درس کارت" value={cardCourseId} onChange={(event) => setCardCourseId(event.target.value)} className="luxury-input min-h-11 w-full text-xs"><option value="">بدون دسته‌بندی درسی</option>{studyCourses.map((course) => <option key={course.id} value={course.id}>{course.title}</option>)}</select><textarea aria-label="پرسش کارت" value={cardQuestion} onChange={(event) => setCardQuestion(event.target.value)} placeholder="پرسش یا نکته‌ای که باید از حافظه بازیابی کنی" rows={2} maxLength={400} className="luxury-input w-full resize-y text-xs leading-6" /><textarea aria-label="پاسخ کارت" value={cardAnswer} onChange={(event) => setCardAnswer(event.target.value)} placeholder="پاسخ کوتاه و دقیق" rows={2} maxLength={800} className="luxury-input w-full resize-y text-xs leading-6" /><button type="button" disabled={!cardQuestion.trim() || !cardAnswer.trim()} onClick={() => void addCard()} className="min-h-11 w-full rounded-xl bg-[var(--text)] px-4 text-xs font-semibold text-[var(--bg)] disabled:opacity-40">ذخیرهٔ کارت و رفتن به مرور</button></div>
        <div className="mt-4 space-y-2">{studyCards.map((card) => <article key={card.id} className="flex items-center gap-3 rounded-2xl border border-[var(--border)] bg-[var(--surface-2)] p-3"><span className="min-w-0 flex-1"><span className="block truncate text-xs font-medium text-[var(--text)]">{card.question}</span><span className="mt-1 block text-[9px] text-[var(--text-3)]">{studyCourses.find((course) => course.id === card.courseId)?.title ?? 'یادداشت آزاد'} · {card.dueDate <= today ? 'آمادهٔ مرور' : `مرور بعدی ${formatJalaaliFull(card.dueDate).compact}`}</span></span><button type="button" aria-label="حذف کارت" onClick={() => void removeCard(card)} className="min-h-10 rounded-lg border border-[var(--border)] px-3 text-[10px] text-[var(--text-2)]">حذف</button></article>)}{studyCards.length === 0 && <p className="rounded-xl bg-[var(--surface-2)] p-3 text-[10px] text-[var(--text-3)]">هنوز کارتی نداری. اولین پرسش و پاسخ را بالا بساز.</p>}</div>
      </div>
    </section>}
    </main>;
}

function Metric({ icon, label, value }: { icon: ReactNode; label: string; value: string }) {
  return <div className="rounded-2xl border border-[var(--border)] bg-[var(--surface-1)] px-2 py-3 text-center"><span className="mx-auto grid h-7 w-7 place-items-center rounded-lg bg-[var(--surface-3)] text-[var(--text-2)]">{icon}</span><span className="mt-1 block text-[9px] text-[var(--text-3)]">{label}</span><span className="mt-1 block text-[10px] font-semibold text-[var(--text)]">{value}</span></div>;
}

function RateButton({ label, note, onClick }: { label: string; note: string; onClick: () => void }) {
  return <button type="button" onClick={onClick} className="min-h-[58px] rounded-xl border border-[var(--border-strong)] bg-[var(--surface-1)] px-2 py-2 text-center hover:bg-[var(--surface-2)]"><span className="block text-[10px] font-semibold text-[var(--text)]">{label}</span><span className="mt-1 block text-[8px] text-[var(--text-3)]">{note}</span></button>;
}

function CourseRow({ course, dueCards, daysLeft, onRemove }: { course: StudyCourse; dueCards: number; daysLeft?: number; onRemove: () => void }) {
  return <div className="flex items-center gap-3 rounded-2xl border border-[var(--border)] bg-[var(--surface-2)] p-3"><span className="grid h-9 w-9 shrink-0 place-items-center rounded-xl border border-[var(--border)] text-[var(--text-2)]"><BookOpen size={16} /></span><span className="min-w-0 flex-1"><span className="block truncate text-xs font-semibold text-[var(--text)]">{course.title}</span><span className="mt-1 block text-[9px] text-[var(--text-3)]">{course.examDate ? daysLeft === undefined ? `تاریخ آزمون: ${formatJalaaliFull(course.examDate).compact}` : daysLeft === 0 ? 'آزمون امروز' : `${faNumber(daysLeft)} روز تا آزمون` : 'بدون تاریخ آزمون'} · {faNumber(dueCards)} کارت مرور</span></span><button type="button" aria-label={`حذف درس ${course.title}`} onClick={onRemove} className="grid h-9 w-9 place-items-center rounded-lg border border-[var(--border)] text-xs text-[var(--text-2)]">×</button></div>;
}
