/* ==========================================================================================
   DYNOVA · capsule — content

   Pure. Turns one activity into the handful of facts the capsule is allowed to show.

   The rule this file enforces: a capsule answers exactly one question per state. Music asks
   "what is playing and how far in". A timer asks "how long is left". A battery asks "am I
   about to run out". If a fact does not help answer its own question, it does not go in —
   and if it does not fit, it is dropped in a stated order rather than shrunk into illegibility.
   ========================================================================================== */

import { TYPE } from './tokens.js';
import { fitChars } from './geometry.js';

const pad2 = (n) => (n < 10 ? '0' + n : String(n));

/** mm:ss, and h:mm:ss only when there is an hour to show. */
export function clock(ms) {
  const total = Math.max(0, Math.floor((Number(ms) || 0) / 1000));
  const h = Math.floor(total / 3600);
  const m = Math.floor((total % 3600) / 60);
  const s = total % 60;
  return h > 0 ? `${h}:${pad2(m)}:${pad2(s)}` : `${m}:${pad2(s)}`;
}

const FA_DIGITS = ['۰', '۱', '۲', '۳', '۴', '۵', '۶', '۷', '۸', '۹'];

/** Persian digits for a bare clock; the separator stays a colon so the rhythm survives. */
export function persianDigits(text) {
  return String(text).replace(/[0-9]/g, (d) => FA_DIGITS[Number(d)]);
}

/**
 * Truncate a label without ever cutting a number.
 *
 * "Truncate labels, never numbers" — a clipped figure can read as a different figure, and a
 * capsule showing 62 as 6 is worse than one showing nothing.
 */
export function truncateLabel(text, maxChars) {
  const t = String(text ?? '').trim();
  if (maxChars <= 0) return '';
  if (t.length <= maxChars) return t;
  if (maxChars === 1) return '…';

  const budget = maxChars - 1;            // the ellipsis is one of the characters
  const cut = t.slice(0, budget);

  // Break at a separator ONLY when the break keeps most of the budget. "تست · تلگر…" reads
  // like corruption and "تست · …" reads like a deliberate shortening, but "Are…" out of
  // "Are we still on for 8?" threw away five characters to keep three. A whole-word cut that
  // fills the budget beats a tidy cut that empties it.
  const sep = cut.replace(/[\s·،,\-–—]+[^\s·،,\-–—]*$/, '');
  const trimmed = sep.trim();
  const useSep = trimmed.length > 0 && trimmed.length >= budget * 0.6;
  return (useSep ? trimmed : cut).trimEnd() + '…';
}

/**
 * Whether a label can be drawn at all, and where.
 *
 * The wings are full: a mark on the left, a reading on the right, and a camera between them.
 * A label therefore has exactly one home — a *crown* above the left wing, in the strip between
 * the top of the shell and the top of the mark. At 36 px tall with a 24 px mark that strip is
 * six pixels, which is not a label.
 *
 * So the label's real home is the horizontal gap between the mark and the camera, at the
 * *label* size rather than the reading size, and only when that gap is wide enough to hold a
 * word. On a 250 capsule the gap is 26 px, which holds three characters — so in practice the
 * label appears only on a wider shell, and that is the honest answer rather than a teaser.
 */
function hasLabelRoom(g, label) {
  if (!label) return false;
  const room = Math.max(0, (g.TEXT_L ?? 0));
  const need = String(label).length * TYPE.LABEL * 0.58;
  if (need > room) return false;
  // The mark must survive. A label that displaces the instrument leaves a capsule that says
  // "Focus 16:00" with nothing identifying what kind of thing 16:00 is at a glance — worse
  // than a capsule that says "16:00" with a dial beside it. So the label is allowed only if a
  // mark of at least MARK_MIN still fits beside it.
  const leftover = (g.WING_L ?? 0) - need - 4;
  return leftover >= 18;
}

/** 0-100, clamped, integer. Percentages never carry a fractional part on a capsule. */
export function percent(n) {
  return Math.max(0, Math.min(100, Math.round(Number(n) || 0)));
}

/**
 * The tone of a reading. Tone, not colour: colour is a decision made later, by the theme.
 *
 * Only CRITICAL means "you must act now". CAUTION means "soon". AFFIRM means "this is going
 * well and you do not need to look again". NEUTRAL is everything else, and most things are.
 */
export function batteryTone(pct, charging) {
  const p = percent(pct);
  if (p <= 5 && !charging) return 'CRITICAL';
  if (p <= 20 && !charging) return 'CAUTION';
  if (charging) return 'AFFIRM';
  return 'NEUTRAL';
}

export function timerTone(finished, running) {
  if (finished) return 'CRITICAL';
  return running ? 'NEUTRAL' : 'CAUTION';
}

/* ---- per-activity content -------------------------------------------------------------
   Each returns { question, instrument, value, label, note, tone, progress }, where:
     value     the one number or short string the eye lands on
     label     the name of the thing, when there is room for it
     note      a short secondary fact, shown only if the wing can hold it
     progress  0..1 for instruments that draw a quantity as length or angle
   -------------------------------------------------------------------------------------- */

function music(act, opts) {
  const playing = !!act.isPlaying;
  const dur = Number(act.durationMs) || 0;
  const base = Number(act.basePositionMs) || 0;
  const anchor = Number(act.positionAnchorMs);
  const now = opts.now ?? Date.now();
  const pos = dur > 0
    ? Math.max(0, Math.min(dur, base + (playing && Number.isFinite(anchor) ? now - anchor : 0)))
    : 0;
  return {
    question: 'what is playing, and how far in',
    instrument: 'GALAXY',
    value: dur > 0 ? clock(pos) : '',
    label: act.title || act.appName || '',
    note: dur > 0 ? clock(Math.max(0, dur - pos)) : '',
    tone: playing ? 'NEUTRAL' : 'CAUTION',
    progress: dur > 0 ? pos / dur : 0,
    playing,
    title: act.title || '',
    artist: act.artist || '',
  };
}

function timer(act, opts) {
  const now = opts.now ?? Date.now();
  const total = Number(act.totalDurationMs) || 0;

  // Two host shapes, one reading. A host may publish when the countdown started
  // (`startElapsedMs`) or how much was left at an anchor (`remainingAtAnchorMs`). The layout
  // is not allowed to know which — it draws the number either way. A shape it does not
  // understand is not a shape that shows zero.
  const atAnchor = Number(act.remainingAtAnchorMs);
  if (Number.isFinite(atAnchor) && act.startElapsedMs == null) {
    const anchor = Number(act.anchorMs);
    const drift = act.isRunning && Number.isFinite(anchor)
      ? Math.max(0, Number(act.__nowMs ?? now) - anchor)
      : 0;
    const remain = Math.max(0, atAnchor - drift);
    const finished = !!act.isFinished || remain <= 0;
    const span = total || remain;
    return {
      question: 'how long is left',
      instrument: 'RING',
      value: finished ? '00:00' : clock(remain),
      label: act.label || '',
      note: span > 0 ? clock(span) : '',
      tone: timerTone(finished, act.isRunning),
      progress: span > 0 ? Math.max(0, Math.min(1, 1 - remain / span)) : 0,
      finished,
      running: !!act.isRunning,
    };
  }

  const target = Number(act.targetElapsedMs) || total;
  const start = Number(act.startElapsedMs) || 0;
  const acc = Number(act.accumulatedMs) || 0;
  const elapsed = act.isRunning ? Math.max(0, now - start + acc) : acc;
  const remaining = Math.max(0, target - elapsed);
  const finished = !!act.isFinished;
  return {
    question: 'how long is left',
    instrument: 'RING',
    value: finished ? '00:00' : clock(remaining),
    label: act.label || '',
    note: total > 0 ? clock(total) : '',
    tone: timerTone(finished, act.isRunning),
    progress: target > 0 ? Math.max(0, Math.min(1, elapsed / target)) : 0,
    finished,
    running: !!act.isRunning,
  };
}

function battery(act) {
  const p = percent(act.percentage);
  return {
    question: 'am I about to run out',
    instrument: 'GLASS',
    value: `${p}%`,
    label: '',
    note: act.isCharging ? (act.chargingWatts ? `${Math.round(act.chargingWatts)}W` : '') : '',
    tone: batteryTone(p, !!act.isCharging),
    progress: p / 100,
    charging: !!act.isCharging,
    cells: 4,
  };
}

function connectivity(act) {
  const p = act.batteryPercent == null ? null : percent(act.batteryPercent);
  const kind = String(act.kind || '');
  const silent = kind === 'RINGER_SILENT' || kind === 'DND_ON';
  return {
    question: 'what did the phone just do',
    instrument: 'WAVE',
    value: p == null ? '' : `${p}%`,
    label: act.deviceName || act.label || '',
    note: '',
    tone: silent ? 'NEUTRAL' : 'NEUTRAL',
    progress: p == null ? null : p / 100,
    kind,
    silent,
    volume: kind === 'VOLUME_CHANGED' ? percent(act.batteryPercent ?? 0) : null,
  };
}

function call(act, opts) {
  const now = opts.now ?? Date.now();
  const incoming = act.callStatus === 'INCOMING';
  const started = Number(act.callStartedAtMs) || 0;
  const dur = started > 0 ? Math.max(0, now - started) : 0;
  return {
    question: incoming ? 'who is calling' : 'how long have I been on this call',
    instrument: 'PULSE',
    value: incoming ? '' : clock(dur),
    label: act.callerLabel || act.contactName || act.appName || '',
    note: '',
    tone: incoming ? 'CAUTION' : 'NEUTRAL',
    progress: null,
    incoming,
  };
}

function notification(act) {
  const redacted = !!act.isContentRedacted;
  return {
    question: 'what arrived',
    instrument: 'PULSE',
    value: '',
    label: redacted ? '' : (act.title || act.appName || ''),
    note: '',
    tone: 'NEUTRAL',
    progress: null,
    redacted,
    app: act.appName || '',
    appIcon: true,
  };
}

function idle(at) {
  return {
    question: 'is anything happening',
    instrument: 'IDLE',
    value: '',
    label: '',
    note: '',
    tone: 'NEUTRAL',
    progress: null,
    clock: true,
    // The clock the caller handed us, not the wall clock.  A caller that passes `now` (a test,
    // a golden capture, a scrubbed preview) must get that moment; reaching for Date.now() here
    // made the idle capsule impossible to pin, and a status report has no business disagreeing
    // with the timeline it was given.
    at: at ?? Date.now(),
  };
}

/**
 * The one entry point.
 *
 * Anything unrecognised becomes IDLE rather than throwing: a capsule is a status report, and
 * a status report that crashes is worse than one that says nothing.
 */
export function content(activity, opts = {}) {
  if (!activity || !activity.type) return idle(opts.now);
  switch (String(activity.type)) {
    case 'Music':        return music(activity, opts);
    case 'Timer':
    case 'Stopwatch':    return timer(activity, opts);
    case 'Battery':      return battery(activity);
    case 'Connectivity': return connectivity(activity);
    case 'Call':         return call(activity, opts);
    case 'Notification': return notification(activity);
    default:             return idle(opts.now);
  }
}

/* ---- fitting ---------------------------------------------------------------------------
   What survives when the capsule is narrower than it would like to be.  The order is stated
   once here rather than guessed separately by six instruments:

     decoration → label → note → precision

   and the mark is never dropped, because an unidentifiable capsule is worse than a terse one.
   -------------------------------------------------------------------------------------- */

export const DROP_ORDER = Object.freeze(['decoration', 'label', 'note', 'precision']);

export function fit(facts, g, allow = {}) {
  const out = { ...facts };
  // The arbiter decides how much the capsule may say. `allow` is that decision; when it is
  // absent every element is permitted, which keeps this function usable on its own.
  const may = { label: true, note: true, unit: true, treatment: true, ...allow };

  // ---- the reading never disappears ----------------------------------------------------
  //
  // The one thing a capsule must never do is go blank. A narrow capsule can be terse, can be
  // smaller, can be a single glyph — but a reading that vanishes at 200 dp is not a responsive
  // design, it is a design that works on two phones.
  //
  // So the size steps down through the ramp until the value fits, and the value is truncated
  // only at the very bottom of the ramp. That is the opposite order from the old code, which
  // dropped the value first and then had nothing left to show.
  const RAMP = [TYPE.VALUE_LARGE, TYPE.VALUE, TYPE.LABEL];
  const textPx = Math.max(0, g.WING_R - (g.PAD_OUTER ?? 8));
  // `fitChars` returns a real number, and 5 tabular characters at 16 px is 46.33 px against a
  // 46.33 px budget — a result of 4.9999999 must not floor to four and drop a legitimate value.
  const chars = (px, size, tabular) => Math.max(0, Math.round(fitChars(px, size, tabular)));

  /** Largest size in the ramp that holds `str`, or 0 when even the smallest cannot. */
  const sizeFor = (str, tabular) => {
    for (const size of RAMP) {
      if (String(str).length <= chars(textPx, size, tabular)) return size;
    }
    return 0;
  };

  if (out.value) {
    // The label is what the reading replaced — but only on a surface that cannot afford both.
    // When there is room, the label is what turns a number into a statement: "Focus · 16:00"
    // says more than "16:00" even though it says the same thing. Whether there is room is the
    // attention budget's call, not this function's.
    if (!may.label || !hasLabelRoom(g, out.label)) out.label = '';
    const str = String(out.value);
    const size = sizeFor(str, true);
    if (size) {
      out.valueSize = size;
    } else {
      // The ramp is exhausted. A numeral is not a word: cutting "62%" to "6…" reads as six
      // percent, which is a different and alarming claim than the one the data makes. An
      // ellipsis on a number is a lie, so the number is cut clean and the layout's own
      // minimal check decides whether a fragment is worth showing at all.
      const room = chars(textPx, TYPE.LABEL, true);
      out.value = room >= 2 ? str.slice(0, room) : '';
      out.valueSize = TYPE.LABEL;
    }
    return out;
  }

  // ---- idle is the clock ----------------------------------------------------------------
  if (out.clock) {
    const d = new Date(out.at ?? Date.now());
    out.value = `${pad2(d.getHours())}:${pad2(d.getMinutes())}`;
    out.valueSize = sizeFor(out.value, true) || TYPE.LABEL;
    return out;
  }

  // ---- the two activities that carry a word instead of a number ------------------------
  //
  // A call with no name and a notification with no text are the two most useless things a
  // capsule can show: a badge that says "something is happening" and nothing else. The name
  // is the reading for these activities, so it is promoted into the reading slot at whatever
  // size in the ramp holds it.
  if (out.label) {
    const word = String(out.label);
    const size = sizeFor(word, false);
    if (size) {
      out.value = word;
      out.valueSize = size;
    } else {
      out.value = truncateLabel(word, chars(textPx, TYPE.LABEL, false));
      out.valueSize = TYPE.LABEL;
    }
    out.label = '';

    // A notification's title is a sentence, and a sentence does not fit a 46 px wing — the
    // first six characters of a message are never the information, they are noise. What the
    // capsule can honestly say is which app is asking for attention.
    if (out.app) {
      const app = String(out.app);

      // A notification's title is a sentence; the app is the fact.
      const appSize = sizeFor(app, false);
      if (appSize) {
        out.value = app;
        out.valueSize = appSize;
      } else {
        out.value = truncateLabel(app, chars(textPx, TYPE.LABEL, false));
        out.valueSize = TYPE.LABEL;
      }
    }
  }

  const hasNoteRoom = g.WING_R > 0 && fitChars(g.WING_R, TYPE.VALUE) >= 6;
  if (!may.note || !hasNoteRoom) out.note = '';
  return out;
}
