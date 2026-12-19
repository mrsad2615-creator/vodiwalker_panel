/* ==========================================================================================
   DYNOVA · capsule — bridge
   Pure. No DOM, no timers. Turns whatever shape a host store happens to publish into the one
   shape the arbiter and the layout understand.

   This module exists because of a real failure. The arbiter was written, tested and correct
   — and completely inert, because the runtime read `store.activity?.current` and the actual
   host publishes `store.presentation.primaryActivity / secondaryActivity / allActiveActivities`
   instead. A decision engine that nothing calls is a document, not a product.

   So the contract is inverted here. Instead of the runtime knowing every host, the runtime
   asks the bridge for candidates and the bridge knows every host. Adding a new host means
   adding one reader, not touching the scheduler.

   Three normalisations matter, and each one is a bug that was measured rather than imagined:

     TIMERS   A host may publish either a start anchor (`startElapsedMs`) or a remaining
              offset (`remainingAtAnchorMs` + performance-clock anchor). Getting this wrong
              makes every countdown read as "finished" and the capsule turns red for no
              reason. Both are converted to the start/accum shape `arbiter.remainingMs()
              already understands.
     CLOCKS   `performance.now()` and `Date.now()` are different timelines. A host anchored
              on the performance clock has to be carried across, not compared directly.
     LABELS   A music activity has both a `label` (playlist) and a `title` (track). Which one
              the capsule may use is the attention budget's decision, not the host's.
   ========================================================================================== */

const HOST_COMPACT_KEYS = Object.freeze([
  'presentation',   // DYNOVA preview / Android mirror
  'activity',       // the original contract
  'currentActivity',
]);

/**
 * Every live activity the host knows about, as arbiter candidates.
 *
 * Returns [] rather than null when the host publishes nothing, because the arbiter's answer
 * to "nothing is live" is a real answer (the clock), not an error.
 *
 * @param {object} store
 * @param {number} now  Date.now()
 * @param {number} [perfNow]  performance.now(), only needed for hosts that anchor on it
 * @returns {Array<{id: string, activity: object}>}
 */
export function candidates(store, now = Date.now(), perfNow = 0) {
  if (!store) return [];
  const out = [];
  const seen = new Set();

  const push = (raw, id) => {
    if (!raw || typeof raw !== 'object') return;
    const act = normalize(raw, now, perfNow);
    if (!act) return;
    const key = id || act.activityKey || `${act.type}:${out.length}`;
    if (seen.has(key)) return;
    seen.add(key);
    out.push({ id: key, activity: act });
  };

  // 1. the richest source first: a host that publishes the whole live set
  const pres = store.presentation;
  if (pres && typeof pres === 'object') {
    const all = Array.isArray(pres.allActiveActivities) ? pres.allActiveActivities : null;
    if (all && all.length) {
      for (const a of all) push(a, a?.activityKey);
    } else {
      // a host that scores for us publishes one winner and one runner-up; both are candidates,
      // because the arbiter may legitimately decide the runner-up is the more urgent thing
      push(pres.primaryActivity, pres.primaryActivity?.activityKey);
      push(pres.secondaryActivity, pres.secondaryActivity?.activityKey);
    }
    if (out.length) return out;
  }

  // 2. the flat contract: one activity on the store itself
  for (const k of HOST_COMPACT_KEYS) {
    if (k === 'presentation') continue;
    const node = store[k];
    if (!node || typeof node !== 'object') continue;
    if (Array.isArray(node)) { for (const a of node) push(a, a?.activityKey); continue; }
    if (node.current && typeof node.current === 'object') { push(node.current, node.current?.activityKey); continue; }
    if (node.type) { push(node, node.activityKey); continue; }
  }

  return out;
}

/**
 * One activity, in the shape the layout's `content()` already reads.
 *
 * This is intentionally a whitelist rather than a passthrough: a host that grows a field
 * should not change how the capsule draws without someone deciding that it should. The
 * fields kept are exactly the ones `content.js`, `instruments.js` and `arbiter.js` read.
 */
export function normalize(raw, now = Date.now(), perfNow = 0) {
  if (!raw || typeof raw !== 'object') return null;
  const type = String(raw.type || '').trim();
  if (!type) return null;

  const a = {
    type,
    activityKey: raw.activityKey ?? null,
    isTestSimulation: !!raw.isTestSimulation,
  };

  switch (type) {
    case 'Timer':
    case 'Stopwatch': {
      const total = num(raw.totalDurationMs, 0);
      a.mode = raw.mode || 'COUNTDOWN';
      a.label = str(raw.label);
      a.totalDurationMs = total;
      a.isRunning = raw.isRunning !== false;
      a.isFinished = !!raw.isFinished;
      if (a.isFinished) {
        a.targetElapsedMs = total;
        a.startElapsedMs = now;
        a.accumulatedMs = total;
        break;
      }
      // shape A: a start anchor on the Date clock (the arbiter's native shape)
      if (Number.isFinite(Number(raw.startElapsedMs)) && total) {
        a.startElapsedMs = Number(raw.startElapsedMs);
        a.targetElapsedMs = num(raw.targetElapsedMs, total);
        a.accumulatedMs = num(raw.accumulatedMs, 0);
        if (!a.isRunning) a.elapsedMs = num(raw.elapsedMs, a.accumulatedMs);
        break;
      }
      // shape B: a remaining offset anchored on the host's clock
      const left = Number(raw.remainingAtAnchorMs);
      if (Number.isFinite(left)) {
        const anchorPerf = Number(raw.anchorMs);
        const drift = Number.isFinite(anchorPerf) && perfNow ? Math.max(0, perfNow - anchorPerf) : 0;
        const remain = a.isRunning ? Math.max(0, left - drift) : Math.max(0, left);
        // convert "remaining now" into the start/accum pair, so remainingMs() re-derives it
        a.targetElapsedMs = total || remain;
        a.totalDurationMs = total || remain;
        a.startElapsedMs = now;
        a.accumulatedMs = Math.max(0, a.targetElapsedMs - remain);
        break;
      }
      // shape C: elapsed only
      a.totalDurationMs = total;
      a.targetElapsedMs = total;
      a.startElapsedMs = now;
      a.accumulatedMs = num(raw.elapsedMs, 0);
      if (!a.isRunning) a.elapsedMs = a.accumulatedMs;
      break;
    }
    case 'Music': {
      a.label = str(raw.label);
      a.title = str(raw.title);
      a.isPlaying = raw.isPlaying !== false;
      a.silent = !!(raw.silent || raw.muted);
      a.durationMs = num(raw.durationMs, 0);
      a.basePositionMs = num(raw.basePositionMs, 0);
      a.positionAnchorMs = num(raw.positionAnchorMs, now);
      if (Number.isFinite(Number(raw.trackIndex))) a.trackIndex = Number(raw.trackIndex);
      break;
    }
    case 'Battery': {
      a.percentage = num(raw.percentage, num(raw.batteryPercent, 0));
      a.isCharging = !!raw.isCharging;
      a.isFull = !!raw.isFull;
      a.isLowBattery = !!raw.isLowBattery;
      a.plugType = raw.plugType || null;
      break;
    }
    case 'Call': {
      a.callStatus = raw.callStatus || 'ACTIVE';
      a.callerLabel = str(raw.callerLabel) || str(raw.appName);
      a.appName = str(raw.appName);
      a.callStartedAtMs = num(raw.callStartedAtMs, 0);
      a.isPrivateRedacted = !!raw.isPrivateRedacted;
      break;
    }
    case 'Notification': {
      a.appName = str(raw.appName);
      a.title = str(raw.title);
      a.body = str(raw.body);
      a.otpCode = raw.otpCode ?? null;
      a.priority = raw.priority || (raw.priorityBoost ? 'HIGH' : 'NORMAL');
      break;
    }
    case 'Connectivity': {
      a.kind = raw.kind || 'CONNECTED';
      a.deviceName = str(raw.deviceName);
      a.batteryPercent = Number.isFinite(Number(raw.batteryPercent)) ? Number(raw.batteryPercent) : null;
      break;
    }
    default: {
      // an unknown type still has to be able to win the surface, or a new activity class
      // would be invisible until the skin shipped. Keep the fields the layout may read.
      for (const k of ['label', 'title', 'value', 'unit', 'note']) {
        if (raw[k] != null) a[k] = raw[k];
      }
    }
  }

  // the ambient facts the scheduler needs, independent of type
  if (raw.accentColorArgb != null) a.accentColorArgb = raw.accentColorArgb;
  return a;
}

/** Read a store for the two ambient facts the scheduler needs. */
export function environment(store) {
  const s = store?.settings || {};
  return {
    reducedMotion: !!s.reduceMotion || !!s.reducedMotion,
    lowPower: !!s.batterySaverMode,
    language: String(s.language || 'PERSIAN'),
  };
}

/* -- small guards ------------------------------------------------------------------------- */

function num(v, fallback) {
  const n = Number(v);
  return Number.isFinite(n) ? n : fallback;
}

function str(v) {
  if (v == null) return '';
  const s = String(v).trim();
  return s || '';
}
