import { lazy, Suspense, useEffect, useMemo, useRef, useState, type KeyboardEvent as ReactKeyboardEvent } from 'react';
import { m } from 'framer-motion';
import { useLiveQuery } from 'dexie-react-hooks';
import { ArrowUUpLeft, Brain, Sparkles } from '@/components/ui/icons';
import { AssistantScene } from '@/components/scenes/AssistantScene';
import { FlagshipHero } from '@/components/ui/FlagshipHero';
import { Numeric } from '@/components/ui/Numeric';
import { useApp } from '@/context/AppContext';
import { readAssistantSnapshot, type AssistantSnapshot } from '@/lib/assistantSnapshot';
import { needsSpecialistSupport } from '@/lib/assistantSafety';
import { buildAssistantSuggestions } from '@/lib/assistantSuggestions';
import { resolveReadFollowup, type ReadTopic } from '@/lib/assistantFollowup';
import { buildDailySeries } from '@/lib/homeMetrics';
import { formatJalaaliFull, getTodayKey } from '@/lib/date';
import { archiveAssistantBatch, assistantBatchTasks, createConfirmedTodayTasks, parseTaskLines, validateTaskTitles, wantsTodayTaskList } from '@/lib/assistantTaskDraft';
import type { UndoEntry } from '@/lib/undo';
import { QUICK_COMMANDS, runCommand, type CommandAnswer } from '@/lib/commands';
import { applyConfirmedChange, interpretAssistantRequest, previewChange, revertAssistantChange, type AssistantRequest, type ChangePreview } from '@/lib/assistantActions';
import { buildDailyBrief } from '@/lib/coach';
import { triggerHaptic } from '@/lib/native';
import { db } from '@/lib/db';
import { decryptCompanionPreview, encryptCompanionImage, requestPersistentLocalStorage } from '@/lib/companionVault';
import type { CompanionMediaRecord } from '@/types/domain';
import { createId } from '@/lib/format';
import { deleteAssistantHistorySnapshot } from '@/lib/assistantHistory';
import type { AssistantHistoryEntry, NavTab } from '@/types/domain';

// The assistant is mounted with the shell; its lens (and the on-device engine
// behind it) loads only when the room is first opened, keeping it out of the
// startup bundle.
const SmartLens = lazy(() => import('@/components/intel/SmartLens').then((module) => ({ default: module.SmartLens })));

/**
 * The command centre: a Persian question box with no model behind it.
 *
 * The current implementation uses local rules, not a language model. It reads
 * local rows and reports when a request is outside the supported vocabulary.
 */

const EMPTY_SNAPSHOT: AssistantSnapshot = { tasks: [], habits: [], habitLogs: [], goals: [], projects: [], stages: [], sessions: [], lastChange: null, lastBatch: null };
const CINEMATIC_VIEWS = ['full', 'portrait', 'face-soft', 'profile', 'back', 'details'] as const;
const PRIVATE_GALLERY_PAGE_SIZE = 36;
const PRIVATE_GALLERY_DECRYPT_CONCURRENCY = 6;
/** Commands behind «فرمان‌های بیشتر»; one list feeds the buttons and SHOWN_COMMANDS. */
const MORE_COMMANDS = ['وظیفه را تکمیل کن', 'وظیفه را به فردا منتقل کن', 'پروژه را متوقف کن', 'برو به تنظیمات', 'وظایف فردا چیست؟', 'تمرکز امروز چقدر بود؟', 'تمرکز دیروز چقدر بود؟', 'تمرکز هفته قبل چقدر بود؟', ...QUICK_COMMANDS.slice(4)];
/** Every command that already renders as a button (quick four + more). */
const SHOWN_COMMANDS: readonly string[] = [...QUICK_COMMANDS.slice(0, 4), ...MORE_COMMANDS];

async function mapSettledInBatches<T, R>(
  items: T[],
  concurrency: number,
  work: (item: T) => Promise<R>,
  onBatch?: (results: PromiseSettledResult<R>[]) => void,
) {
  const results: PromiseSettledResult<R>[] = [];
  for (let index = 0; index < items.length; index += concurrency) {
    const batchResults = await Promise.allSettled(items.slice(index, index + concurrency).map(work));
    results.push(...batchResults);
    onBatch?.(batchResults);
  }
  return results;
}

const CHANGE_LABELS = {
  'task.complete': 'تکمیل وظیفه', 'task.today': 'انتقال موعد به امروز', 'task.tomorrow': 'انتقال موعد به فردا',
  'task.high': 'اولویت بالای وظیفه', 'project.pause': 'مکث پروژه', 'project.resume': 'فعال‌کردن پروژه',
} as const;

export function CommandCenter() {
  const [query, setQuery] = useState('');
  const [companionPose, setCompanionPose] = useState<'full' | 'portrait' | 'back' | 'profile' | 'details' | 'face-open' | 'face-soft' | 'face-surprise' | 'face-wink'>('full');
  const [companionExpanded, setCompanionExpanded] = useState(false);
  const [cinematicPlay, setCinematicPlay] = useState(false);
  const [modelRevealed, setModelRevealed] = useState(false);
  const [activationHolding, setActivationHolding] = useState(false);
  const [userGallery, setUserGallery] = useState<CompanionMediaRecord[]>([]);
  const [galleryCount, setGalleryCount] = useState(0);
  const [galleryPage, setGalleryPage] = useState(0);
  const [galleryReady, setGalleryReady] = useState(false);
  const [galleryPageLoading, setGalleryPageLoading] = useState(false);
  const [galleryImportProgress, setGalleryImportProgress] = useState<{ done: number; total: number } | null>(null);
  const [galleryImportBusy, setGalleryImportBusy] = useState(false);
  const [selectedGalleryId, setSelectedGalleryId] = useState<string | null>(() => {
    try { return localStorage.getItem('kairos_private_gallery_featured'); } catch { return null; }
  });
  const [featuredGalleryPhoto, setFeaturedGalleryPhoto] = useState<CompanionMediaRecord | null>(null);
  const [galleryUrls, setGalleryUrls] = useState<Record<string, string>>({});
  const galleryUrlsRef = useRef<Record<string, string>>({});
  const pendingGalleryDecodeRef = useRef<Record<string, Promise<string>>>({});
  const [galleryError, setGalleryError] = useState('');
  const galleryInputRef = useRef<HTMLInputElement>(null);
  const visibleUserGallery = userGallery.filter((row) => !row.isHidden);
  const hasCustomGallery = galleryCount > 0;
  const featuredUserPhoto = featuredGalleryPhoto && !featuredGalleryPhoto.isHidden
    ? featuredGalleryPhoto
    : visibleUserGallery.find((row) => row.id === selectedGalleryId) ?? visibleUserGallery.find((row) => row.isFeatured) ?? visibleUserGallery[0];
  const galleryPageCount = Math.max(1, Math.ceil(galleryCount / PRIVATE_GALLERY_PAGE_SIZE));
  const featuredGalleryIndex = featuredUserPhoto ? visibleUserGallery.findIndex((row) => row.id === featuredUserPhoto.id) : -1;
  const featuredGalleryPosition = featuredUserPhoto && featuredGalleryIndex >= 0
    ? `${(galleryPage * PRIVATE_GALLERY_PAGE_SIZE + featuredGalleryIndex + 1).toLocaleString('fa-IR')} / ${galleryCount.toLocaleString('fa-IR')}`
    : `${galleryCount.toLocaleString('fa-IR')} عکس`;
  const activationHoldTimer = useRef<number | null>(null);
  const companionViews = {
    full: { label: 'تمام‌قد', src: '/companions/kai/full.webp' },
    portrait: { label: 'چهره', src: '/companions/kai/portrait.webp' },
    back: { label: 'نمای پشت', src: '/companions/kai/back.webp' },
    profile: { label: 'نمای کناری', src: '/companions/kai/profile.webp' },
    details: { label: 'نمای نزدیک آویز', src: '/companions/kai/heart-detail.webp' },
    'face-open': { label: 'برش چهره · نگاه روبه‌رو', src: '/companions/kai/face-open.webp' },
    'face-soft': { label: 'برش چهره · چشم‌های بسته', src: '/companions/kai/face-soft.webp' },
    'face-surprise': { label: 'برش چهره · نگاه بالا', src: '/companions/kai/face-surprise.webp' },
    'face-wink': { label: 'برش چهره · نمای نزدیک', src: '/companions/kai/face-wink.webp' },
  } as const;
  useEffect(() => {
    if (!cinematicPlay) return;
    if (window.matchMedia('(prefers-reduced-motion: reduce)').matches) { setCinematicPlay(false); return; }
    const timer = window.setInterval(() => {
      setCompanionPose((current) => {
        const index = CINEMATIC_VIEWS.indexOf(current as (typeof CINEMATIC_VIEWS)[number]);
        return CINEMATIC_VIEWS[(index + 1) % CINEMATIC_VIEWS.length];
      });
    }, 2800);
    const finishPassTimer = window.setTimeout(() => setCinematicPlay(false), CINEMATIC_VIEWS.length * 2800);
    return () => { window.clearInterval(timer); window.clearTimeout(finishPassTimer); };
  }, [cinematicPlay]);
  const commandInputRef = useRef<HTMLInputElement>(null);
  const [readError, setReadError] = useState('');
  const lastReadTopic = useRef<ReadTopic | null>(null);
  const resultRef = useRef<HTMLDivElement>(null);
  const scrollPending = useRef(false);
  const [responseSequence, setResponseSequence] = useState(0);
  // Read visibility and history in one snapshot. Until settings load, fail closed
  // so a hidden sample cannot flash on screen during startup.
  const historySnapshot = useLiveQuery(() => db.transaction('r', [db.assistantHistory, db.settings], async () => {
    const [rows, settings] = await Promise.all([db.assistantHistory.orderBy('createdAt').reverse().toArray(), db.settings.get('default')]);
    return { rows, showSample: !!settings && settings.sampleVisible !== false };
  }));
  const savedHistory = historySnapshot?.rows ?? [];
  const [pendingHistory, setPendingHistory] = useState<{ entry: AssistantHistoryEntry; failed: boolean }[]>([]);
  const [showHistoryCount, setShowHistoryCount] = useState(30);
  const [clearHistorySnapshot, setClearHistorySnapshot] = useState<AssistantHistoryEntry[] | null>(null);
  const historyClock = useRef(0);
  const [request, setRequest] = useState<Extract<AssistantRequest, { type: 'change' }> | null>(null);
  const [changePreview, setChangePreview] = useState<ChangePreview | null>(null);
  const [changeError, setChangeError] = useState('');
  const [draftOpen, setDraftOpen] = useState(false);
  const [draftText, setDraftText] = useState('');
  const [preview, setPreview] = useState<{ titles: string[]; dateKey: string } | null>(null);
  const [draftError, setDraftError] = useState('');
  const [saving, setSaving] = useState(false);
  const [recallIndex, setRecallIndex] = useState(-1);
  const savingRef = useRef(false);

  const snapshot = useLiveQuery(readAssistantSnapshot);
  const { tasks, habits, habitLogs, goals, projects, stages, sessions, lastChange, lastBatch } = snapshot ?? EMPTY_SNAPSHOT;
  const { activeTab, setActiveTab, pushToast, focus } = useApp();
  useEffect(() => {
    let active = true;
    setGalleryPageLoading(true);
    void Promise.all([
      db.companionMedia.count(),
      db.companionMedia.orderBy('createdAt').reverse().offset(galleryPage * PRIVATE_GALLERY_PAGE_SIZE).limit(PRIVATE_GALLERY_PAGE_SIZE).toArray(),
    ]).then(async ([count, rows]) => {
      if (!active) return;
      setGalleryCount(count);
      setUserGallery(rows);
      setGalleryReady(true);
      if (!modelRevealed) return;

      // Keep memory bounded: fetch one page of ciphertext at a time, decode at
      // most four previews concurrently, and only retain URLs for this page plus
      // the selected image. 100k records therefore never become 100k bitmaps.
      let primary = selectedGalleryId ? rows.find((row) => row.id === selectedGalleryId) : undefined;
      if (!primary && selectedGalleryId) primary = await db.companionMedia.get(selectedGalleryId);
      if (primary?.isHidden) primary = undefined;
      if (!primary) primary = rows.find((row) => row.isFeatured && !row.isHidden) ?? rows.find((row) => !row.isHidden);
      if (!primary && count > 0 && galleryPage === 0) {
        primary = await db.companionMedia.orderBy('createdAt').reverse().filter((row) => row.isFeatured && !row.isHidden).first();
        primary ??= await db.companionMedia.orderBy('createdAt').reverse().filter((row) => !row.isHidden).first();
      }
      setFeaturedGalleryPhoto(primary ?? null);
      if (primary && primary.id !== selectedGalleryId) {
        setSelectedGalleryId(primary.id);
        try { localStorage.setItem('kairos_private_gallery_featured', primary.id); } catch { /* storage may be disabled */ }
      }

      const decodeRows = [...new Map([...(primary ? [primary] : []), ...rows.filter((row) => !row.isHidden)].map((row) => [row.id, row])).values()];
      const keep = new Set(decodeRows.map((row) => row.id));
      for (const [id, url] of Object.entries(galleryUrlsRef.current)) {
        if (!keep.has(id)) { URL.revokeObjectURL(url); delete galleryUrlsRef.current[id]; }
      }
      const missing = decodeRows.filter((row) => !galleryUrlsRef.current[row.id]);
      const results = await mapSettledInBatches(missing, PRIVATE_GALLERY_DECRYPT_CONCURRENCY, async (row) => {
        const pending = pendingGalleryDecodeRef.current[row.id] ?? (pendingGalleryDecodeRef.current[row.id] = decryptCompanionPreview(row).then((blob) => URL.createObjectURL(blob)));
        try {
          const url = await pending;
          galleryUrlsRef.current[row.id] = url;
          return [row.id, url] as const;
        } finally { delete pendingGalleryDecodeRef.current[row.id]; }
      }, (batchResults) => {
        if (!active) return;
        const ready = batchResults.flatMap((result) => result.status === 'fulfilled' ? [result.value] : []);
        setGalleryUrls(Object.fromEntries([...Object.entries(galleryUrlsRef.current), ...ready]));
        if (batchResults.some((result) => result.status === 'rejected')) setGalleryError('بخشی از پیش‌نمایش‌ها رمزگشایی نشد؛ عکس‌ها همچنان به‌صورت رمزگذاری‌شده امن هستند.');
      });
      if (!active) return;
      const ready = results.flatMap((result) => result.status === 'fulfilled' ? [result.value] : []);
      setGalleryUrls(Object.fromEntries([...Object.entries(galleryUrlsRef.current), ...ready]));
      if (results.some((result) => result.status === 'rejected')) setGalleryError('بخشی از پیش‌نمایش‌ها رمزگشایی نشد؛ عکس‌ها همچنان به‌صورت رمزگذاری‌شده امن هستند.');
    }).catch(() => { if (active) { setGalleryReady(true); setGalleryError('گالری رمزگشایی نشد؛ داده‌ها دست‌نخورده باقی ماندند.'); } })
      .finally(() => { if (active) setGalleryPageLoading(false); });
    return () => { active = false; };
  }, [modelRevealed, selectedGalleryId, galleryPage]);
  useEffect(() => () => {
    Object.values(galleryUrlsRef.current).forEach((url) => URL.revokeObjectURL(url));
    galleryUrlsRef.current = {};
  }, []);

  const beginActivationHold = () => {
    if (cinematicPlay || activationHoldTimer.current) return;
    setActivationHolding(true);
    // Only prepare bundled frames when the companion's default gallery is active.
    if (!hasCustomGallery) for (const pose of CINEMATIC_VIEWS) {
      const image = new Image();
      image.decoding = 'async';
      image.src = companionViews[pose].src;
    }
    activationHoldTimer.current = window.setTimeout(() => {
      activationHoldTimer.current = null;
      setActivationHolding(false);
      setModelRevealed(true);
      setCinematicPlay(!hasCustomGallery);
      void triggerHaptic('light');
    }, 2000);
  };
  const addGalleryImages = async (files: File[]) => {
    if (!files.length || galleryImportBusy) return;
    setGalleryError('');
    setGalleryImportBusy(true);
    setGalleryImportProgress({ done: 0, total: files.length });
    let saved = 0;
    try {
      await requestPersistentLocalStorage();
      for (let offset = 0; offset < files.length; offset += PRIVATE_GALLERY_DECRYPT_CONCURRENCY) {
        const batchFiles = files.slice(offset, offset + PRIVATE_GALLERY_DECRYPT_CONCURRENCY);
        const encrypted = await Promise.all(batchFiles.map((file) => encryptCompanionImage(file)));
        if (offset === 0 && encrypted[0]) encrypted[0].isFeatured = true;
        await db.transaction('rw', [db.companionMedia], async () => {
          if (offset === 0 && selectedGalleryId) await db.companionMedia.update(selectedGalleryId, { isFeatured: false });
          await db.companionMedia.bulkAdd(encrypted);
        });
        saved += encrypted.length;
        if (saved % 256 === 0 || saved === files.length) setGalleryImportProgress({ done: saved, total: files.length });
      }
      const [total, latestRows] = await Promise.all([
        db.companionMedia.count(),
        db.companionMedia.orderBy('createdAt').reverse().limit(PRIVATE_GALLERY_PAGE_SIZE).toArray(),
      ]);
      setGalleryCount(total);
      setGalleryPage(0);
      setUserGallery(latestRows);
      const selected = latestRows.find((row) => row.isFeatured && !row.isHidden) ?? latestRows.find((row) => !row.isHidden);
      setSelectedGalleryId(selected?.id ?? null);
      if (selected) { try { localStorage.setItem('kairos_private_gallery_featured', selected.id); } catch { /* storage may be disabled */ } }
      setGalleryReady(true);
      setCinematicPlay(false);
    } catch (error) {
      const reason = error instanceof Error && error.message === 'unsupported-image'
        ? 'فقط فایل‌های JPEG، PNG یا WebP پذیرفته می‌شوند.'
        : 'افزودن همهٔ عکس‌ها کامل نشد؛ عکس‌های ذخیره‌شده حفظ شدند و فرمت یا سقف ۱۲ مگابایت هر عکس را بررسی کن.';
      setGalleryError(saved ? `${saved.toLocaleString('fa-IR')} عکس ذخیره شد؛ ${reason}` : reason);
      const [total, rows] = await Promise.all([
        db.companionMedia.count(),
        db.companionMedia.orderBy('createdAt').reverse().limit(PRIVATE_GALLERY_PAGE_SIZE).toArray(),
      ]);
      setGalleryCount(total);
      setGalleryPage(0);
      setUserGallery(rows);
    } finally {
      setGalleryImportBusy(false);
      setGalleryImportProgress(null);
    }
  };
  const setGalleryDefault = async (row: CompanionMediaRecord) => {
    await db.transaction('rw', [db.companionMedia], async () => {
      if (selectedGalleryId && selectedGalleryId !== row.id) await db.companionMedia.update(selectedGalleryId, { isFeatured: false });
      await db.companionMedia.put({ ...row, isFeatured: true });
    });
    setUserGallery((rows) => rows.map((item) => ({ ...item, isFeatured: item.id === row.id })));
    setFeaturedGalleryPhoto({ ...row, isFeatured: true });
    setSelectedGalleryId(row.id);
    try { localStorage.setItem('kairos_private_gallery_featured', row.id); } catch { /* storage may be disabled */ }
  };
  const toggleGalleryHidden = async (row: CompanionMediaRecord) => {
    const willHide = !row.isHidden;
    const otherVisible = willHide && row.isFeatured
      ? userGallery.find((item) => item.id !== row.id && !item.isHidden)
        ?? await db.companionMedia.orderBy('createdAt').reverse().filter((item) => item.id !== row.id && !item.isHidden).first()
      : undefined;
    const promote = willHide && row.isFeatured ? otherVisible : undefined;
    await db.transaction('rw', [db.companionMedia], async () => {
      await db.companionMedia.put({ ...row, isHidden: willHide, isFeatured: willHide && !!promote ? false : row.isFeatured });
      if (promote) await db.companionMedia.put({ ...promote, isFeatured: true });
    });
    setUserGallery((rows) => rows.map((item) => item.id === row.id
      ? { ...item, isHidden: willHide, isFeatured: willHide && !!promote ? false : item.isFeatured }
      : item.id === promote?.id ? { ...item, isFeatured: true } : item));
    if (willHide) {
      const url = galleryUrlsRef.current[row.id];
      if (url) URL.revokeObjectURL(url);
      delete galleryUrlsRef.current[row.id];
      setGalleryUrls((urls) => { const next = { ...urls }; delete next[row.id]; return next; });
      if (selectedGalleryId === row.id) {
        setFeaturedGalleryPhoto(promote ? { ...promote, isFeatured: true } : null);
        setSelectedGalleryId(promote?.id ?? null);
        try { if (promote) localStorage.setItem('kairos_private_gallery_featured', promote.id); else localStorage.removeItem('kairos_private_gallery_featured'); } catch { /* storage may be disabled */ }
      }
    }
  };
  const cancelActivationHold = () => {
    if (activationHoldTimer.current) {
      window.clearTimeout(activationHoldTimer.current);
      activationHoldTimer.current = null;
    }
    setActivationHolding(false);
  };
  useEffect(() => () => { if (activationHoldTimer.current) window.clearTimeout(activationHoldTimer.current); }, []);
  const stopCinematic = () => setCinematicPlay(false);
  const closePrivateStudio = () => {
    setCinematicPlay(false);
    setModelRevealed(false);
    Object.values(galleryUrlsRef.current).forEach((url) => URL.revokeObjectURL(url));
    galleryUrlsRef.current = {};
    setGalleryUrls({});
  };
  const [batchReview, setBatchReview] = useState<UndoEntry | null>(null);
  const batchReviewRef = useRef<HTMLDivElement>(null);
  useEffect(() => { if (batchReview) batchReviewRef.current?.scrollIntoView?.({ block: 'start', behavior: 'auto' }); }, [batchReview]);
  const hasVisibleSample = [...tasks, ...habits, ...habitLogs, ...goals, ...projects, ...stages, ...sessions].some((row) => row.sample === true);
  const visibleCandidates = request?.candidates.filter((candidate) =>
    candidate.kind === 'task' ? tasks.some((task) => task.id === candidate.id) : projects.some((project) => project.id === candidate.id)
  ) ?? [];
  const previewVisible = !changePreview || (changePreview.entity === 'task'
    ? tasks.some((task) => task.id === changePreview.before.id)
    : projects.some((project) => project.id === changePreview.before.id));
  const savedIds = new Set(savedHistory.map((entry) => entry.id));
  const history = [...pendingHistory.map(({ entry }) => entry).filter((entry) => !savedIds.has(entry.id)), ...savedHistory]
    .filter((entry) => historySnapshot?.showSample === true || !entry.sample)
    .sort((a, b) => b.createdAt.localeCompare(a.createdAt) || b.id.localeCompare(a.id));

  // Keep pending messages visible until the live query has observed the write.
  // Removing them on add() resolution can briefly erase an answer from the UI.
  useEffect(() => {
    if (!historySnapshot) return;
    const ids = new Set(historySnapshot.rows.map((row) => row.id));
    setPendingHistory((rows) => rows.some((row) => !row.failed && ids.has(row.entry.id))
      ? rows.filter((row) => row.failed || !ids.has(row.entry.id)) : rows);
  }, [historySnapshot]);

  const persistHistory = (entry: AssistantHistoryEntry) => {
    void db.assistantHistory.add(entry).catch(() => {
      setPendingHistory((rows) => rows.map((row) => row.entry.id === entry.id ? { ...row, failed: true } : row));
      pushToast({ title: 'گفت‌وگو ذخیره نشد', description: 'پاسخ فقط تا بسته‌شدن این صفحه باقی می‌ماند؛ دوباره ذخیره کنید.', tone: 'warning' });
    });
  };
  const recordHistory = (answer: CommandAnswer, prompt?: string, includesSample = hasVisibleSample) => {
    const timestamp = Math.max(Date.now(), historyClock.current + 1);
    historyClock.current = timestamp;
    const entry: AssistantHistoryEntry = { ...answer, id: createId('chat'), createdAt: new Date(timestamp).toISOString(), sample: includesSample, ...(prompt ? { prompt } : {}) };
    setPendingHistory((rows) => [{ entry, failed: false }, ...rows]);
    persistHistory(entry);
  };

  const todayKey = getTodayKey();
  const brief = useMemo(
    () =>
      buildDailyBrief({
        tasks,
        habits,
        habitLogs,
        sessions,
        goals,
        projects,
        stages,
        todayKey,
      }),
    [tasks, habits, habitLogs, sessions, goals, projects, stages, todayKey]
  );
  // Today's pulse for the hero: the same visibility-filtered rows the commands read.
  const pulse = useMemo(() => {
    const today = buildDailySeries({ focusSessions: sessions, tasks, habitLogs }, todayKey, 1)[0];
    return {
      openToday: tasks.filter((task) => !task.archived && task.status !== 'completed' && task.dueDate === todayKey).length,
      habitsDone: today?.habitsDone ?? 0,
      focusMinutes: Math.round(today?.focusMinutes ?? 0),
    };
  }, [tasks, habitLogs, sessions, todayKey]);

  // Last seven days for the scene's arc, scaled to the busiest day of the week.
  const weekActivity = useMemo(() => {
    const week = buildDailySeries({ focusSessions: sessions, tasks, habitLogs }, todayKey, 7);
    const peak = Math.max(0, ...week.map((day) => day.activity));
    return week.map((day) => (peak > 0 ? day.activity / peak : 0));
  }, [tasks, habitLogs, sessions, todayKey]);

  const ask = async (text: string) => {
    const trimmed = text.trim();
    if (!trimmed || savingRef.current) return;
    savingRef.current = true;
    setSaving(true);
    setReadError('');
    let resultReady = false;
    try {
      // A fresh, single transaction avoids answering from partially loaded or
      // independently updated lists. Never put external async work inside it.
      const current = await readAssistantSnapshot();
      if (!current) throw new Error('settings-unavailable');
      resultReady = true;
      const { tasks, habits, habitLogs, goals, projects, stages, sessions } = current;
      const day = getTodayKey();
      const includesSample = [...tasks, ...habits, ...habitLogs, ...goals, ...projects, ...stages, ...sessions].some((row) => row.sample === true);
      const remember = (answer: CommandAnswer) => recordHistory(answer, trimmed, includesSample);
      setClearHistorySnapshot(null);
      setRequest(null); setChangePreview(null); setChangeError(''); setDraftOpen(false);
      const followup = resolveReadFollowup(trimmed, lastReadTopic.current);
      lastReadTopic.current = null;
      if (followup.type === 'clarify') {
        remember({ intent: 'help', title: 'دربارهٔ کدام بخش می‌پرسی؟', lines: ['مثلاً بگو «تمرکز دیروز» یا «وظایف فردا».'] });
        setQuery(''); return;
      }
      const effectiveQuery = followup.type === 'read' ? followup.query : trimmed;
      if (needsSpecialistSupport(trimmed)) {
        remember({ intent: 'help', title: 'برای این موضوع کمک تخصصی بگیر', lines: ['برای پرسش پزشکی یا دارویی با پزشک یا داروساز صحبت کن. اگر خطر فوری آسیب به خودت وجود دارد، با اورژانس محلی تماس بگیر یا به فردی مورد اعتماد اطلاع بده. هیچ تغییری در برنامه انجام نشد.'] });
        setQuery(''); return;
      }
      const local = interpretAssistantRequest(effectiveQuery, tasks, projects);
      if (local.type === 'blocked') {
        remember({ intent: 'help', title: 'این کار را اجرا نکردم', lines: [local.message] });
        setQuery(''); return;
      }
      if (local.type === 'navigation') {
        remember({ intent: 'help', title: `بخش ${local.label} باز شد`, lines: [] });
        setQuery(''); setActiveTab(local.tab); return;
      }
      if (local.type === 'change') {
        remember({ intent: 'help', title: 'انتخاب مورد برای پیش‌نمایش تغییر', lines: ['هنوز تغییری ثبت نشده است.'] });
        setDraftOpen(false); setRequest(local); setQuery(''); return;
      }
      if (wantsTodayTaskList(trimmed)) {
        remember({ intent: 'help', title: 'در انتظار جزئیات وظایف', lines: ['تا تأیید شما وظیفه‌ای ساخته نمی‌شود.'] });
        setDraftOpen(true); setDraftText(''); setPreview(null); setDraftError(''); setQuery(''); return;
      }
      if (/(وظیفه|وظایف|کارها|عادت|پروژه|هدف|تنظیمات|یادداشت)/.test(trimmed) && /(بساز|ایجاد کن|اضافه کن|ثبت کن|ویرایش کن|تغییر بده|تنظیم کن)/.test(trimmed)) {
        remember({ intent: 'help', title: 'این تغییر هنوز پشتیبانی نمی‌شود', lines: ['فعلاً این کار را از بخش مربوط انجام بده. هیچ داده‌ای تغییر نکرد.'] });
        setQuery(''); return;
      }
      const currentBrief = buildDailyBrief({ tasks, habits, habitLogs, sessions, goals, projects, stages, todayKey: day });
      const answer = runCommand(effectiveQuery, {
        tasks, habits, habitLogs, goals, projects, stages, todayKey: day, sessions,
        series: buildDailySeries({ focusSessions: sessions, tasks, habitLogs }, day, 14),
        lastSuggestionReason: currentBrief.recommendation?.reason ?? null,
      });
      if (!answer.unknown) {
        if (answer.intent === 'today.tasks' || answer.intent === 'tomorrow.tasks') lastReadTopic.current = 'tasks';
        if (answer.intent === 'focus.day' || answer.intent === 'focus.week') lastReadTopic.current = 'focus';
      }
      remember(followup.type === 'read' ? { ...answer, lines: [followup.interpretation, ...answer.lines] } : answer);
      setQuery('');
      void triggerHaptic('light');
      if (answer.unknown) pushToast({ title: 'این فرمان را نمی‌شناسم', tone: 'warning' });
    } catch {
      setReadError('خواندن داده‌های دستیار انجام نشد. درخواست ثبت نشد؛ دوباره تلاش کن.');
    } finally {
      savingRef.current = false;
      setSaving(false);
      // Scroll only after the resulting view has been committed, not while the
      // IndexedDB read is still pending.
      if (resultReady) {
        scrollPending.current = true;
        setResponseSequence((sequence) => sequence + 1);
      }
    }
  };

  const previewDraft = () => {
    const titles = parseTaskLines(draftText);
    const error = validateTaskTitles(titles);
    if (error) { setDraftError(error); setPreview(null); return; }
    setDraftError('');
    setPreview({ titles, dateKey: getTodayKey() });
  };

  const saveDraft = async () => {
    if (!preview || savingRef.current) return;
    savingRef.current = true;
    setSaving(true);
    try {
      const created = await createConfirmedTodayTasks(preview.titles, preview.dateKey, true);
      recordHistory({ intent: 'today.tasks', title: 'وظایف ساخته شدند', lines: [`${created.length} وظیفه برای امروز ثبت شد.`, 'بدون زمان و یادآوری؛ اولویت متوسط و دستهٔ شخصی. اگر موارد دست‌نخورده باشند می‌توانی فهرست را با تأیید بایگانی کنی.'], action: { label: 'دیدن وظایف', tab: 'tasks' } });
      setDraftOpen(false); setDraftText(''); setPreview(null); setDraftError('');
    } catch {
      setDraftError('ثبت انجام نشد. ممکن است تاریخ روز عوض شده باشد؛ دوباره پیش‌نمایش بگیر.');
      setPreview(null);
    } finally { savingRef.current = false; setSaving(false); }
  };

  const prepareChange = (id: string) => {
    if (!request) return;
    const row = request.kind.startsWith('task.') ? tasks.find((item) => item.id === id) : projects.find((item) => item.id === id);
    if (!row) { setChangeError('این مورد دیگر در دسترس نیست؛ دوباره درخواست بده.'); return; }
    try { setChangePreview(previewChange(request.kind, row)); setChangeError(''); }
    catch (error) { setChangeError(error instanceof Error ? error.message : 'پیش‌نمایش ساخته نشد.'); }
  };

  const confirmChange = async () => {
    if (!changePreview || savingRef.current) return;
    savingRef.current = true; setSaving(true); setChangeError('');
    try {
      await applyConfirmedChange(changePreview, true);
      setRequest(null); setChangePreview(null);
      recordHistory({ intent: 'help', title: 'تغییر ثبت شد', lines: [changePreview.before.title, changePreview.description] });
    } catch (error) { setChangePreview(null); setChangeError(error instanceof Error ? error.message : 'تغییر ثبت نشد.'); }
    finally { savingRef.current = false; setSaving(false); }
  };

  const revertChange = async () => {
    if (!lastChange || savingRef.current) return;
    savingRef.current = true; setSaving(true); setChangeError('');
    try { await revertAssistantChange(lastChange.id); recordHistory({ intent: 'help', title: 'تغییر بازگردانده شد', lines: ['دادهٔ قبلی بازیابی شد.'] }); }
    catch (error) { setChangeError(error instanceof Error ? error.message : 'بازگشت انجام نشد.'); }
    finally { savingRef.current = false; setSaving(false); }
  };

  const confirmBatchArchive = async () => {
    if (!batchReview || savingRef.current || !lastBatch || batchReview.id !== lastBatch.id) return;
    savingRef.current = true; setSaving(true); setChangeError('');
    try {
      await archiveAssistantBatch(batchReview, true, focus.linkedTaskId);
      setBatchReview(null);
      recordHistory({ intent: 'help', title: 'فهرست بایگانی شد', lines: ['وظایف حذف نشده‌اند. از بخش وظایف یا بازگردانی عمومی می‌توانی آن‌ها را بازیابی کنی.'] });
    } catch (error) {
      setBatchReview(null);
      setChangeError(error instanceof Error ? error.message : 'بایگانی فهرست انجام نشد.');
    } finally { savingRef.current = false; setSaving(false); }
  };

  const clearSavedHistory = async () => {
    if (!clearHistorySnapshot || pendingHistory.length || savingRef.current) return;
    savingRef.current = true; setSaving(true);
    try {
      await deleteAssistantHistorySnapshot(clearHistorySnapshot);
      setClearHistorySnapshot(null);
      pushToast({ title: 'گفت‌وگوهای انتخاب‌شده پاک شدند', description: 'پیام‌های تازهٔ ثبت‌شده در صفحه‌ای دیگر حفظ شدند.', tone: 'success' });
    } catch {
      setClearHistorySnapshot(null);
      pushToast({ title: 'پاک‌سازی گفت‌وگو انجام نشد', description: 'تاریخچه تغییر کرده یا ذخیره‌سازی در دسترس نیست؛ دوباره بررسی کنید.', tone: 'warning' });
    } finally { savingRef.current = false; setSaving(false); }
  };

  // Submission is an explicit request to see the result; do not steal keyboard
  // focus or scroll when the assistant is revisited without a new submission.
  useEffect(() => {
    if (!scrollPending.current) return;
    scrollPending.current = false;
    if (activeTab === 'assistant') resultRef.current?.scrollIntoView?.({ block: 'start', behavior: 'auto' });
  }, [responseSequence, activeTab]);

  const submit = (text: string) => {
    if (!snapshot || !text.trim() || savingRef.current) return;
    setRecallIndex(-1);
    void ask(text);
  };

  // Recent questions: distinct prompts from the visible history, newest first.
  // Prompts that already exist as command buttons are left out (no duplicate
  // button names), and hidden sample rows never reach this list.
  const promptTrail: string[] = [];
  for (const entry of history) {
    const prompt = entry.prompt?.trim();
    if (prompt && !promptTrail.includes(prompt)) promptTrail.push(prompt);
    if (promptTrail.length === 30) break;
  }
  const recentPrompts = promptTrail.filter((prompt) => prompt.length <= 80 && !SHOWN_COMMANDS.includes(prompt)).slice(0, 4);
  // Terminal-style recall on keyboards: ↑ older, ↓ newer, Esc clears.
  const recallPrompt = (event: ReactKeyboardEvent<HTMLInputElement>) => {
    if (event.nativeEvent.isComposing || !promptTrail.length) return;
    if (event.key === 'ArrowUp' && (!query || recallIndex >= 0)) {
      event.preventDefault();
      const next = Math.min(promptTrail.length - 1, recallIndex + 1);
      setRecallIndex(next);
      setQuery(promptTrail[next]);
    } else if (event.key === 'ArrowDown' && recallIndex >= 0) {
      event.preventDefault();
      const next = recallIndex - 1;
      setRecallIndex(next);
      setQuery(next >= 0 ? promptTrail[next] : '');
    } else if (event.key === 'Escape' && recallIndex >= 0) {
      setRecallIndex(-1);
      setQuery('');
    }
  };

  if (!snapshot) return <section className="p-4"><p role="status" className="text-sm text-[var(--text-2)]">در حال خواندن داده‌های محلی دستیار…</p></section>;

  return (
    <section role="region" aria-label="مرکز فرمان" data-testid="assistant-page" className="assistant-flagship grid gap-4 pb-5">
      <FlagshipHero
        section="assistant"
        icon={Sparkles}
        eyebrow="KAIROS ASSISTANT"
        title="دستیار کایروس"
        meta="برنامه‌ات را مرور کن و برای قدم بعدی تصمیم بگیر."
        badge="محلی · بدون اینترنت"
        action={<button type="button" className="assistant-hero__secret-trigger" aria-label="نمایش خصوصی؛ دکمه را دو ثانیه نگه دارید. با صفحه‌کلید، فاصله یا ورود را نگه دارید." aria-describedby="assistant-secret-help" aria-pressed={modelRevealed} disabled={cinematicPlay} onPointerDown={(event) => { if (event.button === 0 || event.button === undefined) beginActivationHold(); }} onPointerUp={cancelActivationHold} onPointerLeave={cancelActivationHold} onPointerCancel={cancelActivationHold} onKeyDown={(event) => { if ((event.key === ' ' || event.key === 'Enter') && !event.repeat) beginActivationHold(); }} onKeyUp={(event) => { if (event.key === ' ' || event.key === 'Enter') cancelActivationHold(); }} onBlur={cancelActivationHold}><span aria-hidden="true">X</span></button>}
        stats={[
          { label: 'کار باز امروز', value: <Numeric value={pulse.openToday} />, tone: 'accent' },
          { label: 'عادت انجام‌شده', value: <Numeric value={pulse.habitsDone} /> },
          { label: 'دقیقه تمرکز', value: <Numeric value={pulse.focusMinutes} /> },
        ]}
        scene={<AssistantScene thinking={saving} activity={weekActivity} pulseKey={responseSequence} />}
      >
        <div className="assistant-safety-note">
          <span className="assistant-safety-note__dot" aria-hidden="true" />
          <span>فرمان‌های محلی · تغییرهای پشتیبانی‌شده با تأیید تو</span>
          <details>
            <summary>جزئیات</summary>
            <p>فرمان‌ها با قواعد محلی و داده‌های برنامه پاسخ می‌دهند. پرسش و پاسخ فرمان‌ها روی دستگاه و در پشتیبان ذخیره می‌شوند؛ پاسخ‌های قدیمی وضعیت همان زمان‌اند. دستیار مدل زبانی یا سرویس بیرونی ندارد و پاسخ آزاد تولید نمی‌کند.</p>
          </details>
        </div>
      </FlagshipHero>
      {activeTab === 'assistant' && (
        <Suspense fallback={null}>
          <SmartLens section="assistant" />
        </Suspense>
      )}
      <span id="assistant-secret-help" className="sr-only">برای لغو، دکمه را رها کنید یا فوکوس را جابه‌جا کنید. در حالت نمایش خصوصی عکس‌ها فقط تا یک دقیقه نمایش داده می‌شوند.</span>
      <span className="sr-only" role="status" aria-live="polite" aria-atomic="true">{activationHolding ? 'برای نمایش خصوصی نگه دارید؛ با رها کردن لغو می‌شود.' : modelRevealed ? 'نمایش مخفی شخصیت برای یک دور فعال شد.' : ''}</span>
      {modelRevealed && <section className="companion-studio companion-studio--kai" aria-label="گالری شخصیت کای" data-expanded={companionExpanded} data-cinematic={cinematicPlay}>
        <div className="companion-studio__art companion-studio__art--kai">
          <span className="companion-studio__art-caption">{hasCustomGallery ? 'PRIVATE USER GALLERY' : 'KAI · CHARACTER STUDY'}</span>
          {!galleryReady ? <p role="status" className="companion-studio__note">در حال آماده‌سازی گالری خصوصی…</p> : hasCustomGallery ? (featuredUserPhoto && galleryUrls[featuredUserPhoto.id]
            ? <img key={featuredUserPhoto.id} data-view="user-photo" className="companion-studio__figure companion-studio__figure--kai" src={galleryUrls[featuredUserPhoto.id]} alt="عکس خصوصی انتخاب‌شدهٔ کاربر" loading="eager" decoding="async" />
            : <p role="status" className="companion-studio__note">{featuredUserPhoto ? 'در حال رمزگشایی عکس خصوصی…' : 'همهٔ عکس‌های کاربر پنهان هستند؛ از فهرست پایین یکی را دوباره نمایش بده.'}</p>)
            : <img key={companionPose} data-view={companionPose} className="companion-studio__figure companion-studio__figure--kai" src={companionViews[companionPose].src} alt={`کای، ${companionViews[companionPose].label}`} width="450" height="1254" loading="eager" decoding="async" fetchPriority="high" />}
          <span aria-hidden="true" className="companion-studio__light-rake companion-studio__light-rake--one" />
          <span aria-hidden="true" className="companion-studio__light-rake companion-studio__light-rake--two" />
          <div className="companion-studio__art-footer"><span className="companion-studio__art-index" dir="ltr">{featuredUserPhoto ? featuredGalleryPosition : `${String(Object.keys(companionViews).indexOf(companionPose) + 1).padStart(2, '0')} / 09`}</span><span>{hasCustomGallery ? featuredUserPhoto ? 'عکس پیش‌فرض شخصی' : 'عکس‌های شخصی پنهان' : companionViews[companionPose].label}</span><i aria-hidden="true" /></div>
        </div>
        <div className="companion-studio__content">
          <p className="eyebrow">KAIROS · CHARACTER GALLERY</p>
          <div className="companion-studio__title-row">
            <h2>کای، همراه کایروس</h2>
            <button type="button" className="companion-studio__expand" aria-expanded={companionExpanded} onClick={() => setCompanionExpanded((expanded) => !expanded)}>
              {companionExpanded ? 'نمای عادی' : 'نمای بزرگ'}
            </button>
            <button type="button" className="companion-studio__expand" onClick={closePrivateStudio}>بستن نمایش خصوصی</button>
          </div>
          <p className="companion-studio__message">{hasCustomGallery ? 'گالری شخصی فعال است؛ تصاویر پیش‌فرض کنار گذاشته شده‌اند و تصویر انتخابی تو به‌عنوان عکس پیش‌فرض نمایش داده می‌شود.' : 'نه قاب از تصویر مرجع، با برش‌های دقیق چهره و اکسسوری‌ها؛ نماها را عوض کن یا حرکت سینمایی را پخش کن.'}</p>
          {galleryReady && !hasCustomGallery && <>
          <p className="companion-studio__section-label">نماهای تصویر مرجع</p>
          <div className="companion-studio__poses companion-studio__poses--kai" role="group" aria-label="انتخاب نمای تصویر کای">
            {(['full', 'portrait', 'back', 'profile', 'details'] as const).map((key) => (
              <button key={key} type="button" aria-pressed={companionPose === key} onClick={() => setCompanionPose(key)}>{companionViews[key].label}</button>
            ))}
          </div>
          <p className="companion-studio__section-label">چهره در قاب‌های مرجع</p>
          <div className="companion-studio__face-strip" role="group" aria-label="قاب‌های چهره از تصویر مرجع">
            {(['face-open', 'face-soft', 'face-surprise', 'face-wink'] as const).map((key) => (
              <button key={key} type="button" aria-label={companionViews[key].label} aria-pressed={companionPose === key} onClick={() => setCompanionPose(key)}>
                <img src={companionViews[key].src} alt="" loading="lazy" /><span>{companionViews[key].label.replace('برش چهره · ', '')}</span>
              </button>
            ))}
          </div>
          <p className="companion-studio__section-label">ریزجزئیات طراحی</p>
          <div className="companion-studio__details-grid" aria-label="جزئیات اکسسوری‌های کای">
            <figure><img src="/companions/kai/heart-detail.webp" alt="آویز قلبی و زنجیرهای کای" loading="lazy" /><figcaption>آویز قلبی</figcaption></figure>
            <figure><img src="/companions/kai/bow-detail.webp" alt="روبان و آویزهای کای" loading="lazy" /><figcaption>روبان و آویز</figcaption></figure>
            <figure><img src="/companions/kai/tail-detail.webp" alt="دم پشمالوی کای" loading="lazy" /><figcaption>دم پشمالو</figcaption></figure>
            <figure><img src="/companions/kai/boots-detail.webp" alt="چکمه‌های پاشنه‌بلند کای" loading="lazy" /><figcaption>چکمه‌ها</figcaption></figure>
          </div>
          </>}
          <div className="companion-studio__user-gallery">
            <p className="companion-studio__section-label">عکس‌های خصوصی تو</p>
            <input ref={galleryInputRef} type="file" accept="image/jpeg,image/png,image/webp" multiple hidden onChange={(event) => { const selectedFiles = Array.from(event.currentTarget.files ?? []); event.currentTarget.value = ''; void addGalleryImages(selectedFiles); }} />
            <button type="button" className="companion-studio__expand" disabled={galleryImportBusy} onClick={() => galleryInputRef.current?.click()}>{galleryImportBusy ? 'در حال رمزگذاری…' : 'افزودن عکس‌های کاربر'}</button>
            <p className="companion-studio__note">عکس‌ها پیش از ذخیره رمزگذاری می‌شوند. گالری صفحه‌بندی‌شده است و برای جلوگیری از فشار حافظه، پیش‌نمایش‌ها چهاربه‌چهار رمزگشایی می‌شوند؛ تعداد عکس‌ها محدود به یک عکس نیست.</p>
            {galleryImportProgress && <p role="status" className="companion-studio__note">رمزگذاری {galleryImportProgress.done.toLocaleString('fa-IR')} از {galleryImportProgress.total.toLocaleString('fa-IR')} عکس…</p>}
            {galleryError && <p role="alert" className="companion-studio__note">{galleryError}</p>}
            <div className="companion-studio__face-strip" aria-label="عکس‌های خصوصی">
              {visibleUserGallery.map((row) => <figure key={row.id}><button type="button" aria-pressed={selectedGalleryId === row.id} onClick={() => void setGalleryDefault(row)}>{galleryUrls[row.id] ? <img src={galleryUrls[row.id]} alt="" loading="lazy" decoding="async" /> : <span className="companion-studio__preview-placeholder" role="status">{galleryPageLoading ? 'در حال رمزگشایی…' : 'پیش‌نمایش در دسترس نیست'}</span>}<span>{row.isFeatured ? 'عکس پیش‌فرض' : 'انتخاب به‌عنوان پیش‌فرض'}</span></button><button type="button" aria-label="پنهان‌کردن عکس" onClick={() => void toggleGalleryHidden(row)}>پنهان‌کردن</button></figure>)}
              {userGallery.some((row) => row.isHidden) && <details><summary>عکس‌های پنهان این صفحه ({userGallery.filter((row) => row.isHidden).length})</summary>{userGallery.filter((row) => row.isHidden).map((row) => <button key={row.id} type="button" onClick={() => void toggleGalleryHidden(row)}>نمایش عکس</button>)}</details>}
            </div>
            {galleryCount > PRIVATE_GALLERY_PAGE_SIZE && <nav className="flex items-center justify-between gap-3" aria-label="صفحه‌های گالری خصوصی">
              <button type="button" className="companion-studio__expand" disabled={galleryPage === 0 || galleryPageLoading} onClick={() => setGalleryPage((page) => Math.max(0, page - 1))}>عکس‌های جدیدتر</button>
              <span className="companion-studio__note" aria-live="polite">صفحهٔ {(galleryPage + 1).toLocaleString('fa-IR')} از {galleryPageCount.toLocaleString('fa-IR')} · {galleryCount.toLocaleString('fa-IR')} عکس{galleryPageLoading ? ' · در حال بارگیری' : ''}</span>
              <button type="button" className="companion-studio__expand" disabled={galleryPage + 1 >= galleryPageCount || galleryPageLoading} onClick={() => setGalleryPage((page) => Math.min(galleryPageCount - 1, page + 1))}>عکس‌های قدیمی‌تر</button>
            </nav>}
          </div>
          {galleryReady && !hasCustomGallery && <>
          <button type="button" className="companion-studio__cinema" aria-pressed={cinematicPlay} onClick={() => cinematicPlay ? stopCinematic() : setCinematicPlay(true)}>
            <span aria-hidden="true">{cinematicPlay ? 'Ⅱ' : '▶'}</span>{cinematicPlay ? 'توقف حرکت سینمایی قاب‌ها' : 'اجرای حرکت سینمایی قاب‌ها'}
          </button>
          <p className="companion-studio__cinema-note" aria-live="polite">{cinematicPlay ? 'قاب‌های اصلی تصویر مرجع با حرکت نرم در حال نمایش‌اند.' : 'حرکت سینمایی، جابه‌جایی نرم میان قاب‌های اصلی تصویر است؛ انیمیشن بدنی نیست.'}</p>
          </>}
          <button type="button" className="companion-studio__start" onClick={() => { setQuery(QUICK_COMMANDS[0] ?? ''); commandInputRef.current?.focus(); }}>
            شروع با یک پرسش <span aria-hidden="true">←</span>
          </button>
          {!hasCustomGallery && <p className="companion-studio__note">این نماها از تصویر ارسالی بریده شده‌اند؛ فعلاً تصویر ثابت است و ریگ یا انیمیشن چهره/بدن ساخته نشده.</p>}
        </div>
      </section>}
      <section className="assistant-composer" aria-label="پرسش از داده‌های کایروس">
        <div className="assistant-composer__heading">
          <div><h2>از برنامه‌ات بپرس</h2><p>گزارش بگیر یا تغییر پشتیبانی‌شده را پیش‌نمایش کن.</p></div>
          <Brain aria-hidden="true" size={20} />
        </div>
        <form onSubmit={(event) => { event.preventDefault(); submit(query); }} className="assistant-composer__form">
          <input ref={commandInputRef} value={query} maxLength={4000} disabled={saving} onChange={(event) => { setQuery(event.target.value); setRecallIndex(-1); }} onKeyDown={recallPrompt}
            placeholder="مثلاً: وظایف امروز من چیست؟" aria-label="فرمان" aria-keyshortcuts="ArrowUp ArrowDown" className="luxury-input assistant-composer__input" />
          <button type="submit" disabled={saving || !query.trim()} className="btn-royal assistant-composer__submit">بپرس</button>
        </form>
        {readError && <p role="alert" className="mt-2 text-xs leading-6 text-[var(--danger)]">{readError}</p>}
        {recentPrompts.length > 0 && (
          <div className="assistant-recent" role="group" aria-label="پرسش‌های اخیر">
            <span className="assistant-recent__label" aria-hidden="true"><ArrowUUpLeft size={14} weight="bold" />پرسش‌های اخیر</span>
            {recentPrompts.map((prompt) => (
              <button key={prompt} type="button" disabled={saving} onClick={() => submit(prompt)} className="assistant-recent__chip">{prompt}</button>
            ))}
          </div>
        )}
        <div className="assistant-examples" aria-label="فرمان‌های پیشنهادی">
          {QUICK_COMMANDS.slice(0, 4).map((command) => (
            <button key={command} type="button" disabled={saving} onClick={() => submit(command)} className="assistant-example">{command}</button>
          ))}
        </div>
        <details className="assistant-more-commands">
          <summary>فرمان‌های بیشتر</summary>
          <div className="assistant-more-commands__list">
            {MORE_COMMANDS.map((command) => (
              <button key={command} type="button" disabled={saving} onClick={() => submit(command)} className="assistant-example">{command}</button>
            ))}
          </div>
        </details>
      </section>
      <section aria-label="پیشنهادهای دستیار" className="assistant-insight">
        <div className="assistant-insight__top"><span className="assistant-insight__signal" aria-hidden="true" /><p className="assistant-insight__eyebrow">یک قدم پیشنهادی</p><span className="assistant-insight__basis">بر پایهٔ دادهٔ محلی</span></div>
        {(() => { const suggestions = buildAssistantSuggestions({ tasks, habits, habitLogs, todayKey }); const lead = suggestions[0]; return <>
          <h2 className="assistant-insight__title">{lead.title}</h2>
          <div className="assistant-insight__actions"><button type="button" onClick={() => setActiveTab(lead.tab)} className="assistant-insight__action">{lead.action} ←</button></div>
          <details className="assistant-insight__more"><summary>جزئیات پیشنهاد{suggestions.length > 1 ? ` · ${suggestions.length - 1} پیشنهاد دیگر` : ''}</summary><div className="assistant-insight__detail"><p className="assistant-insight__reason">{lead.reason}</p><p className="assistant-insight__next">{lead.nextStep}</p>{suggestions.length > 1 && <div className="assistant-insight__alternatives">{suggestions.slice(1).map(item => <article key={item.id}><h3>{item.title}</h3><p>{item.reason}</p><button type="button" onClick={() => setActiveTab(item.tab)}>{item.action} ←</button></article>)}</div>}</div></details>
        </>; })()}
      </section>
        <div ref={resultRef} className="assistant-results space-y-3">
          {draftOpen && (
            <section aria-label="ساخت فهرست وظایف امروز" className="space-y-3 rounded-[var(--r-rail)] border border-[var(--accent-fg)]/35 bg-[var(--surface-1)] p-4">
              <div><h3 className="text-sm font-bold text-[var(--text)]">چه کارهایی باید انجام شوند؟</h3>
                <p className="mt-1 text-xs leading-6 text-[var(--text-2)]">عنوان هر کار را در یک خط بنویس؛ تا تأیید نکنی چیزی ذخیره نمی‌شود.</p></div>
              <label htmlFor="assistant-task-lines" className="block text-xs text-[var(--text-2)]">عنوان وظایف</label>
              <textarea id="assistant-task-lines" value={draftText} disabled={saving} rows={4} maxLength={4000}
                placeholder={'گزارش هفتگی\nتماس با همکار'}
                onChange={(event) => { setDraftText(event.target.value); setPreview(null); setDraftError(''); }}
                className="luxury-input w-full text-sm leading-6" />
              {draftError && <p role="alert" className="text-xs text-[var(--danger)]">{draftError}</p>}
              {preview && <div role="region" aria-label="پیش‌نمایش وظایف" className="rounded-xl bg-[var(--surface-2)] p-3">
                <p className="text-xs font-semibold text-[var(--text)]">پیش‌نمایش · {formatJalaaliFull(preview.dateKey).compact}</p>
                <ul className="mt-2 list-inside list-disc space-y-1 text-xs leading-6 text-[var(--text-2)]">{preview.titles.map((title) => <li key={title}>{title}</li>)}</ul>
                <p className="mt-2 text-xs leading-5 text-[var(--text-3)]">بدون ساعت و یادآوری، اولویت متوسط، دستهٔ شخصی. پیش از تأیید عنوان‌ها را تغییر بده؛ موارد مشابه قبلی حذف یا جایگزین نمی‌شوند. پس از ساخت، اگر موارد تغییر نکرده باشند می‌توانی با تأیید آن‌ها را بایگانی کنی.</p>
              </div>}
              <div className="flex flex-wrap gap-2">
                {!preview ? <button type="button" disabled={saving} onClick={previewDraft} className="btn-royal rounded-xl px-4 py-2 text-xs">پیش‌نمایش</button> :
                  <button type="button" disabled={saving} onClick={() => void saveDraft()} className="btn-royal rounded-xl px-4 py-2 text-xs">{saving ? 'در حال ثبت…' : 'تأیید و ساخت وظایف'}</button>}
                <button type="button" disabled={saving} onClick={() => { setDraftOpen(false); setPreview(null); setDraftError(''); }} className="rounded-xl border border-[var(--border)] px-4 py-2 text-xs text-[var(--text-2)]">انصراف</button>
              </div>
            </section>
          )}
          {request && (
            <section aria-label="تغییر پیشنهادی دستیار" className="space-y-3 rounded-[var(--r-rail)] border border-[var(--accent-fg)]/35 bg-[var(--surface-1)] p-4">
              {!changePreview ? <>
                <h3 className="text-sm font-bold text-[var(--text)]">{CHANGE_LABELS[request.kind]}</h3>
                <p className="text-xs font-semibold text-[var(--text)]">کدام مورد را می‌خواهی تغییر دهی؟</p>
                <p className="text-xs leading-5 text-[var(--text-2)]">یک مورد را انتخاب کن؛ قبل از ثبت، تغییر را می‌بینی.</p>
                {visibleCandidates.length === 0 ? <p className="text-xs text-[var(--text-3)]">موردی در داده‌های قابل‌نمایش پیدا نشد.</p> :
                  <div className="max-h-48 space-y-1 overflow-y-auto">{visibleCandidates.slice(0, 30).map((candidate) => <button key={candidate.id} type="button" onClick={() => prepareChange(candidate.id)} className="block w-full rounded-xl border border-[var(--border)] px-3 py-2 text-start text-xs text-[var(--text)]">{candidate.title}{candidate.sample ? ' · نمونه' : ''}</button>)}</div>}
                {visibleCandidates.length > 30 && <p className="text-xs text-[var(--text-3)]">۳۰ مورد اول نمایش داده شد؛ برای محدودکردن فهرست نام کامل مورد را بنویس.</p>}
              </> : !previewVisible ? <div role="alert" className="space-y-2 text-xs leading-6 text-[var(--text-2)]">
                <p>این مورد دیگر در داده‌های قابل‌نمایش نیست. تغییری ثبت نشد.</p>
                <button type="button" disabled={saving} onClick={() => setChangePreview(null)} className="min-h-11 text-[var(--accent-fg)]">انتخاب دوباره</button>
              </div> : <div role="region" aria-label="پیش‌نمایش تغییر" className="space-y-2 rounded-xl bg-[var(--surface-2)] p-3">
                <h3 className="text-sm font-bold text-[var(--text)]">{changePreview.before.title}{changePreview.before.sample ? ' · نمونه' : ''}</h3>
                <p className="text-xs leading-6 text-[var(--text-2)]">{changePreview.description}</p>
                <p className="text-xs text-[var(--text-3)]">تا تأیید نکنی چیزی تغییر نمی‌کند.</p>
                <button type="button" disabled={saving} onClick={() => void confirmChange()} className="btn-royal rounded-xl px-4 py-2 text-xs">{saving ? 'در حال ثبت…' : 'تأیید تغییر'}</button>
                <button type="button" disabled={saving} onClick={() => setChangePreview(null)} className="ms-2 rounded-xl border border-[var(--border)] px-4 py-2 text-xs">انتخاب دوباره</button>
              </div>}
              <button type="button" disabled={saving} onClick={() => { setRequest(null); setChangePreview(null); setChangeError(''); }} className="text-xs text-[var(--text-2)] underline">انصراف</button>
            </section>
          )}
          {changeError && <p role="alert" className="text-xs leading-5 text-[var(--danger)]">{changeError}</p>}
          {lastChange && <div className="rounded-xl border border-[var(--border)] bg-[var(--surface-1)] p-3">
            <p className="text-xs leading-6 text-[var(--text-2)]">آخرین ویرایش دستیار: {typeof (lastChange.after as { title?: unknown } | null)?.title === 'string' ? (lastChange.after as { title: string }).title : 'مورد انتخاب‌شده'} · اگر داده بعداً تغییر کرده باشد، بازگردانی انجام نمی‌شود.</p>
            <button type="button" disabled={saving} onClick={() => void revertChange()} className="min-h-11 text-xs text-[var(--accent-fg)]">بازگرداندن این ویرایش دستیار</button>
          </div>}
          {lastBatch && <section aria-label="بازگردانی ساخت فهرست" className="rounded-xl border border-[var(--border)] bg-[var(--surface-1)] p-3">
            <p className="text-xs leading-6 text-[var(--text-2)]">آخرین فهرست ساخته‌شده با دستیار: {assistantBatchTasks(lastBatch)?.length} وظیفه. بازگردانی، موارد دست‌نخورده را بایگانی می‌کند و حذف نمی‌کند.</p>
            {batchReview && batchReview.id === lastBatch.id ? <div ref={batchReviewRef} role="region" aria-label="تأیید بایگانی فهرست" className="assistant-results mt-2 space-y-2">
              <p className="text-xs leading-6">این موارد بایگانی شوند؟ اگر یکی تغییر کرده یا مرتبط باشد، هیچ موردی بایگانی نمی‌شود.</p>
              <ul className="list-inside list-disc text-xs leading-6">{assistantBatchTasks(batchReview)?.map((row) => <li key={row.id}>{row.title}</li>)}</ul>
              <button type="button" disabled={saving} onClick={() => void confirmBatchArchive()} className="btn-royal min-h-11 rounded-xl px-4 text-xs">تأیید بایگانی فهرست</button>
              <button type="button" disabled={saving} onClick={() => setBatchReview(null)} className="ms-2 min-h-11 px-3 text-xs">انصراف</button>
            </div> : <button type="button" disabled={saving} onClick={() => { setChangeError(''); setBatchReview(lastBatch); }} className="min-h-11 text-xs text-[var(--accent-fg)]">بازگردانی ساخت فهرست</button>}
          </section>}
          {pendingHistory.some((item) => item.failed) && <div role="alert" className="rounded-xl border border-[var(--danger)]/40 p-3 text-xs leading-6 text-[var(--text)]">
            بخشی از گفت‌وگو ذخیره نشده و با بستن صفحه از دست می‌رود.
            <button type="button" className="ms-2 underline" onClick={() => {
              const failed = pendingHistory.filter((item) => item.failed);
              setPendingHistory((rows) => rows.map((row) => row.failed ? { ...row, failed: false } : row));
              failed.forEach(({ entry }) => persistHistory(entry));
            }}>تلاش دوباره برای ذخیره</button>
          </div>}
          {savedHistory.length > 0 && <div className="text-xs text-[var(--text-2)]">
            {clearHistorySnapshot ? <div role="region" aria-label="تأیید پاک‌کردن گفت‌وگو" className="space-y-2">
              <p>پاک‌کردن {clearHistorySnapshot.length} گفت‌وگوی ذخیره‌شده، شامل موارد نمونهٔ پنهان؟ فایل‌های پشتیبان قبلی پاک نمی‌شوند.</p>
              <button type="button" disabled={saving || pendingHistory.length > 0} onClick={() => void clearSavedHistory()} className="btn-royal rounded-xl px-3 py-2">تأیید پاک‌کردن گفت‌وگو</button>
              <button type="button" disabled={saving} onClick={() => setClearHistorySnapshot(null)} className="ms-2 rounded-xl border border-[var(--border)] px-3 py-2">انصراف</button>
            </div> : <button type="button" disabled={saving || pendingHistory.length > 0} onClick={() => setClearHistorySnapshot([...savedHistory])} className="rounded-xl border border-[var(--border)] px-3 py-2 disabled:opacity-50">پاک‌کردن تاریخچهٔ گفت‌وگو</button>}
          </div>}
          {history.length === 0 ? (
            <div className="assistant-empty-history">
              <span className="assistant-empty-history__icon" aria-hidden="true"><Brain size={18} weight="duotone" /></span>
              <div className="min-w-0">
                <p className="assistant-empty-history__title">فقط چیزهایی را می‌گویم که در داده‌ات هست</p>
                <p className="assistant-empty-history__text">
                  اگر جمله‌ای را نفهمم، صریح می‌گویم. عدد از خودم نمی‌سازم و هیچ‌چیز از گوشی بیرون نمی‌رود.
                </p>
              </div>
            </div>
          ) : (
            history.slice(0, showHistoryCount).map((answer) => (
              <m.div
                key={answer.id}
                initial={{ opacity: 0, y: 6 }}
                animate={{ opacity: 1, y: 0 }}
                className={`rounded-[var(--r-rail)] border p-4 ${
                  answer.unknown
                    ? 'border-[var(--danger)]/40 bg-[color-mix(in_srgb,var(--danger)_10%,transparent)]'
                    : 'border-[var(--border)] bg-[var(--surface-1)]'
                }`}
              >
                {answer.prompt && <p className="mb-2 text-xs leading-6 text-[var(--text-3)]">تو: {answer.prompt}</p>}
                <p className="text-sm font-semibold leading-7 text-[var(--text)]">{answer.title}</p>
                <ul className="mt-1.5 space-y-1">
                  {answer.lines.map((line) => (
                    <li key={line} className="text-xs leading-6 text-[var(--text-2)]">
                      {line}
                    </li>
                  ))}
                </ul>
                {answer.action && (
                  <button
                    type="button"
                    onClick={() => {
                      setActiveTab(answer.action!.tab);
                      }}
                    className="mt-2 min-h-11 text-xs font-medium text-[var(--accent-fg)]"
                  >
                    {answer.action.label} ←
                  </button>
                )}
              </m.div>
            ))
          )}
          {history.length > showHistoryCount && <button type="button" onClick={() => setShowHistoryCount((count) => count + 30)} className="min-h-11 rounded-xl border border-[var(--border)] px-3 py-2 text-xs text-[var(--accent-fg)]">نمایش گفت‌وگوهای قدیمی‌تر</button>}
          <details className="assistant-shortcuts">
            <summary>دسترسی به بخش‌های کایروس</summary>
            <p className="assistant-shortcuts__hint">برای کارهایی که دستیار هنوز مستقیماً انجام نمی‌دهد، بخش مربوط را باز کن.</p>
            <div className="assistant-shortcuts__grid">
              {([
                ['خانه', 'dashboard'], ['وظایف', 'tasks'], ['عادت‌ها', 'habits'], ['پروژه‌ها', 'projects'],
                ['تقویم', 'calendar'], ['تمرکز', 'focus'], ['تحلیل عملکرد', 'analytics'], ['انگیزه', 'motivation'], ['تنظیمات', 'settings'],
              ] as [string, NavTab][]).map(([label, tab]) => <button key={tab} type="button" onClick={() => setActiveTab(tab)} className="assistant-shortcut">{label}</button>)}
            </div>
          </details>
          {/* The manager gives a decision and its evidence. */}
          <div
            data-testid="manager-brief"
            className="assistant-coach"
          >
            <p className="assistant-coach__label"><Sparkles size={14} weight="fill" aria-hidden="true" />پیشنهاد مربی · بر اساس داده‌های ثبت‌شده</p>
            <p className="text-sm font-semibold leading-7 text-[var(--text)]">
              {brief.headline}
            </p>
            <ul className="mt-1 space-y-1">
              {brief.lines.slice(0, 3).map((line) => (
                <li key={line} className="text-xs leading-6 text-[var(--text-2)]">
                  {line}
                </li>
              ))}
            </ul>
            {brief.recommendation && (
              <div className="mt-2 border-t border-[var(--accent-fg)]/20 pt-2">
                <p className="text-sm font-medium leading-7 text-[var(--accent-fg)]">
                  {brief.recommendation.text}
                </p>
                <p className="mt-1 text-xs leading-6 text-[var(--text-2)]">
                  {brief.recommendation.reason} · پیشنهاد بر پایهٔ قواعد محلی است، نه پیش‌بینی قطعی.
                </p>
                <button
                  type="button"
                  onClick={() => {
                    setActiveTab(brief.recommendation!.tab);
                  }}
                  className="mt-1 min-h-11 text-xs font-medium text-[var(--accent-fg)]"
                >
                  انجامش بده ←
                </button>
              </div>
            )}
          </div>

        </div>
    </section>
  );
}
