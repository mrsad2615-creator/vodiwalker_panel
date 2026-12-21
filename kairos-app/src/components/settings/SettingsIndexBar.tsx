import { useEffect, useRef, useState } from 'react';
import type { PhosphorIcon } from '@/components/ui/icons';
import type { SettingsSectionInfo } from '@/features/settings/settingsIndex';
import { findScroller, prefersCalmScroll, readShellChrome } from '@/features/settings/settingsScroll';

interface SettingsIndexBarProps {
  sections: readonly SettingsSectionInfo[];
  icons: Record<string, PhosphorIcon>;
  onJump: (id: string) => void;
}

/**
 * The room's table of contents, pinned under the app bar.
 *
 * - Scrollspy: the chip of the section being read is marked `aria-current`.
 *   It is computed from geometry on the next animation frame after a scroll
 *   (one read per frame, no observers per section, no re-render unless the
 *   section changes).
 * - The bar sits right under the app bar while that bar is shown and moves to
 *   the very top when it tucks away, in step with it (CSS `top` transition;
 *   none when motion is reduced).
 * - It publishes its own height and the app-bar offset as CSS variables on the
 *   page, so focused controls get a matching `scroll-margin-top` and are never
 *   hidden under the pinned bars (WCAG 2.4.11).
 */
export function SettingsIndexBar({ sections, icons, onJump }: SettingsIndexBarProps) {
  const barRef = useRef<HTMLDivElement>(null);
  const rowRef = useRef<HTMLDivElement>(null);
  const [active, setActive] = useState(sections[0]?.id ?? '');

  // Follow the app bar: offset while it is shown, zero when tucked away.
  useEffect(() => {
    const bar = barRef.current;
    const page = bar?.parentElement;
    const scroller = findScroller(bar ?? null);
    const chrome = scroller?.querySelector<HTMLElement>(':scope > [data-chrome]');
    if (!bar || !page) return undefined;
    const publish = () => {
      const { height, visible } = readShellChrome(scroller);
      page.style.setProperty('--kz-chrome', `${visible ? Math.round(height) : 0}px`);
      page.style.setProperty('--kz-index-h', `${Math.round(bar.getBoundingClientRect().height)}px`);
    };
    publish();
    const mutation = chrome && typeof MutationObserver !== 'undefined' ? new MutationObserver(publish) : null;
    if (chrome) mutation?.observe(chrome, { attributes: true, attributeFilter: ['data-chrome'] });
    const resize = typeof ResizeObserver !== 'undefined' ? new ResizeObserver(publish) : null;
    resize?.observe(bar);
    if (chrome) resize?.observe(chrome);
    return () => {
      mutation?.disconnect();
      resize?.disconnect();
    };
  }, []);

  // Scrollspy.
  useEffect(() => {
    const bar = barRef.current;
    const scroller = findScroller(bar ?? null);
    if (!bar || !scroller) return undefined;
    let frame = 0;
    const compute = () => {
      frame = 0;
      // The section being read is the last one whose top has passed a line a
      // quarter of the way down the visible area under the bar.
      const barBottom = bar.getBoundingClientRect().bottom;
      const scrollerBottom = scroller.getBoundingClientRect().bottom;
      const line = barBottom + Math.max(16, (scrollerBottom - barBottom) * 0.25);
      let current = sections[0]?.id ?? '';
      for (const section of sections) {
        const node = document.getElementById(section.id);
        if (node && node.getBoundingClientRect().top <= line) current = section.id;
      }
      // Short closing sections can never reach the line: the end of the page is the last one.
      if (scroller.scrollTop + scroller.clientHeight >= scroller.scrollHeight - 2 && scroller.scrollTop > 0) {
        current = sections[sections.length - 1]?.id ?? current;
      }
      setActive((previous) => (previous === current ? previous : current));
    };
    const onScroll = () => {
      if (!frame) frame = window.requestAnimationFrame(compute);
    };
    scroller.addEventListener('scroll', onScroll, { passive: true });
    compute();
    return () => {
      scroller.removeEventListener('scroll', onScroll);
      if (frame) window.cancelAnimationFrame(frame);
    };
  }, [sections]);

  // Keep the current chip in view inside the horizontally scrolling row.
  useEffect(() => {
    const row = rowRef.current;
    const chip = row?.querySelector<HTMLElement>(`[data-section="${active}"]`);
    if (!row || !chip || typeof row.scrollBy !== 'function') return;
    const rowRect = row.getBoundingClientRect();
    const chipRect = chip.getBoundingClientRect();
    if (chipRect.left >= rowRect.left + 8 && chipRect.right <= rowRect.right - 8) return;
    const delta = chipRect.left + chipRect.width / 2 - (rowRect.left + rowRect.width / 2);
    row.scrollBy({ left: delta, behavior: prefersCalmScroll() ? 'auto' : 'smooth' });
  }, [active]);

  return (
    <div ref={barRef} className="kz-index">
      <nav aria-label="بخش‌های تنظیمات">
        <div ref={rowRef} className="kz-index__row">
          {sections.map((section) => {
            const Icon = icons[section.id];
            const current = section.id === active;
            return (
              <button
                key={section.id}
                type="button"
                className="kz-index__chip"
                data-section={section.id}
                aria-current={current ? 'true' : undefined}
                onClick={() => { setActive(section.id); onJump(section.id); }}
              >
                {Icon && <Icon size={15} weight={current ? 'fill' : 'duotone'} aria-hidden="true" />}
                {section.label}
              </button>
            );
          })}
        </div>
      </nav>
    </div>
  );
}
