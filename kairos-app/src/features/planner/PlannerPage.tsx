import { useMemo, useState } from 'react';
import { m } from 'framer-motion';
import { useLiveQuery } from 'dexie-react-hooks';
import { BookOpen, CalendarCheck, CalendarDays, Cards, CheckCircle2, ChevronLeft, ChevronRight, Clock, GraduationCap, Plus, Target } from '@/components/ui/icons';
import { FlagshipHero } from '@/components/ui/FlagshipHero';
import { SmartLens } from '@/components/intel/SmartLens';
import { Numeric } from '@/components/ui/Numeric';
import { sectionEyebrow } from '@/lib/sections';
import { useApp } from '@/context/AppContext';
import { createTask, db, updateSettings, updateTask } from '@/lib/db';
import { addDays, formatJalaaliFull, getTodayKey } from '@/lib/date';
import { buildDayPlan, buildWeekLoad, getPlannerWeekStart, schedulePlan } from '@/lib/planner';
import type { FocusSession, StudyCard, StudyCourse, StudyRoutine, Task } from '@/types/domain';
import { dueStudyCards, gradeStudyCard, type ReviewRating } from '@/lib/studyReview';
import { buildExamRevisionPlan } from '@/lib/examRevisionPlan';
import { PlannerScene, type TrajectoryNode } from '@/components/scenes/PlannerScene';
import { useMinuteOfDay } from '@/components/scenes/useMinuteClock';
import { DayTimeline } from './DayTimeline';
import { buildDayTimeline } from './dayTimeline';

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
  // Scene: the selected day's tasks along the flight path — done first (behind
  // the comet), then the plan in its own order, then what did not fit.
  const planOrder = new Map(plan.blocks.map((block, index) => [block.taskId, index]));
  const nodeState = (task: Task): TrajectoryNode => task.status === 'completed' ? 'done' : overflowIds.has(task.id) ? 'overflow' : 'planned';
  const nodeRank: Record<TrajectoryNode, number> = { done: 0, planned: 1, overflow: 2 };
  const trajectory = [...selectedTasks]
    .sort((a, b) => nodeRank[nodeState(a)] - nodeRank[nodeState(b)] || (planOrder.get(a.id) ?? 99) - (planOrder.get(b.id) ?? 99))
    .map(nodeState);
  const nowMinutes = useMinuteOfDay();
  // Timeline: only tasks dated on the selected day, with a saved or suggested start.
  const timeline = buildDayTimeline(openTasks.filter((task) => task.dueDate === selectedDay).map((task) => {
    const suggested = suggestedTimeById.get(task.id);
    return {
      id: task.id,
      title: task.title,
      start: suggested ?? task.plannedStartTime ?? null,
      minutes: plan.blocks.find((block) => block.taskId === task.id)?.minutes ?? task.estimateMin ?? 25,
      kind: suggested ? 'suggested' as const : 'fixed' as const,
      deadline: task.dueTime,
    };
  }), planningDayStart);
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

  const goalMinutes = settings?.dailyFocusGoalMinutes ?? 0;
  const studyProgress = goalMinutes ? Math.min(100, todayStudyMinutes / goalMinutes * 100) : 0;
  const RING = 2 * Math.PI * 26;
  const unit = (text: string) => <span className="flagship-unit">{text}</span>;
  const tabs = [
    { id: 'overview', label: 'برنامهٔ من', icon: CalendarCheck },
    { id: 'review', label: `مرور ${cardsDueToday ? `· ${faNumber(cardsDueToday)}` : ''}`, icon: Cards },
    { id: 'quiz', label: 'آزمونک', icon: GraduationCap },
    { id: 'library', label: 'درس‌ها و کارت‌ها', icon: BookOpen },
  ] as const;

  return <section className="planner-page space-y-4 pb-8" aria-label="برنامه‌ریز هوشمند" data-testid="planner-page">
    <FlagshipHero
      section="planner"
      icon={Target}
      eyebrow={sectionEyebrow('planner')}
      title="برنامه‌ریز هوشمند"
      meta="کارها را با ظرفیت تمرکز و موعدها کنار هم ببین؛ پیشنهادها قابل‌تغییرند و هیچ کاری بی‌اجازه زمان‌بندی نمی‌شود."
      badge="بر پایهٔ دادهٔ واقعی"
      action={<button type="button" onClick={() => openCreateTask({ defaultDueDate: selectedDay })} aria-label="افزودن کار به روز انتخاب‌شده" className="flagship-icon-btn"><Plus size={20} weight="bold" aria-hidden="true" /></button>}
      stats={[
        { label: 'ظرفیت روز', value: plan.capacityUnknown ? <span className="text-[0.85em]">نامشخص</span> : <><Numeric value={plan.capacityMinutes} />{unit('دقیقه')}</> },
        { label: 'پیشنهادشده', value: <><Numeric value={totalMinutes} />{unit('دقیقه')}</>, tone: 'accent' },
        { label: 'انجام‌شده', value: <Numeric value={`${doneCount}/${selectedTasks.length}`} /> },
      ]}
      scene={<PlannerScene nodes={trajectory} progress={selectedTasks.length ? doneCount / selectedTasks.length : 0} />}
    >
      <div className="planner-mission">
        <div className="planner-mission__main">
          <div className="planner-ring" role="progressbar" aria-label="پیشرفت زمان مطالعه" aria-valuenow={Math.round(studyProgress)} aria-valuemin={0} aria-valuemax={100}>
            <svg viewBox="0 0 60 60" aria-hidden="true">
              <circle className="planner-ring__track" cx="30" cy="30" r="26" />
              <circle className="planner-ring__value" cx="30" cy="30" r="26" strokeDasharray={RING} strokeDashoffset={RING * (1 - studyProgress / 100)} />
            </svg>
            <span className="planner-ring__label" aria-hidden="true">{Math.round(studyProgress)}%</span>
          </div>
          <div className="planner-mission__copy">
            <p className="planner-mission__label">ماموریت مطالعهٔ امروز</p>
            <p className="planner-mission__title">{todayStudyMinutes ? `${faNumber(todayStudyMinutes)} دقیقه تا اینجا؛ ادامه بده!` : 'یک شروع کوچک، بهتر از برنامهٔ بی‌نقص است.'}</p>
            <p className="planner-mission__hint">{goalMinutes ? `${faNumber(todayStudyMinutes)} از ${faNumber(goalMinutes)} دقیقهٔ هدف` : 'برای نمایش پیشرفت هدف، هدف روزانه را در تنظیمات مشخص کن.'}</p>
          </div>
        </div>
        <div className="planner-mission__actions">
          <button type="button" onClick={() => startStudySession(25)} className="btn-royal flagship-btn">شروع تمرکز <span className="planner-count">۲۵ دقیقه</span></button>
          <button type="button" onClick={() => { setView('review'); setCardRevealed(false); }} className="btn-ghost-luxury flagship-btn">مرور کارت‌ها <span className="planner-count">{faNumber(cardsDueToday)}</span></button>
        </div>
        {upcomingExams[0] && <span className="planner-exam-pill"><GraduationCap size={14} weight="duotone" aria-hidden="true" />آزمون بعدی: {upcomingExams[0].title} · {formatJalaaliFull(upcomingExams[0].examDate!).compact}</span>}
      </div>
    </FlagshipHero>

    <SmartLens section="planner" />

    <nav className="flagship-tabs planner-tabs" aria-label="ابزارهای برنامه‌ریزی">
      {tabs.map((item) => {
        const Icon = item.icon;
        return <button key={item.id} type="button" aria-current={view === item.id ? 'page' : undefined} onClick={() => { setView(item.id); setCardRevealed(false); setQuizAnswer(null); }}><Icon size={16} weight={view === item.id ? 'fill' : 'regular'} aria-hidden="true" />{item.label}</button>;
      })}
    </nav>

    {view === 'overview' && <>
    <section className="flagship-panel" aria-label="انتخاب هفته">
      <div className="flagship-panel__head">
        <span className="flagship-panel__icon" aria-hidden="true"><CalendarDays size={19} weight="duotone" /></span>
        <div className="flagship-panel__heading"><p className="flagship-panel__title">نقشهٔ هفته</p><p className="flagship-panel__meta">برای دیدن جزئیات، یک روز را انتخاب کن</p></div>
        <div className="flagship-panel__action">
          <button type="button" aria-label="هفتهٔ قبل" onClick={() => { setWeekOffset((value) => value - 1); setSelectedDay((day) => addDays(day, -7)); }} className="calendar-nav__btn"><ChevronRight size={17} /></button>
          <button type="button" aria-label="هفتهٔ بعد" onClick={() => { setWeekOffset((value) => value + 1); setSelectedDay((day) => addDays(day, 7)); }} className="calendar-nav__btn"><ChevronLeft size={17} /></button>
        </div>
      </div>
      <div className="planner-week__days">
        {days.map((day) => {
          const date = new Date(`${day}T12:00:00`);
          const point = weekLoad.find((item) => item.dateKey === day)!;
          const count = point.openTasks + point.completedTasks;
          const active = selectedDay === day;
          const bar = count ? Math.max(10, Math.round(count / maxWeekTasks * 100)) : 0;
          return <button key={day} type="button" aria-pressed={active} data-today={day === today} aria-label={`${faDay.format(date)} ${new Intl.DateTimeFormat('fa-IR', { day: 'numeric' }).format(date)}، ${faNumber(point.openTasks)} کار باز، ${faNumber(point.completedTasks)} انجام‌شده، ${faNumber(point.focusMinutes)} دقیقه تمرکز ثبت‌شده`} onClick={() => setSelectedDay(day)} className="planner-day">
            <span className="planner-day__name">{faDay.format(date).replace('شنبه','ش').replace('یکشنبه','ی').replace('دوشنبه','د').replace('سه‌شنبه','س').replace('چهارشنبه','چ').replace('پنجشنبه','پ').replace('جمعه','ج')}</span>
            <span className="planner-day__num">{new Intl.DateTimeFormat('fa-IR', { day: 'numeric' }).format(date)}</span>
            <span className="planner-day__open tabular-nums">{faNumber(point.openTasks)} باز</span>
            <span className="planner-day__bar" aria-hidden="true"><span style={{ width: `${bar}%` }} /></span>
            {point.focusMinutes > 0 && <span className="planner-day__open hidden sm:block">{faNumber(point.focusMinutes)}د تمرکز</span>}
          </button>;
        })}
      </div>
      <div className="planner-week__summary" aria-label="خلاصهٔ هفته">
        <div><strong>{faNumber(weekLoad.reduce((sum, point) => sum + point.openTasks, 0))}</strong><span>کار باز</span></div>
        <div><strong>{faNumber(weekLoad.reduce((sum, point) => sum + point.completedTasks, 0))}</strong><span>انجام‌شده</span></div>
        <div><strong>{faNumber(weekLoad.reduce((sum, point) => sum + point.focusMinutes, 0))}</strong><span>دقیقه تمرکز</span></div>
      </div>
      <div className="planner-week__foot"><span className="inline-flex items-center gap-1"><CalendarDays size={14} aria-hidden="true" />{formatJalaaliFull(selectedDay).compact}</span><button type="button" onClick={() => { setWeekOffset(0); setSelectedDay(today); }} className="calendar-today-btn">رفتن به امروز</button></div>
    </section>

    <section className="space-y-3" aria-label="برنامهٔ روز انتخاب‌شده">
      <div className="planner-steps__head">
        <div className="min-w-0"><p className="text-sm font-bold text-[var(--text)]">قدم‌های این روز</p><p className="mt-1 text-xs leading-6 text-[var(--text-3)]">{plan.capacityNote} · کارهای عقب‌افتاده و بی‌موعد هم در پیشنهاد دیده می‌شوند.</p></div>
        <div className="planner-steps__tools">
          <label className="planner-time-field">شروع روز<input aria-label="ساعت شروع برنامه" type="time" value={planningDayStart} onChange={(event) => { const value = event.target.value; if (/^([01]\d|2[0-3]):[0-5]\d$/.test(value)) { setPlanningDayStart(value); try { localStorage.setItem('kairos-planner-day-start', value); } catch { /* in-memory setting remains usable */ } } }} /></label>
          <button type="button" onClick={() => void applySuggestedTimes()} disabled={!suggestedTimes.scheduled.length} className="btn-ghost-luxury flagship-btn disabled:opacity-40">ثبت ساعت‌های پیشنهادی</button>
          <button type="button" onClick={() => openCreateTask({ defaultDueDate: selectedDay })} className="btn-ghost-luxury flagship-btn"><Plus size={15} aria-hidden="true" /> کار تازه</button>
        </div>
      </div>
      {timeline && <DayTimeline model={timeline} nowMinutes={selectedDay === today ? nowMinutes : null} />}
      {openTasks.length ? <div className="planner-tasks">{openTasks.map((task, index) => {
        const inPlan = plannedIds.has(task.id);
        const over = overflowIds.has(task.id);
        const block = plan.blocks.find((item) => item.taskId === task.id);
        const suggested = suggestedTimeById.get(task.id);
        const tileTime = suggested ?? task.plannedStartTime ?? null;
        const timing = suggested ? 'شروع پیشنهادی · ' : task.plannedStartTime ? 'شروع ثبت‌شده · ' : task.dueTime ? `مهلت تا ${task.dueTime} · ` : '';
        return <m.button key={task.id} type="button" initial={{ opacity: 0, y: 8 }} animate={{ opacity: 1, y: 0 }} transition={{ delay: Math.min(index * .035, .2) }} onClick={() => startTaskFocus(task)} className="planner-task" data-state={inPlan ? 'planned' : over ? 'overflow' : 'unplanned'}>
          <span className="planner-task__time" aria-hidden={tileTime ? undefined : 'true'}>{tileTime ?? (inPlan ? <Clock size={18} /> : <CalendarDays size={18} />)}</span>
          <span className="planner-task__body"><span className="planner-task__title">{task.title}</span><span className="planner-task__meta">{timing}{inPlan ? `${faNumber(block?.minutes ?? 0)} دقیقه · پیشنهاد بر پایهٔ ${block?.estimateSource === 'history' ? 'سابقهٔ تمرکز' : block?.estimateSource === 'self' ? 'تخمین خودت' : 'تخمین اولیه'}` : over ? 'فراتر از ظرفیت تخمینی؛ جابه‌جایی با تصمیم تو' : 'در برنامهٔ پیشنهادی جا نشده'}{task.dueDate && task.dueDate !== selectedDay ? ` · موعد ${formatJalaaliFull(task.dueDate).compact}` : !task.dueDate ? ' · بدون موعد' : ''}</span></span>
          <span className="planner-task__chip">{task.estimateMin ? `${faNumber(task.estimateMin)} دقیقه · شروع تمرکز` : task.priority === 'high' ? 'بالا · تعیین زمان' : task.priority === 'medium' ? 'میانه · تعیین زمان' : 'کم · تعیین زمان'}</span>
        </m.button>;
      })}</div> : <div className="planner-empty"><CalendarCheck size={26} weight="duotone" className="text-[var(--accent-fg)]" aria-hidden="true" /><p className="text-sm font-semibold text-[var(--text)]">این روز فعلاً خلوت است</p><p className="text-xs leading-6 text-[var(--text-3)]">می‌توانی کار تازه‌ای اضافه کنی یا روز دیگری را در نقشهٔ هفته ببینی.</p><button type="button" onClick={() => openCreateTask({ defaultDueDate: selectedDay })} className="btn-royal flagship-btn mt-1">ساخت کار برای این روز</button></div>}
      {plan.capacityUnknown && <aside className="rounded-xl border border-[var(--border)] bg-[var(--surface-1)] p-3 text-xs leading-6 text-[var(--text-2)]">ظرفیت هنوز با دادهٔ کافی اندازه‌گیری نشده؛ این پیشنهاد قطعی نیست. با ثبت چند جلسهٔ تمرکز، برآورد شخصی‌تر می‌شود.<button type="button" onClick={() => setActiveTab('focus')} className="mr-1 min-h-11 font-semibold text-[var(--accent-fg)]">شروع تمرکز</button></aside>}
    </section>

    <section className="flagship-panel flagship-panel--accent" aria-label="مطالعه و تکرار روزانه">
      <div className="flagship-panel__head">
        <span className="flagship-panel__icon" aria-hidden="true"><BookOpen size={19} weight="duotone" /></span>
        <div className="flagship-panel__heading"><p className="flagship-panel__title">مسیر مطالعه</p><p className="flagship-panel__meta">روتین‌های تکرارشونده، جلسهٔ تمرکز و پیشرفت واقعی</p></div>
        <span className="planner-exam-pill">تمرکز ثبت‌شده · {faNumber(studyMinutes)} دقیقه</span>
      </div>
      <div className="planner-sessions">{[25, 45, 60].map((minutes) => <button key={minutes} type="button" onClick={() => startStudySession(minutes)} className="planner-session"><strong>{faNumber(minutes)}</strong><span>دقیقه مطالعه</span></button>)}</div>
      <p className="mt-2 text-xs leading-6 text-[var(--text-3)]">با انتخاب مدت، تایمر تمرکز آماده می‌شود؛ شروع آن با لمس دکمهٔ شروع در بخش تمرکز است.</p>
      <div className="mt-4 border-t border-[var(--border)] pt-4"><p className="text-sm font-semibold text-[var(--text)]">تکرار روزانه و هفتگی</p><p className="mt-1 text-xs leading-6 text-[var(--text-3)]">یک روتین بساز تا در روزهای انتخابی اینجا یادآوری شود. این بخش اعلان خودکار نمی‌فرستد.</p>
        <div className="planner-routine-row mt-3"><input aria-label="نام روتین مطالعه" value={routineTitle} onChange={(event) => setRoutineTitle(event.target.value)} placeholder="مثلاً مرور واژگان انگلیسی" maxLength={70} className="luxury-input min-h-11 text-sm" /><select aria-label="مدت روتین مطالعه" value={routineMinutes} onChange={(event) => setRoutineMinutes(Number(event.target.value))} className="luxury-input min-h-11 text-sm"><option value={15}>۱۵ دقیقه</option><option value={25}>۲۵ دقیقه</option><option value={45}>۴۵ دقیقه</option><option value={60}>۶۰ دقیقه</option></select></div>
        <div className="planner-weekdays mt-3" role="group" aria-label="روزهای تکرار روتین">{[5, 6, 0, 1, 2, 3, 4].map((index) => { const label = ['د', 'س', 'چ', 'پ', 'ج', 'ش', 'ی'][index]; const checked = routineDays.includes(index); return <button key={label} type="button" aria-pressed={checked} aria-label={`تکرار ${['دوشنبه', 'سه‌شنبه', 'چهارشنبه', 'پنجشنبه', 'جمعه', 'شنبه', 'یکشنبه'][index]}`} onClick={() => setRoutineDays((days) => checked ? days.filter((day) => day !== index) : [...days, index].sort())} className="planner-weekday-toggle">{label}</button>; })}</div>
        <button type="button" disabled={!routineTitle.trim() || !routineDays.length || routineSaving} onClick={() => void addStudyRoutine()} className="btn-royal flagship-btn flagship-btn--block mt-3 disabled:opacity-45">{routineSaving ? 'در حال ذخیره…' : 'افزودن روتین تکرارشونده'}</button>
      </div>
      {todaysRoutines.length > 0 && <div className="mt-4 space-y-2" aria-label="روتین‌های مطالعهٔ امروز">{todaysRoutines.map((routine) => <div key={routine.id} className="planner-task planner-task--static"><span className="flagship-panel__icon" aria-hidden="true"><BookOpen size={16} /></span><span className="planner-task__body"><span className="planner-task__title">{routine.title}</span><span className="planner-task__meta">تکرار امروز · {faNumber(routine.minutes)} دقیقه</span></span><button type="button" onClick={() => startStudySession(routine.minutes)} className="btn-ghost-luxury flagship-btn flagship-btn--tight">آماده‌سازی</button><button type="button" aria-label={`خاموش‌کردن روتین ${routine.title}`} onClick={() => void toggleRoutine(routine)} className="calendar-move"><CheckCircle2 size={17} /></button></div>)}</div>}
      {studyRoutines.length > 0 && <details className="mt-3 rounded-xl border border-[var(--border)] bg-[var(--surface-input)] px-3"><summary className="flex min-h-11 cursor-pointer items-center text-xs font-medium text-[var(--text-2)]">مدیریت روتین‌ها ({faNumber(studyRoutines.length)})</summary><div className="space-y-2 pb-3">{studyRoutines.map((routine) => <div key={routine.id} className="flex items-center justify-between gap-2 text-xs text-[var(--text-2)]"><span>{routine.title} · {faNumber(routine.minutes)} دقیقه</span><button type="button" aria-pressed={routine.enabled} onClick={() => void toggleRoutine(routine)} className="planner-weekday-toggle px-3">{routine.enabled ? 'فعال' : 'خاموش'}</button></div>)}</div></details>}
    </section>
    </>}

    {view === 'review' && <section className="space-y-4" aria-label="مرور فاصله‌دار">
      <div className="flagship-panel flagship-panel--accent"><span className="flagship-label">تمرین بازیابی از حافظه</span><h2 className="mt-1 text-lg font-bold text-[var(--text)]">مرور فاصله‌دار</h2><p className="mt-1 text-xs leading-6 text-[var(--text-2)]">اول پاسخ را بدون نگاه‌کردن به کتاب به یاد بیاور؛ سپس کارت را برگردان و میزان یادآوری را صادقانه ثبت کن.</p><label className="mt-3 block text-xs text-[var(--text-3)]">درس برای مرور<select aria-label="فیلتر درس مرور" value={reviewCourseId} onChange={(event) => { setReviewCourseId(event.target.value); setCardRevealed(false); setQuizAnswer(null); }} className="luxury-input mt-1 min-h-11 w-full text-sm"><option value="">همهٔ درس‌ها</option>{studyCourses.map((course) => <option key={course.id} value={course.id}>{course.title}</option>)}</select></label><div className="mt-4 flex justify-between text-xs text-[var(--text-3)]"><span>ماندهٔ امروز: {faNumber(dueCards.length)}</span><span>مرورشده امروز: {faNumber(reviewToday)} · این نشست: {faNumber(reviewedThisVisit)}</span></div><div className="mt-2 h-2 overflow-hidden rounded-full bg-[var(--surface-3)]"><div className="h-full rounded-full bg-[var(--accent-fg)] transition-all" style={{ width: `${studyCards.length ? Math.min(100, reviewToday / studyCards.length * 100) : 0}%` }} /></div><details className="mt-4 border-t border-[var(--border)] pt-1"><summary className="flex min-h-11 cursor-pointer items-center text-xs font-medium text-[var(--text-2)]">مبنای آموزشی این روش</summary><p className="text-xs leading-6 text-[var(--text-3)]">مرور پژوهش Dunlosky و همکاران، آزمون‌گیری از خود و پخش‌کردن مرورها در زمان را از روش‌های با پشتوانهٔ قوی‌تر گزارش می‌کند. فاصله‌های این ابزار برنامهٔ ساده و شفاف‌اند، نه پیش‌بینی هوش مصنوعی یا تضمین نمره.</p><a href="https://pubmed.ncbi.nlm.nih.gov/26173288/" target="_blank" rel="noreferrer" className="mt-1 inline-flex min-h-11 items-center text-xs font-semibold text-[var(--accent-fg)]">مشاهدهٔ مرور پژوهشی PubMed</a></details></div>
      {activeCard ? <m.article key={activeCard.id} initial={{ opacity: 0, y: 8 }} animate={{ opacity: 1, y: 0 }} className="flagship-panel planner-card-face"><div className="flex items-center justify-between gap-2"><span className="vault-tag">{studyCourses.find((course) => course.id === activeCard.courseId)?.title ?? 'یادداشت آزاد'}</span><span className="text-xs text-[var(--text-3)]">مرحلهٔ {faNumber(activeCard.repetitions + 1)}</span></div><p className="mt-5 text-xs text-[var(--text-3)]">پرسش</p><h3 className="mt-2 text-base font-semibold leading-8 text-[var(--text)]">{activeCard.question}</h3>{cardRevealed ? <div className="mt-5 rounded-2xl border border-[var(--border)] bg-[var(--surface-input)] p-4"><p className="text-xs text-[var(--text-3)]">پاسخ</p><p className="mt-2 whitespace-pre-wrap text-sm leading-7 text-[var(--text)]">{activeCard.answer}</p></div> : <button type="button" onClick={() => setCardRevealed(true)} className="btn-royal flagship-btn flagship-btn--block mt-5">نمایش پاسخ</button>}{cardRevealed && <div className="mt-4 grid grid-cols-3 gap-2"><RateButton label="سخت بود" note="فردا دوباره" onClick={() => void rateCard('again')} /><RateButton label="به‌زحمت" note="فاصلهٔ کوتاه" onClick={() => void rateCard('hard')} /><RateButton label="بلد بودم" note="فاصلهٔ بیشتر" onClick={() => void rateCard('good')} /></div>}<p className="mt-3 text-xs leading-6 text-[var(--text-3)]">برنامهٔ مرور شفاف و قابل‌پیش‌بینی است؛ پاسخ‌ها و کارت‌ها فقط روی همین دستگاه ذخیره می‌شوند.</p></m.article> : <div className="planner-empty"><CheckCircle2 className="mx-auto text-[var(--accent-fg)]" size={26} aria-hidden="true" /><h3 className="text-sm font-semibold text-[var(--text)]">مرورهای سررسیدشده تمام شد</h3><p className="text-xs leading-6 text-[var(--text-3)]">مرورهای بعدی طبق فاصلهٔ انتخابی برای روزهای آینده برنامه‌ریزی شده‌اند.</p><button type="button" onClick={() => setView('library')} className="btn-ghost-luxury flagship-btn mt-2">ساخت کارت یادآوری</button></div>}
    </section>}

    {view === 'quiz' && <section className="flagship-panel flagship-panel--accent" aria-label="آزمونک بازیابی">
      <div className="flex flex-wrap items-start justify-between gap-3"><div className="min-w-0"><span className="flagship-label">تمرین چندگزینه‌ای از کارت‌های خودت</span><h2 className="mt-1 text-xl font-bold text-[var(--text)]">آزمونک سریع</h2><p className="mt-1 text-xs leading-6 text-[var(--text-2)]">اول از حافظه پاسخ بده؛ جواب‌ها از کارت‌های ذخیره‌شدهٔ خودت می‌آیند.</p></div><div className="rounded-2xl border border-[var(--border)] bg-[var(--surface-input)] px-4 py-3 text-center"><span className="block text-xs text-[var(--text-3)]">امتیاز این نوبت</span><strong className="mt-1 block text-lg text-[var(--accent-fg)]">{faNumber(quizScore)}</strong></div></div>
      {activeCard ? <m.div key={activeCard.id} initial={{ opacity: 0, y: 10 }} animate={{ opacity: 1, y: 0 }} className="relative mt-5 rounded-[var(--r-card)] border border-[var(--border-strong)] bg-[var(--surface-1)] p-4"><div className="flex items-center justify-between gap-2 text-xs text-[var(--text-3)]"><span>{studyCourses.find((course) => course.id === activeCard.courseId)?.title ?? 'یادداشت آزاد'}</span><span>{faNumber(cardsDueToday)} کارت آماده</span></div><h3 className="mt-4 text-base font-semibold leading-8 text-[var(--text)]">{activeCard.question}</h3>{quizOptions.length >= 2 && <div className="mt-4 grid gap-2">{quizOptions.map((option, index) => { const selected = quizAnswer === option; const correct = quizAnswer !== null && option === activeCard.answer; return <button key={`${activeCard.id}-${index}`} type="button" disabled={quizAnswer !== null} onClick={() => setQuizAnswer(option)} className="min-h-12 rounded-xl border px-3 py-2 text-right text-sm leading-6 transition-all disabled:cursor-default" style={{ borderColor: correct ? 'var(--accent-fg)' : selected ? 'var(--border-strong)' : 'var(--border)', background: correct ? 'color-mix(in srgb, var(--accent) 18%, var(--surface-2))' : selected ? 'var(--surface-2)' : 'var(--surface-input)', color: 'var(--text)' }}>{option}</button>; })}</div>}
        {quizAnswer && <div className="mt-3 rounded-xl border border-[var(--border)] bg-[var(--surface-input)] p-3"><p className="text-sm font-bold text-[var(--text)]">{quizAnswer === activeCard.answer ? 'درست بود؛ آفرین!' : 'این یکی نیاز به مرور دوباره دارد.'}</p><p className="mt-1 whitespace-pre-wrap text-xs leading-6 text-[var(--text-2)]">پاسخ درست: {activeCard.answer}</p><button type="button" onClick={submitQuizAnswer} className="btn-royal flagship-btn flagship-btn--block mt-3">ثبت و رفتن به پرسش بعد</button></div>}
        {quizOptions.length < 2 && <p className="mt-3 rounded-xl border border-dashed border-[var(--border-strong)] p-3 text-xs leading-6 text-[var(--text-3)]">برای ساخت گزینه‌های چندگانه، دست‌کم دو کارت با پاسخ‌های متفاوت لازم است. می‌توانی فعلاً از مرور کارتی استفاده کنی.</p>}
      </m.div> : <div className="planner-empty mt-5"><CheckCircle2 className="mx-auto text-[var(--accent-fg)]" size={28} aria-hidden="true" /><h3 className="text-sm font-bold text-[var(--text)]">فعلاً کارتی برای آزمون نیست</h3><p className="text-xs leading-6 text-[var(--text-3)]">چند کارت پرسش‌وپاسخ بساز؛ آزمونک از همان پاسخ‌ها گزینه‌های تمرینی می‌سازد.</p><button type="button" onClick={() => setView('library')} className="btn-ghost-luxury flagship-btn mt-2">ساخت کارت</button></div>}
    </section>}

    {view === 'library' && <section className="space-y-4" aria-label="درس‌ها و کارت‌های یادآوری">
      <div className="flagship-panel"><div className="flagship-panel__head"><span className="flagship-panel__icon" aria-hidden="true"><GraduationCap size={19} weight="duotone" /></span><div className="flagship-panel__heading"><h2 className="flagship-panel__title">درس‌ها و آزمون‌ها</h2><p className="flagship-panel__meta">درس‌ها را اضافه کن؛ تاریخ آزمون برای شمارش معکوس محلی استفاده می‌شود.</p></div></div><div className="mt-3 grid grid-cols-1 gap-2 sm:grid-cols-[1fr_auto]"><input aria-label="نام درس" value={courseTitle} onChange={(event) => setCourseTitle(event.target.value)} placeholder="مثلاً فیزیولوژی" maxLength={60} className="luxury-input min-h-11 text-sm" /><div className="flex gap-2"><input aria-label="تاریخ آزمون" type="date" min={today} value={examDate} onChange={(event) => setExamDate(event.target.value)} className="luxury-input min-h-11 min-w-0 flex-1 text-sm" /><button type="button" disabled={!courseTitle.trim()} onClick={() => void addCourse()} className="btn-royal flagship-btn disabled:opacity-40">افزودن درس</button></div></div>
        {studyCourses.length > 0 ? <div className="mt-3 space-y-2">{upcomingExams.map((course) => { const daysLeft = Math.max(0, Math.round((new Date(`${course.examDate}T12:00:00`).getTime() - new Date(`${today}T12:00:00`).getTime()) / 86400000)); return <CourseRow key={course.id} course={course} dueCards={studyCards.filter((card) => card.courseId === course.id && card.dueDate <= today).length} totalCards={studyCards.filter((card) => card.courseId === course.id).length} daysLeft={daysLeft} onGenerate={() => void generateExamRevision(course)} generating={revisionBusyId === course.id} onRemove={() => void removeCourse(course)} />; })}{studyCourses.filter((course) => !course.examDate || course.examDate < today).map((course) => <CourseRow key={course.id} course={course} dueCards={studyCards.filter((card) => card.courseId === course.id && card.dueDate <= today).length} totalCards={studyCards.filter((card) => card.courseId === course.id).length} onRemove={() => void removeCourse(course)} />)}</div> : <p className="vault-empty-result mt-3">هنوز درسی اضافه نشده؛ کارت‌ها را هم می‌توانی بدون درس بسازی.</p>}
      </div>
      <div className="flagship-panel"><div className="flagship-panel__head"><span className="flagship-panel__icon" aria-hidden="true"><Cards size={19} weight="duotone" /></span><div className="flagship-panel__heading"><h2 className="flagship-panel__title">کارت پرسش و پاسخ</h2><p className="flagship-panel__meta">به‌جای دوباره‌خوانی، خودت را امتحان کن. کارت‌ها با فاصلهٔ زمانی مرور می‌شوند.</p></div></div><div className="mt-3 space-y-2"><select aria-label="درس کارت" value={cardCourseId} onChange={(event) => setCardCourseId(event.target.value)} className="luxury-input min-h-11 w-full text-sm"><option value="">بدون دسته‌بندی درسی</option>{studyCourses.map((course) => <option key={course.id} value={course.id}>{course.title}</option>)}</select><textarea aria-label="پرسش کارت" value={cardQuestion} onChange={(event) => setCardQuestion(event.target.value)} placeholder="پرسش یا نکته‌ای که باید از حافظه بازیابی کنی" rows={2} maxLength={400} className="luxury-input w-full resize-y text-sm leading-6" /><textarea aria-label="پاسخ کارت" value={cardAnswer} onChange={(event) => setCardAnswer(event.target.value)} placeholder="پاسخ کوتاه و دقیق" rows={2} maxLength={800} className="luxury-input w-full resize-y text-sm leading-6" /><button type="button" disabled={!cardQuestion.trim() || !cardAnswer.trim()} onClick={() => void addCard()} className="btn-royal flagship-btn flagship-btn--block disabled:opacity-40">ذخیرهٔ کارت و رفتن به مرور</button></div>
        <div className="mt-4 space-y-2">{studyCards.map((card) => <article key={card.id} className="planner-task planner-task--static"><span className="planner-task__body"><span className="planner-task__title">{card.question}</span><span className="planner-task__meta">{studyCourses.find((course) => course.id === card.courseId)?.title ?? 'یادداشت آزاد'} · {card.dueDate <= today ? 'آمادهٔ مرور' : `مرور بعدی ${formatJalaaliFull(card.dueDate).compact}`}</span></span><button type="button" aria-label="حذف کارت" onClick={() => void removeCard(card)} className="btn-ghost-luxury flagship-btn flagship-btn--tight">حذف</button></article>)}{studyCards.length === 0 && <p className="vault-empty-result">هنوز کارتی نداری. اولین پرسش و پاسخ را بالا بساز.</p>}</div>
      </div>
    </section>}
    </section>;
}

function RateButton({ label, note, onClick }: { label: string; note: string; onClick: () => void }) {
  return <button type="button" onClick={onClick} className="planner-session"><span className="block text-sm font-semibold text-[var(--text)]">{label}</span><span className="block text-xs text-[var(--text-3)]">{note}</span></button>;
}

function CourseRow({ course, dueCards, totalCards, daysLeft, onGenerate, generating, onRemove }: { course: StudyCourse; dueCards: number; totalCards: number; daysLeft?: number; onGenerate?: () => void; generating?: boolean; onRemove: () => void }) {
  return <div className="planner-task planner-task--static flex-wrap"><span className="flagship-panel__icon" aria-hidden="true"><BookOpen size={16} /></span><span className="planner-task__body"><span className="planner-task__title">{course.title}</span><span className="planner-task__meta">{course.examDate ? daysLeft === undefined ? `تاریخ آزمون: ${formatJalaaliFull(course.examDate).compact}` : daysLeft === 0 ? 'آزمون امروز' : `${faNumber(daysLeft)} روز تا آزمون` : 'بدون تاریخ آزمون'} · {faNumber(dueCards)} کارت موعددار از {faNumber(totalCards)} · {totalCards ? faNumber(Math.round((totalCards - dueCards) / totalCards * 100)) : '۰'}٪ خارج از صف مرور</span></span>{onGenerate && <button type="button" disabled={generating} onClick={onGenerate} className="btn-ghost-luxury flagship-btn flagship-btn--tight disabled:opacity-50">{generating ? 'در حال ساخت…' : 'ساخت برنامهٔ مرور'}</button>}<button type="button" aria-label={`حذف درس ${course.title}`} onClick={onRemove} className="calendar-move">×</button></div>;
}
