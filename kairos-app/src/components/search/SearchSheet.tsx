import { useEffect, useEffectEvent, useId, useMemo, useRef, useState, type KeyboardEvent } from 'react';
import { Search, CornerDownLeft, X } from '@/components/ui/icons';
import { useGoals, useHabits, useTasks } from '@/lib/queries';
import { useLiveQuery } from 'dexie-react-hooks';
import { db } from '@/lib/db';
import { buildSearchIndex, searchEverything, type SearchResult } from '@/lib/search';
import { useAppActions } from '@/context/AppContext';
import { getTodayKey } from '@/lib/date';
import { requestJournalDay } from '@/lib/journalFocus';
import { requestRoomLink } from '@/lib/roomLinks';

const KIND_LABEL: Record<SearchResult['kind'], string> = {
  section: 'بخش',
  task: 'وظیفه',
  habit: 'عادت',
  goal: 'هدف',
  note: 'یادداشت',
};

interface SearchSheetProps {
  open: boolean;
  onClose: () => void;
}

/**
 * The whole workspace behind one box.
 *
 * Keyboard-first, because that is how a search is actually used: type, arrow
 * down, Enter. On a phone the same list is a thumb list. Results are grouped by
 * nothing but relevance — a section you typed by name sits next to the task that
 * matched it, which is exactly the point of a global box.
 */
export function SearchSheet({ open, onClose }: SearchSheetProps) {
  // The sheet is mounted for the whole session; closed, it must cost nothing —
  // no live queries, no index rebuilt on every edit (R24). The body exists only
  // while the search is open.
  if (!open) return null;
  return <SearchDialog onClose={onClose} />;
}

const FOCUSABLE = 'button:not([disabled]), input:not([disabled]), [tabindex]:not([tabindex="-1"])';

function SearchDialog({ onClose }: { onClose: () => void }) {
  const { setActiveTab } = useAppActions();
  const tasks = useTasks();
  const habits = useHabits();
  const goals = useGoals();
  const notes = useLiveQuery(() => db.knowledgeNotes.toArray(), [], []);

  const [query, setQuery] = useState('');
  const [activeIndex, setActiveIndex] = useState(0);
  const inputRef = useRef<HTMLInputElement | null>(null);
  const dialogRef = useRef<HTMLDivElement | null>(null);
  const listId = useId();

  const index = useMemo(
    () => buildSearchIndex({ tasks, habits, goals, notes }),
    [tasks, habits, goals, notes]
  );
  const results = useMemo(() => searchEverything(query, index), [query, index]);
  const active = results.length > 0 ? Math.min(activeIndex, results.length - 1) : -1;

  const close = useEffectEvent(() => onClose());

  useEffect(() => {
    const opener = document.activeElement instanceof HTMLElement ? document.activeElement : null;
    // Focus after the sheet is painted, otherwise mobile keyboards open and
    // immediately close as the panel is still mounting.
    const id = window.setTimeout(() => inputRef.current?.focus(), 40);
    // Escape is heard from the first frame, not only once the box has focus:
    // an Escape in those first 40 ms used to be lost (measured: 2 of 3 closes
    // failed under a throttled CPU). Capture phase, so a sheet underneath does
    // not close with it.
    const onKey = (event: globalThis.KeyboardEvent) => {
      if (event.key !== 'Escape') return;
      event.preventDefault();
      event.stopPropagation();
      close();
    };
    window.addEventListener('keydown', onKey, true);
    return () => {
      window.clearTimeout(id);
      window.removeEventListener('keydown', onKey, true);
      // Hand focus back to whatever opened the search (the header button). A
      // result that switches rooms moves focus on again, after this.
      if (opener?.isConnected) opener.focus({ preventScroll: true });
    };
  }, []);

  // Keep the highlighted result in view while the arrows walk the list.
  useEffect(() => {
    if (active < 0) return;
    document.getElementById(`${listId}-${active}`)?.scrollIntoView?.({ block: 'nearest' });
  }, [active, listId]);

  const choose = (result: SearchResult) => {
    // The journal opens over Home and the reminders inside Settings; the request waits for that room to mount.
    if (result.opens === 'journal') requestJournalDay(getTodayKey());
    if (result.opens === 'reminders') requestRoomLink('reminders');
    setActiveTab(result.tab);
    onClose();
  };

  // Tab stays inside the dialog, wherever focus is in it.
  const onDialogKeyDown = (event: KeyboardEvent<HTMLDivElement>) => {
    if (event.key !== 'Tab' || !dialogRef.current) return;
    const controls = Array.from(dialogRef.current.querySelectorAll<HTMLElement>(FOCUSABLE));
    if (controls.length === 0) return;
    const at = controls.indexOf(document.activeElement as HTMLElement);
    if (event.shiftKey && at <= 0) {
      event.preventDefault();
      controls[controls.length - 1].focus();
    } else if (!event.shiftKey && (at === -1 || at === controls.length - 1)) {
      event.preventDefault();
      controls[0].focus();
    }
  };

  // The box is a combobox: focus stays in it, the arrows move the highlight.
  const onInputKeyDown = (event: KeyboardEvent<HTMLInputElement>) => {
    if (results.length === 0) return;
    if (event.key === 'ArrowDown') {
      event.preventDefault();
      setActiveIndex((active + 1) % results.length);
    } else if (event.key === 'ArrowUp') {
      event.preventDefault();
      setActiveIndex((active - 1 + results.length) % results.length);
    } else if (event.key === 'Enter') {
      event.preventDefault();
      const picked = results[active];
      if (picked) choose(picked);
    }
  };

  return (
    <div
      ref={dialogRef}
      role="dialog"
      aria-modal="true"
      aria-label="جست‌وجوی سراسری"
      className="fixed inset-0 z-[90] flex flex-col bg-[color-mix(in_srgb,var(--bg)_88%,transparent)] px-4 pt-[calc(var(--safe-top)+1rem)] backdrop-blur-md"
      onKeyDown={onDialogKeyDown}
      onClick={(event) => {
        if (event.target === event.currentTarget) onClose();
      }}
    >
      <div className="mx-auto w-full max-w-[440px]">
        <div className="flex min-h-12 items-center gap-2 rounded-2xl border border-[var(--border-strong)] bg-[var(--surface-1)] ps-3">
          <Search className="h-4 w-4 shrink-0 text-[var(--text-3)]" />
          <input
            ref={inputRef}
            value={query}
            onChange={(event) => {
              setQuery(event.target.value);
              setActiveIndex(0);
            }}
            onKeyDown={onInputKeyDown}
            role="combobox"
            aria-expanded={results.length > 0}
            aria-controls={listId}
            aria-autocomplete="list"
            aria-activedescendant={active >= 0 ? `${listId}-${active}` : undefined}
            aria-label="جست‌وجو در وظایف، عادت‌ها، اهداف و بخش‌ها"
            placeholder="وظیفه، عادت، هدف یا بخش…"
            className="min-h-11 min-w-0 flex-1 bg-transparent text-sm text-[var(--text)] outline-none placeholder:text-[var(--text-3)]"
          />
          <button
            type="button"
            onClick={onClose}
            aria-label="بستن جست‌وجو"
            className="grid h-11 w-11 shrink-0 place-items-center rounded-full text-[var(--text-3)] hover:text-[var(--text)] focus-visible:outline focus-visible:outline-2 focus-visible:outline-offset-[-4px] focus-visible:outline-[var(--accent-fg)]"
          >
            <X className="h-4 w-4" />
          </button>
        </div>

        {query.trim() === '' ? (
          <p className="mt-3 px-1 text-xs leading-relaxed text-[var(--text-3)]">
            همه‌چیز را در یک جا جست‌وجو کنید — نام بخش‌ها هم نتیجه می‌دهند. با
            <span className="mx-1 num-geo rounded border border-[var(--border)] px-1 text-[11px]">
              ↑ ↓
            </span>
            حرکت کنید و با
            <span className="mx-1 num-geo rounded border border-[var(--border)] px-1 text-[11px]">
              Enter
            </span>
            بروید.
          </p>
        ) : results.length === 0 ? (
          <p role="status" className="mt-4 px-1 text-xs text-[var(--text-3)]">
            چیزی با «{query}» پیدا نشد.
          </p>
        ) : (
          <ul
            id={listId}
            role="listbox"
            aria-label="نتایج جست‌وجو"
            className="mt-2 max-h-[62vh] overflow-y-auto overscroll-contain rounded-2xl border border-[var(--border)] bg-[var(--surface-1)]"
          >
            {results.map((result, i) => {
              const isActive = i === active;
              return (
                <li
                  key={result.id}
                  id={`${listId}-${i}`}
                  role="option"
                  aria-selected={isActive}
                  onPointerEnter={(event) => {
                    if (event.pointerType === 'mouse') setActiveIndex(i);
                  }}
                  onClick={() => choose(result)}
                  className={`flex min-h-12 cursor-pointer items-center gap-3 border-b border-[var(--border)] px-3 py-2 text-right transition-colors last:border-0 ${
                    isActive ? 'bg-[color-mix(in_srgb,var(--accent)_14%,transparent)]' : ''
                  }`}
                >
                  <span className="flex min-w-0 flex-1 flex-col">
                    <span className="truncate text-[13px] text-[var(--text)]">
                      {result.title}
                    </span>
                    {result.subtitle && (
                      <span className="truncate text-xs text-[var(--text-3)]">
                        {result.subtitle}
                      </span>
                    )}
                  </span>
                  <span className="shrink-0 rounded-full border border-[var(--border)] px-2 py-0.5 text-[11px] text-[var(--text-3)]">
                    {KIND_LABEL[result.kind]}
                  </span>
                  {isActive && <CornerDownLeft className="h-3 w-3 shrink-0 text-[var(--accent-fg)]" />}
                </li>
              );
            })}
          </ul>
        )}
      </div>
    </div>
  );
}
