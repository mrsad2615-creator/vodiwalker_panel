import { useEffect, useRef, type PointerEvent as ReactPointerEvent, type ReactNode } from 'react';
import { createPortal } from 'react-dom';
import { animate, AnimatePresence, m, useMotionValue, useReducedMotion } from 'framer-motion';
import { sheetHost } from '@/lib/sheetHost';
import { DURATION, SPRING } from '@/lib/motionTokens';
import { X } from '@/components/ui/icons';

interface ModalSheetProps {
  open: boolean;
  onClose: () => void;
  title: string;
  subtitle?: string;
  children: ReactNode;
  footer?: ReactNode;
}

// Only the topmost sheet owns Escape and keyboard focus, including when a
// confirmation sheet is opened from an editor. Entries are removed on cleanup.
const openSheets: symbol[] = [];

/**
 * Sheet motion (R25 motion system): the panel arrives on the sheet spring
 * (near critically damped, no visible bounce), leaves faster than it came
 * (accelerating, 180 ms) and follows the finger: dragging the grab area down
 * moves the sheet 1:1; releasing past DISMISS_PX, or flicking faster than
 * DISMISS_VELOCITY, closes it from where it is; anything less springs back.
 * Nothing waits for the motion: the sheet is operable while it arrives, and a
 * close always starts from the current position.
 */
export const DISMISS_PX = 120;
export const DISMISS_VELOCITY = 0.5; // px per ms
const ARRIVE = { type: 'spring', stiffness: SPRING.sheet.stiffness, damping: SPRING.sheet.damping, mass: SPRING.sheet.mass } as const;
const LEAVE = { duration: 0.18, ease: [0.3, 0, 0.8, 0.15] as [number, number, number, number] };
const SNAP_BACK = { type: 'spring', stiffness: SPRING.snappy.stiffness, damping: SPRING.snappy.damping } as const;
const GRAB_IGNORE = 'button, a, input, select, textarea, [role="button"]';
const FOCUSABLE = 'button:not([disabled]), input:not([disabled]):not([type="hidden"]), select:not([disabled]), textarea:not([disabled]), a[href], [tabindex]:not([tabindex="-1"])';

export function ModalSheet({ open, onClose, title, subtitle, children, footer }: ModalSheetProps) {
  const dialogRef = useRef<HTMLDivElement>(null);
  const closeRef = useRef(onClose);
  const sheetId = useRef(Symbol('sheet'));
  const reduceMotion = useReducedMotion();
  const y = useMotionValue(0);
  const drag = useRef<{ id: number; startY: number; lastY: number; lastT: number; velocity: number } | null>(null);
  closeRef.current = onClose;

  const onGrabStart = (event: ReactPointerEvent<HTMLDivElement>) => {
    if (event.pointerType === 'mouse' && event.button !== 0) return;
    if (event.target instanceof Element && event.target.closest(GRAB_IGNORE)) return;
    drag.current = { id: event.pointerId, startY: event.clientY, lastY: event.clientY, lastT: event.timeStamp, velocity: 0 };
    event.currentTarget.setPointerCapture?.(event.pointerId);
  };
  const onGrabMove = (event: ReactPointerEvent<HTMLDivElement>) => {
    const state = drag.current;
    if (!state || state.id !== event.pointerId) return;
    const elapsed = Math.max(1, event.timeStamp - state.lastT);
    state.velocity = (event.clientY - state.lastY) / elapsed;
    state.lastY = event.clientY;
    state.lastT = event.timeStamp;
    y.set(Math.max(0, event.clientY - state.startY));
  };
  const onGrabEnd = (event: ReactPointerEvent<HTMLDivElement>) => {
    const state = drag.current;
    if (!state || state.id !== event.pointerId) return;
    drag.current = null;
    const distance = Math.max(0, event.clientY - state.startY);
    if (event.type !== 'pointercancel' && (distance > DISMISS_PX || (state.velocity > DISMISS_VELOCITY && distance > 24))) {
      closeRef.current();
      return;
    }
    if (reduceMotion) y.set(0);
    else animate(y, 0, SNAP_BACK);
  };

  useEffect(() => {
    if (!open) return;
    // A sheet dragged away under reduced motion left its offset behind.
    if (reduceMotion) y.set(0);
    const id = sheetId.current;
    const dialog = dialogRef.current;
    if (!dialog) return;
    const previous = document.activeElement instanceof HTMLElement ? document.activeElement : null;
    openSheets.push(id);
    // Focus the close button, not a text field: opening an editor should not
    // unexpectedly summon the phone keyboard.
    (dialog.querySelector<HTMLElement>('[data-sheet-close]') ?? dialog).focus();

    const onKey = (event: KeyboardEvent) => {
      if (openSheets[openSheets.length - 1] !== id) return;
      if (event.key === 'Escape') {
        event.preventDefault();
        event.stopPropagation();
        closeRef.current();
      } else if (event.key === 'Tab') {
        const controls = Array.from(dialog.querySelectorAll<HTMLElement>(FOCUSABLE))
          .filter((element) => !element.hidden && !element.closest('[hidden], [inert], [aria-hidden="true"]'));
        if (controls.length === 0) {
          event.preventDefault();
          dialog.focus();
          return;
        }
        const index = controls.indexOf(document.activeElement as HTMLElement);
        if (event.shiftKey && index <= 0) {
          event.preventDefault();
          controls[controls.length - 1].focus();
        } else if (!event.shiftKey && (index === -1 || index === controls.length - 1)) {
          event.preventDefault();
          controls[0].focus();
        }
      }
    };
    window.addEventListener('keydown', onKey);
    return () => {
      window.removeEventListener('keydown', onKey);
      const wasTop = openSheets[openSheets.length - 1] === id;
      const index = openSheets.lastIndexOf(id);
      if (index >= 0) openSheets.splice(index, 1);
      if (wasTop && previous?.isConnected) previous.focus();
    };
  }, [open, reduceMotion, y]);

  const leaveY = typeof window !== 'undefined' ? Math.round(window.innerHeight * 0.5) : 400;

  return createPortal((
    <AnimatePresence>
      {open && (
        <div
          ref={dialogRef}
          tabIndex={-1}
          className="fixed inset-0 z-[110] flex items-end justify-center sm:items-center"
          role="dialog"
          aria-modal="true"
          aria-label={title}
          data-motion-dialog
        >
          <m.div
            initial={{ opacity: 0 }}
            animate={{ opacity: 1 }}
            exit={{ opacity: 0 }}
            transition={{ duration: reduceMotion ? 0 : DURATION.quick / 1000 }}
            onClick={onClose}
            // No backdrop blur (R25): under an 88% scrim it was barely visible, yet
            // the GPU re-blurred the whole screen on every frame of the fade.
            className="fixed inset-0 bg-[color-mix(in_srgb,var(--bg)_88%,transparent)]"
            data-motion-backdrop
          />

          <m.div
            style={{ y }}
            initial={reduceMotion ? false : { y: 56, opacity: 0 }}
            animate={reduceMotion ? { opacity: 1 } : { y: 0, opacity: 1, transition: { y: ARRIVE, opacity: { duration: DURATION.quick / 1000 } } }}
            exit={reduceMotion ? { opacity: 0, transition: { duration: 0 } } : { y: leaveY, opacity: 0, transition: LEAVE }}
            className="luxury-glass-sheet app-safe-bottom-sheet relative z-10 flex h-[88dvh] min-h-0 max-h-[88dvh] w-full max-w-[480px] flex-col rounded-t-[26px] sm:rounded-[26px] sm:border sm:border-[var(--accent-fg)]/18"
            data-sheet-panel
          >
            {/* The grab area: the handle and the title row follow a finger dragging down. */}
            <div
              className="sheet-grab"
              data-sheet-grab
              onPointerDown={onGrabStart}
              onPointerMove={onGrabMove}
              onPointerUp={onGrabEnd}
              onPointerCancel={onGrabEnd}
            >
            <div className="flex justify-center pt-2.5 pb-1 sm:hidden" aria-hidden="true">
              <div className="h-1 w-10 rounded-full bg-[var(--accent-fg)]/22" />
            </div>
            <div className="flex items-start justify-between gap-3 border-b border-[var(--accent-fg)]/10 px-5 py-3.5">
              <div>
                <h2 className="text-[1.02rem] font-bold text-[var(--text)]">{title}</h2>
                {subtitle && <p className="mt-0.5 text-xs text-[var(--text-2)]">{subtitle}</p>}
              </div>
              <button
                type="button"
                data-sheet-close
                onClick={onClose}
                aria-label="بستن"
                className="flex h-11 w-11 shrink-0 items-center justify-center rounded-xl bg-[var(--surface-3)]/60 text-[var(--text-2)] transition hover:bg-[var(--surface-3)] hover:text-[var(--text)] focus-visible:outline-2 focus-visible:outline-[var(--accent-fg)]"
              >
                <X className="h-4 w-4" />
              </button>
            </div>
            </div>
            <div className="min-h-0 flex-1 overflow-y-auto overscroll-contain px-5 py-4">{children}</div>
            {footer && <div className="z-20 shrink-0 border-t border-[var(--border-strong)] bg-[var(--surface-1)] px-5 py-3.5 shadow-[0_-8px_24px_-20px_rgba(0,0,0,.8)]">{footer}</div>}
          </m.div>
        </div>
      )}
    </AnimatePresence>
  ), sheetHost());
}
