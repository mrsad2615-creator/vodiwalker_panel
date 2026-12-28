import { memo, useCallback, useEffect, useRef, useState, type CSSProperties, type ReactNode } from 'react';
import { MoreHorizontal, Sliders } from '@/components/ui/icons';
import type { NavTab } from '@/types/domain';
import { applySectionAppearance } from '@/lib/sections';
import { useEffectiveMotion } from '@/lib/useEffectiveMotion';
import { useRoomLink, type RoomLink } from '@/lib/roomLinks';
import { INITIAL_CHROME, resolveScrollChrome, type ScrollChrome } from '@/lib/scrollChrome';
import { useActiveTab, useAppActions, useAppStores, useFocusSelector, useSearchOpen, useToasts } from '@/context/AppContext';
import { useSettings } from '@/lib/queries';
import type { AppStores, FocusState } from '@/context/AppContext';
import { KairosMarkTile } from '@/components/ui/KairosMark';
import { Search } from '@/components/ui/icons';
import { APP_VERSION, BUILD_NUMBER } from '@/lib/buildInfo';
import { Numeric } from '@/components/ui/Numeric';
import { ToastHost } from '@/components/ui/ToastHost';
import { formatTimerSeconds } from '@/lib/format';
import { setupAndroidBackButton, triggerHaptic } from '@/lib/native';
import { SearchSheet } from '@/components/search/SearchSheet';
import { WidgetSync } from '@/components/settings/WidgetSync';
import { changeShortcut, normalizeShortcuts, SHORTCUTS, type ShortcutTab } from '@/lib/navigation';
import { updateSettings } from '@/lib/db';
import { SIGNATURE_HUES } from '@/lib/sectionSignature';
import { LivingBackdrop } from './LivingBackdrop';
import { installAmbient, wakeAmbient } from '@/lib/ambientRest';
import { installLiveMotion, noteInteraction } from '@/lib/liveMotion';
import { noteRoomScroll } from '@/lib/roomScroll';
import { sheetHost } from '@/lib/sheetHost';
import { installPressFeedback } from '@/lib/pressFeedback';
import { DESTINATIONS } from './destinations';


const DOCK_LINKS: readonly RoomLink[] = ['dock'];

// Narrow reads of the focus clock: the shell re-renders only when the session
// starts or stops, and only the small timer pill re-renders every second.
const selectRunning = (focus: FocusState) => focus.isRunning;
const selectTimerText = (focus: FocusState) =>
  formatTimerSeconds(focus.mode === 'free' ? focus.elapsedSeconds : focus.remainingSeconds);

function LiveFocusTime() {
  const text = useFocusSelector(selectTimerText);
  return <Numeric value={text} variant="geo" className="text-[11px] font-medium" />;
}

/** Toasts follow their own store: a toast never re-renders the shell. */
function ShellToasts({ onDismiss }: { onDismiss: (id: string) => void }) {
  const toasts = useToasts();
  return <ToastHost toasts={toasts} onDismiss={onDismiss} />;
}

const QuietBackdrop = memo(LivingBackdrop);
const QuietWidgetSync = memo(WidgetSync);

type MoreSheet = 'closed' | 'open' | 'closing';
const closeMoreSheet = (current: MoreSheet): MoreSheet => (current === 'open' ? 'closing' : current);
const endMoreExit = (current: MoreSheet): MoreSheet => (current === 'closing' ? 'closed' : current);

/**
 * Records the scroll of the room on screen at the moment a switch is requested
 * (the store notifies synchronously, inside the tap). The room that is entered
 * restores its own position when it is revealed (RoomHost, lib/roomScroll).
 */
function trackRoomScroll(stores: AppStores, node: HTMLElement): () => void {
  let previous = stores.nav.get().tab;
  return stores.nav.subscribe(() => {
    const next = stores.nav.get().tab;
    if (next === previous) return;
    noteRoomScroll(node.scrollTop);
    previous = next;
  });
}

export function AppShell({ children }: { children: ReactNode }) {
  const activeTab = useActiveTab();
  const { setActiveTab, openEditTask, openCreateTask, dismissToast, pushToast, setSearchOpen } = useAppActions();
  const stores = useAppStores();
  const settings = useSettings();
  const searchOpen = useSearchOpen();
  const focusRunning = useFocusSelector(selectRunning);
  // «بیشتر»: 'closing' keeps the sheet in the page for its short exit, inert and
  // hidden from assistive tech from the first frame (motion-engine.css).
  const [moreSheet, setMoreSheet] = useState<MoreSheet>('closed');
  const moreOpen = moreSheet === 'open';
  useEffect(() => {
    if (moreSheet !== 'closing') return undefined;
    // The exit is 160 ms; without animation events (reduced motion, tests) this ends it.
    const timer = window.setTimeout(() => setMoreSheet(endMoreExit), 320);
    return () => window.clearTimeout(timer);
  }, [moreSheet]);
  const [editingNav, setEditingNav] = useState(false);
  const [draftShortcuts, setDraftShortcuts] = useState<ShortcutTab[]>(() => normalizeShortcuts(settings.navShortcuts));
  const [savingNav, setSavingNav] = useState(false);
  const [chrome, setChrome] = useState<ScrollChrome>(INITIAL_CHROME);
  // The scroll offset the bar decided from lives in a ref: React renders only
  // when the bar actually tucks away or comes back (R32: the state used to be a
  // new object every 6 px, so the shell re-rendered on almost every scroll frame).
  const chromeState = useRef<ScrollChrome>(INITIAL_CHROME);
  const moreTriggerRef = useRef<HTMLButtonElement>(null);
  const moreDialogRef = useRef<HTMLDivElement>(null);
  const mainRef = useRef<HTMLElement | null>(null);
  const chromeRef = useRef<HTMLDivElement | null>(null);
  const wasMoreOpenRef = useRef(false);

  // One interactive accent for the product; the section records which room it
  // is, and CSS derives that room's decorative signature from it (hybrid palette).
  const effectiveMotion = useEffectiveMotion(settings).level;
  useEffect(() => {
    applySectionAppearance(
      {
        accent: settings.accentColor,
        backgroundId: settings.backgroundId,
        motionLevel: effectiveMotion,
      },
      activeTab
    );
  }, [activeTab, settings.accentColor, settings.backgroundId, effectiveMotion]);

  const handleNav = (tab: NavTab) => {
    // Choosing a room closes «بیشتر» at once: the room's arrival carries the
    // continuity, and nothing should stand between the tap and the room.
    setMoreSheet('closed');
    setEditingNav(false);
    if (tab === activeTab) {
      // Tapping the room you are in takes you back to its top (the platform convention).
      const node = mainRef.current;
      if (node && node.scrollTop > 0) {
        const smooth = typeof window.matchMedia === 'function' && !window.matchMedia('(prefers-reduced-motion: reduce)').matches;
        if (typeof node.scrollTo === 'function') node.scrollTo({ top: 0, behavior: smooth ? 'smooth' : 'auto' });
        else node.scrollTop = 0;
      }
      return;
    }
    // Revealing the bar is part of navigating, not of an effect that may land
    // after the user has already started reading.
    chromeState.current = INITIAL_CHROME;
    setChrome(INITIAL_CHROME);
    void triggerHaptic('light', settings.hapticsEnabled);
    setActiveTab(tab);
    // Scroll reset happens in the effect below — the document no longer scrolls.
  };

  // Android hardware back: close sheet → go home → leave app (never kill mid-flow).
  // Registered once. Before, it was re-registered on every room change, and a
  // cleanup that ran before the asynchronous registration finished left the old
  // listener behind — one press could then both go home and minimise the app.
  const moreOpenRef = useRef(moreOpen);
  useEffect(() => { moreOpenRef.current = moreOpen; }, [moreOpen]);
  useEffect(() => {
    let disposed = false;
    let remove: (() => void) | undefined;
    void setupAndroidBackButton(() => {
      if (moreOpenRef.current) {
        setMoreSheet(closeMoreSheet);
        setEditingNav(false);
        return true;
      }
      if (stores.nav.get().tab !== 'dashboard') {
        setActiveTab('dashboard');
        return true;
      }
      return false;
    }).then((cleanup) => {
      if (disposed) cleanup();
      else remove = cleanup;
    });
    return () => {
      disposed = true;
      remove?.();
    };
  }, [stores, setActiveTab]);

  // Sheets opened from a room render in the sheet host, in the active room's hue.
  useEffect(() => {
    sheetHost().dataset.sig = activeTab;
  }, [activeTab]);

  // Decorative loops stay still (R29, lib/ambientRest); with loops on they would
  // rest while nobody touches the phone, and a room change would count as activity.
  useEffect(() => installAmbient(), []);
  useEffect(() => installLiveMotion(), []);
  // A room change wakes the living visuals like any other interaction.
  useEffect(() => { noteInteraction(); }, [activeTab]);
  // Presses answer in the same frame, before the browser decides it is a tap (lib/pressFeedback).
  useEffect(() => installPressFeedback(), []);
  useEffect(() => { wakeAmbient(); }, [activeTab]);

  useEffect(() => {
    if (!moreOpen) return;
    const dialog = moreDialogRef.current;
    const focusable = () => dialog?.querySelectorAll<HTMLElement>(
      'a[href], button:not([disabled]), input:not([disabled]), select:not([disabled]), textarea:not([disabled]), [tabindex]:not([tabindex="-1"])'
    ) ?? [];
    requestAnimationFrame(() => focusable()[0]?.focus({ preventScroll: true }));
    const onKeyDown = (event: KeyboardEvent) => {
      if (event.key === 'Escape') {
        event.preventDefault();
        setMoreSheet(closeMoreSheet);
        setEditingNav(false);
        return;
      }
      if (event.key !== 'Tab') return;
      const items = [...focusable()];
      if (!items.length) { event.preventDefault(); return; }
      const first = items[0];
      const last = items[items.length - 1];
      if (event.shiftKey && (document.activeElement === first || !dialog?.contains(document.activeElement))) {
        event.preventDefault(); last.focus();
      } else if (!event.shiftKey && (document.activeElement === last || !dialog?.contains(document.activeElement))) {
        event.preventDefault(); first.focus();
      }
    };
    document.addEventListener('keydown', onKeyDown);
    return () => document.removeEventListener('keydown', onKeyDown);
  }, [moreOpen]);

  useEffect(() => {
    // Return focus to «بیشتر» without scrolling: the sheet closes in the same
    // commit that shows the chosen room, and a scrolling focus() there forced a
    // synchronous layout of the new room (1.6–2.3 s on the profiled build).
    if (!moreOpen && wasMoreOpenRef.current) moreTriggerRef.current?.focus({ preventScroll: true });
    wasMoreOpenRef.current = moreOpen;
  }, [moreOpen]);

  // Ctrl/⌘+K anywhere in the product opens the box. Escape is handled by the sheet.
  useEffect(() => {
    const onKey = (event: KeyboardEvent) => {
      if ((event.ctrlKey || event.metaKey) && event.key.toLowerCase() === 'k') {
        event.preventDefault();
        setSearchOpen(!searchOpen);
      }
    };
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  }, [searchOpen, setSearchOpen]);

  const shortcuts = normalizeShortcuts(settings.navShortcuts);
  const closeSearch = useCallback(() => setSearchOpen(false), [setSearchOpen]);

  // Settings search hands over here for «میان‌برهای نوار پایین» (R19): the sheet
  // is the one place to edit them, so open it straight into the editor.
  useRoomLink(DOCK_LINKS, () => {
    setDraftShortcuts(normalizeShortcuts(settings.navShortcuts));
    setEditingNav(true);
    setMoreSheet('open');
  });
  const primaryTabs = DESTINATIONS.filter((item) => item.id === 'dashboard');
  for (const id of shortcuts.slice(0, 2)) {
    const item = DESTINATIONS.find((destination) => destination.id === id);
    if (item) primaryTabs.push(item);
  }
  const assistant = DESTINATIONS.find((item) => item.id === 'assistant')!;
  primaryTabs.push(assistant);
  const isSecondaryActive = !primaryTabs.some((item) => item.id === activeTab);
  const primaryIndex = primaryTabs.findIndex((item) => item.id === activeTab);
  const navIndex = primaryIndex >= 0 ? primaryIndex : primaryTabs.length;
  const activeLabel = DESTINATIONS.find((item) => item.id === activeTab)?.label ?? '';

  // The shell scrolls its <main>, not the document. Rooms stay mounted (RoomHost),
  // so each room keeps its own scroll position: recorded while you scroll and at
  // the moment of a switch, restored by the room itself when it is revealed —
  // after the tap has painted, before the room's first frame (lib/roomScroll).
  const scrollRef = useRef<HTMLElement | null>(null);

  // The top bar tucks itself away while reading downward and returns on the way
  // back up. The decision is pure and returns the previous object whenever
  // nothing changed, so the common case costs no render — and no rAF is needed,
  // which means a throttled or suspended frame (background tab, cold WebView)
  // can never leave the bar stuck open.
  // The listener is bound through a ref callback, not an effect: the scroller
  // can be replaced when the shell re-renders, and an effect that captured the
  // old node would leave the new one unable to move the bar at all.
  const detachRef = useRef<(() => void) | null>(null);
  const bindScroller = useCallback((node: HTMLElement | null) => {
    detachRef.current?.();
    detachRef.current = null;
    scrollRef.current = node;
    mainRef.current = node;
    if (!node) return;

    const onScroll = () => {
      noteRoomScroll(node.scrollTop);
      const prevChrome = chromeState.current;
      const nextChrome = resolveScrollChrome(prevChrome, node.scrollTop);
      if (nextChrome !== prevChrome) {
        chromeState.current = nextChrome;
        if (nextChrome.hidden !== prevChrome.hidden) setChrome(nextChrome);
      }
      // Reading progress is a CSS variable on the bar: no React render per frame.
      const room = node.scrollHeight - node.clientHeight;
      const progress = room > 8 ? Math.min(1, Math.max(0, node.scrollTop / room)) : 0;
      chromeRef.current?.style.setProperty('--scroll-progress', progress.toFixed(3));
    };

    node.addEventListener('scroll', onScroll, { passive: true });
    // The scroll of the room being left is recorded at the moment of the switch.
    const untrack = trackRoomScroll(stores, node);
    detachRef.current = () => {
      node.removeEventListener('scroll', onScroll);
      untrack();
    };
  }, [stores]);

  return (
    <div className="kairos-ambient-bg h-full w-full">
      <QuietBackdrop section={activeTab} />
      <ShellToasts onDismiss={dismissToast} />
      <QuietWidgetSync onNavigate={setActiveTab} onOpenTask={openEditTask} onCreateTask={openCreateTask} />
      <SearchSheet open={searchOpen} onClose={closeSearch} />

      {/* Shell owns the viewport; only `.app-scroll` moves. */}
      <div className="app-shell app-safe-frame relative mx-auto w-full max-w-[480px]">
        <a href="#main-content" onClick={(event) => { event.preventDefault(); mainRef.current?.focus(); }} className="sr-only focus:not-sr-only focus:fixed focus:left-3 focus:top-3 focus:z-[120] focus:rounded-lg focus:bg-[var(--surface-1)] focus:px-4 focus:py-3 focus:text-[var(--text)]">پرش به محتوای اصلی</a>
        <main id="main-content" tabIndex={-1} ref={bindScroller} className="app-scroll">
        {/* The bar is sticky and hides by transform only. Toggling layout height
            (the 1.4.4 approach) shifted the content under the finger, which
            re-fired scroll events and made the bar bounce up and down. */}
        <div
          ref={chromeRef}
          data-chrome={chrome.hidden ? 'hidden' : 'visible'}
          className="sticky top-0 z-30 transition-transform duration-300 ease-out"
          style={{ transform: chrome.hidden ? 'translateY(-104%)' : 'translateY(0)' }}
          aria-hidden={chrome.hidden}
          inert={chrome.hidden}
        >
        <header
          data-sig={activeTab}
          className="shell-header app-safe-header flex min-h-0 items-center justify-between gap-2 border-b border-[var(--border)] px-4 pb-3"
          style={{
            backgroundColor: 'color-mix(in srgb, var(--bg) 84%, transparent)',
            backdropFilter: 'blur(14px) saturate(120%)',
            WebkitBackdropFilter: 'blur(14px) saturate(120%)',
          }}
        >
          <div className="flex min-w-0 items-center gap-2.5">
          <button
            type="button"
            onClick={() => handleNav('dashboard')}
            aria-label="خانه KAIROS"
            className="flex min-h-11 min-w-11 shrink-0 items-center justify-center gap-2 focus-visible:outline focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[var(--accent-fg)]"
          >
            <KairosMarkTile size={26} />
            <span className="shell-brand-word font-display text-[14px] font-semibold leading-none tracking-[0.12em] text-[var(--text)]">
              KAIROS
            </span>
          </button>
          {/* Room chip: the label is drawn by CSS (attr) so it adds no duplicate text to the page. */}
          <span key={activeTab} className="shell-section-chip" data-label={activeLabel} aria-hidden="true">
            <span className="shell-section-chip__dot" />
          </span>
          </div>

          <div className="flex items-center gap-2">
          <button
            type="button"
            onClick={() => setSearchOpen(true)}
            aria-label="جست‌وجوی سراسری"
            title="جست‌وجو (Ctrl+K)"
            className="grid h-11 w-11 place-items-center rounded-full border border-[var(--border)] text-[var(--text-2)] transition-colors hover:border-[var(--border-strong)] hover:text-[var(--text)]"
          >
            <Search className="h-3.5 w-3.5" />
          </button>

          {focusRunning && activeTab !== 'focus' && (
            <button
              type="button"
              onClick={() => handleNav('focus')}
              aria-label="بازگشت به تایمر تمرکز"
              className="flex min-h-11 items-center gap-2 rounded-[var(--r-pill)] border border-[var(--border-strong)] bg-[var(--surface-2)] px-2.5 py-1"
            >
              <span className="focus-live-dot h-1.5 w-1.5 rounded-full bg-[var(--accent-fg)]" />
              <LiveFocusTime />
            </button>
          )}
          </div>
          <span className="shell-scroll-progress" aria-hidden="true" />
        </header>
        </div>

        {focusRunning && activeTab !== 'focus' && (
          <div
            className={`pointer-events-none fixed inset-x-0 top-0 z-40 mx-auto flex w-full max-w-[480px] justify-end px-4 transition-opacity duration-200 ${
              chrome.hidden ? 'opacity-100' : 'opacity-0'
            }`}
            style={{ paddingTop: 'calc(var(--safe-top) + 0.5rem)' }}
          >
            <button
              type="button"
              onClick={() => handleNav('focus')}
              aria-label="بازگشت به تایمر تمرکز"
              tabIndex={chrome.hidden ? 0 : -1}
              className={`pointer-events-auto flex items-center gap-2 rounded-[var(--r-pill)] border border-[var(--border-strong)] px-2.5 py-1 ${
                chrome.hidden ? '' : 'invisible'
              }`}
              style={{ backgroundColor: 'color-mix(in srgb, var(--surface-2) 92%, transparent)' }}
            >
              <span className="focus-live-dot h-1.5 w-1.5 rounded-full bg-[var(--accent-fg)]" />
              <LiveFocusTime />
            </button>
          </div>
        )}

        {settings.hasSampleData && settings.sampleVisible !== false && (
          <div role="status" className="mx-4 mt-3 rounded-xl border border-[var(--accent-fg)]/25 bg-[var(--surface-1)] px-3 py-2 text-xs leading-6 text-[var(--text-2)]">
            داده‌های نمونه فعال‌اند؛ آمار و تحلیل‌ها می‌توانند ترکیبی از اطلاعات واقعی و ساختگی باشند.
          </div>
        )}
        <div className="app-safe-content px-4 pt-4">
          {children}
        </div>
        </main>

        <nav
          aria-label="ناوبری اصلی"
          className="app-safe-tabbar app-safe-x pointer-events-none fixed inset-x-0 bottom-0 z-40 mx-auto w-full max-w-[480px] px-2"
        >
          <div className="kairos-nav-dock pointer-events-auto grid grid-cols-5 items-stretch" data-sig={activeTab} style={{ '--nav-index': navIndex } as CSSProperties}>
            <span className="kairos-nav-glider" aria-hidden="true" />
            {primaryTabs.map((item) => {
              const Icon = item.icon;
              const isActive = activeTab === item.id;
              return (
                <button
                  key={item.id}
                  type="button"
                  onClick={() => handleNav(item.id)}
                  aria-current={isActive ? 'page' : undefined}
                  aria-label={item.label}
                  className="kairos-nav-item"
                  data-active={isActive}
                >
                  <span aria-hidden="true" className="kairos-nav-icon">
                    <Icon size={22} weight={isActive ? 'duotone' : 'regular'} />
                  </span>
                  <span className="kairos-nav-label">{item.label}</span>
                </button>
              );
            })}

            <button
              ref={moreTriggerRef}
              type="button"
              onClick={() => {
                void triggerHaptic('light', settings.hapticsEnabled);
                setMoreSheet('open');
              }}
              aria-expanded={moreOpen}
              aria-current={isSecondaryActive ? 'page' : undefined}
              aria-label="بیشتر"
              className="kairos-nav-item"
              data-active={isSecondaryActive || moreOpen}
            >
              <span aria-hidden="true" className="kairos-nav-icon">
                <MoreHorizontal size={22} weight={isSecondaryActive || moreOpen ? 'duotone' : 'regular'} />
              </span>
              <span className="kairos-nav-label">بیشتر</span>
            </button>
          </div>
        </nav>

        {moreSheet !== 'closed' && (
          <div
            className={`shell-more fixed inset-0 z-50 flex items-end justify-center${moreOpen ? '' : ' is-closing'}`}
            onAnimationEnd={(event) => {
              if (!moreOpen && event.target === event.currentTarget.lastElementChild) setMoreSheet(endMoreExit);
            }}
            {...(moreOpen ? {} : { inert: true, 'aria-hidden': true })}
          >
            <button
              type="button"
              aria-label="بستن فهرست"
              onClick={() => { setMoreSheet(closeMoreSheet); setEditingNav(false); }}
              className="shell-more__scrim absolute inset-0 bg-black/60"
            />
            <div
              ref={moreOpen ? moreDialogRef : undefined}
              role="dialog"
              aria-modal="true"
              aria-label="بخش‌های دیگر"
              className="shell-more__panel app-safe-bottom-sheet relative w-full max-w-[480px] px-3"
            >
              <div className="luxury-glass-sheet max-h-[80dvh] overflow-y-auto p-2">
                <div className="flex items-center justify-between gap-2 px-3 py-3">
                  <div><p className="text-sm font-bold text-[var(--text)]">همهٔ بخش‌ها</p><p className="mt-1 text-xs text-[var(--text-3)]">میان‌برهای نوار پایین را خودت انتخاب کن</p></div>
                  <button type="button" aria-expanded={editingNav} aria-controls="shell-shortcut-editor" onClick={() => { setDraftShortcuts(normalizeShortcuts(settings.navShortcuts)); setEditingNav((value) => !value); }} className="flex min-h-11 items-center gap-1 rounded-xl border border-[var(--border)] px-3 py-2 text-xs text-[var(--accent-fg)]"><Sliders size={15} aria-hidden="true" /> شخصی‌سازی</button>
                </div>
                {editingNav && (
                  <div id="shell-shortcut-editor" className="space-y-2 rounded-xl border border-[var(--border)] bg-[var(--surface-1)] p-3">
                    <p className="text-xs leading-5 text-[var(--text-2)]">خانه، دستیار و فهرست ثابت‌اند؛ دو میان‌بر نمایان را انتخاب کن. میان‌برهای قبلی حفظ شده‌اند و همهٔ بخش‌ها در فهرست در دسترس‌اند. انتخاب تکراری جای دو مورد را عوض می‌کند.</p>
                    {draftShortcuts.slice(0, 2).map((id, index) => (
                      <label key={index} className="flex items-center justify-between gap-3 text-xs text-[var(--text-2)]">
                        <span>میان‌بر {index + 1}</span>
                        <select aria-label={`میان‌بر ${index + 1}`} value={id} onChange={(event) => setDraftShortcuts((current) => changeShortcut(current, index, event.target.value as ShortcutTab))} className="luxury-input min-h-11 max-w-[65%] py-1 text-xs">
                          {SHORTCUTS.map((tab) => <option key={tab} value={tab}>{DESTINATIONS.find((item) => item.id === tab)?.label}</option>)}
                        </select>
                      </label>
                    ))}
                    <div className="flex gap-2">
                      <button type="button" disabled={savingNav} onClick={async () => { setSavingNav(true); try { await updateSettings({ navShortcuts: draftShortcuts }); setEditingNav(false); pushToast({ title: 'میان‌برها ذخیره شدند', tone: 'success' }); } catch { pushToast({ title: 'ذخیره انجام نشد', tone: 'warning' }); } finally { setSavingNav(false); } }} className="btn-royal min-h-11 rounded-xl px-3 py-2 text-xs disabled:opacity-50">ذخیرهٔ میان‌برها</button>
                      <button type="button" onClick={() => setEditingNav(false)} className="btn-ghost-luxury min-h-11 rounded-xl px-3 py-2 text-xs">انصراف</button>
                    </div>
                  </div>
                )}
                <div className="shell-sheet__grid">
                  {DESTINATIONS.map((item, index) => {
                    const Icon = item.icon;
                    const isActive = activeTab === item.id;
                    return (
                      <button
                        key={item.id}
                        type="button"
                        onClick={() => handleNav(item.id)}
                        aria-label={`بخش ${item.label}`}
                        aria-current={isActive ? 'page' : undefined}
                        data-active={isActive}
                        className="shell-sheet-tile"
                        style={{ '--tile-h': SIGNATURE_HUES[item.id], '--tile-i': index } as CSSProperties}
                      >
                        <span className="shell-sheet-tile__icon" aria-hidden="true">
                          <Icon size={19} weight={isActive ? 'fill' : 'duotone'} />
                        </span>
                        <span className="shell-sheet-tile__copy">
                          <span className="shell-sheet-tile__label">{item.label}</span>
                          <span className="shell-sheet-tile__hint">{item.hint}</span>
                        </span>
                      </button>
                    );
                  })}
                </div>
                <div className="mt-1 border-t border-[var(--border)] px-3 pt-2.5 pb-1 text-center">
                  <span className="num-geo text-[10px] text-[var(--text-3)]">
                    KAIROS {APP_VERSION} · b{BUILD_NUMBER}
                  </span>
                </div>
              </div>
            </div>
          </div>
        )}
      </div>
    </div>
  );
}
