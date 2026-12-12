import { Check, Clock, Minus, X } from '@/components/ui/icons';
import { Numeric } from '@/components/ui/Numeric';
import { LuxuryCard } from '@/components/ui/LuxuryCard';

interface HabitDayStatusPanelProps {
  scheduled: number;
  completed: number;
  partial: number;
  missed: number;
  unlogged: number;
  future: boolean;
}

const RING = 2 * Math.PI * 43;

export function HabitDayStatusPanel({ scheduled, completed, partial, missed, unlogged, future }: HabitDayStatusPanelProps) {
  const safeTotal = Math.max(0, scheduled);
  const completion = safeTotal ? Math.round((completed / safeTotal) * 100) : 0;
  const statuses = [
    { key: 'done', label: 'انجام‌شده', detail: 'کامل ثبت شده', value: completed, color: 'var(--accent-fg)', icon: Check },
    { key: 'partial', label: 'ناقص', detail: 'پیشرفت بخشی', value: partial, color: 'var(--warn)', icon: Clock },
    { key: 'missed', label: 'انجام‌نشده', detail: 'به‌عنوان ازدست‌رفته ثبت شده', value: missed, color: 'var(--danger-fg)', icon: X },
    { key: 'unlogged', label: future ? 'در انتظار روز' : 'ثبت‌نشده', detail: future ? 'موعد این عادت هنوز نرسیده' : 'هنوز وضعیتی ثبت نشده', value: unlogged, color: 'var(--text-3)', icon: Minus },
  ];
  let offset = 0;

  return (
    <LuxuryCard variant="subtle" className="habit-day-status" data-testid="habit-day-status">
      <header className="habit-day-status__header">
        <div className="min-w-0">
          <span className="habit-day-status__eyebrow">DAY PROFILE · HABITS</span>
          <h2>وضعیت عادت‌ها در روز انتخاب‌شده</h2>
          <p>فقط عادت‌های برنامه‌ریزی‌شده برای این تاریخ</p>
        </div>
        <span className="habit-day-status__total"><Numeric value={safeTotal} /><small>عادت</small></span>
      </header>

      <div className="habit-day-status__body">
        <div className="habit-day-status__ring-wrap" role="img" aria-label={`${completed} از ${safeTotal} عادت کامل شده، ${completion} درصد`}>
          <svg className="habit-day-status__ring" viewBox="0 0 100 100" aria-hidden="true">
            <circle className="habit-day-status__track" cx="50" cy="50" r="43" />
            {statuses.map((item) => {
              const portion = safeTotal ? item.value / safeTotal : 0;
              const length = RING * portion;
              const circleOffset = offset;
              offset += length;
              if (length <= 0) return null;
              return (
                <circle
                  key={item.key}
                  className="habit-day-status__segment"
                  cx="50" cy="50" r="43"
                  stroke={item.color}
                  style={{ '--segment-delay': `${statuses.indexOf(item) * 90}ms`, '--segment-offset': `${-circleOffset}px`, '--segment-length': `${length}px` } as React.CSSProperties}
                />
              );
            })}
          </svg>
          <div className="habit-day-status__ring-center">
            <strong><Numeric value={completion} /><small>%</small></strong>
            <span>تکمیل کامل</span>
          </div>
        </div>

        <div className="habit-day-status__rows">
          {statuses.map((item, index) => {
            const ratio = safeTotal ? Math.min(100, (item.value / safeTotal) * 100) : 0;
            const Icon = item.icon;
            return (
              <div className="habit-day-status__row" key={item.key} style={{ '--row-delay': `${index * 70}ms` } as React.CSSProperties}>
                <span className="habit-day-status__icon" style={{ color: item.color, background: `color-mix(in srgb, ${item.color} 11%, var(--surface-2))` }} aria-hidden="true"><Icon /></span>
                <div className="habit-day-status__row-main">
                  <div className="habit-day-status__row-copy"><span>{item.label}</span><small>{item.detail}</small></div>
                  <div className="habit-day-status__bar" role="progressbar" aria-label={item.label} aria-valuemin={0} aria-valuemax={Math.max(1, safeTotal)} aria-valuenow={item.value}>
                    <span style={{ width: `${ratio}%`, background: item.color, '--status-width': `${ratio}%`, '--row-delay': `${index * 80}ms` } as React.CSSProperties} />
                  </div>
                </div>
                <strong className="habit-day-status__count"><Numeric value={item.value} /></strong>
              </div>
            );
          })}
        </div>
      </div>
      {safeTotal === 0 && <p className="habit-day-status__empty">برای این تاریخ عادتی برنامه‌ریزی نشده است.</p>}
    </LuxuryCard>
  );
}
