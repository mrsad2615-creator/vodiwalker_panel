import { useEffect, useRef, useState } from 'react';
import { cancelLocalAdvice, claimsCompletedAction, domainDecision, generateLocalAdvice, localModelAvailable, looksBrokenModelReply, needsCommandCenter, quickAdvice, releaseLocalModel } from '@/lib/localModel';

/** Deliberately separate from deterministic database commands and confirmations. */
export function LocalModelChat({ active = true, collapsible = false }: { active?: boolean; collapsible?: boolean }) {
  const [available, setAvailable] = useState(false);
  const [text, setText] = useState('');
  const [reply, setReply] = useState('');
  const [busy, setBusy] = useState(false);
  const [stopping, setStopping] = useState(false);
  const mounted = useRef(false);
  const running = useRef(false);
  const wasActive = useRef(active);
  const requestVersion = useRef(0);
  useEffect(() => {
    mounted.current = true;
    void localModelAvailable().then((value) => { if (mounted.current) setAvailable(value); });
    return () => { mounted.current = false; void releaseLocalModel().catch(() => {}); };
  }, []);
  useEffect(() => {
    if (wasActive.current && !active) {
      // The assistant remains mounted to preserve drafts; explicitly cancel and
      // release the native model when leaving it. Ignore late results.
      requestVersion.current++;
      if (running.current) setReply('تولید پاسخ با خروج از دستیار متوقف شد.');
      void releaseLocalModel().catch(() => {});
    }
    wasActive.current = active;
  }, [active]);
  if (!available) return null;
  const submit = async () => {
    if (running.current || !text.trim()) return;
    const value = text.trim();
    const decision = domainDecision(value);
    if (decision === 'medical') {
      setReply('برای مسائل پزشکی یا دارویی از پزشک یا داروساز کمک بگیر. اگر خطر فوری آسیب به خودت وجود دارد، با اورژانس محلی تماس بگیر یا به فردی مورد اعتماد اطلاع بده.');
      return;
    }
    if (decision === 'outside') {
      setReply('این گفت‌وگو برای برنامه‌ریزی، تمرکز، عادت‌ها و کار با کایروس است. پرسشت را در همین حوزه مطرح کن.');
      return;
    }
    if (needsCommandCenter(value)) {
      setReply('برای پرسش دربارهٔ داده‌هایت یا تغییر آن‌ها از کادر «از برنامه‌ات بپرس» استفاده کن. هیچ تغییری بدون پیش‌نمایش و تأیید انجام نمی‌شود.');
      return;
    }
    running.current = true; setBusy(true); setStopping(false); setReply('');
    const request = ++requestVersion.current;
    try {
      const result = await generateLocalAdvice(value);
      if (mounted.current && request === requestVersion.current) {
        if (claimsCompletedAction(result)) {
          setReply('پاسخ مدل به‌اشتباه انجام تغییر را ادعا کرد و نمایش داده نشد. این بخش به داده‌ها دسترسی ندارد و تغییری انجام نداده است. برای عملیات پشتیبانی‌شده از کادر «از برنامه‌ات بپرس» استفاده کن.');
        } else if (looksBrokenModelReply(result)) {
          const advice = quickAdvice(value);
          setReply(advice ? `پاسخ مدل تکراری یا مخدوش بود؛ به‌جای آن یک راهنمای آماده:\n\n${advice}` : 'پاسخ مدل تکراری یا مخدوش بود و نمایش داده نشد. سؤال را دقیق‌تر در کادر «از برنامه‌ات بپرس» مطرح کن.');
        } else setReply(result);
      }
    } catch {
      if (mounted.current && request === requestVersion.current) setReply('پاسخی آماده نشد یا تولید متوقف شد. دوباره تلاش کن؛ هیچ داده‌ای تغییر نکرد.');
    } finally {
      running.current = false;
      if (mounted.current) { setBusy(false); setStopping(false); }
    }
  };
  const content = <section aria-label="گفت‌وگوی مدل محلی">
    {!collapsible && <h2 className="text-sm font-bold text-[var(--text)]">گفت‌وگوی محلی · آزمایشی</h2>}
    <p className="mt-2 text-xs leading-6 text-[var(--text-2)]">کیفیت فارسی این مدل در آزمون قبلی پذیرفته نشد و پاسخ آن قابل اتکا نیست. مدل کوچک و آفلاین است. پاسخ‌های آشکارا تکراری با راهنمای آماده جایگزین می‌شوند؛ این بررسی صحت پاسخ را تضمین نمی‌کند. مدل به داده‌های برنامه دسترسی ندارد و کاری انجام نمی‌دهد؛ هر پرسش مستقل است.</p>
    <label htmlFor="local-model-question" className="mt-3 block text-xs text-[var(--text-2)]">پرسش دربارهٔ برنامه‌ریزی، تمرکز یا عادت</label>
    <textarea id="local-model-question" value={text} maxLength={800} rows={3} disabled={busy}
      onChange={(event) => setText(event.target.value)} className="luxury-input mt-2 w-full text-sm leading-6" />
    <div className="mt-2 flex flex-wrap gap-2">
      <button type="button" disabled={busy || !text.trim()} onClick={() => {
        const value = text.trim();
        if (domainDecision(value) !== 'allowed' || needsCommandCenter(value)) { void submit(); return; }
        const advice = quickAdvice(value);
        setReply(advice ? `راهنمای آماده، بدون تولید مدل:\n\n${advice}` : 'برای این پرسش راهنمای آماده ندارم؛ از کادر «از برنامه‌ات بپرس» استفاده کن.');
      }} className="rounded-xl border border-[var(--border)] px-4 py-2 text-xs disabled:opacity-50">راهنمای فوری</button>
      <button type="button" disabled={busy || !text.trim()} onClick={() => void submit()} className="btn-royal rounded-xl px-4 py-2 text-xs disabled:opacity-50">{busy ? 'در حال تولید…' : 'پرسیدن از مدل'}</button>
      {busy && <button type="button" disabled={stopping} onClick={() => { setStopping(true); void cancelLocalAdvice().catch(() => {}); }} className="rounded-xl border border-[var(--border)] px-4 py-2 text-xs">{stopping ? 'در حال توقف…' : 'توقف'}</button>}
    </div>
    {busy && <p role="status" className="mt-2 text-xs leading-6 text-[var(--text-2)]">اولین اجرا باید صحت فایل مدل را بررسی کند و ممکن است طول بکشد.</p>}
    {reply && <div role="status" className="mt-3 rounded-xl bg-[var(--surface-2)] p-3 text-xs leading-7 text-[var(--text)]" style={{ whiteSpace: 'pre-wrap' }}>{reply}</div>}
  </section>;
  const classes = "rounded-2xl border border-[var(--accent-fg)]/35 bg-[var(--surface-1)] p-4";
  return collapsible
    ? <details className={`mt-3 ${classes}`}><summary className="min-h-11 cursor-pointer text-sm font-bold text-[var(--text)]">گفت‌وگوی محلی · آزمایشی</summary>{content}</details>
    : <div className={classes}>{content}</div>;
}
