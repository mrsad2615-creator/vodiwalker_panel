import { useMemo, useState } from 'react';
import { BookOpen, ChevronLeft } from '@/components/ui/icons';
import { Numeric } from '@/components/ui/Numeric';
import { HomeBlock } from '@/features/dashboard/CommandCenter';
import { upsertJournalEntry } from '@/lib/db';
import { useJournal, useSettings } from '@/lib/queries';
import { MOODS, computeJournalStats } from '@/lib/journal';
import { formatJalaaliFull, getTodayKey } from '@/lib/date';
import { triggerHaptic } from '@/lib/native';
import { useAppActions } from '@/context/AppContext';
import type { JournalEntry } from '@/types/domain';
import { JournalSheet } from './JournalSheet';

/**
 * The journal, on the home screen, in the smallest possible footprint.
 *
 * Two paths, both one tap:
 *   · the day was fine, and you only want to record *how* it felt → press a mood;
 *   · something happened and you want it written → open the sheet.
 *
 * The streak line is the reason this card earns its space: it turns a note-taking
 * feature into a habit with a visible chain.
 */
/** Home's «ژورنال امروز» card; «لحظه‌ها و تاریخچه» opens the full journal over Home. */
export function JournalCard({ onOpenJournal }: { onOpenJournal: () => void }) {
  const { pushToast } = useAppActions();
  const settings = useSettings();
  const entries = useJournal();
  const [sheetOpen, setSheetOpen] = useState(false);
  const [quickEntry, setQuickEntry] = useState<JournalEntry | null>(null);
  const todayKey = getTodayKey();

  const todayEntry = entries.find((entry) => entry.dateKey === todayKey) ?? null;
  const stats = useMemo(() => computeJournalStats(entries, todayKey), [entries, todayKey]);
  const dateInfo = formatJalaaliFull(todayKey);

  const quickMood = async (mood: number) => {
    try {
      const saved = await upsertJournalEntry(todayKey, { mood }, null);
      void triggerHaptic('light', settings.hapticsEnabled);
      setQuickEntry(saved);
      setSheetOpen(true);
      pushToast({ title: 'حال امروز ثبت شد', description: 'اگر خواستی، یک خط هم بنویس.', tone: 'success' });
    } catch {
      pushToast({ title: 'ثبت انجام نشد', description: 'ممکن است یادداشت امروز هم‌زمان تغییر کرده باشد.', tone: 'warning' });
    }
  };

  const todayMood = todayEntry ? MOODS.find((mood) => mood.value === todayEntry.mood) ?? null : null;

  // Home's shell (R33): the day as the eyebrow, the chain as the aside, and the
  // five moods as one scale — the level marks are the reading, not decoration.
  return (
    <>
      <HomeBlock
        icon={BookOpen}
        className="hc-journal"
        eyebrow={<>{dateInfo.weekday} <Numeric value={dateInfo.day} variant="geo" /> {dateInfo.month}</>}
        title="ژورنال امروز"
        aside={
          <span className="hc-head__meta">
            {stats.streak > 0 ? <><Numeric value={stats.streak} variant="geo" /> روز پیوسته</> : 'شروع تازه'}
          </span>
        }
      >
        {todayEntry ? (
          <button type="button" onClick={() => setSheetOpen(true)} className="hc-journal__entry">
            <span className="hc-mood-mark" data-level={todayEntry.mood ?? 0} aria-hidden="true"><i /><i /><i /><i /><i /></span>
            <span className="min-w-0 flex-1">
              <span className="hc-journal__mood">{todayMood?.label ?? 'ثبت شد'}</span>
              <span className="hc-journal__line">{todayEntry.highlight || todayEntry.note || 'یادداشت کوتاه امروز…'}</span>
            </span>
            <ChevronLeft className="h-4 w-4 shrink-0 text-[var(--text-3)]" aria-hidden="true" />
          </button>
        ) : (
          <div className="hc-journal__ask">
            <p className="hc-journal__q">امروز چطور بود؟</p>
            <div className="hc-moods" role="group" aria-label="حال امروز">
              {MOODS.map((mood) => (
                <button key={mood.value} type="button" onClick={() => void quickMood(mood.value)} aria-label={`حال ${mood.label}`} className="hc-mood">
                  <span className="hc-mood-mark" data-level={mood.value} aria-hidden="true"><i /><i /><i /><i /><i /></span>
                  {mood.label}
                </button>
              ))}
            </div>
          </div>
        )}

        <div className="hc-journal__foot">
          <span className="hc-hint">
            {stats.weekAverage !== null ? (
              <>میانگین هفته: <Numeric value={stats.weekAverage} variant="geo" /> از ۵</>
            ) : (
              <><Numeric value={stats.total} variant="geo" /> یادداشت ثبت شده</>
            )}
          </span>
          <span className="flex items-center">
            <button type="button" onClick={onOpenJournal} className="hc-link hc-link--quiet">لحظه‌ها و تاریخچه</button>
            <button type="button" onClick={() => setSheetOpen(true)} className="hc-link">{todayEntry ? 'ویرایش' : 'نوشتن'}</button>
          </span>
        </div>
      </HomeBlock>

      <JournalSheet
        open={sheetOpen}
        entry={todayEntry ?? quickEntry}
        onClose={() => { setSheetOpen(false); setQuickEntry(null); }}
      />
    </>
  );
}
