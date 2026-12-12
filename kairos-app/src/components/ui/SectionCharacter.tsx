import { useState } from 'react';
import { useLiveQuery } from 'dexie-react-hooks';
import { db } from '@/lib/db';
import { mascotCueForEvent, isRecentMascotEvent } from '@/components/motion/mascotFeedback';
import { AnimatePresence, m, useReducedMotion } from 'framer-motion';
import {
  BarChart3,
  BookOpen,
  CalendarDays,
  CheckSquare,
  Compass,
  Flame,
  Folder,
  Heart,
  Home,
  Settings,
  Sparkles,
  Timer,
} from '@/components/ui/icons';
import type { NavTab } from '@/types/domain';
import { useApp } from '@/context/AppContext';
import { getMotionProfile } from '@/components/motion/motionProfile';

const CHARACTERS: Record<NavTab, {
  name: string;
  title: string;
  line: string;
  kind: 'owl' | 'fox' | 'cat' | 'sprout' | 'star' | 'moon';
  icon: typeof Home;
}> = {
  dashboard: { name: 'نوا', title: 'همراه روز', line: 'یک قدم کوچک هم، شروعِ یک روز خوب است.', kind: 'star', icon: Home },
  planner: { name: 'آرا', title: 'نقشه‌کش هفته', line: 'برنامه، پیشنهاد است؛ تو مسیر را انتخاب می‌کنی.', kind: 'owl', icon: Compass },
  assistant: { name: 'پیکو', title: 'یارِ فکر', line: 'با هم سؤال را روشن می‌کنیم؛ تصمیم با توست.', kind: 'fox', icon: Sparkles },
  tasks: { name: 'تیکو', title: 'نگهبان کارها', line: 'کار بعدی را انتخاب کن؛ لازم نیست همه‌چیز همین حالا تمام شود.', kind: 'cat', icon: CheckSquare },
  habits: { name: 'جوانه', title: 'دوستِ عادت‌ها', line: 'تداوم از کامل‌بودن مهم‌تر است.', kind: 'sprout', icon: Flame },
  focus: { name: 'تیک‌تاک', title: 'همراه تمرکز', line: 'فقط همین بازه؛ آرام و پیوسته.', kind: 'owl', icon: Timer },
  motivation: { name: 'دیدار', title: 'پرسشگرِ امروز', line: 'ادعا را بسنج، بعد آگاهانه انتخاب کن.', kind: 'fox', icon: Heart },
  projects: { name: 'فاز', title: 'سازندهٔ مسیر', line: 'پروژه با یک گامِ روشن جلو می‌رود.', kind: 'cat', icon: Folder },
  calendar: { name: 'روزبان', title: 'راهنمای زمان', line: 'برای زمان جا باز کن؛ نه برای عجله.', kind: 'moon', icon: CalendarDays },
  analytics: { name: 'آمارک', title: 'خوانندهٔ روندها', line: 'داده‌ها راهنما هستند، نه قضاوت.', kind: 'owl', icon: BarChart3 },
  settings: { name: 'رَسا', title: 'همراهِ تنظیمات', line: 'فضای خودت را مطابق نیازت بساز.', kind: 'sprout', icon: Settings },
  knowledge: { name: 'کتابک', title: 'دوستِ دانایی', line: 'نکته‌های خوب را نگه دار تا دوباره پیدایشان کنی.', kind: 'fox', icon: BookOpen },
};

function CharacterArt({ section, large = false }: { section: NavTab; large?: boolean }) {
  const artClass = large ? 'section-character__art section-character__art--large' : 'section-character__art';
  if (section !== 'settings' && section !== 'knowledge') {
    return <img src={`/section-mascots/${section}.png`} alt="" aria-hidden="true" className={`${artClass} section-character__image`} loading="lazy" decoding="async" />;
  }
  const character = CHARACTERS[section];
  const id = `mascot-${section}`;
  const ears = character.kind === 'fox'
    ? <><path d="M38 49 32 21q17 2 27 20m23 8 6-28Q71 23 61 41"/><path d="m39 37-1-8 11 9m28-1 11-9-1 9" className="section-mascot__inner"/></>
    : character.kind === 'owl'
      ? <><path d="m37 45 3-18 15 12m28 6-3-18-15 12"/><path d="m41 36 2-7 7 7m26 0 7-7 2 7" className="section-mascot__inner"/></>
      : character.kind === 'cat'
        ? <><path d="m37 48 1-23 20 15m25 8-1-23-20 15"/><path d="m42 38 1-7 9 8m20 0 9-8 1 7" className="section-mascot__inner"/></>
        : character.kind === 'sprout'
          ? <><path d="M59 40C42 38 35 25 39 16c13 1 21 9 22 21m0 2c4-17 17-23 26-17-1 13-10 21-24 22"/><path d="M60 40V23" fill="none"/></>
          : character.kind === 'moon'
            ? <path d="M73 18a36 36 0 1 0 29 57A31 31 0 0 1 73 18Z"/>
            : character.kind === 'star'
              ? <path d="m60 13 10 21 23 3-17 16 4 23-20-11-20 11 4-23-17-16 23-3z"/>
              : character.kind === 'chameleon'
                ? <><path d="M38 50q-5-21 14-28 19-6 31 10l7 18-9 17H48Z"/><path d="M80 65q24 5 17 21-5 10-16 2" fill="none"/></>
                : <><path d="M36 51q-3-28 24-30 27 2 24 30v12q-1 21-24 22-23-1-24-22Z"/><path d="M37 76q-16-4-12 9 4 8 13 2m45-11q16-4 12 9-4 8-13 2" fill="none"/></>;
  const accessory = {
    dashboard: <g className="section-mascot__prop"><circle cx="91" cy="34" r="12"/><path d="M91 17v5m0 24v5M74 34h5m24 0h5m-29-12 4 4m17 17 4 4m0-25-4 4m-17 17-4 4"/></g>,
    planner: <g className="section-mascot__prop"><path d="M17 43q12-5 22 0v21q-10-5-22 0zm22 0q10-5 22 0v21q-10-5-22 0z"/><path d="m26 52 5 4 9-11"/></g>,
    assistant: <g className="section-mascot__prop"><path d="m96 17 3 9 9 3-9 3-3 9-3-9-9-3 9-3z"/><circle cx="19" cy="35" r="3"/></g>,
    tasks: <g className="section-mascot__prop"><rect x="79" y="39" width="25" height="27" rx="6"/><path d="m85 52 5 5 9-11"/></g>,
    habits: <g className="section-mascot__prop"><path d="M83 34q-1-17 16-19 2 17-14 22M81 37q-16-2-17-17 16 0 20 14"/><path d="M81 38v-9" fill="none"/></g>,
    focus: <g className="section-mascot__prop"><circle cx="91" cy="39" r="15"/><path d="M91 29v10l7 5"/></g>,
    motivation: <g className="section-mascot__prop"><path d="M92 25c-9-11-23 1 0 19 23-18 9-30 0-19Z"/></g>,
    projects: <g className="section-mascot__prop"><rect x="82" y="42" width="19" height="19" rx="4"/><rect x="92" y="31" width="17" height="17" rx="4"/><path d="M87 51h8m5-12h5"/></g>,
    calendar: <g className="section-mascot__prop"><rect x="80" y="36" width="25" height="27" rx="5"/><path d="M80 44h25m-18-12v8m11-8v8m-12 11h3m5 0h3"/></g>,
    analytics: <g className="section-mascot__prop"><path d="M82 64V49h7v15m4 0V38h7v26m4 0V29h7v35"/></g>,
    settings: <g className="section-mascot__prop"><path d="m94 26 3 4 5 1v5l-3 4 1 5-5 2-5-2-4 2-4-4 1-5-3-4 3-5 5-1 3-4z"/><circle cx="91" cy="38" r="4"/></g>,
    knowledge: <g className="section-mascot__prop"><path d="M82 40q11-5 21 0v23q-10-5-21 0zm0 0q-11-5-21 0v23q10-5 21 0z"/><path d="M68 48h8m-8 6h8m11-6h9m-9 6h9"/></g>,
  }[section];
  return (
    <svg viewBox="0 0 120 110" role="img" aria-hidden="true" className={`${artClass} section-mascot`}>
      <defs>
        <linearGradient id={`${id}-body`} x1="0" y1="0" x2="1" y2="1"><stop stopColor="var(--character-glow)"/><stop offset="1" stopColor="var(--character-color)"/></linearGradient>
        <linearGradient id={`${id}-ear`} x1="0" y1="0" x2="0" y2="1"><stop stopColor="var(--character-color)"/><stop offset="1" stopColor="var(--character-accent)"/></linearGradient>
      </defs>
      <ellipse cx="60" cy="98" rx="27" ry="5" className="section-mascot__shadow"/>
      <g className="section-mascot__silhouette" stroke="var(--character-accent)" strokeWidth="2.4" strokeLinejoin="round" strokeLinecap="round">
        <g fill={`url(#${id}-ear)`}>{ears}</g>
        {character.kind !== 'star' && character.kind !== 'moon' && <path d="M34 57q0-19 26-19t26 19v19q0 17-26 17T34 76Z" fill={`url(#${id}-body)`}/>}
        {character.kind === 'star' && <path d="m60 35 8 14 17 2-12 12 3 17-16-8-16 8 3-17-12-12 17-2z" fill={`url(#${id}-body)`}/>}
        {character.kind === 'moon' && <path d="M67 37a28 28 0 1 0 24 44A25 25 0 0 1 67 37Z" fill={`url(#${id}-body)`}/>}
        {character.kind === 'owl' && <><ellipse cx="48" cy="65" rx="12" ry="14" fill="var(--character-glow)"/><ellipse cx="72" cy="65" rx="12" ry="14" fill="var(--character-glow)"/></>}
        {character.kind !== 'star' && character.kind !== 'moon' && <><ellipse cx="49" cy="65" rx="4.3" ry="5.3" fill="var(--character-dark)" stroke="none"/><ellipse cx="71" cy="65" rx="4.3" ry="5.3" fill="var(--character-dark)" stroke="none"/><circle cx="50" cy="63" r="1.3" fill="white" stroke="none"/><circle cx="72" cy="63" r="1.3" fill="white" stroke="none"/><path d="M55 77q5 5 10 0" fill="none" stroke="var(--character-dark)" strokeWidth="2"/></>}
        {character.kind === 'star' && <><circle cx="54" cy="61" r="2.5" fill="var(--character-dark)"/><circle cx="67" cy="61" r="2.5" fill="var(--character-dark)"/><path d="M57 70q4 3 8 0" fill="none" stroke="var(--character-dark)" strokeWidth="1.8"/></>}
        {character.kind === 'moon' && <><circle cx="67" cy="60" r="2.4" fill="var(--character-dark)"/><circle cx="78" cy="64" r="2.4" fill="var(--character-dark)"/><path d="M68 69q4 4 8 1" fill="none" stroke="var(--character-dark)" strokeWidth="1.7"/></>}
        <path d="M40 84q-6 4-5 9m45-9q6 4 5 9" fill="none" strokeWidth="3"/>
        {accessory}
      </g>
    </svg>
  );
}

export function SectionCharacter({ section }: { section: NavTab }) {
  const [expanded, setExpanded] = useState(false);
  const { settings } = useApp();
  const latestEvent = useLiveQuery(() => db.eventHistory.orderBy('at').last(), []);
  const cue = latestEvent && isRecentMascotEvent(latestEvent) ? mascotCueForEvent(latestEvent) : null;
  const sectionCue = (section === 'tasks' && cue === 'task-done') || (section === 'habits' && cue === 'habit-done') || (section === 'focus' && cue === 'focus-finished') || (section === 'dashboard' && cue === 'goal-done') || (section === 'projects' && cue === 'project-stage-done');
  const profile = getMotionProfile(settings.motionLevel, Boolean(useReducedMotion()));
  const quietMotion = !profile.spatial;
  const character = CHARACTERS[section];
  const Icon = character.icon;
  const mascotMotion = profile.mascot;
  const animation = profile.spatial
    ? { y: [0, -mascotMotion.bob, 0], rotate: [0, mascotMotion.tilt, 0], scale: [1, 1 + mascotMotion.scale, 1] }
    : { y: 0, rotate: 0, scale: 1 };
  const idleTransition = { duration: mascotMotion.cycleSeconds, repeat: profile.spatial ? Infinity : 0, ease: 'easeInOut' as const };
  return (
    <m.section
      className={`section-character ${expanded ? 'section-character--expanded' : ''}`}
      aria-label={`همراه ${character.name} برای بخش ${character.title}`}
      data-character-section={section}
      initial={quietMotion ? false : { opacity: 0, y: 8 }}
      animate={{ opacity: 1, y: 0 }}
      transition={{ duration: quietMotion ? 0 : .32, ease: 'easeOut' }}
    >
      <button type="button" className="section-character__toggle" aria-expanded={expanded} aria-controls={expanded ? `section-character-details-${section}` : undefined} onClick={() => setExpanded((value) => !value)}>
        <m.span className="section-character__avatar" data-feedback-cue={sectionCue && profile.spatial ? cue : undefined} animate={sectionCue && profile.spatial ? { y: [0, -mascotMotion.bob * 1.6, 0], rotate: [0, -mascotMotion.tilt, 0], scale: [1, 1.12, 1] } : animation} transition={sectionCue && profile.spatial ? { duration: 0.72, ease: 'easeOut' } : idleTransition} whileHover={profile.spatial ? { scale: 1.035, rotate: -1 } : undefined} whileTap={profile.feedback ? { scale: 0.975 } : undefined}>
          <CharacterArt section={section} />
          <span className="section-character__badge" aria-hidden="true"><Icon size={14} weight="duotone" /></span>
        </m.span>
        <span className="section-character__copy">
          <span className="section-character__name">{character.name}<span aria-hidden="true"> · </span><span className="section-character__role">{character.title}</span></span>
          <span className="section-character__line">{character.line}</span>
        </span>
        <span className="section-character__action" aria-hidden="true">{expanded ? '−' : '+'}</span>
      </button>
      <AnimatePresence initial={false}>
        {expanded && (
          <m.div id={`section-character-details-${section}`} className="section-character__large" initial={quietMotion ? false : { opacity: 0, height: 0 }} animate={{ opacity: 1, height: 'auto' }} exit={quietMotion ? undefined : { opacity: 0, height: 0 }} transition={{ duration: quietMotion ? 0 : .28, ease: 'easeOut' }}>
            <div className="section-character__large-copy"><span className="section-character__eyebrow">همراه این بخش</span><h2>{character.name}</h2><p>{character.line}</p><span className="section-character__motto">هر قدم، بخشی از مسیر است.</span></div>
            <m.div className="section-character__large-art" animate={animation} transition={idleTransition}><CharacterArt section={section} large /><span className="section-character__large-badge"><Icon size={18} weight="duotone" /></span></m.div>
          </m.div>
        )}
      </AnimatePresence>
    </m.section>
  );
}
