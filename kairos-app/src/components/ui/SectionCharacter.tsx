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
  icon: typeof Home;
}> = {
  dashboard: { name: 'نوا', title: 'همراه روز', line: 'یک قدم کوچک هم، شروعِ یک روز خوب است.', icon: Home },
  planner: { name: 'آرا', title: 'نقشه‌کش هفته', line: 'برنامه، پیشنهاد است؛ تو مسیر را انتخاب می‌کنی.', icon: Compass },
  assistant: { name: 'پیکو', title: 'یارِ فکر', line: 'با هم سؤال را روشن می‌کنیم؛ تصمیم با توست.', icon: Sparkles },
  tasks: { name: 'تیکو', title: 'نگهبان کارها', line: 'کار بعدی را انتخاب کن؛ لازم نیست همه‌چیز همین حالا تمام شود.', icon: CheckSquare },
  habits: { name: 'جوانه', title: 'دوستِ عادت‌ها', line: 'تداوم از کامل‌بودن مهم‌تر است.', icon: Flame },
  focus: { name: 'تیک‌تاک', title: 'همراه تمرکز', line: 'فقط همین بازه؛ آرام و پیوسته.', icon: Timer },
  motivation: { name: 'دیدار', title: 'پرسشگرِ امروز', line: 'ادعا را بسنج، بعد آگاهانه انتخاب کن.', icon: Heart },
  projects: { name: 'فاز', title: 'سازندهٔ مسیر', line: 'پروژه با یک گامِ روشن جلو می‌رود.', icon: Folder },
  calendar: { name: 'روزبان', title: 'راهنمای زمان', line: 'برای زمان جا باز کن؛ نه برای عجله.', icon: CalendarDays },
  analytics: { name: 'آمارک', title: 'خوانندهٔ روندها', line: 'داده‌ها راهنما هستند، نه قضاوت.', icon: BarChart3 },
  settings: { name: 'رَسا', title: 'همراهِ تنظیمات', line: 'فضای خودت را مطابق نیازت بساز.', icon: Settings },
  knowledge: { name: 'کتابک', title: 'دوستِ دانایی', line: 'نکته‌های خوب را نگه دار تا دوباره پیدایشان کنی.', icon: BookOpen },
};

function CharacterArt({ section, large = false }: { section: NavTab; large?: boolean }) {
  const artClass = large ? 'section-character__art section-character__art--large' : 'section-character__art';
  // A section mascot with no image (e.g. the knowledge room) must degrade to the
  // badge, not render a broken-image glyph. Hide the element once it fails to load.
  const [failed, setFailed] = useState(false);
  if (failed) return null;
  return (
    <img
      src={`/section-mascots/${section}.png`}
      alt=""
      aria-hidden="true"
      className={`${artClass} section-character__image`}
      loading="lazy"
      decoding="async"
      onError={() => setFailed(true)}
    />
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
