/* ==========================================================================================
   DYNOVA · capsule — the status chip
   Pure. No DOM, no timers.

   The capsule is one surface of two. Android's official guidance for live updates defines a
   second, and the numbers in it are the whole design:

     · the chip is at most **96 dp** wide
     · it always carries an icon
     · it carries text only when the *entire* text fits
     · under 7 characters the whole text is shown
     · if less than half fits, the icon is shown alone
     · if more than half fits, as much as possible is shown

   That last pair is a real rule with a real number behind it, and it is why this is a module
   and not a `slice(0, 5)`. A chip that shows "5mi" when it meant "5min" is worse than a chip
   that shows an icon: the first one lies confidently.

   The chip is also where the capsule's two hardest constraints disappear, which is what makes
   it worth building rather than shrinking the capsule. There is no camera to work around, no
   two-wing split, and one lane instead of two. Its own constraint is the opposite one: it has
   almost no room at all, so everything is a decision about what to drop.
   ========================================================================================== */

import { INK } from './tokens.js';

/**
 * The chip owns its own type size.
 *
 * It is not `TYPE.CHIP` on the shared scale, and that is deliberate: the capsule's type ramp
 * was measured against the capsule, and adding a rung to it for a surface that lives in the
 * status bar would be editing the generation to fit an addition. The chip has its own budget
 * (96 − 2×8 padding − 16 icon − 4 gap = 60 dp), so it gets its own number.
 */
const CHIP_TYPE = 12;

/** Android's published chip geometry. Not a preference. */
export const CHIP = Object.freeze({
  MAX_W: 96,
  H: 28,
  PAD_X: 8,
  GAP: 4,
  ICON: 16,
  // the text budget is what is left after the icon, its gap and both paddings
  get TEXT_W() { return this.MAX_W - this.PAD_X * 2 - this.ICON - this.GAP; },
  R: 14,
});

/**
 * How wide a string actually is, in the chip's type.
 *
 * The capsule measures in tabular figures because its reading is a number. A chip's text is a
 * word far more often than a number ("cooking", "arriving", "2min"), so this is the mix: the
 * tabular advance for digits, a slightly narrower one for letters. Both are estimates of the
 * same font the layout uses, and both are deliberately *generous* — the rule is "show the
 * whole text or do not show it", so underestimating the width is the one error that breaks it.
 */
export function chipTextWidth(text, size = CHIP_TYPE) {
  const s = String(text ?? '');
  let w = 0;
  for (const ch of s) {
    if (/[0-9]/.test(ch)) w += size * 0.62;            // tabular
    else if (/[.:×x·\-–—/]/.test(ch)) w += size * 0.34;
    else if (/[a-z]/.test(ch)) w += size * 0.54;
    else if (/[A-Z]/.test(ch)) w += size * 0.64;
    else w += size * 0.30;                              // space
  }
  return w;
}

/**
 * Android's text rule, exactly.
 *
 * @returns {{ text: string, mode: 'full'|'partial'|'icon'|'none', why: string }}
 *   `full`    the whole string fits
 *   `partial` more than half of it fits, so as much as possible is shown
 *   `icon`    less than half fits — showing a fragment would be a lie, so the icon stands alone
 */
export function chipText(text, budget = CHIP.TEXT_W, size = CHIP_TYPE) {
  const s = String(text ?? '').trim();
  if (!s) return { text: '', mode: 'none', why: 'nothing to say' };

  const total = chipTextWidth(s, size);
  if (total <= budget) return { text: s, mode: 'full', why: `${total.toFixed(1)} ≤ ${budget} dp` };

  // the longest prefix whose width fits
  let cut = '';
  for (const ch of s) {
    const next = cut + ch;
    if (chipTextWidth(next, size) > budget) break;
    cut = next;
  }

  // Android's rule is "show as much text as possible", which taken literally cuts a word in
  // half — and "AirPods P" is worse than "AirPods", because a fragment reads as a typo. So the
  // cut is first pulled back to a word boundary, and only if that leaves less than half does
  // the literal character cut get used.
  const atWord = cut.includes(' ') ? cut.slice(0, cut.lastIndexOf(' ')).trimEnd() : '';
  if (atWord && chipTextWidth(atWord, size) / total > 0.5) {
    return {
      text: atWord,
      mode: 'partial',
      why: `${(chipTextWidth(atWord, size) / total * 100).toFixed(0)} % fits, cut at a word`,
    };
  }

  // "more than half of the text" — measured in width, because that is what a person sees
  const shown = chipTextWidth(cut, size);
  if (cut && shown / total > 0.5) {
    return {
      text: cut.trimEnd(),
      mode: 'partial',
      why: `${(shown / total * 100).toFixed(0)} % fits, so as much as possible`,
    };
  }
  return {
    text: '',
    mode: 'icon',
    why: cut ? `only ${(shown / total * 100).toFixed(0)} % fits — the icon stands alone` : 'nothing fits',
  };
}

/**
 * What a chip should say, per activity. This is a *product* decision expressed as data: the
 * chip is 96 dp, so each activity names the one fact worth those 96 dp.
 *
 * Note that a chip is not a smaller capsule. The capsule shows the reading; the chip shows the
 * *state*. A timer's chip is a countdown, a delivery's is a verb, a call's is a name.
 */
export function chipContent(activity, now = Date.now(), budget = CHIP.TEXT_W) {
  if (!activity) return { kind: 'IDLE', icon: 'calm', text: '', mode: 'none', why: 'nothing live' };

  const say = (kind, icon, raw) => {
    const t = chipText(raw, budget);
    t.kind = kind;
    t.icon = icon;
    return t;
  };

  switch (activity.type) {
    case 'Timer': {
      const total = Number(activity.totalDurationMs) || 0;
      const target = Number(activity.targetElapsedMs) || total;
      const started = Number(activity.startElapsedMs) || 0;
      const accum = Number(activity.accumulatedMs) || 0;
      let left;
      const atAnchor = Number(activity.remainingAtAnchorMs);
      if (Number.isFinite(atAnchor) && activity.startElapsedMs == null) {
        const drift = activity.isRunning ? Math.max(0, now - (Number(activity.anchorMs) || now)) : 0;
        left = Math.max(0, atAnchor - drift);
      } else {
        const elapsed = activity.isRunning ? Math.max(0, now - started + accum) : accum;
        left = Math.max(0, target - elapsed);
      }
      if (activity.isFinished || left <= 0) return say('DONE', 'check', 'Done');
      const m = Math.floor(left / 60_000);
      const s = Math.round((left % 60_000) / 1000);
      // the chip's own grammar: minutes when there are minutes, seconds when there are not
      return say('TIMER', 'timer', m >= 1 ? `${m}min` : `${s}s`);
    }

    case 'Stopwatch': {
      const elapsed = Math.max(0, now - (Number(activity.startElapsedMs) || now));
      const m = Math.floor(elapsed / 60_000);
      return say('STOPWATCH', 'timer', m >= 1 ? `${m}min` : `${Math.floor(elapsed / 1000)}s`);
    }

    case 'Call':
      if (activity.callStatus === 'INCOMING') return say('INCOMING', 'phone', 'Call');
      return say('ACTIVE', 'phone', activity.callerLabel || activity.appName || 'Call');

    case 'Music':
      return say(activity.isPlaying ? 'PLAYING' : 'PAUSED', 'music', activity.isPlaying ? 'Playing' : 'Paused');

    case 'Battery': {
      const p = Math.round(Number(activity.percentage) || 0);
      if (activity.isCharging) return say('CHARGING', 'bolt', `${p}%`);
      return say('BATTERY', 'battery', `${p}%`);
    }

    case 'Notification':
      // an OTP is the one notification whose *content* is the chip; anything else is a verb
      if (activity.otpCode) return say('OTP', 'message', String(activity.otpCode));
      return say('NOTIFICATION', 'bell', activity.appName || 'New');

    case 'Connectivity':
      return say('CONNECTIVITY', 'link', activity.deviceName || 'Linked');

    default:
      return say('OTHER', 'island', activity.label || activity.title || activity.type || '');
  }
}

/**
 * The chip's own drawing.
 *
 * A chip is a capsule in one dimension only: it is a 28 dp pill with the icon at the leading
 * edge and, if there is room, text after it. It is drawn with the same panel material as the
 * capsule so the two surfaces read as one family, but at a third of the weight — a chip sits
 * in the status bar beside the clock, where anything louder than the clock is noise.
 */
export function chipSvg(a = {}) {
  const now = a.now ?? Date.now();
  const content = a.content || chipContent(a.activity, now, a.budget);
  const W = CHIP.MAX_W;
  const H = CHIP.H;
  const y = H / 2;
  const iconX = CHIP.PAD_X + CHIP.ICON / 2;
  const textX = CHIP.PAD_X + CHIP.ICON + CHIP.GAP;
  // the chip may use colour on a glyph where the capsule may not use it on a numeral: a 12 px
  // icon is not a reading, and the WCAG-3 candidate threshold for non-text is Lc 30, which
  // INK.CRITICAL clears at 45.9. So the one place red is still allowed to be urgent is here.
  const pct = Number(a.activity?.percentage);
  const low = a.activity?.type === 'Battery' && !a.activity.isCharging && Number.isFinite(pct) && pct <= 10;
  const tone = (content.kind === 'INCOMING' || content.kind === 'DONE' || low) ? 'URGENT' : 'CALM';

  const parts = [];

  // The chip is a third of the capsule's height but it is the same material. A flat black pill
  // in the status bar beside the clock reads as a hole; the panel ramp and the bright top edge
  // are what make it read as a surface that the light is falling on.
  const id = `chip${Math.round(a.seed ?? 0)}`;
  parts.push(`<defs>`
    + `<linearGradient id="${id}panel" x1="0" y1="0" x2="0" y2="1">`
    + `<stop offset="0" stop-color="#1b1d22"/><stop offset="0.52" stop-color="#101216"/>`
    + `<stop offset="1" stop-color="#08090b"/></linearGradient>`
    + `<linearGradient id="${id}rim" x1="0" y1="0" x2="0" y2="1">`
    + `<stop offset="0" stop-color="rgba(255,255,255,0.30)"/>`
    + `<stop offset="0.45" stop-color="rgba(255,255,255,0.10)"/>`
    + `<stop offset="1" stop-color="rgba(255,255,255,0.05)"/></linearGradient>`
    + `</defs>`);
  parts.push(`<rect x="0.5" y="0.5" width="${W - 1}" height="${H - 1}" rx="${CHIP.R - 0.5}"`
    + ` fill="url(#${id}panel)"/>`);
  parts.push(`<rect x="0.75" y="0.75" width="${W - 1.5}" height="${H - 1.5}" rx="${CHIP.R - 0.75}"`
    + ` fill="none" stroke="url(#${id}rim)" stroke-width="1.5"/>`);
  parts.push(chipIcon(content.icon, iconX, y, tone));
  if (content.text) {
    // On a 28 dp pill the descender of a g or a p has 3 dp of room below the baseline, so the
    // baseline is *computed* rather than delegated to `dominant-baseline` — which resvg and
    // older Android WebViews both ignore, and which put the tail of "Playing" through the
    // bottom rim. cap-height centring: half the cap height above the middle.
    const capH = CHIP_TYPE * 0.72;
    const baseline = y + capH / 2;
    parts.push(`<text x="${textX.toFixed(2)}" y="${baseline.toFixed(2)}" fill="${INK.SECONDARY}"`
      + ` font-family="'Sora', -apple-system, 'Segoe UI', Roboto, sans-serif"`
      + ` font-size="${CHIP_TYPE}" font-weight="600" lengthAdjust="spacingAndGlyphs">`
      + escapeXml(content.text) + '</text>');
  }
  // xmlns is not optional. Drop it and the string renders fine when a browser injects it into the
  // live document, but it is not a document: it cannot be serialised to a file, rasterised, or
  // handed to any tool that parses rather than sniffs. Every capsule carries it; the chip is a
  // surface in the same family and had no business being the one that did not.
  return `<svg xmlns="http://www.w3.org/2000/svg" class="dyn-chip" width="${W}" height="${H}" viewBox="0 0 ${W} ${H}"`
    + ` data-chip-mode="${content.mode}" aria-label="${escapeXml(content.text || content.kind)}">`
    + parts.join('') + '</svg>';
}

/** The six chip glyphs, at 16 dp, on a 24-unit box. */
function chipIcon(name, cx, cy, tone) {
  const s = CHIP.ICON / 24;
  const ink = tone === 'URGENT' ? INK.CRITICAL : INK.SECONDARY;
  const g = (d, extra = '') => `<path d="${d}" fill="none" stroke="${ink}" stroke-width="1.9"`
    + ` stroke-linecap="round" stroke-linejoin="round"${extra}/>`;
  const shapes = {
    timer: '<circle cx="12" cy="13" r="8"/><path d="M12 9v4l2.5 2M9 2h6"/>',
    check: '<path d="M4 13l5 5L20 7"/>',
    phone: '<path d="M6 3h4l2 5-2.5 1.5a11 11 0 005 5L16 12l5 2v4a2 2 0 01-2 2A17 17 0 014 6a2 2 0 012-3z"/>',
    music: '<path d="M9 18V5l11-2v13"/><circle cx="6" cy="18" r="3"/><circle cx="17" cy="16" r="3"/>',
    bolt: '<path d="M13 2L4 14h6l-1 8 9-12h-6l1-8z"/>',
    battery: '<rect x="2" y="8" width="17" height="9" rx="2"/><path d="M22 11v3"/>',
    message: '<path d="M4 5h16v11H8l-4 4V5z"/>',
    bell: '<path d="M18 9a6 6 0 10-12 0c0 6-2 7-2 7h16s-2-1-2-7M10 20h4"/>',
    link: '<path d="M9 15l6-6M8 12l-2 2a4 4 0 006 6l2-2M16 12l2-2a4 4 0 00-6-6l-2 2"/>',
    island: '<rect x="5" y="8" width="14" height="8" rx="4"/>',
    calm: '<circle cx="12" cy="12" r="3"/>',
  };
  const d = shapes[name] || shapes.island;
  return `<g transform="translate(${(cx - 12 * s).toFixed(2)} ${(cy - 12 * s).toFixed(2)}) scale(${s.toFixed(4)})"`
    + ` fill="none" stroke-linecap="round">`
    + d.replace(/<(\w+)([^>]*)\/>/g, (_, tag, attrs) => {
      // every glyph inherits the stroke the caller chose
      const cleaned = attrs.replace(/\s*stroke="[^"]*"/g, '').replace(/\s*fill="[^"]*"/g, '');
      return `<${tag}${cleaned} fill="none" stroke="${ink}" stroke-width="1.9"/>`;
    })
    + '</g>';
}

function escapeXml(s) {
  return String(s).replace(/[<>&"']/g, (c) => ({
    '<': '&lt;', '>': '&gt;', '&': '&amp;', '"': '&quot;', "'": '&apos;',
  }[c]));
}
