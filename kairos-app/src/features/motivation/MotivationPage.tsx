import { useMemo, useState } from 'react';
import { Heart, Sparkles, ArrowLeftRight, CheckSquare, Timer } from '@/components/ui/icons';
import { LuxuryCard } from '@/components/ui/LuxuryCard';
import { SectionHeader } from '@/components/ui/SectionHeader';
import { useApp } from '@/context/AppContext';
import { formatJalaaliFull, getTodayKey } from '@/lib/date';
import { useTasks, useFocusSessions, useHabitLogs } from '@/lib/queries';
import { updateSettings } from '@/lib/db';
import { dailyLineIndex, recentReflection, MOTIVATION_CATEGORIES, MOTIVATION_LINES, type MotivationCategory } from '@/lib/motivation';
import { sectionEyebrow } from '@/lib/sections';

type Filter = 'all' | 'favorites' | MotivationCategory;

export function MotivationPage() {
  const { settings, setActiveTab, pushToast } = useApp();
  const tasks = useTasks();
  const sessions = useFocusSessions();
  const habitLogs = useHabitLogs();
  const today = getTodayKey();
  const reflection = useMemo(() => recentReflection({ todayKey: today, tasks, sessions, habitLogs }), [today, tasks, sessions, habitLogs]);
  const [filter, setFilter] = useState<Filter>('all');
  const [offset, setOffset] = useState(0);
  const [saving, setSaving] = useState(false);
  const favorites = useMemo(() => Array.isArray(settings.motivationFavorites) ? settings.motivationFavorites : [], [settings.motivationFavorites]);
  const lines = useMemo(() => MOTIVATION_LINES.filter((line) =>
    filter === 'all' || (filter === 'favorites' ? favorites.includes(line.id) : line.category === filter)
  ), [filter, favorites]);
  const line = lines.length ? lines[(dailyLineIndex(getTodayKey(), lines.length) + offset) % lines.length] : undefined;

  const select = (value: Filter) => { setFilter(value); setOffset(0); };
  const toggleFavorite = async () => {
    if (!line || saving) return;
    setSaving(true);
    try {
      const next = favorites.includes(line.id) ? favorites.filter((id) => id !== line.id) : [...favorites, line.id];
      await updateSettings({ motivationFavorites: next });
      pushToast({ title: next.includes(line.id) ? 'به علاقه‌مندی‌ها اضافه شد' : 'از علاقه‌مندی‌ها برداشته شد', tone: 'success' });
    } catch {
      pushToast({ title: 'ذخیره انجام نشد', description: 'دوباره تلاش کنید.', tone: 'warning' });
    } finally { setSaving(false); }
  };

  return (
    <div className="space-y-4 pb-4" data-testid="motivation-page">
      <SectionHeader eyebrow={sectionEyebrow('motivation')} title="نیروی حرکت" meta="کلمات محکم، قدم‌های واقعی" />
      <p className="text-xs leading-6 text-[var(--text-2)]">جمله‌هایی برای شروع، ادامه و بازیابی؛ بدون فشار و بدون نیاز به اینترنت.</p>
      <section aria-label="مرور ثبت‌های اخیر" className="rounded-2xl border border-[var(--border)] bg-[var(--surface-1)] p-4">
        <h2 className="text-sm font-bold text-[var(--text)]">نگاهی به ثبت‌های اخیر</h2>
        <p className="mt-1 text-xs leading-6 text-[var(--text-2)]">{formatJalaaliFull(reflection.start).compact} تا {formatJalaaliFull(reflection.end).compact} · هفت روز شامل امروز</p>
        {reflection.taskCount + reflection.sessionCount + reflection.habitCount === 0 ?
          <p className="mt-2 text-xs leading-6 text-[var(--text-2)]">در این بازه ثبت قابل‌نمایشی پیدا نشد. ثبت‌نشدن به معنی انجام‌نشدن نیست؛ هر زمان خواستی با یک قدم کوچک شروع کن.</p> :
          <p className="mt-2 text-sm leading-7 text-[var(--text)]">{reflection.taskCount.toLocaleString('fa-IR')} وظیفهٔ تکمیل‌شده، {reflection.sessionCount.toLocaleString('fa-IR')} جلسهٔ تمرکز با مجموع {Math.round(reflection.focusSeconds / 60).toLocaleString('fa-IR')} دقیقه و {reflection.habitCount.toLocaleString('fa-IR')} ثبت کامل عادت در برنامه دیده می‌شود.</p>}
        <p className="mt-2 text-xs leading-6 text-[var(--text-2)]">فقط از داده‌های قابل‌نمایش خودت؛ این شمارش کیفیت روز یا سلامت روان را ارزیابی نمی‌کند.</p>
      </section>
      <div className="flex flex-wrap gap-1.5" aria-label="دسته‌بندی جمله‌ها">
        {([{ id: 'all' as const, label: 'همه' }, ...MOTIVATION_CATEGORIES, { id: 'favorites' as const, label: 'علاقه‌مندی‌ها' }]).map((item) => (
          <button key={item.id} type="button" aria-pressed={filter === item.id} onClick={() => select(item.id)}
            className={`min-h-12 rounded-full border px-4 py-2 text-xs ${filter === item.id ? 'border-[var(--accent-fg)] bg-[var(--accent)] text-[var(--accent-on)]' : 'border-[var(--border)] text-[var(--text-2)]'}`}>
            {item.label}
          </button>
        ))}
      </div>
      {line ? (
        <section className="motivation-letter" aria-label="جمله و قدم عملی">
          <div className="motivation-letter__header">
            <span className="flex items-center gap-2 text-xs font-semibold text-[var(--accent-fg)]"><Sparkles size={16} /> {MOTIVATION_CATEGORIES.find((item) => item.id === line.category)?.label} · الهام امروز</span>
            <button type="button" disabled={saving} onClick={() => void toggleFavorite()} aria-label={favorites.includes(line.id) ? 'حذف از علاقه‌مندی‌ها' : 'افزودن به علاقه‌مندی‌ها'} aria-pressed={favorites.includes(line.id)} className="grid h-12 w-12 shrink-0 place-items-center rounded-full border border-[var(--border)] text-[var(--accent-fg)] disabled:opacity-50">
              <Heart size={19} weight={favorites.includes(line.id) ? 'fill' : 'regular'} />
            </button>
          </div>
          <div className="motivation-letter__body">
            <span className="motivation-letter__quote" aria-hidden="true">“</span>
            <blockquote className="relative text-[clamp(1.15rem,5vw,1.5rem)] font-bold leading-[1.9] text-[var(--text)]">{line.text}</blockquote>
          </div>
          <div className="motivation-letter__action">
            <p className="text-xs font-semibold text-[var(--accent-fg)]">یک قدم عملی</p>
            <p className="mt-1 text-sm leading-7 text-[var(--text)]">{line.action}</p>
          </div>
          <button type="button" onClick={() => setOffset((value) => value + 1)} className="btn-ghost-luxury flex min-h-12 w-full items-center justify-center gap-2 rounded-xl px-3 text-sm font-semibold text-[var(--text)]">
            <ArrowLeftRight size={16} /> جملهٔ بعدی
          </button>
        </section>
      ) : (
        <LuxuryCard className="space-y-2 p-5"><p className="text-sm font-bold text-[var(--text)]">هنوز جمله‌ای ذخیره نکرده‌ای</p><p className="text-xs leading-6 text-[var(--text-2)]">از دسته‌های دیگر جمله‌ای را با دکمهٔ قلب به علاقه‌مندی‌ها اضافه کن.</p><button type="button" onClick={() => select('all')} className="text-xs text-[var(--accent-fg)]">دیدن همهٔ جمله‌ها ←</button></LuxuryCard>
      )}
      <div className="grid grid-cols-2 gap-2">
        <button type="button" onClick={() => setActiveTab('tasks')} className="rail flex items-center gap-2 p-3 text-start text-xs text-[var(--text)]"><CheckSquare size={18} className="text-[var(--accent-fg)]" /> رفتن به وظایف</button>
        <button type="button" onClick={() => setActiveTab('focus')} className="rail flex items-center gap-2 p-3 text-start text-xs text-[var(--text)]"><Timer size={18} className="text-[var(--accent-fg)]" /> شروع تمرکز</button>
      </div>
    </div>
  );
}
