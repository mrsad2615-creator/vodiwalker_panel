import { useMemo, useState, type ReactNode } from 'react';
import { m } from 'framer-motion';
import { useLiveQuery } from 'dexie-react-hooks';
import { BookOpen, CalendarDays, CheckCircle2, ChevronLeft, ChevronRight, Clock, Plus, Sparkles, Target } from '@/components/ui/icons';
import { useApp } from '@/context/AppContext';
import { createTask, db, updateSettings, updateTask } from '@/lib/db';
import { addDays, formatJalaaliFull, getTodayKey } from '@/lib/date';
import { buildDayPlan, buildWeekLoad, getPlannerWeekStart, schedulePlan } from '@/lib/planner';
import type { FocusSession, StudyCard, StudyCourse, StudyRoutine, Task } from '@/types/domain';
import { dueStudyCards, gradeStudyCard, type ReviewRating } from '@/lib/studyReview';
import { buildExamRevisionPlan } from '@/lib/examRevisionPlan';

const EMPTY_TASKS: Task[] = [];
const EMPTY_SESSIONS: FocusSession[] = [];
const faDay = new Intl.DateTimeFormat('fa-IR', { weekday: 'long' });
const faNumber = (value: number) => value.toLocaleString('fa-IR');
export function PlannerPage() {
  const today = getTodayKey();
  const [selectedDay, setSelectedDay] = useState(today);
  const [weekOffset, setWeekOffset] = useState(0);
  const [planningDayStart, setPlanningDayStart] = useState(() => {
    try { return /^([01]\d|2[0-3]):[0-5]\d$/.test(localStorage.getItem('kairos-planner-day-start') ?? '') ? localStorage.getItem('kairos-planner-day-start')! : '09:00'; }
    catch { return '09:00'; }
  });
  const [routineTitle, setRoutineTitle] = useState('');
  const [routineMinutes, setRoutineMinutes] = useState(25);
  const [routineDays, setRoutineDays] = useState<number[]>([0, 1, 2, 3, 4, 5, 6]);
  const [routineSaving, setRoutineSaving] = useState(false);
  const [view, setView] = useState<'overview' | 'review' | 'quiz' | 'library'>('overview');
  const [courseTitle, setCourseTitle] = useState('');
  const [examDate, setExamDate] = useState('');
  const [revisionBusyId, setRevisionBusyId] = useState<string | null>(null);
  const [cardCourseId, setCardCourseId] = useState('');
  const [reviewCourseId, setReviewCourseId] = useState('');
  const [cardQuestion, setCardQuestion] = useState('');
  const [cardAnswer, setCardAnswer] = useState('');
  const [cardRevealed, setCardRevealed] = useState(false);
  const [reviewedThisVisit, setReviewedThisVisit] = useState(0);
  const [quizAnswer, setQuizAnswer] = useState<string | null>(null);
  const [quizScore, setQuizScore] = useState(0);
  const { openCreateTask, openEditTask, setActiveTab, setChronoConfig, setFocusDurations, setFocusLinkedTask, setFocusMode, startOrResumeFocus, focus, pushToast } = useApp();
  const snapshot = useLiveQuery(async () => {
    const [tasks, sessions, settings] = await Promise.all([db.tasks.toArray(), db.focusSessions.toArray(), db.settings.get('default')]);
    return { tasks, sessions, settings };
  });
  const tasks = snapshot?.tasks ?? EMPTY_TASKS;
  const sessions = snapshot?.sessions ?? EMPTY_SESSIONS;
  const settings = snapshot?.settings;
  const studyCourses = settings?.studyCourses ?? [];
  const studyCards = settings?.studyCards ?? [];
  const dueCards = dueStudyCards(studyCards, today).filter((card) => !reviewCourseId || card.courseId === reviewCourseId);
  const activeCard = dueCards[0];
  const quizOptions = (() => {
    if (!activeCard) return [];
    const distractors = [...new Set(studyCards.filter((card) => card.id !== activeCard.id && card.answer !== activeCard.answer && (!reviewCourseId || card.courseId === reviewCourseId)).map((card) => card.answer))].slice(0, 3);
    const options = [activeCard.answer, ...distractors];
    const shift = activeCard.id.split('').reduce((sum, char) => sum + char.charCodeAt(0), 0) % options.length;
    return options.map((_, index) => options[(index + shift) % options.length]);
  })();
  const cardsDueToday = dueCards.length;
  const reviewToday = studyCards.filter((card) => card.lastReviewedDate === today).length;
  const upcomingExams = studyCourses.filter((course) => course.examDate && course.examDate >= today).sort((a, b) => (a.examDate ?? '').localeCompare(b.examDate ?? ''));
  const weekStart = addDays(getPlannerWeekStart(today), weekOffset * 7);
  const days = useMemo(() => Array.from({ length: 7 }, (_, index) => addDays(weekStart, index)), [weekStart]);
  const weekLoad = useMemo(() => buildWeekLoad(tasks, sessions, days, settings?.sampleVisible === true), [tasks, sessions, days, settings?.sampleVisible]);
  const maxWeekTasks = Math.max(1, ...weekLoad.map((point) => point.openTasks + point.completedTasks));
  const plan = useMemo(() => buildDayPlan({
    tasks: tasks.filter((task) => !task.sample || settings?.sampleVisible === true),
    sessions: sessions.filter((session) => !session.sample || settings?.sampleVisible === true),
    todayKey: selectedDay,
    goalMinutes: settings?.dailyFocusGoalMinutes ?? 0,
  }), [tasks, sessions, selectedDay, settings?.dailyFocusGoalMinutes, settings?.sampleVisible]);
  const sameDayPlan = useMemo(() => ({
    ...plan,
    blocks: plan.blocks.filter((block) => tasks.some((task) => task.id === block.taskId && task.dueDate === selectedDay)),
  }), [plan, tasks, selectedDay]);
  const suggestedTimes = useMemo(() => schedulePlan(sameDayPlan, new Map(tasks.map((task) => [task.id, task.plannedStartTime ?? null])), planningDayStart), [sameDayPlan, tasks, planningDayStart]);
  const suggestedTimeById = new Map(suggestedTimes.scheduled.map((item) => [item.taskId, item.startTime]));
  const selectedTasks = tasks.filter((task) => !task.archived && task.dueDate === selectedDay && (!task.sample || settings?.sampleVisible === true));
  const doneCount = selectedTasks.filter((task) => task.status === 'completed').length;
  // Show every task the proposal actually considered, not only tasks whose dueDate
  // equals the selected day. This keeps overdue and undated backlog visible instead
  // of silently planning them in the engine while hiding them in the interface.
  const candidateIds = new Set([...plan.blocks, ...plan.overflow].map((block) => block.taskId));
  const openTasks = tasks.filter((task) =>
    !task.archived && task.status !== 'completed' && candidateIds.has(task.id) &&
    (!task.sample || settings?.sampleVisible === true)
  ).sort((a, b) => {
    const order = { high: 0, medium: 1, low: 2 };
    const aOverdue = a.dueDate !== null && a.dueDate < selectedDay;
    const bOverdue = b.dueDate !== null && b.dueDate < selectedDay;
    if (aOverdue !== bOverdue) return aOverdue ? -1 : 1;
    return order[a.priority] - order[b.priority];
  });
  const plannedIds = new Set(plan.blocks.map((block) => block.taskId));
  const overflowIds = new Set(plan.overflow.map((block) => block.taskId));
  const totalMinutes = plan.blocks.reduce((sum, block) => sum + block.minutes, 0);
  const selectedDate = new Date(`${selectedDay}T12:00:00`);
  const weekday = (selectedDate.getDay() + 6) % 7;
  const studyRoutines = settings?.studyRoutines ?? [];
  const todaysRoutines = studyRoutines.filter((routine) => routine.enabled && routine.days.includes(weekday));
  const studyMinutes = sessions.filter((session) => session.dateKey === selectedDay && (!session.sample || settings?.sampleVisible === true)).reduce((sum, session) => sum + session.durationMinutes, 0);
  const todayStudyMinutes = sessions.filter((session) => session.dateKey === today && (!session.sample || settings?.sampleVisible === true)).reduce((sum, session) => sum + session.durationMinutes, 0);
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
    setFocusLinkedTask(null);
    setActiveTab('focus');
  };
  const applySuggestedTimes = async () => {
    // Never move a task to another day as a side effect: only dated tasks on the
    // selected day are eligible, and existing time commitments are preserved.
    const scheduled = suggestedTimes.scheduled;
    if (!scheduled.length) {
      pushToast({ title: 'ساعت تازه‌ای برای ثبت نیست', description: 'کارهای این روز یا از قبل ساعت دارند یا در پیشنهاد امروز جا نشده‌اند.', tone: 'default' });
      return;
    }
    try {
      await Promise.all(scheduled.map(({ taskId, startTime }) => updateTask(taskId, { plannedStartTime: startTime })));
      pushToast({ title: `ساعت ${faNumber(scheduled.length)} کار ثبت شد`, description: `از ${planningDayStart} شروع شد؛ ساعت‌های موجود حفظ شدند و هیچ کاری به روز دیگری منتقل نشد.`, tone: 'success' });
    } catch {
      pushToast({ title: 'ثبت ساعت‌ها کامل نشد', description: 'داده‌ها را دوباره بررسی کن؛ پیشنهادها تغییری در موعد روزانه نداده‌اند.', tone: 'warning' });
    }
  };
  const startTaskFocus = (task: Task) => {
    const minutes = task.estimateMin;
    if (!minutes || !Number.isFinite(minutes) || minutes < 1) {
      openEditTask(task);
      pushToast({ title: 'مدت کار را مشخص کن', description: 'تخمین دقیقه‌ای را در جزئیات کار وارد کن؛ بعد با ضربه روی کار تایمر همان مدت شروع می‌شود.', tone: 'default' });
      return;
    }
    if (!focus.finished && (focus.isRunning || focus.sessionStartedAt || (focus.recordedFocusSeconds ?? 0) > 0)) {
      setActiveTab('focus');
      pushToast({ title: 'یک جلسهٔ تمرکز هنوز باز است', description: 'جلسهٔ فعلی را تمام یا بازنشانی کن؛ زمان ثبت‌نشده با شروع کار دیگری جایگزین نمی‌شود.', tone: 'warning' });
      return;
    }
    const duration = Math.min(1440, Math.round(minutes));
    setFocusMode('countdown');
    setChronoConfig({ countdownMinutes: duration });
    setFocusLinkedTask(task.id);
    setActiveTab('focus');
    startOrResumeFocus();
  };
  const generateExamRevision = async (course: StudyCourse) => {
    if (!course.examDate || revisionBusyId) return;
    setRevisionBusyId(course.id);
    try {
      const currentTasks = await db.tasks.toArray();
      const sessions = buildExamRevisionPlan({
        courseId: course.id,
        courseTitle: course.title,
        examDate: course.examDate,
        today,
        existingTags: currentTasks.map((task) => task.tags ?? []),
      });
      for (const session of sessions) {
        await createTask({
          title: session.title,
          description: `جلسهٔ مرور پیشنهادی برای آزمون ${course.title}. ترتیب و زمان را می‌توانی در فهرست کارها تغییر بدهی.`,
          dueDate: session.dueDate,
          dueTime: null,
          priority: 'medium',
          quadrant: 'q2',
          category: 'learning',
          tags: [session.tag, `study-course:${course.id}`],
          status: 'todo',
          subtasks: [],
          recurrence: 'none',
          goalId: null,
          projectId: null,
          estimateMin: 30,
          dependsOn: [],
          reminderEnabled: false,
          reminderOffsetMin: 0,
        });
      }
      pushToast({ title: sessions.length ? `${faNumber(sessions.length)} جلسهٔ مرور ساخته شد` : 'برنامهٔ مرور از قبل ساخته شده', description: sessions.length ? `جلسه‌ها تا پیش از آزمون ${course.title} در فهرست کارها قرار گرفتند؛ هرکدام را می‌توانی جابه‌جا یا حذف کنی.` : 'کار تکراری ساخته نشد.', tone: 'success' });
    } catch {
      pushToast({ title: 'ساخت برنامهٔ مرور ناموفق بود', description: 'داده‌های درس را بررسی کن و دوباره تلاش کن.', tone: 'warning' });
    } finally { setRevisionBusyId(null); }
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
  const submitQuizAnswer = () => {
    if (!activeCard || !quizAnswer) return;
    const correct = quizAnswer === activeCard.answer;
    if (correct) setQuizScore((score) => score + 1);
    void rateCard(correct ? 'good' : 'again');
    setQuizAnswer(null);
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

  return <section className="planner-page space-y-5 pb-8 [&>section]:shadow-[0_12px_34px_rgba(0,0,0,0.045)]" aria-label="برنامه‌ریز هوشمند" data-testid="planner-page">
    <m.header initial={{ opacity: 0, y: 12 }} animate={{ opacity: 1, y: 0 }} className="relative overflow-hidden rounded-[30px] border border-[var(--border-strong)] bg-[radial-gradient(ellipse_at_10%_95%,var(--surface-3),transparent_38%),radial-gradient(ellipse_at_95%_0%,var(--surface-2),transparent_42%),linear-gradient(140deg,var(--surface-2),var(--surface-1)_62%,var(--bg))] p-5 shadow-[0_18px_50px_rgba(0,0,0,0.08)]">
      <div aria-hidden="true" className="pointer-events-none absolute -left-8 -top-12 h-40 w-40 rounded-full border border-[var(--border-strong)] opacity-40" />
      <div aria-hidden="true" className="pointer-events-none absolute -left-1 top-5 h-28 w-28 rounded-full border border-[var(--border)] opacity-60" />
      <m.div aria-hidden="true" className="pointer-events-none absolute -bottom-8 left-0 h-44 w-44 rounded-full bg-[var(--surface-3)] opacity-70 blur-2xl" animate={{ scale: [0.92, 1.08, 0.92], opacity: [0.45, 0.75, 0.45] }} transition={{ duration: 5, repeat: Infinity, ease: 'easeInOut' }} />
      <m.img src="/study-mascot-cutout.png" alt="" aria-hidden="true" animate={{ y: [0, -5, 0], rotate: [0, 0.6, 0] }} transition={{ duration: 4.5, repeat: Infinity, ease: 'easeInOut' }} className="pointer-events-none absolute -bottom-8 left-1 z-20 h-44 w-auto object-contain opacity-95 drop-shadow-[0_12px_24px_rgba(0,0,0,0.22)] sm:h-56" />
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
      <div className="relative mt-3 overflow-hidden rounded-[22px] border border-[var(--border-strong)] bg-[linear-gradient(90deg,transparent_0%,transparent_26%,color-mix(in_srgb,var(--surface-1)_92%,transparent)_54%)] p-4 backdrop-blur-sm">
        <div className="flex flex-wrap items-center justify-between gap-3 pl-20 sm:pl-28">
          <div className="min-w-0 flex-1">
            <p className="text-[10px] font-semibold text-[var(--text-3)]">ماموریت مطالعهٔ امروز</p>
            <p className="mt-1 text-sm font-bold text-[var(--text)]">{todayStudyMinutes ? `${faNumber(todayStudyMinutes)} دقیقه تا اینجا؛ ادامه بده!` : 'یک شروع کوچک، بهتر از برنامهٔ بی‌نقص است.'}</p>
            <div className="mt-2 h-2 max-w-[19rem] overflow-hidden rounded-full bg-[var(--surface-3)]" role="progressbar" aria-label="پیشرفت زمان مطالعه" aria-valuenow={settings?.dailyFocusGoalMinutes ? Math.min(100, Math.round(todayStudyMinutes / settings.dailyFocusGoalMinutes * 100)) : 0} aria-valuemin={0} aria-valuemax={100}>
              <m.div initial={{ width: 0 }} animate={{ width: `${settings?.dailyFocusGoalMinutes ? Math.min(100, todayStudyMinutes / settings.dailyFocusGoalMinutes * 100) : 0}%` }} className="h-full rounded-full bg-[var(--text)]" transition={{ duration: 0.8 }} />
            </div>
            <p className="mt-1 text-[9px] text-[var(--text-3)]">{settings?.dailyFocusGoalMinutes ? `${faNumber(todayStudyMinutes)} از ${faNumber(settings.dailyFocusGoalMinutes)} دقیقهٔ هدف` : 'برای نمایش پیشرفت هدف، هدف روزانه را در تنظیمات مشخص کن.'}</p>
          </div>
          <div className="flex shrink-0 flex-wrap gap-2">
            <button type="button" onClick={() => startStudySession(25)} className="min-h-11 rounded-xl bg-[var(--text)] px-4 text-[10px] font-bold text-[var(--bg)] shadow-sm transition-transform hover:-translate-y-0.5">شروع تمرکز · ۲۵ دقیقه</button>
            <button type="button" onClick={() => { setView('review'); setCardRevealed(false); }} className="min-h-11 rounded-xl border border-[var(--border-strong)] bg-[var(--surface-1)] px-3 text-[10px] font-semibold text-[var(--text)]">مرور کارت‌ها · {faNumber(cardsDueToday)}</button>
          </div>
        </div>
        <div className="mt-3 flex items-center gap-2 border-t border-[var(--border)] pl-20 pt-3 sm:pl-28">
          <span className="text-[9px] font-medium text-[var(--text-3)]">جلسهٔ کوتاه</span>
          {[25, 45, 60].map((minutes) => <button key={minutes} type="button" onClick={() => startStudySession(minutes)} className="min-h-11 rounded-full border border-[var(--border)] px-3 text-[10px] text-[var(--text-2)] transition-colors hover:bg-[var(--surface-2)]">{faNumber(minutes)} دقیقه</button>)}
          {upcomingExams[0] && <span className="mr-auto hidden rounded-full border border-[var(--border)] px-3 py-1 text-[9px] text-[var(--text-2)] sm:inline-flex">آزمون بعدی: {upcomingExams[0].title} · {formatJalaaliFull(upcomingExams[0].examDate!).compact}</span>}
        </div>
      </div>
    </m.header>

    <nav className="grid grid-cols-4 gap-1 rounded-[22px] border border-[var(--border-strong)] bg-[var(--surface-1)] p-1.5 shadow-[0_10px_28px_rgba(0,0,0,0.06)]" aria-label="ابزارهای برنامه‌ریزی">
      {([{ id: 'overview', label: 'برنامهٔ من' }, { id: 'review', label: `مرور ${cardsDueToday ? `· ${faNumber(cardsDueToday)}` : ''}` }, { id: 'quiz', label: 'آزمونک' }, { id: 'library', label: 'درس‌ها و کارت‌ها' }] as const).map((item) => <button key={item.id} type="button" aria-current={view === item.id ? 'page' : undefined} onClick={() => { setView(item.id); setCardRevealed(false); setQuizAnswer(null); }} className="min-h-11 rounded-xl px-2 text-[10px] font-semibold transition-colors" style={{ background: view === item.id ? 'var(--surface-3)' : 'transparent', color: view === item.id ? 'var(--text)' : 'var(--text-3)' }}>{item.label}</button>)}
    </nav>
    {view === 'overview' && <>
    <section className="rounded-[24px] border border-[var(--border)] bg-[var(--surface-1)] p-4" aria-label="انتخاب هفته">
      <div className="mb-3 flex items-center justify-between">
        <div><p className="text-sm font-semibold text-[var(--text)]">نقشهٔ هفته</p><p className="mt-0.5 text-[10px] text-[var(--text-3)]">برای دیدن جزئیات، یک روز را انتخاب کن</p></div>
        <div className="flex gap-1">
          <button type="button" aria-label="هفتهٔ قبل" onClick={() => { setWeekOffset((value) => value - 1); setSelectedDay((day) => addDays(day, -7)); }} className="grid h-11 w-11 place-items-center rounded-xl border border-[var(--border)] text-[var(--text-2)]"><ChevronRight size={17} /></button>
          <button type="button" aria-label="هفتهٔ بعد" onClick={() => { setWeekOffset((value) => value + 1); setSelectedDay((day) => addDays(day, 7)); }} className="grid h-11 w-11 place-items-center rounded-xl border border-[var(--border)] text-[var(--text-2)]"><ChevronLeft size={17} /></button>
        </div>
      </div>
      <div className="grid grid-cols-7 gap-1.5">
        {days.map((day) => {
          const date = new Date(`${day}T12:00:00`);
          const point = weekLoad.find((item) => item.dateKey === day)!;
          const count = point.openTasks + point.completedTasks;
          const active = selectedDay === day;
          const bar = count ? Math.max(10, Math.round(count / maxWeekTasks * 100)) : 0;
          return <button key={day} type="button" aria-pressed={active} aria-label={`${faDay.format(date)} ${new Intl.DateTimeFormat('fa-IR', { day: 'numeric' }).format(date)}، ${faNumber(point.openTasks)} کار باز، ${faNumber(point.completedTasks)} انجام‌شده، ${faNumber(point.focusMinutes)} دقیقه تمرکز ثبت‌شده`} onClick={() => setSelectedDay(day)} className="flex min-h-[94px] flex-col items-center justify-center gap-1.5 rounded-2xl border px-1.5 transition-colors" style={{ borderColor: active ? 'var(--text)' : 'var(--border)', background: active ? 'var(--surface-3)' : 'var(--surface-1)', color: active ? 'var(--text)' : 'var(--text-2)' }}>
            <span className="text-[9px]">{faDay.format(date).replace('شنبه','ش').replace('یکشنبه','ی').replace('دوشنبه','د').replace('سه‌شنبه','س').replace('چهارشنبه','چ').replace('پنجشنبه','پ').replace('جمعه','ج')}</span>
            <span className="text-sm font-bold">{new Intl.DateTimeFormat('fa-IR', { day: 'numeric' }).format(date)}</span>
            <span className="text-[8px] tabular-nums">{faNumber(point.openTasks)} باز</span>
            <span className="h-1 w-full overflow-hidden rounded-full bg-[var(--surface-3)]" aria-hidden="true"><span className="block h-full rounded-full bg-[var(--accent-fg)]" style={{ width: `${bar}%` }} /></span>
            {point.focusMinutes > 0 && <span className="hidden text-[8px] text-[var(--text-3)] sm:block">{faNumber(point.focusMinutes)}د تمرکز</span>}
          </button>;
        })}
      </div>
      <div className="mt-3 grid grid-cols-3 gap-2 rounded-2xl bg-[var(--surface-2)] p-3 text-center" aria-label="خلاصهٔ هفته">
        <div><span className="block text-sm font-bold text-[var(--text)]">{faNumber(weekLoad.reduce((sum, point) => sum + point.openTasks, 0))}</span><span className="text-[9px] text-[var(--text-3)]">کار باز</span></div>
        <div><span className="block text-sm font-bold text-[var(--text)]">{faNumber(weekLoad.reduce((sum, point) => sum + point.completedTasks, 0))}</span><span className="text-[9px] text-[var(--text-3)]">انجام‌شده</span></div>
        <div><span className="block text-sm font-bold text-[var(--text)]">{faNumber(weekLoad.reduce((sum, point) => sum + point.focusMinutes, 0))}</span><span className="text-[9px] text-[var(--text-3)]">دقیقه تمرکز</span></div>
      </div>
      <div className="mt-3 flex items-center justify-between border-t border-[var(--border)] pt-3 text-[10px] text-[var(--text-3)]"><span className="inline-flex items-center gap-1"><CalendarDays size={13} />{formatJalaaliFull(selectedDay).compact}</span><button type="button" onClick={() => { setWeekOffset(0); setSelectedDay(today); }} className="min-h-9 rounded-lg px-2 text-[var(--text)]">رفتن به امروز</button></div>
    </section>

    <section className="space-y-3" aria-label="برنامهٔ روز انتخاب‌شده">
      <div className="flex flex-wrap items-end justify-between gap-2"><div><p className="text-sm font-semibold text-[var(--text)]">قدم‌های این روز</p><p className="mt-1 text-[10px] text-[var(--text-3)]">{plan.capacityNote} · کارهای عقب‌افتاده و بی‌موعد هم در پیشنهاد دیده می‌شوند.</p></div><div className="flex flex-wrap items-center gap-2"><label className="flex min-h-10 items-center gap-2 rounded-xl border border-[var(--border)] px-2.5 text-[9px] text-[var(--text-3)]">شروع روز<input aria-label="ساعت شروع برنامه" type="time" value={planningDayStart} onChange={(event) => { const value = event.target.value; if (/^([01]\d|2[0-3]):[0-5]\d$/.test(value)) { setPlanningDayStart(value); try { localStorage.setItem('kairos-planner-day-start', value); } catch { /* in-memory setting remains usable */ } } }} className="w-[5.3rem] bg-transparent text-xs text-[var(--text)]" /></label><button type="button" onClick={() => void applySuggestedTimes()} disabled={!suggestedTimes.scheduled.length} className="min-h-10 rounded-xl border border-[var(--border)] px-3 text-[10px] text-[var(--text)] disabled:opacity-40">ثبت ساعت‌های پیشنهادی</button><button type="button" onClick={() => openCreateTask({ defaultDueDate: selectedDay })} className="inline-flex min-h-10 items-center gap-1 rounded-xl border border-[var(--border)] px-3 text-[10px] text-[var(--text)]"><Plus size={14} /> کار تازه</button></div></div>
      {openTasks.length ? <div className="space-y-2">{openTasks.map((task, index) => {
        const inPlan = plannedIds.has(task.id);
        const over = overflowIds.has(task.id);
        return <m.button key={task.id} type="button" initial={{ opacity: 0, y: 8 }} animate={{ opacity: 1, y: 0 }} transition={{ delay: Math.min(index * .035, .2) }} onClick={() => startTaskFocus(task)} className="flex w-full items-center gap-3 rounded-2xl border border-[var(--border)] bg-[var(--surface-1)] p-3 text-right hover:bg-[var(--surface-2)]">
          <span className="grid h-9 w-9 shrink-0 place-items-center rounded-xl border border-[var(--border)] text-[var(--text-2)]">{inPlan ? <Clock size={16} /> : <CalendarDays size={16} />}</span>
          <span className="min-w-0 flex-1"><span className="block truncate text-xs font-semibold text-[var(--text)]">{task.title}</span><span className="mt-1 block text-[10px] text-[var(--text-3)]">{suggestedTimeById.get(task.id) ? `شروع پیشنهادی ${suggestedTimeById.get(task.id)} · ` : task.plannedStartTime ? `شروع ثبت‌شده ${task.plannedStartTime} · ` : task.dueTime ? `مهلت تا ${task.dueTime} · ` : ''}{inPlan ? `${faNumber(plan.blocks.find((block) => block.taskId === task.id)?.minutes ?? 0)} دقیقه · پیشنهاد بر پایهٔ ${plan.blocks.find((block) => block.taskId === task.id)?.estimateSource === 'history' ? 'سابقهٔ تمرکز' : plan.blocks.find((block) => block.taskId === task.id)?.estimateSource === 'self' ? 'تخمین خودت' : 'تخمین اولیه'}` : over ? 'فراتر از ظرفیت تخمینی؛ جابه‌جایی با تصمیم تو' : 'در برنامهٔ پیشنهادی جا نشده'}{task.dueDate && task.dueDate !== selectedDay ? ` · موعد ${formatJalaaliFull(task.dueDate).compact}` : !task.dueDate ? ' · بدون موعد' : ''}</span></span>
          <span className="rounded-full border border-[var(--border)] px-2 py-1 text-[9px] text-[var(--text-2)]">{task.estimateMin ? `${faNumber(task.estimateMin)} دقیقه · شروع تمرکز` : task.priority === 'high' ? 'بالا · تعیین زمان' : task.priority === 'medium' ? 'میانه · تعیین زمان' : 'کم · تعیین زمان'}</span>
        </m.button>;
      })}</div> : <div className="rounded-2xl border border-dashed border-[var(--border-strong)] bg-[var(--surface-1)] p-5 text-center"><p className="text-xs font-medium text-[var(--text)]">این روز فعلاً خلوت است</p><p className="mt-1 text-[10px] leading-5 text-[var(--text-3)]">می‌توانی کار تازه‌ای اضافه کنی یا روز دیگری را در نقشهٔ هفته ببینی.</p><button type="button" onClick={() => openCreateTask({ defaultDueDate: selectedDay })} className="mt-3 min-h-10 rounded-xl bg-[var(--text)] px-4 text-[10px] font-semibold text-[var(--bg)]">ساخت کار برای این روز</button></div>}
      {plan.capacityUnknown && <aside className="rounded-xl border border-[var(--border)] bg-[var(--surface-2)] p-3 text-[10px] leading-5 text-[var(--text-2)]">ظرفیت هنوز با دادهٔ کافی اندازه‌گیری نشده؛ این پیشنهاد قطعی نیست. با ثبت چند جلسهٔ تمرکز، برآورد شخصی‌تر می‌شود.<button type="button" onClick={() => setActiveTab('focus')} className="mr-1 font-semibold text-[var(--text)]">شروع تمرکز</button></aside>}
    </section>

    <section className="relative overflow-hidden rounded-[26px] border border-[var(--border-strong)] bg-[linear-gradient(145deg,var(--surface-2),var(--surface-1)_70%)] p-4" aria-label="مطالعه و تکرار روزانه">
      <div className="flex items-center justify-between gap-3"><div className="flex items-center gap-3"><span className="grid h-11 w-11 place-items-center rounded-2xl border border-[var(--border-strong)] bg-[var(--surface-1)] text-[var(--text)]"><BookOpen size={20} /></span><div><p className="text-sm font-bold text-[var(--text)]">مسیر مطالعه</p><p className="mt-1 text-[10px] text-[var(--text-3)]">روتین‌های تکرارشونده، جلسهٔ تمرکز و پیشرفت واقعی</p></div></div><span className="rounded-full border border-[var(--border)] px-2.5 py-1 text-[10px] text-[var(--text-2)]">تمرکز ثبت‌شده · {faNumber(studyMinutes)} دقیقه</span></div>
      <div className="mt-4 grid grid-cols-3 gap-2">{[25, 45, 60].map((minutes) => <button key={minutes} type="button" onClick={() => startStudySession(minutes)} className="group min-h-[70px] rounded-2xl border border-[var(--border)] bg-[var(--surface-1)] px-2 py-2 text-center transition-transform active:scale-[.98]"><span className="block text-sm font-bold text-[var(--text)]">{faNumber(minutes)}</span><span className="mt-1 block text-[9px] text-[var(--text-3)]">دقیقه مطالعه</span></button>)}</div>
      <p className="mt-2 text-[10px] leading-5 text-[var(--text-3)]">با انتخاب مدت، تایمر تمرکز آماده می‌شود؛ شروع آن با لمس دکمهٔ شروع در بخش تمرکز است.</p>
      <div className="mt-4 border-t border-[var(--border)] pt-4"><p className="text-xs font-semibold text-[var(--text)]">تکرار روزانه و هفتگی</p><p className="mt-1 text-[10px] leading-5 text-[var(--text-3)]">یک روتین بساز تا در روزهای انتخابی اینجا یادآوری شود. این بخش اعلان خودکار نمی‌فرستد.</p>
        <div className="mt-3 flex gap-2"><input aria-label="نام روتین مطالعه" value={routineTitle} onChange={(event) => setRoutineTitle(event.target.value)} placeholder="مثلاً مرور واژگان انگلیسی" maxLength={70} className="luxury-input min-h-11 min-w-0 flex-1 text-xs" /><select aria-label="مدت روتین مطالعه" value={routineMinutes} onChange={(event) => setRoutineMinutes(Number(event.target.value))} className="luxury-input w-[6.5rem] text-xs"><option value={15}>۱۵ دقیقه</option><option value={25}>۲۵ دقیقه</option><option value={45}>۴۵ دقیقه</option><option value={60}>۶۰ دقیقه</option></select></div>
        <div className="mt-3 flex flex-wrap gap-1.5" role="group" aria-label="روزهای تکرار روتین">{['د', 'س', 'چ', 'پ', 'ج', 'ش', 'ی'].map((label, index) => { const checked = routineDays.includes(index); return <button key={label} type="button" aria-pressed={checked} aria-label={`تکرار ${['دوشنبه', 'سه‌شنبه', 'چهارشنبه', 'پنجشنبه', 'جمعه', 'شنبه', 'یکشنبه'][index]}`} onClick={() => setRoutineDays((days) => checked ? days.filter((day) => day !== index) : [...days, index].sort())} className="grid min-h-11 min-w-11 place-items-center rounded-xl border text-[10px]" style={{ borderColor: checked ? 'var(--text)' : 'var(--border)', background: checked ? 'var(--surface-3)' : 'var(--surface-1)', color: 'var(--text)' }}>{label}</button>; })}</div>
        <button type="button" disabled={!routineTitle.trim() || !routineDays.length || routineSaving} onClick={() => void addStudyRoutine()} className="mt-3 min-h-11 w-full rounded-xl bg-[var(--text)] px-4 text-xs font-semibold text-[var(--bg)] disabled:opacity-45">{routineSaving ? 'در حال ذخیره…' : 'افزودن روتین تکرارشونده'}</button>
      </div>
      {todaysRoutines.length > 0 && <div className="mt-4 space-y-2" aria-label="روتین‌های مطالعهٔ امروز">{todaysRoutines.map((routine) => <div key={routine.id} className="flex items-center gap-3 rounded-2xl border border-[var(--border)] bg-[var(--surface-1)] p-3"><span className="grid h-9 w-9 place-items-center rounded-xl bg-[var(--surface-3)] text-[var(--text-2)]"><BookOpen size={16} /></span><span className="min-w-0 flex-1"><span className="block truncate text-xs font-semibold text-[var(--text)]">{routine.title}</span><span className="mt-1 block text-[10px] text-[var(--text-3)]">تکرار امروز · {faNumber(routine.minutes)} دقیقه</span></span><button type="button" onClick={() => startStudySession(routine.minutes)} className="min-h-10 rounded-xl border border-[var(--border-strong)] px-3 text-[10px] font-semibold text-[var(--text)]">آماده‌سازی</button><button type="button" aria-label={`خاموش‌کردن روتین ${routine.title}`} onClick={() => void toggleRoutine(routine)} className="grid h-9 w-9 place-items-center rounded-xl border border-[var(--border)] text-[var(--text-2)]"><CheckCircle2 size={16} /></button></div>)}</div>}
      {studyRoutines.length > 0 && <details className="mt-3 rounded-xl border border-[var(--border)] bg-[var(--surface-1)] p-3"><summary className="cursor-pointer text-[10px] font-medium text-[var(--text-2)]">مدیریت روتین‌ها ({faNumber(studyRoutines.length)})</summary><div className="mt-2 space-y-2">{studyRoutines.map((routine) => <div key={routine.id} className="flex items-center justify-between gap-2 text-[10px] text-[var(--text-2)]"><span>{routine.title} · {faNumber(routine.minutes)} دقیقه</span><button type="button" aria-pressed={routine.enabled} onClick={() => void toggleRoutine(routine)} className="min-h-9 rounded-lg border border-[var(--border)] px-2">{routine.enabled ? 'فعال' : 'خاموش'}</button></div>)}</div></details>}
    </section>
    </>}

    {view === 'review' && <section className="space-y-4" aria-label="مرور فاصله‌دار">
      <div className="rounded-[26px] border border-[var(--border-strong)] bg-[linear-gradient(145deg,var(--surface-2),var(--surface-1))] p-5"><span className="text-[10px] text-[var(--text-3)]">تمرین بازیابی از حافظه</span><h2 className="mt-2 text-lg font-bold text-[var(--text)]">مرور فاصله‌دار</h2><p className="mt-1 text-xs leading-6 text-[var(--text-2)]">اول پاسخ را بدون نگاه‌کردن به کتاب به یاد بیاور؛ سپس کارت را برگردان و میزان یادآوری را صادقانه ثبت کن.</p><label className="mt-3 block text-[10px] text-[var(--text-3)]">درس برای مرور<select aria-label="فیلتر درس مرور" value={reviewCourseId} onChange={(event) => { setReviewCourseId(event.target.value); setCardRevealed(false); setQuizAnswer(null); }} className="luxury-input mt-1 min-h-11 w-full text-xs"><option value="">همهٔ درس‌ها</option>{studyCourses.map((course) => <option key={course.id} value={course.id}>{course.title}</option>)}</select></label><div className="mt-4 flex justify-between text-[10px] text-[var(--text-3)]"><span>ماندهٔ امروز: {faNumber(dueCards.length)}</span><span>مرورشده امروز: {faNumber(reviewToday)} · این نشست: {faNumber(reviewedThisVisit)}</span></div><div className="mt-2 h-2 overflow-hidden rounded-full bg-[var(--surface-3)]"><div className="h-full rounded-full bg-[var(--text)] transition-all" style={{ width: `${studyCards.length ? Math.min(100, reviewToday / studyCards.length * 100) : 0}%` }} /></div><details className="mt-4 border-t border-[var(--border)] pt-3"><summary className="cursor-pointer text-[10px] font-medium text-[var(--text-2)]">مبنای آموزشی این روش</summary><p className="mt-2 text-[10px] leading-6 text-[var(--text-3)]">مرور پژوهش Dunlosky و همکاران، آزمون‌گیری از خود و پخش‌کردن مرورها در زمان را از روش‌های با پشتوانهٔ قوی‌تر گزارش می‌کند. فاصله‌های این ابزار برنامهٔ ساده و شفاف‌اند، نه پیش‌بینی هوش مصنوعی یا تضمین نمره.</p><a href="https://pubmed.ncbi.nlm.nih.gov/26173288/" target="_blank" rel="noreferrer" className="mt-1 inline-block min-h-9 text-[10px] font-semibold text-[var(--text)]">مشاهدهٔ مرور پژوهشی PubMed</a></details></div>
      {activeCard ? <m.article key={activeCard.id} initial={{ opacity: 0, y: 8 }} animate={{ opacity: 1, y: 0 }} className="rounded-[26px] border border-[var(--border-strong)] bg-[var(--surface-1)] p-5"><div className="flex items-center justify-between gap-2"><span className="rounded-full border border-[var(--border)] px-2.5 py-1 text-[10px] text-[var(--text-2)]">{studyCourses.find((course) => course.id === activeCard.courseId)?.title ?? 'یادداشت آزاد'}</span><span className="text-[10px] text-[var(--text-3)]">مرحلهٔ {faNumber(activeCard.repetitions + 1)}</span></div><p className="mt-5 text-[10px] text-[var(--text-3)]">پرسش</p><h3 className="mt-2 text-base font-semibold leading-8 text-[var(--text)]">{activeCard.question}</h3>{cardRevealed ? <div className="mt-5 rounded-2xl border border-[var(--border)] bg-[var(--surface-2)] p-4"><p className="text-[10px] text-[var(--text-3)]">پاسخ</p><p className="mt-2 whitespace-pre-wrap text-sm leading-7 text-[var(--text)]">{activeCard.answer}</p></div> : <button type="button" onClick={() => setCardRevealed(true)} className="mt-5 min-h-12 w-full rounded-xl bg-[var(--text)] px-4 text-xs font-semibold text-[var(--bg)]">نمایش پاسخ</button>}{cardRevealed && <div className="mt-4 grid grid-cols-3 gap-2"><RateButton label="سخت بود" note="فردا دوباره" onClick={() => void rateCard('again')} /><RateButton label="به‌زحمت" note="فاصلهٔ کوتاه" onClick={() => void rateCard('hard')} /><RateButton label="بلد بودم" note="فاصلهٔ بیشتر" onClick={() => void rateCard('good')} /></div>}<p className="mt-3 text-[9px] leading-5 text-[var(--text-3)]">برنامهٔ مرور شفاف و قابل‌پیش‌بینی است؛ پاسخ‌ها و کارت‌ها فقط روی همین دستگاه ذخیره می‌شوند.</p></m.article> : <div className="rounded-[26px] border border-dashed border-[var(--border-strong)] bg-[var(--surface-1)] p-6 text-center"><CheckCircle2 className="mx-auto text-[var(--text-2)]" size={26} /><h3 className="mt-3 text-sm font-semibold text-[var(--text)]">مرورهای سررسیدشده تمام شد</h3><p className="mt-1 text-xs leading-6 text-[var(--text-3)]">مرورهای بعدی طبق فاصلهٔ انتخابی برای روزهای آینده برنامه‌ریزی شده‌اند.</p><button type="button" onClick={() => setView('library')} className="mt-4 min-h-11 rounded-xl border border-[var(--border-strong)] px-4 text-xs text-[var(--text)]">ساخت کارت یادآوری</button></div>}
    </section>}

    {view === 'quiz' && <section className="relative overflow-hidden rounded-[28px] border border-[var(--border-strong)] bg-[radial-gradient(ellipse_at_100%_0%,var(--surface-3),transparent_45%),linear-gradient(145deg,var(--surface-2),var(--surface-1))] p-5" aria-label="آزمونک بازیابی">
      <div aria-hidden="true" className="pointer-events-none absolute -left-10 -top-10 h-36 w-36 rounded-full border border-[var(--border-strong)] opacity-40" />
      <div className="relative flex flex-wrap items-start justify-between gap-3"><div><span className="rounded-full border border-[var(--border)] bg-[var(--surface-1)] px-3 py-1 text-[9px] text-[var(--text-2)]">تمرین چندگزینه‌ای از کارت‌های خودت</span><h2 className="mt-3 text-xl font-bold text-[var(--text)]">آزمونک سریع</h2><p className="mt-1 text-xs leading-6 text-[var(--text-2)]">اول از حافظه پاسخ بده؛ جواب‌ها از کارت‌های ذخیره‌شدهٔ خودت می‌آیند.</p></div><div className="rounded-2xl border border-[var(--border)] bg-[var(--surface-1)] px-4 py-3 text-center"><span className="block text-[9px] text-[var(--text-3)]">امتیاز این نوبت</span><strong className="mt-1 block text-lg text-[var(--text)]">{faNumber(quizScore)}</strong></div></div>
      {activeCard ? <m.div key={activeCard.id} initial={{ opacity: 0, y: 10 }} animate={{ opacity: 1, y: 0 }} className="relative mt-5 rounded-[22px] border border-[var(--border-strong)] bg-[var(--surface-1)] p-4 shadow-[0_12px_30px_rgba(0,0,0,0.06)]"><div className="flex items-center justify-between gap-2 text-[9px] text-[var(--text-3)]"><span>{studyCourses.find((course) => course.id === activeCard.courseId)?.title ?? 'یادداشت آزاد'}</span><span>{faNumber(cardsDueToday)} کارت آماده</span></div><h3 className="mt-4 text-base font-semibold leading-8 text-[var(--text)]">{activeCard.question}</h3>{quizOptions.length >= 2 && <div className="mt-4 grid gap-2">{quizOptions.map((option, index) => { const selected = quizAnswer === option; const correct = quizAnswer !== null && option === activeCard.answer; return <button key={`${activeCard.id}-${index}`} type="button" disabled={quizAnswer !== null} onClick={() => setQuizAnswer(option)} className="min-h-12 rounded-xl border px-3 py-2 text-right text-xs leading-6 transition-all disabled:cursor-default" style={{ borderColor: correct ? 'var(--text)' : selected ? 'var(--border-strong)' : 'var(--border)', background: correct ? 'var(--surface-3)' : selected ? 'var(--surface-2)' : 'var(--surface-1)', color: 'var(--text)' }}>{option}</button>; })}</div>}
        {quizAnswer && <div className="mt-3 rounded-xl border border-[var(--border)] bg-[var(--surface-2)] p-3"><p className="text-xs font-bold text-[var(--text)]">{quizAnswer === activeCard.answer ? 'درست بود؛ آفرین!' : 'این یکی نیاز به مرور دوباره دارد.'}</p><p className="mt-1 whitespace-pre-wrap text-[10px] leading-6 text-[var(--text-2)]">پاسخ درست: {activeCard.answer}</p><button type="button" onClick={submitQuizAnswer} className="mt-3 min-h-11 w-full rounded-xl bg-[var(--text)] px-4 text-xs font-bold text-[var(--bg)]">ثبت و رفتن به پرسش بعد</button></div>}
        {quizOptions.length < 2 && <p className="mt-3 rounded-xl border border-dashed border-[var(--border-strong)] p-3 text-[10px] leading-6 text-[var(--text-3)]">برای ساخت گزینه‌های چندگانه، دست‌کم دو کارت با پاسخ‌های متفاوت لازم است. می‌توانی فعلاً از مرور کارتی استفاده کنی.</p>}
      </m.div> : <div className="relative mt-5 rounded-2xl border border-dashed border-[var(--border-strong)] bg-[var(--surface-1)] p-6 text-center"><CheckCircle2 className="mx-auto text-[var(--text-2)]" size={28} /><h3 className="mt-3 text-sm font-bold text-[var(--text)]">فعلاً کارتی برای آزمون نیست</h3><p className="mt-1 text-[10px] leading-6 text-[var(--text-3)]">چند کارت پرسش‌وپاسخ بساز؛ آزمونک از همان پاسخ‌ها گزینه‌های تمرینی می‌سازد.</p><button type="button" onClick={() => setView('library')} className="mt-3 min-h-11 rounded-xl border border-[var(--border-strong)] px-4 text-xs font-semibold text-[var(--text)]">ساخت کارت</button></div>}
    </section>}

    {view === 'library' && <section className="space-y-4" aria-label="درس‌ها و کارت‌های یادآوری">
      <div className="rounded-[26px] border border-[var(--border-strong)] bg-[var(--surface-1)] p-4"><h2 className="text-sm font-bold text-[var(--text)]">درس‌ها و آزمون‌ها</h2><p className="mt-1 text-[10px] leading-5 text-[var(--text-3)]">درس‌ها را اضافه کن؛ تاریخ آزمون برای شمارش معکوس محلی استفاده می‌شود.</p><div className="mt-3 grid grid-cols-1 gap-2 sm:grid-cols-[1fr_auto]"><input aria-label="نام درس" value={courseTitle} onChange={(event) => setCourseTitle(event.target.value)} placeholder="مثلاً فیزیولوژی" maxLength={60} className="luxury-input min-h-11 text-xs" /><div className="flex gap-2"><input aria-label="تاریخ آزمون" type="date" min={today} value={examDate} onChange={(event) => setExamDate(event.target.value)} className="luxury-input min-h-11 min-w-0 flex-1 text-xs" /><button type="button" disabled={!courseTitle.trim()} onClick={() => void addCourse()} className="min-h-11 rounded-xl bg-[var(--text)] px-4 text-xs font-semibold text-[var(--bg)] disabled:opacity-40">افزودن درس</button></div></div>
        {studyCourses.length > 0 ? <div className="mt-3 space-y-2">{upcomingExams.map((course) => { const daysLeft = Math.max(0, Math.round((new Date(`${course.examDate}T12:00:00`).getTime() - new Date(`${today}T12:00:00`).getTime()) / 86400000)); return <CourseRow key={course.id} course={course} dueCards={studyCards.filter((card) => card.courseId === course.id && card.dueDate <= today).length} totalCards={studyCards.filter((card) => card.courseId === course.id).length} daysLeft={daysLeft} onGenerate={() => void generateExamRevision(course)} generating={revisionBusyId === course.id} onRemove={() => void removeCourse(course)} />; })}{studyCourses.filter((course) => !course.examDate || course.examDate < today).map((course) => <CourseRow key={course.id} course={course} dueCards={studyCards.filter((card) => card.courseId === course.id && card.dueDate <= today).length} totalCards={studyCards.filter((card) => card.courseId === course.id).length} onRemove={() => void removeCourse(course)} />)}</div> : <p className="mt-3 rounded-xl bg-[var(--surface-2)] p-3 text-[10px] text-[var(--text-3)]">هنوز درسی اضافه نشده؛ کارت‌ها را هم می‌توانی بدون درس بسازی.</p>}
      </div>
      <div className="rounded-[26px] border border-[var(--border-strong)] bg-[var(--surface-1)] p-4"><h2 className="text-sm font-bold text-[var(--text)]">کارت پرسش و پاسخ</h2><p className="mt-1 text-[10px] leading-5 text-[var(--text-3)]">به‌جای دوباره‌خوانی، خودت را امتحان کن. کارت‌ها با فاصلهٔ زمانی مرور می‌شوند.</p><div className="mt-3 space-y-2"><select aria-label="درس کارت" value={cardCourseId} onChange={(event) => setCardCourseId(event.target.value)} className="luxury-input min-h-11 w-full text-xs"><option value="">بدون دسته‌بندی درسی</option>{studyCourses.map((course) => <option key={course.id} value={course.id}>{course.title}</option>)}</select><textarea aria-label="پرسش کارت" value={cardQuestion} onChange={(event) => setCardQuestion(event.target.value)} placeholder="پرسش یا نکته‌ای که باید از حافظه بازیابی کنی" rows={2} maxLength={400} className="luxury-input w-full resize-y text-xs leading-6" /><textarea aria-label="پاسخ کارت" value={cardAnswer} onChange={(event) => setCardAnswer(event.target.value)} placeholder="پاسخ کوتاه و دقیق" rows={2} maxLength={800} className="luxury-input w-full resize-y text-xs leading-6" /><button type="button" disabled={!cardQuestion.trim() || !cardAnswer.trim()} onClick={() => void addCard()} className="min-h-11 w-full rounded-xl bg-[var(--text)] px-4 text-xs font-semibold text-[var(--bg)] disabled:opacity-40">ذخیرهٔ کارت و رفتن به مرور</button></div>
        <div className="mt-4 space-y-2">{studyCards.map((card) => <article key={card.id} className="flex items-center gap-3 rounded-2xl border border-[var(--border)] bg-[var(--surface-2)] p-3"><span className="min-w-0 flex-1"><span className="block truncate text-xs font-medium text-[var(--text)]">{card.question}</span><span className="mt-1 block text-[9px] text-[var(--text-3)]">{studyCourses.find((course) => course.id === card.courseId)?.title ?? 'یادداشت آزاد'} · {card.dueDate <= today ? 'آمادهٔ مرور' : `مرور بعدی ${formatJalaaliFull(card.dueDate).compact}`}</span></span><button type="button" aria-label="حذف کارت" onClick={() => void removeCard(card)} className="min-h-10 rounded-lg border border-[var(--border)] px-3 text-[10px] text-[var(--text-2)]">حذف</button></article>)}{studyCards.length === 0 && <p className="rounded-xl bg-[var(--surface-2)] p-3 text-[10px] text-[var(--text-3)]">هنوز کارتی نداری. اولین پرسش و پاسخ را بالا بساز.</p>}</div>
      </div>
    </section>}
    </section>;
}

function Metric({ icon, label, value }: { icon: ReactNode; label: string; value: string }) {
  return <div className="rounded-2xl border border-[var(--border)] bg-[var(--surface-1)] px-2 py-3 text-center"><span className="mx-auto grid h-7 w-7 place-items-center rounded-lg bg-[var(--surface-3)] text-[var(--text-2)]">{icon}</span><span className="mt-1 block text-[9px] text-[var(--text-3)]">{label}</span><span className="mt-1 block text-[10px] font-semibold text-[var(--text)]">{value}</span></div>;
}

function RateButton({ label, note, onClick }: { label: string; note: string; onClick: () => void }) {
  return <button type="button" onClick={onClick} className="min-h-[58px] rounded-xl border border-[var(--border-strong)] bg-[var(--surface-1)] px-2 py-2 text-center hover:bg-[var(--surface-2)]"><span className="block text-[10px] font-semibold text-[var(--text)]">{label}</span><span className="mt-1 block text-[8px] text-[var(--text-3)]">{note}</span></button>;
}

function CourseRow({ course, dueCards, totalCards, daysLeft, onGenerate, generating, onRemove }: { course: StudyCourse; dueCards: number; totalCards: number; daysLeft?: number; onGenerate?: () => void; generating?: boolean; onRemove: () => void }) {
  return <div className="flex flex-wrap items-center gap-3 rounded-2xl border border-[var(--border)] bg-[var(--surface-2)] p-3"><span className="grid h-9 w-9 shrink-0 place-items-center rounded-xl border border-[var(--border)] text-[var(--text-2)]"><BookOpen size={16} /></span><span className="min-w-0 flex-1"><span className="block truncate text-xs font-semibold text-[var(--text)]">{course.title}</span><span className="mt-1 block text-[9px] text-[var(--text-3)]">{course.examDate ? daysLeft === undefined ? `تاریخ آزمون: ${formatJalaaliFull(course.examDate).compact}` : daysLeft === 0 ? 'آزمون امروز' : `${faNumber(daysLeft)} روز تا آزمون` : 'بدون تاریخ آزمون'} · {faNumber(dueCards)} کارت موعددار از {faNumber(totalCards)} · {totalCards ? faNumber(Math.round((totalCards - dueCards) / totalCards * 100)) : '۰'}٪ خارج از صف مرور</span></span>{onGenerate && <button type="button" disabled={generating} onClick={onGenerate} className="min-h-9 rounded-lg border border-[var(--border-strong)] px-2.5 text-[9px] font-semibold text-[var(--text)] disabled:opacity-50">{generating ? 'در حال ساخت…' : 'ساخت برنامهٔ مرور'}</button>}<button type="button" aria-label={`حذف درس ${course.title}`} onClick={onRemove} className="grid h-9 w-9 place-items-center rounded-lg border border-[var(--border)] text-xs text-[var(--text-2)]">×</button></div>;
}
