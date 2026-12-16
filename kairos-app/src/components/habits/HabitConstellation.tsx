import { useMemo, useState } from 'react';
import { m, useReducedMotion } from 'framer-motion';
import { useMotionLevel } from '@/lib/useAppearance';

export interface HabitPulse {
  id: string;
  title: string;
  adherence: number;
  currentStreak: number;
}

/** Preserve both ends of the habit story: habits needing recovery and streaks worth protecting. */
export function selectOrbitHabits(habits: HabitPulse[], limit = 8): HabitPulse[] {
  const safeLimit = Math.max(0, Math.min(8, Math.floor(limit)));
  if (habits.length <= safeLimit) return habits;
  const byNeedsAttention = [...habits].sort((a, b) => a.adherence - b.adherence || b.currentStreak - a.currentStreak);
  const byStreak = [...habits].sort((a, b) => b.currentStreak - a.currentStreak || b.adherence - a.adherence);
  const selected = new Map<string, HabitPulse>();
  const half = Math.ceil(safeLimit / 2);
  byNeedsAttention.slice(0, half).forEach((habit) => selected.set(habit.id, habit));
  byStreak.forEach((habit) => {
    if (selected.size < safeLimit) selected.set(habit.id, habit);
  });
  return [...selected.values()].slice(0, safeLimit);
}

interface HabitConstellationProps {
  habits: HabitPulse[];
  onSelect: (habitId: string) => void;
}

/** Living habit constellation: each orbit point is a real habit and opens its detail. */
export function HabitConstellation({ habits, onSelect }: HabitConstellationProps) {
  const [selectedId, setSelectedId] = useState<string | null>(null);
  const reduce = useReducedMotion();
  const level = useMotionLevel();
  const spatial = !reduce && level !== 'standard';
  const constellation = useMemo(() => selectOrbitHabits(habits), [habits]);
  const average = habits.length
    ? Math.round(habits.reduce((sum, habit) => sum + Math.max(0, Math.min(100, habit.adherence)), 0) / habits.length)
    : 0;
  const selected = habits.find((habit) => habit.id === selectedId) ?? constellation[0] ?? null;

  return (
    <section className="habit-constellation" aria-labelledby="habit-constellation-title">
      <div className="habit-constellation__heading">
        <div><span>RHYTHM FIELD · LIVE</span><h2 id="habit-constellation-title">میدان ریتم عادت‌ها</h2></div>
        <span className="habit-constellation__count">{habits.length} عادت</span>
      </div>
      <div className="habit-constellation__stage">
        <div className="habit-constellation__orbit habit-constellation__orbit--outer" aria-hidden="true" />
        <div className="habit-constellation__orbit habit-constellation__orbit--inner" aria-hidden="true" />
        <m.div className="habit-constellation__sun" aria-hidden="true" animate={spatial ? { scale: [1, 1.04, 1] } : undefined} transition={spatial ? { duration: 5.2, repeat: Infinity, ease: 'easeInOut' } : undefined}>
          <span>ریتم کلی</span><b>{average}<small>٪</small></b><i style={{ '--habit-progress': `${average}%` } as React.CSSProperties} />
        </m.div>
        {constellation.map((habit, index) => {
          const angle = -90 + (360 / Math.max(1, constellation.length)) * index;
          const radius = constellation.length > 5 ? 43 : 39;
          const isSelected = selected?.id === habit.id;
          const adherence = Math.max(0, Math.min(100, habit.adherence));
          return (
            <button
              type="button"
              key={habit.id}
              className="habit-constellation__star"
              data-selected={isSelected ? 'true' : 'false'}
              aria-pressed={isSelected}
              aria-label={`${habit.title}، پایبندی ${adherence} درصد، زنجیره ${habit.currentStreak} روز`}
              onClick={() => setSelectedId(habit.id)}
              style={{
                left: `${50 + Math.cos((angle * Math.PI) / 180) * radius}%`,
                top: `${50 + Math.sin((angle * Math.PI) / 180) * radius}%`,
                '--star-strength': `${0.32 + adherence / 145}`,
                '--star-delay': `${index * 65}ms`,
              } as React.CSSProperties}
            >
              <span className="habit-constellation__star-core" aria-hidden="true" />
              <span className="habit-constellation__star-label">{habit.title}</span>
            </button>
          );
        })}
      </div>
      {selected ? (
        <div className="habit-constellation__readout" aria-live="polite" aria-atomic="true">
          <div><b>{selected.title}</b><span>{selected.currentStreak} روز زنجیره</span></div>
          <div className="habit-constellation__readout-meter" role="progressbar" aria-label={`پایبندی به ${selected.title}`} aria-valuemin={0} aria-valuemax={100} aria-valuenow={Math.max(0, Math.min(100, selected.adherence))}>
            <i style={{ width: `${Math.max(0, Math.min(100, selected.adherence))}%` }} />
          </div>
          <button type="button" onClick={() => onSelect(selected.id)}>نمایش جزئیات عادت <span aria-hidden="true">↗</span></button>
        </div>
      ) : (
        <p className="habit-constellation__empty">هنوز عادتی در میدان نیست؛ یک عادت کوچک می‌تواند آغاز ریتم تازه باشد.</p>
      )}
      {habits.length > constellation.length && <p className="sr-only">نمایش {constellation.length} عادت از {habits.length} عادت فعال.</p>}
    </section>
  );
}
