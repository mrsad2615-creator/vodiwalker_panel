import { useMemo, useState } from 'react';
import { useLiveQuery } from 'dexie-react-hooks';
import { BookOpen, Pin, Plus, Search, Tag } from '@/components/ui/icons';
import { db } from '@/lib/db';
import { createId } from '@/lib/format';
import { clearKnowledgeDraft, readKnowledgeDraft, writeKnowledgeDraft } from '@/lib/knowledgeDraft';
import type { KnowledgeNote } from '@/types/domain';
import { SectionHeader } from '@/components/ui/SectionHeader';
import { dateKeyToJalaali, diffDays, getJalaaliMonthName, getTodayKey } from '@/lib/date';

/** Relative, human-readable date for the card meta line. */
function noteDateLabel(iso: string): string {
  const key = iso.slice(0, 10);
  const today = getTodayKey();
  const delta = diffDays(key, today); // today - key: positive means the note is in the past
  if (delta === 0) return 'امروز';
  if (delta === 1) return 'دیروز';
  if (delta > 0) {
    const { jm, jd } = dateKeyToJalaali(key);
    return `${jd} ${getJalaaliMonthName(jm)}`;
  }
  return 'آینده';
}

function parseTags(raw: string): string[] {
  return [...new Set(raw.split(/[,،٬]/).map((tag) => tag.trim()).filter(Boolean))].slice(0, 50).filter((tag) => tag.length <= 80);
}

export function KnowledgePage() {
  const notes = useLiveQuery(() => db.knowledgeNotes.orderBy('updatedAt').reverse().toArray(), [], []);
  const [selectedId, setSelectedId] = useState<string | null>(null);
  const [baseUpdatedAt, setBaseUpdatedAt] = useState<string | null>(null);
  const [editorRequested, setEditorRequested] = useState(false);
  const [query, setQuery] = useState('');
  const [title, setTitle] = useState('');
  const [content, setContent] = useState('');
  const [tags, setTags] = useState('');
  const [error, setError] = useState('');
  const [recoveredDraft, setRecoveredDraft] = useState(false);
  const selected = notes.find((note) => note.id === selectedId) ?? null;
  const editorOpen = selectedId !== null || notes.length > 0 || editorRequested;
  const filtered = useMemo(() => {
    const needle = query.trim().toLocaleLowerCase();
    return [...notes].sort((a, b) => Number(b.pinned) - Number(a.pinned) || b.updatedAt.localeCompare(a.updatedAt))
      .filter((note) => !needle || `${note.title}\n${note.content}\n${note.tags.join(' ')}`.toLocaleLowerCase().includes(needle));
  }, [notes, query]);

  const stats = useMemo(() => {
    const pinned = notes.filter((note) => note.pinned).length;
    const tagSet = new Set(notes.flatMap((note) => note.tags));
    return { total: notes.length, pinned, tags: tagSet.size };
  }, [notes]);

  // Live tag preview while the editor reads, so the user sees exactly what will be saved.
  const liveTags = useMemo(() => parseTags(tags), [tags]);

  function open(note: KnowledgeNote | null) {
    setEditorRequested(true);
    setSelectedId(note?.id ?? null);
    setBaseUpdatedAt(note?.updatedAt ?? null);
    const draft = readKnowledgeDraft(note?.id ?? null);
    setTitle(draft?.title ?? note?.title ?? '');
    setContent(draft?.content ?? note?.content ?? '');
    setTags(draft?.tags ?? note?.tags.join(', ') ?? '');
    setRecoveredDraft(Boolean(draft));
    setError('');
  }

  async function save() {
    const cleanTitle = title.trim();
    if (!cleanTitle) { setError('برای یادداشت، عنوان وارد کنید.'); return; }
    if (cleanTitle.length > 300 || content.length > 200_000) { setError('عنوان یا متن از حد مجاز بیشتر است.'); return; }
    const cleanTags = parseTags(tags);
    if (cleanTags.length > 50 || cleanTags.some((tag) => tag.length > 80)) { setError('حداکثر ۵۰ برچسب کوتاه وارد کنید.'); return; }
    const now = new Date().toISOString();
    const row = selected ? { ...selected, title: cleanTitle, content, tags: cleanTags, updatedAt: now } : {
      id: createId('note'), title: cleanTitle, content, tags: cleanTags, pinned: false, createdAt: now, updatedAt: now,
    };
    try {
      if (selected) {
        const latest = await db.knowledgeNotes.get(selected.id);
        if (!latest || latest.updatedAt !== baseUpdatedAt) throw new Error('note-edit-conflict');
      }
      await db.knowledgeNotes.put(row);
      clearKnowledgeDraft(selected?.id ?? null);
      setRecoveredDraft(false);
      setSelectedId(row.id);
      setBaseUpdatedAt(row.updatedAt);
      setError('');
    } catch (saveError) {
      setError(saveError instanceof Error && saveError.message === 'note-edit-conflict'
        ? 'این یادداشت در این فاصله تغییر کرده است؛ متن فعلی حفظ شد، نسخهٔ تازه را بازبینی کنید.'
        : 'یادداشت ذخیره نشد. فضای ذخیره‌سازی محلی را بررسی کنید.');
    }
  }

  async function remove() {
    if (!selected || !window.confirm('این یادداشت برای همیشه حذف شود؟')) return;
    try {
      await db.knowledgeNotes.delete(selected.id);
      clearKnowledgeDraft(selected.id);
      open(null);
    } catch { setError('یادداشت حذف نشد.'); }
  }

  async function togglePin(note: KnowledgeNote) {
    try { await db.knowledgeNotes.update(note.id, { pinned: !note.pinned, updatedAt: new Date().toISOString() }); }
    catch { setError('وضعیت سنجاق تغییر نکرد.'); }
  }

  const hasNotes = notes.length > 0;

  return <div className="space-y-5" dir="rtl">
    <SectionHeader eyebrow="KNOWLEDGE" title="خزانهٔ دانش" meta="یادداشت‌های شخصی، فقط روی همین دستگاه" />

    {/* Summary strip */}
    <div className="knowledge-summary" aria-label="خلاصهٔ یادداشت‌های خزانه">
      <span className="knowledge-chip"><BookOpen className="h-3.5 w-3.5" aria-hidden="true" />{stats.total} یادداشت</span>
      <span className="knowledge-chip"><Pin className="h-3.5 w-3.5" aria-hidden="true" />{stats.pinned} سنجاق‌خورده</span>
      <span className="knowledge-chip"><Tag className="h-3.5 w-3.5" aria-hidden="true" />{stats.tags} برچسب</span>
    </div>

    {/* Search */}
    <div className="knowledge-search">
      <Search className="knowledge-search__icon" aria-hidden="true" />
      <label className="sr-only" htmlFor="knowledge-search">جست‌وجوی یادداشت‌ها</label>
      <input id="knowledge-search" className="luxury-input knowledge-search__input" value={query} onChange={(event) => setQuery(event.target.value)} placeholder="جست‌وجو در عنوان، متن و برچسب‌ها" />
    </div>

    {!editorOpen ? (
      <section className="knowledge-empty rail" aria-label="شروع خزانه دانش">
        <span className="knowledge-empty__mark" aria-hidden="true"><BookOpen className="h-7 w-7" /></span>
        <h2>برای فکرهای خوب، جا باز کن</h2>
        <p>ایده‌ها، یادگیری‌ها و نکته‌هایی که می‌خواهی بعداً پیدا کنی، همین‌جا نگه دار.</p>
        <button className="btn-royal min-h-11 px-6" type="button" onClick={() => open(null)}>ساخت اولین یادداشت</button>
      </section>
    ) : (
      <div className="grid gap-4">
        <section className="rail overflow-hidden" aria-label="یادداشت‌های ذخیره‌شده">
          <div className="knowledge-list-head">
            <h2 className="knowledge-list-head__title">یادداشت‌ها</h2>
            <button className="btn-royal min-h-11 px-3 text-[11px]" type="button" onClick={() => open(null)}><Plus className="knowledge-list-head__plus" aria-hidden="true" />یادداشت تازه</button>
          </div>
          <div className="knowledge-list">
            {!filtered.length && <p className="knowledge-list__empty">{hasNotes ? 'نتیجه‌ای پیدا نشد.' : 'هنوز یادداشتی ثبت نشده است.'}</p>}
            {filtered.map((note) => {
              const active = note.id === selectedId;
              const preview = (note.content ?? '').trim() || 'یادداشت بدون متن';
              return (
                <article key={note.id} className={`knowledge-card${active ? ' knowledge-card--active' : ''}${note.pinned ? ' knowledge-card--pinned' : ''}`}>
                  <div className="knowledge-card__main">
                    <button type="button" className="knowledge-card__open" onClick={() => open(note)} aria-current={active ? 'true' : undefined}>
                      <span className="knowledge-card__title-row">
                        <strong className="knowledge-card__title">{note.title}</strong>
                        <span className="knowledge-card__date">{noteDateLabel(note.updatedAt)}</span>
                      </span>
                      <span className="knowledge-card__preview">{preview}</span>
                    </button>
                    <button
                      type="button"
                      className={`knowledge-card__pin${note.pinned ? ' knowledge-card__pin--on' : ''}`}
                      aria-label={note.pinned ? `برداشتن سنجاق ${note.title}` : `سنجاق ${note.title}`}
                      aria-pressed={note.pinned}
                      onClick={() => void togglePin(note)}
                    >
                      <Pin className="h-4 w-4" aria-hidden="true" weight={note.pinned ? 'fill' : 'regular'} />
                    </button>
                  </div>
                  {note.tags.length > 0 && <ul className="knowledge-card__tags" aria-label="برچسب‌های یادداشت">{note.tags.map((tag) => <li key={tag} className="knowledge-tag">{tag}</li>)}</ul>}
                </article>
              );
            })}
          </div>
        </section>

        <section className="knowledge-editor rail" aria-label="ویرایش یادداشت">
          <div className="knowledge-editor__head">
            <h2>{selected ? 'ویرایش یادداشت' : 'یادداشت تازه'}</h2>
            <button type="button" className="knowledge-editor__new" onClick={() => open(null)}>یادداشت تازه</button>
          </div>
          {recoveredDraft && <p role="status" className="knowledge-editor__notice">پیش‌نویس محلی بازیابی شد؛ پس از ذخیره پاک می‌شود.</p>}

          <label className="block">
            <span className="knowledge-editor__label">عنوان</span>
            <input className="luxury-input mt-1.5 w-full" maxLength={300} value={title} onChange={(event) => { const next = event.target.value; setTitle(next); setRecoveredDraft(false); writeKnowledgeDraft(selected?.id ?? null, { title: next, content, tags }); }} />
          </label>
          <div>
            <label className="block">
              <span className="knowledge-editor__label">متن</span>
              <textarea className="luxury-input mt-1.5 min-h-44 w-full resize-y" maxLength={200000} value={content} onChange={(event) => { const next = event.target.value; setContent(next); setRecoveredDraft(false); writeKnowledgeDraft(selected?.id ?? null, { title, content: next, tags }); }} />
            </label>
            <span className="knowledge-editor__count">{content.length.toLocaleString('fa-IR')} کاراکتر</span>
          </div>
          <label className="block">
            <span className="knowledge-editor__label">برچسب‌ها، با ویرگول جدا شوند</span>
            <input className="luxury-input mt-1.5 w-full" value={tags} onChange={(event) => { const next = event.target.value; setTags(next); setRecoveredDraft(false); writeKnowledgeDraft(selected?.id ?? null, { title, content, tags: next }); }} placeholder="کار، ایده، یادگیری" />
          </label>
          {liveTags.length > 0 && <ul className="knowledge-editor__chips" aria-label="پیش‌نمایش برچسب‌ها">{liveTags.map((tag) => <li key={tag} className="knowledge-tag knowledge-tag--live">{tag}</li>)}</ul>}

          {error && <p role="alert" className="knowledge-editor__alert">{error}</p>}

          <div className="knowledge-editor__actions">
            <button className="btn-royal min-h-11 px-5" type="button" onClick={() => void save()}>ذخیرهٔ یادداشت</button>
            {selected && <button className="knowledge-editor__delete min-h-11 px-4" type="button" onClick={() => void remove()}>حذف</button>}
          </div>
        </section>
      </div>
    )}
  </div>;
}
