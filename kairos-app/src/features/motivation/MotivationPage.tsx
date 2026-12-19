import { useEffect, useMemo, useState } from 'react';
import { AnimatePresence, m, useReducedMotion } from 'framer-motion';
import { Heart, Sparkles, ArrowLeftRight, CheckSquare, Timer, Scales } from '@/components/ui/icons';
import { LuxuryCard } from '@/components/ui/LuxuryCard';
import { FlagshipHero } from '@/components/ui/FlagshipHero';
import { MotivationScene } from '@/components/scenes/MotivationScene';
import { SmartLens } from '@/components/intel/SmartLens';
import { Numeric } from '@/components/ui/Numeric';
import { useApp } from '@/context/AppContext';
import { useMotionLevel } from '@/lib/useAppearance';
import { updateSettings } from '@/lib/db';
import { getTodayKey } from '@/lib/date';
import { dailyLineIndex, MOTIVATION_CATEGORIES, MOTIVATION_LINES, type MotivationCategory } from '@/lib/motivation';
import { sectionEyebrow } from '@/lib/sections';
import { CivicPowerHero } from './CivicPowerHero';

type Filter = 'all' | 'favorites' | MotivationCategory;

export function MotivationPage() {
  const { settings, setActiveTab, pushToast } = useApp();
  const systemReduceMotion = useReducedMotion();
  // The effective level (battery-governed in auto mode), not the stored preference.
  const motionLevel = useMotionLevel();
  const motionEnabled = !systemReduceMotion && motionLevel !== 'standard';
  const [filter, setFilter] = useState<Filter>('all');
  const [offset, setOffset] = useState(0);
  const [saving, setSaving] = useState(false);
  const [favoriteOverride, setFavoriteOverride] = useState<{ id: string; active: boolean } | null>(null);
  const storedFavorites = useMemo(() => Array.isArray(settings.motivationFavorites) ? settings.motivationFavorites : [], [settings.motivationFavorites]);
  const favorites = useMemo(() => {
    if (!favoriteOverride) return storedFavorites;
    const has = storedFavorites.includes(favoriteOverride.id);
    if (favoriteOverride.active === has) return storedFavorites;
    return favoriteOverride.active
      ? [...storedFavorites, favoriteOverride.id]
      : storedFavorites.filter((id) => id !== favoriteOverride.id);
  }, [favoriteOverride, storedFavorites]);

  useEffect(() => {
    if (!favoriteOverride) return;
    if (storedFavorites.includes(favoriteOverride.id) === favoriteOverride.active) setFavoriteOverride(null);
  }, [favoriteOverride, storedFavorites]);
  const lines = useMemo(() => MOTIVATION_LINES.filter((line) =>
    filter === 'all' || (filter === 'favorites' ? favorites.includes(line.id) : line.category === filter)
  ), [filter, favorites]);
  const line = lines.length ? lines[(dailyLineIndex(getTodayKey(), lines.length) + offset) % lines.length] : undefined;

  // The agora: interest per theme from the saved lessons (even when nothing is saved yet).
  const themeWeights = useMemo(
    () => MOTIVATION_CATEGORIES.map((category) => favorites.filter((id) => MOTIVATION_LINES.find((item) => item.id === id)?.category === category.id).length),
    [favorites]
  );
  const activeTheme = Math.max(0, MOTIVATION_CATEGORIES.findIndex((category) => category.id === line?.category));

  const select = (value: Filter) => { setFilter(value); setOffset(0); };
  const toggleFavorite = async () => {
    if (!line || saving) return;
    setSaving(true);
    try {
      const adding = !favorites.includes(line.id);
      const next = adding ? [...favorites, line.id] : favorites.filter((id) => id !== line.id);
      // Reflect the tap immediately. Dexie's live query remains the source of truth;
      // the short-lived override only bridges the async write to its next snapshot.
      setFavoriteOverride({ id: line.id, active: adding });
      await updateSettings({ motivationFavorites: next });
      pushToast({ title: next.includes(line.id) ? 'به علاقه‌مندی‌ها اضافه شد' : 'از علاقه‌مندی‌ها برداشته شد', tone: 'success' });
    } catch {
      setFavoriteOverride(null);
      pushToast({ title: 'ذخیره انجام نشد', description: 'دوباره تلاش کنید.', tone: 'warning' });
    } finally { setSaving(false); }
  };

  return (
    <div className="motivation-page space-y-5 pb-6" data-testid="motivation-page" data-motion-mode={motionEnabled ? motionLevel : 'standard'}>
      <FlagshipHero
        section="motivation"
        icon={Scales}
        eyebrow={sectionEyebrow('motivation')}
        title="قدرت و روان‌شناسی سیاست"
        meta="فکر مستقل · کنش مؤثر"
        stats={[
          { label: 'درس در کتابخانه', value: <Numeric value={MOTIVATION_LINES.length} />, tone: 'accent' },
          { label: 'ذخیره‌شده', value: <Numeric value={favorites.length} /> },
          { label: 'محور', value: <Numeric value={MOTIVATION_CATEGORIES.length} /> },
        ]}
        scene={<MotivationScene weights={themeWeights} active={activeTheme} />}
      />
      <SmartLens section="motivation" />
      <CivicPowerHero />
      <div className="motivation-page__manifesto" aria-label="رویکرد این بخش">
        <span className="motivation-page__manifesto-mark" aria-hidden="true">۰۱ / ۰۴</span>
        <p>قدرت را بخوان. ادعا را بسنج. بعد، آگاهانه انتخاب کن.</p>
        <span className="motivation-page__manifesto-note">درس کوتاه · شاهد مشخص · یک کنش امن و شدنی</span>
      </div>
      <div className="flex flex-wrap gap-1.5" aria-label="دسته‌بندی جمله‌ها">
        {([{ id: 'all' as const, label: 'همه' }, ...MOTIVATION_CATEGORIES, { id: 'favorites' as const, label: 'علاقه‌مندی‌ها' }]).map((item) => (
          <button key={item.id} type="button" aria-pressed={filter === item.id} onClick={() => select(item.id)}
            className={`motivation-filter min-h-12 rounded-full border px-4 py-2 text-xs ${filter === item.id ? 'border-[var(--accent-fg)] bg-[var(--accent)] text-[var(--accent-on)]' : 'border-[var(--border)] text-[var(--text-2)]'}`}
            data-selected={filter === item.id}>
            {item.label}
          </button>
        ))}
      </div>
      {line ? (
        <AnimatePresence mode="wait" initial={false}>
        <m.article
          key={line.id}
          className="motivation-letter civic-lesson"
          aria-label={`${line.title} — درس سیاست و روان‌شناسی`}
          data-lesson-entrance
          data-lesson-id={line.id}
          initial={motionEnabled ? { opacity: 0, y: 12 } : false}
          animate={{ opacity: 1, y: 0 }}
          exit={motionEnabled ? { opacity: 0, y: -8, pointerEvents: 'none' } : { opacity: 0, pointerEvents: 'none' }}
          transition={{ duration: motionEnabled ? 0.34 : 0.12, ease: [0.22, 1, 0.36, 1] }}
        >
          <div className="motivation-letter__header">
            <span className="flex items-center gap-2 text-xs font-semibold text-[var(--accent-fg)]"><Sparkles size={16} /> درس امروز · {MOTIVATION_CATEGORIES.find((item) => item.id === line.category)?.label}</span>
            <button type="button" disabled={saving} onClick={() => void toggleFavorite()} aria-label={favorites.includes(line.id) ? 'حذف از علاقه‌مندی‌ها' : 'افزودن به علاقه‌مندی‌ها'} aria-pressed={favorites.includes(line.id)} className="grid h-12 w-12 shrink-0 place-items-center rounded-full border border-[var(--border)] text-[var(--accent-fg)] disabled:opacity-50">
              <Heart size={19} weight={favorites.includes(line.id) ? 'fill' : 'regular'} />
            </button>
          </div>
          <div className="motivation-letter__body">
            <span className="motivation-letter__quote" aria-hidden="true">§</span>
            <h2 className="relative mb-2 text-xl font-black leading-8 text-[var(--accent-fg)]">{line.title}</h2>
            <blockquote className="relative text-[clamp(1.15rem,5vw,1.5rem)] font-bold leading-[1.9] text-[var(--text)]">{line.text}</blockquote>
          </div>
          <div className="civic-lesson__question">
            <p className="text-xs font-bold text-[var(--accent-fg)]">پرسشِ کلیدی</p>
            <p className="mt-1 text-sm leading-7 text-[var(--text)]">{line.question}</p>
          </div>
          <div className="motivation-letter__action">
            <p className="text-xs font-semibold text-[var(--accent-fg)]">تمرین میدانی · یک قدم قابل انجام</p>
            <p className="mt-1 text-sm leading-7 text-[var(--text)]">{line.action}</p>
          </div>
          <details className="civic-lesson__source">
            <summary>منبع و حدودِ شواهد</summary>
            <p className="mt-2 text-xs leading-6 text-[var(--text-2)]">{line.evidenceNote}</p>
            <a href={line.sourceUrl} target="_blank" rel="noreferrer" className="mt-2 inline-flex min-h-11 items-center text-xs font-semibold text-[var(--accent-fg)]">{line.source} ↗</a>
          </details>
          <button type="button" onClick={() => setOffset((value) => value + 1)} className="btn-ghost-luxury flex min-h-12 w-full items-center justify-center gap-2 rounded-xl px-3 text-sm font-semibold text-[var(--text)]">
            <ArrowLeftRight size={16} /> درس بعدی
          </button>
        </m.article>
        </AnimatePresence>
      ) : (
        <LuxuryCard className="space-y-2 p-5"><p className="text-sm font-bold text-[var(--text)]">هنوز درسی ذخیره نکرده‌ای</p><p className="text-xs leading-6 text-[var(--text-2)]">از دسته‌های دیگر درسی را با دکمهٔ قلب به علاقه‌مندی‌ها اضافه کن.</p><button type="button" onClick={() => select('all')} className="text-xs text-[var(--accent-fg)]">دیدن همهٔ جمله‌ها ←</button></LuxuryCard>
      )}
      <div className="grid grid-cols-2 gap-2">
        <button type="button" onClick={() => setActiveTab('tasks')} className="rail flex items-center gap-2 p-3 text-start text-xs text-[var(--text)]"><CheckSquare size={18} className="text-[var(--accent-fg)]" /> رفتن به وظایف</button>
        <button type="button" onClick={() => setActiveTab('focus')} className="rail flex items-center gap-2 p-3 text-start text-xs text-[var(--text)]"><Timer size={18} className="text-[var(--accent-fg)]" /> شروع تمرکز</button>
      </div>
    </div>
  );
}
