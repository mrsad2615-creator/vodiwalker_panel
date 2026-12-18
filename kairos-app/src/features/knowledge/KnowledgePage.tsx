import { useMemo, useState } from 'react';
import { useLiveQuery } from 'dexie-react-hooks';
import { db } from '@/lib/db';
import { createId } from '@/lib/format';
import { clearKnowledgeDraft, readKnowledgeDraft, writeKnowledgeDraft } from '@/lib/knowledgeDraft';
import type { KnowledgeNote } from '@/types/domain';
import { SectionHeader } from '@/components/ui/SectionHeader';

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

  return <div className="space-y-4" dir="rtl">
    <SectionHeader eyebrow="KNOWLEDGE" title="خزانهٔ دانش" meta="یادداشت‌های شخصی، فقط روی همین دستگاه" />
    <div className="grid gap-4">
      <section className="rail p-4" aria-label="یادداشت‌های ذخیره‌شده">
        <label className="sr-only" htmlFor="knowledge-search">جست‌وجوی یادداشت‌ها</label>
        <input id="knowledge-search" className="luxury-input w-full" value={query} onChange={(event) => setQuery(event.target.value)} placeholder="جست‌وجو در عنوان، متن و برچسب‌ها" />
        <div className="mt-3 flex flex-wrap gap-2">
          <button className="btn-royal min-h-11 px-3" type="button" onClick={() => open(null)}>یادداشت تازه</button>
          {!filtered.length && <p className="text-sm text-[var(--text-2)]">{notes.length ? 'نتیجه‌ای پیدا نشد.' : 'هنوز یادداشتی ثبت نشده است.'}</p>}
          {filtered.map((note) => <article key={note.id} className={`rail-row w-full p-3 ${note.id === selectedId ? 'border border-[var(--accent-fg)]' : ''}`}>
            <div className="flex items-center gap-2">
              <button type="button" className="min-h-11 min-w-0 flex-1 text-start" onClick={() => open(note)}><strong className="block truncate">{note.title}</strong><span className="mt-1 block truncate text-xs text-[var(--text-2)]">{note.content || 'یادداشت بدون متن'}</span><span className="mt-1 block text-[10px] text-[var(--text-3)]">{note.tags.join(' · ')}</span></button>
              <button type="button" className="min-h-11 min-w-11" aria-label={note.pinned ? `برداشتن سنجاق ${note.title}` : `سنجاق ${note.title}`} onClick={() => void togglePin(note)}>{note.pinned ? '★' : '☆'}</button>
            </div>
          </article>)}
        </div>
      </section>
      {editorOpen ? <section className="rail space-y-3 p-4" aria-label="ویرایش یادداشت">
        <div className="flex items-center justify-between gap-3"><h2 className="text-base font-semibold">{selected ? 'ویرایش یادداشت' : 'یادداشت تازه'}</h2><button type="button" className="min-h-11 px-3 text-sm text-[var(--text-2)]" onClick={() => open(null)}>یادداشت تازه</button></div>
        {recoveredDraft && <p role="status" className="rounded-xl border border-[var(--accent)]/25 bg-[var(--accent)]/8 px-3 py-2 text-xs leading-5 text-[var(--text-2)]">پیش‌نویس محلی بازیابی شد؛ پس از ذخیره پاک می‌شود.</p>}
        <label className="block text-sm">عنوان<input className="luxury-input mt-1 w-full" maxLength={300} value={title} onChange={(event) => { const next = event.target.value; setTitle(next); setRecoveredDraft(false); writeKnowledgeDraft(selected?.id ?? null, { title: next, content, tags }); }} /></label>
        <label className="block text-sm">متن<textarea className="luxury-input mt-1 min-h-48 w-full resize-y" maxLength={200000} value={content} onChange={(event) => { const next = event.target.value; setContent(next); setRecoveredDraft(false); writeKnowledgeDraft(selected?.id ?? null, { title, content: next, tags }); }} /></label>
        <label className="block text-sm">برچسب‌ها، با ویرگول جدا شوند<input className="luxury-input mt-1 w-full" value={tags} onChange={(event) => { const next = event.target.value; setTags(next); setRecoveredDraft(false); writeKnowledgeDraft(selected?.id ?? null, { title, content, tags: next }); }} /></label>
        {error && <p role="alert" className="text-sm text-[var(--text)]">{error}</p>}
        <div className="flex flex-wrap gap-2"><button className="btn-royal min-h-11 px-4" type="button" onClick={() => void save()}>ذخیرهٔ یادداشت</button>{selected && <button className="min-h-11 px-4" type="button" onClick={() => void remove()}>حذف</button>}</div>
      </section> : <section className="rail flex flex-col items-center gap-3 p-6 text-center" aria-label="شروع خزانه دانش"><div className="grid h-14 w-14 place-items-center rounded-2xl bg-[color-mix(in_srgb,var(--accent)_14%,transparent)] text-2xl text-[var(--accent-fg)]" aria-hidden="true">✦</div><h2 className="text-base font-semibold">برای فکرهای خوب، جا باز کن</h2><p className="max-w-xs text-sm leading-6 text-[var(--text-2)]">ایده‌ها، یادگیری‌ها و نکته‌هایی که می‌خواهی بعداً پیدا کنی، همین‌جا نگه دار.</p><button className="btn-royal min-h-11 px-4" type="button" onClick={() => open(null)}>ساخت اولین یادداشت</button></section>}
    </div>
  </div>;
}
