import { useMemo, useRef, useState } from 'react';
import { useLiveQuery } from 'dexie-react-hooks';
import { db } from '@/lib/db';
import { createId } from '@/lib/format';
import { formatJalaaliShort, toDateKey } from '@/lib/date';
import { clearKnowledgeDraft, readKnowledgeDraft, writeKnowledgeDraft } from '@/lib/knowledgeDraft';
import type { KnowledgeNote } from '@/types/domain';
import { FlagshipHero } from '@/components/ui/FlagshipHero';
import { Numeric } from '@/components/ui/Numeric';
import { BookBookmark, Hash, Lightbulb, NotePencil, Plus, PushPin, Search, Sparkles, Trash2 } from '@/components/ui/icons';

/** Short Jalali label for a note timestamp; tolerant of malformed rows. */
function noteDate(iso: string): string {
  const date = new Date(iso);
  return Number.isNaN(date.getTime()) ? '' : formatJalaaliShort(toDateKey(date));
}

function countWords(text: string): number {
  const trimmed = text.trim();
  return trimmed ? trimmed.split(/\s+/u).length : 0;
}

export function KnowledgePage() {
  const notes = useLiveQuery(() => db.knowledgeNotes.orderBy('updatedAt').reverse().toArray(), [], []);
  const [selectedId, setSelectedId] = useState<string | null>(null);
  const [baseUpdatedAt, setBaseUpdatedAt] = useState<string | null>(null);
  const [editorRequested, setEditorRequested] = useState(false);
  const [query, setQuery] = useState('');
  const [activeTag, setActiveTag] = useState<string | null>(null);
  const [title, setTitle] = useState('');
  const [content, setContent] = useState('');
  const [tags, setTags] = useState('');
  const [error, setError] = useState('');
  const [recoveredDraft, setRecoveredDraft] = useState(false);
  const editorRef = useRef<HTMLElement>(null);
  const selected = notes.find((note) => note.id === selectedId) ?? null;
  const editorOpen = selectedId !== null || notes.length > 0 || editorRequested;

  const tagIndex = useMemo(() => {
    const counts = new Map<string, number>();
    for (const note of notes) for (const tag of note.tags) counts.set(tag, (counts.get(tag) ?? 0) + 1);
    return [...counts.entries()].sort((a, b) => b[1] - a[1] || a[0].localeCompare(b[0], 'fa')).slice(0, 12);
  }, [notes]);
  // A tag that disappeared (renamed or deleted) must not keep the list filtered.
  const tagFilter = activeTag && tagIndex.some(([tag]) => tag === activeTag) ? activeTag : null;

  const filtered = useMemo(() => {
    const needle = query.trim().toLocaleLowerCase();
    return [...notes].sort((a, b) => Number(b.pinned) - Number(a.pinned) || b.updatedAt.localeCompare(a.updatedAt))
      .filter((note) => !tagFilter || note.tags.includes(tagFilter))
      .filter((note) => !needle || `${note.title}\n${note.content}\n${note.tags.join(' ')}`.toLocaleLowerCase().includes(needle));
  }, [notes, query, tagFilter]);
  const pinnedNotes = filtered.filter((note) => note.pinned);
  const otherNotes = filtered.filter((note) => !note.pinned);
  const stats = useMemo(() => ({
    pinned: notes.filter((note) => note.pinned).length,
    tags: new Set(notes.flatMap((note) => note.tags)).size,
    words: notes.reduce((sum, note) => sum + countWords(note.content), 0),
  }), [notes]);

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
    // Bring the editor into view on phones, where it sits below the list.
    const calm = window.matchMedia?.('(prefers-reduced-motion: reduce)').matches;
    requestAnimationFrame(() => editorRef.current?.scrollIntoView?.({ block: 'start', behavior: calm ? 'auto' : 'smooth' }));
  }

  async function save() {
    const cleanTitle = title.trim();
    if (!cleanTitle) { setError('برای یادداشت، عنوان وارد کنید.'); return; }
    if (cleanTitle.length > 300 || content.length > 200_000) { setError('عنوان یا متن از حد مجاز بیشتر است.'); return; }
    const cleanTags = [...new Set(tags.split(/[,،٬]/).map((tag) => tag.trim()).filter(Boolean))];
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

  const renderNote = (note: KnowledgeNote) => (
    <article key={note.id} className="vault-note" data-pinned={note.pinned} data-selected={note.id === selectedId}>
      <button type="button" className="vault-note__open" onClick={() => open(note)}>
        <strong className="vault-note__title">{note.title}</strong>
        <span className="vault-note__excerpt">{note.content || 'یادداشت بدون متن'}</span>
        <span className="vault-note__meta">
          {note.tags.slice(0, 3).map((tag) => <span key={tag} className="vault-tag">{tag}</span>)}
          {note.tags.length > 3 && <span>+{note.tags.length - 3}</span>}
          <span className="vault-note__date">{noteDate(note.updatedAt)}</span>
        </span>
      </button>
      <button
        type="button"
        className="vault-note__pin"
        data-pinned={note.pinned}
        aria-label={note.pinned ? `برداشتن سنجاق ${note.title}` : `سنجاق ${note.title}`}
        onClick={() => void togglePin(note)}
      >
        <PushPin size={19} weight={note.pinned ? 'fill' : 'regular'} aria-hidden="true" />
      </button>
    </article>
  );

  const wordCount = countWords(content);

  return <div className="space-y-4" dir="rtl">
    <FlagshipHero
      section="knowledge"
      icon={BookBookmark}
      eyebrow="KNOWLEDGE"
      title="خزانهٔ دانش"
      meta="یادداشت‌های شخصی، فقط روی همین دستگاه"
      badge="محلی و خصوصی"
      action={<button type="button" className="flagship-icon-btn" aria-label="یادداشت تازه" onClick={() => open(null)}><Plus size={20} weight="bold" aria-hidden="true" /></button>}
      stats={[
        { label: 'یادداشت', value: <Numeric value={notes.length} />, tone: 'accent' },
        { label: 'سنجاق‌شده', value: <Numeric value={stats.pinned} /> },
        { label: 'برچسب', value: <Numeric value={stats.tags} /> },
        { label: 'واژه', value: <Numeric value={stats.words} /> },
      ]}
    >
      <div className="vault-search">
        <label className="sr-only" htmlFor="knowledge-search">جست‌وجوی یادداشت‌ها</label>
        <Search size={18} className="vault-search__icon" aria-hidden="true" />
        <input id="knowledge-search" type="search" className="luxury-input w-full" value={query} onChange={(event) => setQuery(event.target.value)} placeholder="جست‌وجو در عنوان، متن و برچسب‌ها" />
      </div>
      {tagIndex.length > 0 && (
        <div className="flagship-chip-row vault-tags" role="group" aria-label="صافی برچسب‌ها">
          <button type="button" className="flagship-chip" aria-pressed={tagFilter === null} onClick={() => setActiveTag(null)}>همه</button>
          {tagIndex.map(([tag, count]) => (
            <button key={tag} type="button" className="flagship-chip" aria-pressed={tagFilter === tag} onClick={() => setActiveTag(tagFilter === tag ? null : tag)}>
              <Hash size={13} weight="bold" aria-hidden="true" />{tag}<Numeric value={count} className="text-[var(--text-3)]" />
            </button>
          ))}
        </div>
      )}
    </FlagshipHero>

    <div className="grid grid-cols-1 gap-4">
      {notes.length > 0 && (
        <section className="vault-groups" aria-label="یادداشت‌های ذخیره‌شده">
          {!filtered.length && <p className="vault-empty-result">نتیجه‌ای پیدا نشد.</p>}
          {pinnedNotes.length > 0 && (
            <div>
              <h2 className="vault-group__label"><PushPin size={14} weight="fill" aria-hidden="true" />سنجاق‌شده<span className="vault-group__count"><Numeric value={pinnedNotes.length} /></span></h2>
              <div className="vault-list">{pinnedNotes.map(renderNote)}</div>
            </div>
          )}
          {otherNotes.length > 0 && (
            <div>
              <h2 className="vault-group__label"><Sparkles size={14} weight="fill" aria-hidden="true" />{pinnedNotes.length ? 'باقی یادداشت‌ها' : 'تازه‌ترین یادداشت‌ها'}<span className="vault-group__count"><Numeric value={otherNotes.length} /></span></h2>
              <div className="vault-list">{otherNotes.map(renderNote)}</div>
            </div>
          )}
        </section>
      )}

      {editorOpen ? <section ref={editorRef} className="flagship-panel flagship-panel--accent vault-editor" aria-label="ویرایش یادداشت">
        <div className="flagship-panel__head">
          <span className="flagship-panel__icon" aria-hidden="true"><NotePencil size={19} weight="duotone" /></span>
          <div className="flagship-panel__heading">
            <h2 className="flagship-panel__title">{selected ? 'ویرایش یادداشت' : 'یادداشت تازه'}</h2>
            <p className="flagship-panel__meta">{selected ? `آخرین ذخیره · ${noteDate(selected.updatedAt)}` : 'پیش‌نویس هنگام نوشتن روی همین دستگاه نگه داشته می‌شود'}</p>
          </div>
          {selected && <div className="flagship-panel__action"><button type="button" className="btn-ghost-luxury flagship-btn" onClick={() => open(null)}>یادداشت تازه</button></div>}
        </div>
        {recoveredDraft && <p role="status" className="vault-editor__draft">پیش‌نویس محلی بازیابی شد؛ پس از ذخیره پاک می‌شود.</p>}
        <label className="vault-field"><span className="flagship-label">عنوان</span><input className="luxury-input vault-title-input w-full" maxLength={300} value={title} placeholder="یک عنوان روشن و کوتاه" onChange={(event) => { const next = event.target.value; setTitle(next); setRecoveredDraft(false); writeKnowledgeDraft(selected?.id ?? null, { title: next, content, tags }); }} /></label>
        <label className="vault-field"><span className="flagship-label">متن</span><textarea className="luxury-input w-full" maxLength={200000} value={content} placeholder="ایده، نقل‌قول یا چیزی که یاد گرفتی…" onChange={(event) => { const next = event.target.value; setContent(next); setRecoveredDraft(false); writeKnowledgeDraft(selected?.id ?? null, { title, content: next, tags }); }} /></label>
        <label className="vault-field"><span className="flagship-label">برچسب‌ها، با ویرگول جدا شوند</span><input className="luxury-input w-full" value={tags} placeholder="مثلاً: کتاب، ایده، کار" onChange={(event) => { const next = event.target.value; setTags(next); setRecoveredDraft(false); writeKnowledgeDraft(selected?.id ?? null, { title, content, tags: next }); }} /></label>
        {error && <p role="alert" className="vault-editor__error">{error}</p>}
        <div className="vault-editor__foot">
          <button className="btn-royal flagship-btn" type="button" onClick={() => void save()}>ذخیرهٔ یادداشت</button>
          {selected && <button className="btn-ghost-luxury flagship-btn vault-editor__delete" type="button" onClick={() => void remove()}><Trash2 size={16} aria-hidden="true" />حذف</button>}
          <span className="vault-editor__count"><Numeric value={wordCount} /> واژه</span>
        </div>
      </section> : <section className="flagship-panel vault-empty" aria-label="شروع خزانه دانش">
        <div className="vault-empty__art" aria-hidden="true">
          <span className="vault-empty__sheet" />
          <span className="vault-empty__sheet" />
          <span className="vault-empty__sheet"><i /><i /><i /></span>
          <Sparkles size={20} weight="fill" className="vault-empty__spark" />
        </div>
        <h2>برای فکرهای خوب، جا باز کن</h2>
        <p>ایده‌ها، یادگیری‌ها و نکته‌هایی که می‌خواهی بعداً پیدا کنی، همین‌جا نگه دار.</p>
        <ul className="vault-empty__hints" aria-label="نمونهٔ کاربردها">
          <li><Lightbulb size={14} weight="duotone" aria-hidden="true" />ایده‌ها</li>
          <li><BookBookmark size={14} weight="duotone" aria-hidden="true" />نکته‌های کتاب</li>
          <li><Hash size={14} weight="bold" aria-hidden="true" />برچسب و جست‌وجو</li>
        </ul>
        <button className="btn-royal flagship-btn" type="button" onClick={() => open(null)}><Plus size={17} weight="bold" aria-hidden="true" />ساخت اولین یادداشت</button>
      </section>}
    </div>
  </div>;
}
