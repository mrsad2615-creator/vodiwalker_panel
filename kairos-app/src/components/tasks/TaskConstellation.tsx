import { useMemo, useState } from 'react';
import { m, useReducedMotion } from 'framer-motion';
import { useMotionLevel } from '@/lib/useAppearance';
import type { EisenhowerQuadrant, Task, TaskPriority } from '@/types/domain';

interface TaskConstellationProps {
  tasks: Pick<Task, 'id' | 'title' | 'quadrant' | 'status' | 'priority'>[];
  onOpenTask: (taskId: string) => void;
}

const regions: Array<{ id: EisenhowerQuadrant; title: string; note: string; placement: string }> = [
  { id: 'q1', title: 'انجام بده', note: 'مهم و فوری', placement: 'northwest' },
  { id: 'q2', title: 'برنامه‌ریزی', note: 'مهم و غیرفوری', placement: 'northeast' },
  { id: 'q3', title: 'واگذار کن', note: 'فوری و کم‌اهمیت', placement: 'southwest' },
  { id: 'q4', title: 'حذف / محدود', note: 'کم‌اهمیت', placement: 'southeast' },
];

const priorityWeight: Record<TaskPriority, number> = { high: 3, medium: 2, low: 1 };

/** A spatial, actionable map of open work; the map never hides the canonical list below. */
export function TaskConstellation({ tasks, onOpenTask }: TaskConstellationProps) {
  const [selected, setSelected] = useState<EisenhowerQuadrant>('q1');
  const reduce = useReducedMotion();
  const motionLevel = useMotionLevel();
  const quiet = reduce || motionLevel === 'standard';
  const openTasks = useMemo(
    () => tasks.filter((task) => task.status !== 'completed'),
    [tasks]
  );
  const sortedInSelected = openTasks
    .filter((task) => task.quadrant === selected)
    .sort((a, b) => priorityWeight[b.priority] - priorityWeight[a.priority] || a.title.localeCompare(b.title, 'fa'))
    .slice(0, 3);
  const region = regions.find((item) => item.id === selected) ?? regions[0];

  return (
    <section className="task-constellation" aria-labelledby="task-constellation-title">
      <div className="task-constellation__heading">
        <div><span className="task-constellation__eyebrow">EISENHOWER MAP · LIVE</span><h2 id="task-constellation-title">نقشهٔ چهار ناحیه</h2></div>
        <span className="task-constellation__total"><b>{openTasks.length}</b> باز</span>
      </div>
      <div className="task-constellation__map">
        <div className="task-constellation__backplane" aria-hidden="true"><i /><i /><i /></div>
        <m.div className="task-constellation__core" aria-hidden="true" animate={quiet ? undefined : { scale: [1, 1.035, 1] }} transition={{ duration: 4.8, repeat: Infinity, ease: 'easeInOut' }}>
          <span>FOCUS</span><b>{openTasks.length}</b><small>کار باز</small>
        </m.div>
        {regions.map((item, index) => {
          const count = openTasks.filter((task) => task.quadrant === item.id).length;
          const active = selected === item.id;
          return (
            <button key={item.id} type="button" className={`task-constellation__node task-constellation__node--${item.placement}`} data-active={active} aria-pressed={active} onClick={() => setSelected(item.id)}>
              <span className="task-constellation__node-dot" aria-hidden="true" />
              <span className="task-constellation__node-copy"><b>{item.title}</b><small>{item.note}</small></span>
              <span className="task-constellation__node-count">{count}</span>
              <span className="sr-only">ناحیهٔ {index + 1} از ۴</span>
            </button>
          );
        })}
      </div>
      <div className="task-constellation__queue" aria-live="polite" aria-atomic="true">
        <div className="task-constellation__queue-title"><span>{region.title}</span><small>{region.note}</small></div>
        {sortedInSelected.length ? sortedInSelected.map((task) => (
          <button type="button" key={task.id} className="task-constellation__task" onClick={() => onOpenTask(task.id)}>
            <span className={`task-constellation__priority task-constellation__priority--${task.priority}`} aria-hidden="true" />
            <span>{task.title}</span><span aria-hidden="true">↗</span>
          </button>
        )) : <p className="task-constellation__empty">این ناحیه آرام است؛ می‌توانی ظرفیتش را به کار مهم‌تری بدهی.</p>}
      </div>
    </section>
  );
}
