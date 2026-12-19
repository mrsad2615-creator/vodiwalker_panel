/* ==========================================================================================
   DYNOVA · capsule — arbiter
   Pure. No DOM, no clock, no store. The capsule's judgement.

   Everything up to now has answered "how should one activity be drawn". This module answers
   the questions that come before that, and they are the ones that make a surface feel
   intelligent rather than merely well-drawn:

     WHICH   six things are live at once. Something has to win, and the loser must lose for a
             reason a person would agree with.
     WHEN    a timer with eight seconds left is more interesting than one with fifteen
             minutes left, and the capsule should know that *before* it reaches zero.
     HOW MUCH a reading that changes ten times a second cannot also carry a unit, a note and
             a label. Density is a budget, and the budget is spent by the reader's attention.
     WHETHER a notification that arrives during a ringing call is not news yet. Holding it is
             the intelligent behaviour; showing it immediately is the thoughtless one.

   The rules are all drawn from calm technology (Weiser & Brown, 1995) and from what Apple's
   own Live Activity arbitration does: attention is the scarce resource, movement in the
   periphery is the cost, and the correct default is silence.
   ========================================================================================== */

const clamp = (v, lo, hi) => (v < lo ? lo : v > hi ? hi : v);
const unit = (v) => clamp(v, 0, 1);

/* ---- what an activity is worth ------------------------------------------------------------
   Severity is not urgency. A 3% battery is severe and can wait thirty seconds; a call that is
   ringing is less severe and cannot wait at all. So they are separate axes and they multiply.
   ------------------------------------------------------------------------------------------ */

/** How bad is this, if nothing is done? 0 = irrelevant, 1 = the phone is about to die. */
export function severity(activity, now = Date.now()) {
  if (!activity) return 0.08;                       // idle is not nothing; the clock matters
  switch (activity.type) {
    case 'Battery': {
      const p = Number(activity.percentage);
      if (!Number.isFinite(p)) return 0.1;
      if (activity.isCharging) return p < 20 ? 0.35 : 0.12;
      if (p <= 5) return 1.0;
      if (p <= 10) return 0.78;
      if (p <= 20) return 0.42;
      if (p <= 35) return 0.20;
      return 0.10;
    }
    case 'Call':
      // a ringing call is the most time-critical thing a phone can show
      return activity.callStatus === 'INCOMING' ? 0.95
        : activity.callStatus === 'ACTIVE' ? 0.70
        : 0.45;                                       // missed / ended
    case 'Timer': {
      const left = remainingMs(activity, now);
      if (activity.isFinished || left <= 0) return 0.88;
      if (left <= 10_000) return 0.86;
      if (left <= 60_000) return 0.55;
      if (left <= 300_000) return 0.30;
      return 0.18;
    }
    case 'Stopwatch':
      return 0.22;
    case 'Music':
      return activity.isPlaying ? 0.30 : 0.16;
    case 'Notification':
      return activity.priority === 'HIGH' ? 0.62 : 0.34;
    case 'Connectivity':
      return 0.12;
    default:
      return 0.15;
  }
}

/**
 * How soon this needs a human, in milliseconds. This is what separates "severe" from "urgent":
 * a battery at 3% has no deadline, a ringing call times out in thirty seconds.
 *
 * Returns Infinity for anything with no deadline.
 */
export function deadlineMs(activity, now = Date.now()) {
  if (!activity) return Infinity;
  switch (activity.type) {
    case 'Timer': {
      const left = remainingMs(activity, now);
      return Math.max(0, left);
    }
    case 'Call':
      return activity.callStatus === 'INCOMING' ? 30_000 : Infinity;
    case 'Notification':
      // an unread notification does not expire, it only stops being news
      return 5 * 60_000;
    case 'Battery': {
      // at the current drain, how long until critical? unknowable without history, so the
      // honest answer is "no deadline" and the severity carries the whole weight
      return Infinity;
    }
    default:
      return Infinity;
  }
}

/** Milliseconds left on a timer, whatever shape the store hands us. */
export function remainingMs(activity, now = Date.now()) {
  if (!activity) return Infinity;
  if (activity.type === 'Stopwatch') return Infinity;
  if (activity.type !== 'Timer') return Infinity;

  const total = Number(activity.totalDurationMs) || 0;

  // Shape B: the host publishes how much is left *at an anchor*, on its own clock, instead of
  // when the countdown started. Reading that as "no start time" makes every countdown read as
  // finished — the capsule turns red and says 00:00 while the phone is counting down normally.
  // So this shape is understood here, in the one function that answers the question, rather
  // than in whatever called it.
  const atAnchor = Number(activity.remainingAtAnchorMs);
  if (Number.isFinite(atAnchor) && activity.startElapsedMs == null) {
    const anchor = Number(activity.anchorMs);
    // a paused timer does not drift, a running one drifts with the host clock
    const drift = activity.isRunning && Number.isFinite(anchor)
      ? Math.max(0, Number(activity.__perfNow ?? anchor) - anchor)
      : 0;
    return Math.max(0, atAnchor - drift);
  }

  const target = Number(activity.targetElapsedMs) || total;
  const started = Number(activity.startElapsedMs) || 0;
  const accum = Number(activity.accumulatedMs) || 0;
  if (!total) return Infinity;
  const elapsed = activity.isRunning
    ? (now - started) + accum
    : (Number(activity.elapsedMs) || accum);
  return Math.max(0, Math.min(target, total) - elapsed);
}

/* ---- urgency ------------------------------------------------------------------------------
   The product of severity and imminence, with a floor for things that have a deadline at all.
   An activity with a deadline in the next thirty seconds outranks anything without one, because
   the phone has one chance to be useful about it.
   ------------------------------------------------------------------------------------------ */

export function urgency(activity, now = Date.now()) {
  const sev = severity(activity, now);
  const deadline = deadlineMs(activity, now);
  if (!Number.isFinite(deadline)) return sev;
  // imminence rises as the deadline approaches, and is 1 at the deadline itself
  const horizon = 120_000;
  const imminence = deadline >= horizon ? 0 : 1 - deadline / horizon;
  return clamp(sev * (0.45 + 0.55 * imminence) + imminence * 0.30, 0, 1.4);
}

/* ---- arbitration ----------------------------------------------------------------------------
   Choosing between live activities.

   Two things make this feel intelligent rather than arbitrary:

     HYSTERESIS  the incumbent keeps a bonus. Without it, two activities of nearly equal
                 urgency swap places on every clock tick and the capsule flickers — which is
                 the single most annoying failure mode a live surface has.
     INERTIA     a winner that just arrived must be clearly better than the incumbent, not
                 merely equal, or it waits its turn.
   ------------------------------------------------------------------------------------------ */

export const HYSTERESIS = 0.22;
export const CHALLENGE_MARGIN = 0.08;

/**
 * @param {Array<{id: string, activity: object, since?: number}>} candidates
 * @param {object} ctx { now, incumbentId, incumbentSince, minHoldMs }
 * @returns {{ winner, runnerUp, scores, reason }}
 */
export function arbitrate(candidates, ctx = {}) {
  const now = ctx.now ?? Date.now();
  const incumbentId = ctx.incumbentId ?? null;
  const minHold = ctx.minHoldMs ?? 1200;
  const scores = [];

  for (const c of candidates) {
    if (!c || !c.activity) continue;
    const u = urgency(c.activity, now);
    const isIncumbent = c.id === incumbentId;
    scores.push({
      id: c.id,
      activity: c.activity,
      urgency: u,
      score: u + (isIncumbent ? HYSTERESIS : 0),
      incumbent: isIncumbent,
    });
  }

  if (scores.length === 0) {
    return { winner: null, runnerUp: null, scores, reason: 'nothing live' };
  }
  scores.sort((a, b) => b.score - a.score || a.id.localeCompare(b.id));

  const top = scores[0];
  const second = scores[1] || null;

  // The incumbent holds unless it is clearly beaten, and unless it has had its moment.
  //
  // The hold is *not* absolute: a challenger whose urgency is in the documented critical band
  // (≥ 0.9 — a battery at 1%, a timer at zero) outranks the hold. Without this escape the
  // minimum-hold would quietly override `mayInterrupt`'s own critical exception, and the one
  // case the exception exists for — something genuinely urgent arriving just after a repaint —
  // would be the one case it never fires.
  const criticalChallenge = top && !top.incumbent && top.urgency >= 0.9;
  const held = incumbentId
    && (now - (ctx.incumbentSince ?? 0)) < minHold
    && !criticalChallenge;

  if (held) {
    const inc = scores.find((s) => s.id === incumbentId);
    if (inc) {
      return {
        winner: inc, runnerUp: top, scores,
        reason: `incumbent ${inc.id} holds (min hold ${minHold} ms)`,
      };
    }
  }

  // The challenge margin is a *hold* rule: a newcomer must clearly beat the thing already on
  // screen. When the runner-up is not the incumbent, there is nothing being protected, so the
  // top entry simply wins — otherwise a timer with eight seconds left loses to an equally
  // urgent ringing call for no reason a user could ever explain.
  if (second && second.incumbent && !top.incumbent
      && top.urgency - second.urgency < CHALLENGE_MARGIN) {
    return {
      winner: second, runnerUp: top, scores,
      reason: `${top.id} does not clearly beat ${second.id}`,
    };
  }

  return {
    winner: top, runnerUp: second, scores,
    reason: second ? `${top.id} wins on urgency` : `only ${top.id} is live`,
  };
}

/* ---- forecast -------------------------------------------------------------------------------
   The difference between a surface that reports and one that anticipates.

   A timer with eight seconds left is a countdown. A timer with eight seconds left that the
   capsule started preparing for at fifteen is a surface that knew what was coming. Same
   information, completely different feeling — and it costs one comparison.

   `leadMs` is how early each kind of event wants to be noticed. A timer needs eight seconds
   of lead to be useful (you have to look down and react); a battery needs none, because there
   is nothing to react to.
   ------------------------------------------------------------------------------------------ */

export const LEAD_MS = Object.freeze({
  Timer: 8_000,
  Call: 0,
  Battery: 0,
  Notification: 0,
});

/**
 * @returns {{ imminent: boolean, atMs: number, leadMs: number, kind: string }|null}
 */
export function forecast(activity, now = Date.now(), budget = {}) {
  if (!activity) return null;
  const deadline = deadlineMs(activity, now);
  if (!Number.isFinite(deadline)) return null;

  const lead = LEAD_MS[activity.type] ?? 0;
  // under reduced motion there is no anticipation to show; the countdown is the countdown
  const effectiveLead = budget.reducedMotion ? 0 : lead;

  const imminent = deadline <= effectiveLead;
  if (!imminent && deadline > effectiveLead * 4) return null;

  return {
    imminent,
    atMs: now + deadline,
    leadMs: effectiveLead,
    remainingMs: deadline,
    kind: activity.type === 'Timer' ? 'TIMER_ENDING' : 'DEADLINE',
  };
}

/* ---- attention budget -------------------------------------------------------------------------
   How much the capsule is allowed to say, as a number of elements it may spend.

   The budget is spent by attention, not by pixels. A reading that changes every second already
   owns the reader's whole allowance; adding a unit and a note to it does not add information,
   it adds noise. A reading that holds still can afford both.

   This is the rule that keeps the capsule calm without keeping it quiet.
   ------------------------------------------------------------------------------------------ */

export const ELEMENT = Object.freeze({
  MARK: 1,
  VALUE: 2,
  UNIT: 1,
  LABEL: 2,
  NOTE: 1,
  TREATMENT: 2,
});

/**
 * @param {object} o { churnHz, urgency, reducedMotion, lowPower, width }
 * @returns {{ budget: number, allow: { label, note, unit, treatment }, reason }}
 */
export function attentionBudget(o = {}) {
  // the starting allowance: a calm surface with room on it
  let budget = 8;
  const reasons = [];

  // a value that changes fast eats the allowance by itself
  const churn = Math.max(0, o.churnHz || 0);
  if (churn >= 1) { budget -= 4; reasons.push('reading changes every second'); }
  else if (churn >= 0.2) { budget -= 2; reasons.push('reading changes often'); }

  // an urgent reading earns extra room, because it is the one thing worth reading
  const u = clamp(o.urgency || 0, 0, 1.4);
  if (u >= 0.85) { budget += 2; reasons.push('urgent'); }
  else if (u <= 0.12) { budget -= 2; reasons.push('nothing happening'); }

  if (o.lowPower) { budget -= 2; reasons.push('low power'); }
  if (o.reducedMotion) { budget -= 1; reasons.push('reduced motion'); }
  // a narrow capsule cannot spend what it does not have
  if ((o.width || 250) < 200) { budget -= 3; reasons.push('narrow'); }

  budget = clamp(budget, 0, 10);

  return {
    budget,
    allow: {
      label: budget >= 6,
      note: budget >= 5,
      unit: budget >= 4,
      treatment: budget >= 3,
    },
    reason: reasons.length ? reasons.join(' · ') : 'ample',
  };
}

/* ---- the calm gate -----------------------------------------------------------------------------
   When is it acceptable to take a person's attention?

   The answer from calm technology is: when they can act on it, and not while they are already
   acting on something else. So:

     · a ringing call owns the surface; nothing else may interrupt it
     · a critical reading may interrupt anything except a call
     · everything else waits for a gap
     · nothing interrupts a surface that has been visible for less than a second, because
       whatever it is currently saying has not been read yet
   ------------------------------------------------------------------------------------------ */

export const INTERRUPT = Object.freeze({
  ALWAYS: 'ALWAYS',      // critical: may take the surface from anything but a call
  IF_IDLE: 'IF_IDLE',    // waits for a gap
  NEVER: 'NEVER',        // must not interrupt
});

/**
 * @param {object} candidate  the activity that wants the surface
 * @param {object} incumbent  what currently holds it (may be null)
 * @param {object} ctx { now, incumbentSince, minReadMs, reducedMotion }
 */
export function mayInterrupt(candidate, incumbent, ctx = {}) {
  const now = ctx.now ?? Date.now();
  const minRead = ctx.minReadMs ?? 900;

  if (!incumbent) return { allowed: true, reason: 'surface is free' };
  if (!candidate) return { allowed: false, reason: 'nothing wants it' };

  const incSeverity = severity(incumbent, now);
  const candUrgency = urgency(candidate, now);

  // a ringing call is never interrupted
  if (incumbent.type === 'Call' && incumbent.callStatus === 'INCOMING') {
    return { allowed: false, reason: 'a call is ringing' };
  }

  // nothing has been read yet
  if (now - (ctx.incumbentSince ?? 0) < minRead && candUrgency < 0.9) {
    return { allowed: false, reason: 'the current reading has not been seen yet' };
  }

  // critical beats everything that is not a call
  if (candUrgency >= 0.9) {
    return { allowed: true, reason: 'critical' };
  }

  // otherwise only a clearly quieter incumbent may be displaced
  if (incSeverity < 0.2 && candUrgency > incSeverity + 0.25) {
    return { allowed: true, reason: 'the incumbent is quiet' };
  }

  return { allowed: false, reason: 'the incumbent is still worth reading' };
}

/* ---- the whole judgement, in one call ----------------------------------------------------------
   What the runtime actually asks. Given everything that is live and everything the environment
   knows, decide what the capsule should be showing right now.

   Returning a *decision* rather than an activity is deliberate: the decision carries the reason,
   and a surface that can explain itself is one that can be debugged, tuned and trusted.
   ------------------------------------------------------------------------------------------ */

export function decide(candidates, ctx = {}) {
  const now = ctx.now ?? Date.now();
  const env = ctx.env || {};

  // A raw host activity may still be in a host-specific shape. `remainingMs()` now understands
  // both timer shapes directly, so the judgement works on raw input too — but a host that
  // anchors on `performance.now()` has to have that clock carried across, and only the bridge
  // knows about that. Prefer `bridge.candidates()`; `decide()` stays correct without it.

  // 1. the calm gate runs first: it can veto an arrival outright
  const arb = arbitrate(candidates, {
    now,
    incumbentId: ctx.incumbentId,
    incumbentSince: ctx.incumbentSince,
    minHoldMs: env.reducedMotion ? 0 : ctx.minHoldMs,
  });

  const incumbent = ctx.incumbent || null;
  const gate = arb.winner && incumbent && arb.winner.activity !== incumbent
    ? mayInterrupt(arb.winner.activity, incumbent, {
      now, incumbentSince: ctx.incumbentSince, reducedMotion: env.reducedMotion,
    })
    : { allowed: true, reason: 'no change' };

  // `arb.winner` is a score entry, not an arbitration result. Everything below reads `chosen`
  // as that entry, so the veto path has to build an entry too — the first version spread the
  // whole result and wrapped it in `winner`, which made `chosen.winner` undefined on the
  // allowed path and `activity` permanently null. A decision engine that always returns
  // "nothing" looks exactly like a decision engine that works, from the outside.
  const heldEntry = (arb.winner && !gate.allowed)
    ? { id: ctx.incumbentId ?? 'incumbent', activity: incumbent, urgency: urgency(incumbent, now), incumbent: true }
    : null;
  const chosen = heldEntry || arb.winner || null;

  const activity = chosen ? chosen.activity : null;

  // 2. the forecast, so the surface can prepare rather than report
  const ahead = forecast(activity, now, env);

  // 3. how much the capsule may say
  const churn = estimateChurn(activity, now);
  const attention = attentionBudget({
    churnHz: churn,
    urgency: chosen ? chosen.urgency : 0,
    reducedMotion: !!env.reducedMotion,
    lowPower: !!env.lowPower,
    width: ctx.width || 250,
  });

  return {
    activity,
    id: chosen ? chosen.id : null,
    urgency: chosen ? chosen.urgency : 0,
    forecast: ahead,
    attention,
    changing: !!arb.winner && arb.winner.id !== ctx.incumbentId,
    reason: gate.allowed ? arb.reason : `held — ${gate.reason}`,
    scores: arb.scores,
  };
}

/**
 * How often the thing on screen changes its reading, in Hz.
 *
 * A timer changes once a second, a stopwatch ten times a second if it shows tenths, a battery
 * changes when it changes. The estimate is what the attention budget is spent against.
 */
export function estimateChurn(activity, now = Date.now()) {
  if (!activity) return 0;
  switch (activity.type) {
    case 'Timer': {
      const left = remainingMs(activity, now);
      // a countdown under a minute is second-by-second; over an hour it is minute-by-minute
      if (left < 60_000) return 1;
      if (left < 3_600_000) return 1 / 60;
      return 1 / 360;
    }
    case 'Stopwatch':
      return activity.showTenths ? 10 : 1;
    case 'Music':
      // the playhead moves continuously but the text ticks once a second
      return activity.isPlaying ? 1 : 0;
    default:
      return 0;
  }
}
