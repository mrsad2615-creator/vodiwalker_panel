/* ==========================================================================================
   DYNOVA · capsule skin — v3.1.0
   ------------------------------------------------------------------------------------------
   The compact island capsule, rebuilt around the one fact that governs it: at 250 dp wide the
   camera occupies 125.34 dp — half the surface. Everything here follows from that.

     · the camera is a lit well, not an invisible hole
     · the mark sits against the camera, its instrument facing the boundary
     · the reading sits against the outer rim, end-anchored, one size for every activity
     · the outer ring is the last thing used and the first thing given up
     · colour is a warning, never an identity: the shell is #000 and ink is grey

   The design engines (tokens, geometry, content, instruments, layout) are pure functions and
   are inlined below by tools/build-capsule-skin.mjs — edit them there, never here.

   Contract kept from v1:  window.__dynovaCapsuleSkin · setVariant · info · dynovaSig ·
   localStorage 'dynova.capsule.variant' ('AUTO' = unpinned) · six picker ids.
   ========================================================================================== */

/* @@ENGINE@@ */

(function () {
  'use strict';

  const ENGINE = window.DYNOVA_CAPSULE_ENGINE;
  if (!ENGINE) return;
  const {
    capsule, INSTRUMENTS, INSTRUMENT_IDS, ACTIVITY_INSTRUMENT, G,
    ambientPhase, wantsFrame, ambientPeriod,
    SPRING, stepSpring, budget, TIME, easeOut, CHOREO, stageProgress,
    // the judgement layer
    decide, candidates: readCandidates, environment: readEnvironment,
    remainingMs, forecast, urgency,
  } = ENGINE;

  /**
   * How long the specular streak takes to cross the capsule.
   *
   * Chosen against the shell's own width rather than by taste: at 250 dp a streak that crosses
   * in 620 ms travels about 0.4 dp/ms, which is slow enough to be seen and fast enough that it
   * is over before the eye decides to follow it. Anything above ~800 ms reads as a wipe.
   */
  const SWEEP_MS = 620;
  const round2 = (v) => Math.round((Number(v) || 0) * 100) / 100;

  const VARIANT_META = INSTRUMENT_IDS.map((id) => ({
    id,
    fa: INSTRUMENTS[id].fa,
    desc: INSTRUMENTS[id].desc,
  }));

  /** The picker pins an instrument; with no pin each activity gets the one it is measured by. */
  function instrumentFor(category, pinned) {
    if (pinned && INSTRUMENTS[pinned]) return pinned;
    return ACTIVITY_INSTRUMENT[category] || 'IDLE';
  }

  /* ---- the judgement layer ------------------------------------------------------------------
     Everything below this line used to be a guess. The runtime read one activity off the store
     and drew it; if the host published two, or published them under a different key, or the
     thing that mattered was the one that was *about* to matter, nothing here knew.

     Now the runtime asks the arbiter. Once per repaint it collects every live candidate,
     lets the arbiter pick one — with hysteresis, so it does not flicker between two nearly
     equal activities — and lets the forecast say what is coming. The chosen activity and the
     attention budget it earned are the whole input to the layout.

     The decision is cached because `_repaintAll` and `_frame` both ask for it within the same
     millisecond, and because a decision must not change *between* two paints of the same
     frame — that is what makes a surface look like it has a will of its own.
     ------------------------------------------------------------------------------------------ */

  let _decision = null;
  let _decisionAt = 0;
  let _incumbentId = null;
  let _incumbentSince = 0;
  let _incumbentActivity = null;

  /** The decision for this instant, reusing the one made in the same millisecond. */
  function decideNow(store, now, width) {
    if (_decision && now - _decisionAt < 16) return _decision;
    let env = { reducedMotion: false, lowPower: false };
    let cands = [];
    try {
      env = readEnvironment(store);
      cands = readCandidates(store, now, typeof performance !== 'undefined' ? performance.now() : 0);
    } catch { cands = []; }

    const reduced = env.reducedMotion || prefersReducedMotion();
    const d = decide(cands, {
      now,
      width: width || 250,
      incumbentId: _incumbentId,
      incumbentSince: _incumbentSince,
      incumbent: _incumbentActivity,
      env: { ...env, reducedMotion: reduced, lowPower: env.lowPower || lowPower() },
    });

    // the arbiter had nothing to say and the store never published anything: fall back to the
    // flat contract, so a host that has not been taught to publish a live set still works
    let chosen = d;
    if (!d.activity) {
      const flat = flatActivity(store);
      if (flat) {
        chosen = {
          ...d,
          activity: flat,
          id: flat.activityKey || flat.type,
          urgency: safeUrgency(flat, now),
          reason: 'flat contract',
        };
      }
    }

    if (chosen.id && chosen.id !== _incumbentId) {
      _incumbentId = chosen.id;
      _incumbentSince = now;
    }
    _incumbentActivity = chosen.activity || null;
    _decision = chosen;
    _decisionAt = now;
    return chosen;
  }

  function safeUrgency(act, now) {
    try { return urgency(act, now); } catch { return 0.12; }
  }

  /** The old one-activity contract, kept for hosts that publish nothing else. */
  function flatActivity(store) {
    try {
      return store?.activity?.current ?? store?.currentActivity ?? store?.activity ?? null;
    } catch { return null; }
  }

  function prefersReducedMotion() {
    try { return !!window.matchMedia?.('(prefers-reduced-motion: reduce)')?.matches; } catch { return false; }
  }

  function lowPower() {
    try { return !!navigator.getBattery && navigator.userAgent.includes('; low'); } catch { return false; }
  }

  function readActivity(store, width) {
    return decideNow(store, Date.now(), width).activity;
  }

  function readCategory(store, width) {
    const act = readActivity(store, width);
    return String(act?.type || 'IDLE').toUpperCase();
  }

  function isPersian(store) {
    try {
      return (store?.settings?.language || 'PERSIAN') === 'PERSIAN';
    } catch { return true; }
  }

  /**
   * Measure the slot the app gives us.
   *
   * The app owns the width and height of the compact capsule; the camera is fixed hardware.
   * Everything is derived from those three numbers, so a capsule on a 393 pt screen and one on
   * a 430 pt screen are the same design rather than two hand-tuned layouts.
   */
  /**
   * The size of the surface we are about to draw on.
   *
   * An absolutely-positioned layer inside an absolutely-positioned slot has no size of its own
   * until the host gives the slot one, and on the first frame after boot it has none. Falling
   * back to the widest supported capsule would draw a 300 dp capsule inside a 40 dp slot, so
   * the fallback walks *up* the tree instead: the layer, then the slot, then the shell. If all
   * three are zero the default is still right, because it is the width the design is measured
   * at and it is only used before the first layout pass.
   */
  function measure(slot) {
    const read = (el) => {
      if (!el) return 0;
      try {
        const r = el.getBoundingClientRect();
        return Math.round(r.width) || 0;
      } catch { return 0; }
    };
    const height = (el) => {
      if (!el) return 0;
      try {
        const r = el.getBoundingClientRect();
        return Math.round(r.height) || 0;
      } catch { return 0; }
    };
    const w = read(slot) || read(slot?.parentElement) || read(slot?.parentElement?.parentElement) || 0;
    const h = height(slot) || height(slot?.parentElement) || 0;
    return { width: w || G.DEFAULT_W, height: h || G.H, camera: G.CAMERA };
  }

  class DynovaCapsuleSkin {
    constructor(store) {
      this.store = store;
      this.variant = null;          // pinned instrument id, or null for AUTO
      this.mounted = 0;
      this._observed = new WeakSet();
      this._mo = [];
      this._raf = 0;
      this._lastKey = '';
    }

    /** Every shell the app rendered, in document order. */
    /**
     * The slot, and the layer inside it that belongs to the skin.
     *
     * `shell.children[2]` is the host's *compact slot* — and the host calls
     * `slotCompact.replaceChildren(...)` on every one of its own ticks. Writing our SVG into
     * that node therefore means the app and the skin take turns overwriting each other, and
     * which one is visible depends on which ran last. That is not a race you can win; it is a
     * race you should not enter.
     *
     * So the skin appends one element of its own as the slot's last child and paints there.
     * The host clears its own children; our layer survives because it is created once and
     * re-attached if it is ever removed. If the host's clear does take it, `_spySlots` puts it
     * back before the next paint — the MutationObserver already exists for exactly this job.
     */
    _slots() {
      const out = [];
      document.querySelectorAll('[data-testtag="dynova_morph_shell"]').forEach((shell) => {
        const slot = shell.children[2];
        if (!slot) return;
        let layer = slot.querySelector(':scope > .dyn-capsule-layer');
        if (!layer) {
          layer = document.createElement('div');
          layer.className = 'dyn-capsule-layer';
          layer.style.cssText = 'position:absolute;inset:0;z-index:3;pointer-events:none;'
            + 'display:flex;align-items:stretch;justify-content:stretch;';
          slot.appendChild(layer);
        } else if (layer !== slot.lastElementChild) {
          // the host cleaned the slot out from under us — put the layer back on top
          slot.appendChild(layer);
        }
        out.push(layer);
      });
      return out;
    }

    /**
     * Paint one slot.
     *
     * The signature is what keeps this from thrashing: a running clock changes once a minute
     * and a static battery never changes at all, so the slot is rebuilt only when the *reading*
     * would differ — not on every store notification.
     */
    /** the motion budget for this environment, recomputed when the environment changes */
    _budget() {
      try {
        const rm = window.matchMedia?.('(prefers-reduced-motion: reduce)')?.matches;
        const hidden = document.visibilityState === 'hidden';
        const low = /battery/i.test(navigator.userAgent) && navigator.getBattery
          ? false : false;
        return budget({ reducedMotion: !!rm, background: hidden, lowPower: low });
      } catch {
        return budget({});
      }
    }

    /**
     * Paint one slot.
     *
     * Three things decide whether a slot is rebuilt:
     *
     *   1. the instrument changed (a pinned pick, or a different activity)
     *   2. the reading changed (a new value, a new width)
     *   3. the capsule is animated and this is a frame of its ambient loop
     *
     * The third is why this takes `phase` and `sweep`: an animated capsule is not rebuilt —
     * it is *recomputed*, at whatever frame rate the scheduler decided the environment
     * deserves. That is the difference between a capsule that is alive and a capsule that is
     * thrashing the DOM sixty times a second to show a battery percentage that has not moved.
     */
    _paint(layer, category, activity, frame = null) {
      if (!layer) return false;
      const pinned = this.variant;
      const instrument = instrumentFor(category, pinned);
      const geo = measure(layer);
      const nowMs = frame?.nowMs ?? Date.now();
      const facts = frame?.facts || null;

      const envelope = {
        activity,
        width: geo.width,
        height: geo.height,
        camera: geo.camera,
        instrument,
        isFa: isPersian(this.store),
        now: nowMs,
        phase: frame?.phase,
        sweepPos: frame?.sweepPos,
        alertLevel: frame?.alertLevel,
      };

      // what the capsule may say at this width, this churn, this urgency — the arbiter's
      // attention budget, spent by `content.fit()`. A frame that did not carry one (a first
      // paint before any decision) gets an ample budget rather than a silent capsule.
      const att = (frame?.attention) ?? this._decision?.attention?.allow ?? null;
      const built = capsule(att ? { ...envelope, allowAttention: att } : envelope);

      // A frame that only advanced the clock keeps the same signature: the DOM is rebuilt only
      // when the structure would differ. The animated parts are patched in place below.
      const sig = `${instrument}|${category}|${built.facts.value}|${geo.width}x${geo.height}`;
      const structural = layer.dataset.dynovaSig !== sig || layer.dataset.dynovaSkin !== instrument;

      if (structural) {
        layer.dataset.dynovaSig = sig;
        layer.dataset.dynovaSkin = instrument;
        layer.dataset.dynovaInstrument = instrument;
        layer.dataset.dynovaCat = category;
        layer.dataset.dynovaFs = String(Math.max(12, built.facts.valueSize || 0)) || '';

        layer.innerHTML = built.svg;
        const svg = layer.firstElementChild;
        if (svg) {
          svg.setAttribute('width', '100%');
          svg.setAttribute('height', '100%');
          svg.setAttribute('preserveAspectRatio', 'none');
          svg.style.display = 'block';
        }
        this.mounted++;
      } else if (frame) {
        // patch the animated parts without touching the DOM tree
        this._patch(layer, built);
      }

      // the instrument policy needs the activity's own flags (isPlaying, silent, incoming),
      // not just the fitted text — a paused record is a still record even though its facts
      // are identical to a playing one
      this._lastFacts = {
        ...built.facts,
        isPlaying: activity && activity.isPlaying !== false,
        silent: !!(activity && (activity.silent || activity.muted)),
        incoming: !!(activity && activity.callStatus === 'INCOMING'),
        ticking: !!(activity && (activity.type === 'Timer' || activity.type === 'Stopwatch')
          && activity.isRunning !== false),
      };
      return structural;
    }

    /**
     * Replace just the parts of a capsule that move.
     *
     * A full innerHTML swap on every animation frame is how a smooth animation becomes a
     * stutter: the browser throws away every node, re-parses the SVG, and rebuilds the
     * compositing layers. Instead the mark — the only animated subtree — is replaced as one
     * node, and everything else (text, panel, rim, defs) is left alone.
     */
    _patch(slot, built) {
      const live = slot.querySelector('svg.dyn-capsule');
      if (!live) return;
      const nextMark = built.svg.match(/<g transform="translate\([^"]*\)">[\s\S]*?<\/svg><\/g>/);
      const liveMark = live.querySelector('svg.dyn-mark')?.parentNode;
      if (nextMark && liveMark) {
        const holder = document.createElementNS('http://www.w3.org/2000/svg', 'g');
        holder.innerHTML = nextMark[0].replace(/<\/g>$/, '');
        if (holder.firstElementChild) liveMark.replaceWith(holder.firstElementChild);
      }
    }

    /** Hook each shell's slot so the app's own writes are overridden immediately. */
    _spySlots() {
      document.querySelectorAll('[data-testtag="dynova_morph_shell"]').forEach((shell) => {
        const slot = shell.children[2];
        if (!slot || this._observed.has(slot)) return;
        this._observed.add(slot);
        const mo = new MutationObserver(() => this._repaintAll());
        mo.observe(slot, { childList: true });
        this._mo.push(mo);
      });
    }


    /**
     * The scheduler.
     *
     * A capsule is on the lock screen, so every frame it asks for is a frame the device spends
     * battery on while nobody is looking. The policy that keeps that honest has three tiers:
     *
     *   STILL     nothing on screen is moving. No loop at all.
     *   AMBIENT   30 fps, because ambient motion is slow by design and 30 is enough to make a
     *             travelling wave look continuous. Half the frames of 60, none of the cost.
     *   IMPULSE  60 fps, and only while a value is settling — a reading crossing from 61 to 62
     *             is a sub-second event and needs every frame it can get.
     *
     * The tier is recomputed from what is actually on screen each tick, so a capsule that was
     * animating a music disc drops to STILL the moment the track pauses.
     */
    _schedule() {
      if (this._raf) return;
      const now = performance.now();
      const tier = this._tier();
      if (tier === 'STILL') return;
      const minGap = tier === 'AMBIENT' ? 1000 / 30 : 0;
      if (now - (this._lastFrame || 0) < minGap) {
        // too soon: wake on the next frame and check again rather than drawing a duplicate
        this._raf = requestAnimationFrame(() => { this._raf = 0; this._schedule(); });
        return;
      }
      this._raf = requestAnimationFrame((t) => {
        this._raf = 0;
        this._frame(t, tier);
      });
    }

    /** What tier of animation the current screen deserves. */
    _tier() {
      const b = this._budget();
      if (!b.ambient && !b.impulse) return 'STILL';
      if (this._settling()) return 'IMPULSE';
      const facts = this._lastFacts || {};
      const instrument = this._lastInstrument || 'IDLE';
      if (b.ambient && wantsFrame(instrument, facts, { reducedMotion: false, background: false })) {
        return 'AMBIENT';
      }
      // a running timer's hand advances every second, which is 1 Hz — not a frame loop
      if (b.impulse && (facts.ticking || this._isTicking())) return 'AMBIENT';
      return 'STILL';
    }

    /** Is any value currently between its old and new position? */
    _settling() {
      const s = this._spring;
      return !!(s && Object.values(s).some((v) => v && !v.done));
    }

    _isTicking() {
      const act = readActivity(this.store);
      return !!act && (act.type === 'Timer' || act.type === 'Stopwatch') && act.isRunning !== false;
    }

    /** One frame. Compute the phase, paint, decide whether to ask for another. */
    _frame(perfNow, tier) {
      const nowMs = Date.now();
      const facts = this._lastFacts || {};
      const instrument = this._lastInstrument || 'IDLE';
      const ph = ambientPhase(instrument, facts, nowMs);

      // the sweep: an impulse that runs once and is over. It is driven by a real elapsed time,
      // not by a loop count, so a dropped frame shortens the animation rather than slowing it.
      let sweepPos = null;
      if (this._sweepStart) {
        const elapsed = nowMs - this._sweepStart;
        sweepPos = elapsed / SWEEP_MS;
        if (sweepPos > 1.4) { this._sweepStart = 0; sweepPos = null; }
      }

      const slot0 = this._slots()[0];
      const width = slot0 ? measure(slot0).width : G.DEFAULT_W;
      const decision = decideNow(this.store, nowMs, width);
      this._decision = decision;
      const category = String(decision.activity?.type || 'IDLE').toUpperCase();
      const activity = decision.activity;
      this._slots().forEach((slot) => {
        this._paint(slot, category, activity, { nowMs, phase: ph, sweepPos, attention: decision.attention });
      });

      this._lastFrame = perfNow;
      this._schedule();
    }

    /** Fire the specular sweep. Called on an arrival and on entering CRITICAL. */
    _sweep() {
      const b = this._budget();
      if (!b.impulse) return;
      this._sweepStart = Date.now();
      this._schedule();
    }

    /**
     * Repaint everything and, if the category changed, sweep.
     *
     * This is the only entry point the rest of the class uses, so the sweep policy has one
     * home: an arrival (the category changed) earns a streak, a value change inside the same
     * activity does not — a highlight on every second of a countdown would be a lighthouse.
     */
    _repaintAll() {
      this._spySlots();
      const slot0 = this._slots()[0];
      const width = slot0 ? measure(slot0).width : G.DEFAULT_W;
      const decision = decideNow(this.store, Date.now(), width);
      this._decision = decision;
      const category = String(decision.activity?.type || 'IDLE').toUpperCase();
      const activity = decision.activity;
      const previous = this._lastCategory;
      this._lastCategory = category;
      this._lastInstrument = instrumentFor(category, this.variant);
      this._slots().forEach((slot) => this._paint(slot, category, activity));

      if (previous && previous !== category) {
        this._sweep();
      } else if (!previous) {
        this._sweep();
      }
      this._schedule();
    }

    /**
     * Boot.
     *
     * The order matters and is the whole of the startup cost: paint once (the capsule must be
     * correct before it is animated), hook the slots (so the app cannot overwrite it), observe
     * (so a repaint is never polled for), and only then start the scheduler if anything on
     * screen actually moves.
     */
    _start() {
      const run = () => {
        this._repaintAll();
        this._schedule();
      };
      if (document.readyState === 'loading') {
        document.addEventListener('DOMContentLoaded', run, { once: true });
      } else {
        run();
      }
      try {
        this.store.subscribe?.(() => requestAnimationFrame(run));
      } catch { /* store without subscribe */ }

      // A handful of sweeps while the app mounts its shell; then the observers take over.
      let n = 0;
      const sweep = setInterval(() => {
        run();
        if (++n > 40) clearInterval(sweep);
      }, 250);

      window.addEventListener('resize', () => this._repaintAll(), { passive: true });
      // the budget changes when the page is hidden or the motion preference flips; re-evaluate
      document.addEventListener('visibilitychange', () => this._schedule());
      try {
        window.matchMedia?.('(prefers-reduced-motion: reduce)')
          ?.addEventListener?.('change', () => this._schedule());
      } catch { /* old browser without matchMedia events */ }
    }

    /** Pin an instrument by id, or pass null for AUTO. */
    setVariant(id) {
      if (id !== null && id !== undefined && !INSTRUMENTS[id]) return false;
      this.variant = id || null;
      this._slots().forEach((slot) => { slot.dataset.dynovaSig = ''; });
      this._repaintAll();
      try { localStorage.setItem('dynova.capsule.variant', this.variant || 'AUTO'); } catch {}
      return true;
    }

    info() {
      const slot = this._slots()[0];
      return {
        version: ENGINE.DYNOVA_CAPSULE_VERSION,
        variant: this.variant || 'AUTO',
        mounted: this.mounted,
        geometry: slot ? measure(slot) : null,
        category: readCategory(this.store),
        instruments: INSTRUMENT_IDS.slice(),
        variants: VARIANT_META.map((v) => v.id),
        // the judgement, exposed. A surface that can say why it chose what it chose is one
        // that can be tuned; a surface that only shows the result cannot be debugged at all.
        decision: this._decision ? {
          chosen: this._decision.id,
          urgency: round2(this._decision.urgency),
          reason: this._decision.reason,
          attention: this._decision.attention?.allow || null,
          budget: this._decision.attention?.budget ?? null,
          forecast: this._decision.forecast || null,
          scores: (this._decision.scores || []).map((s2) => ({
            id: s2.id, score: round2(s2.score), incumbent: s2.incumbent,
          })),
        } : null,
      };
    }
  }

  const store = window.__dynovaStore;
  if (store && !window.__dynovaCapsuleSkin) {
    const skin = new DynovaCapsuleSkin(store);
    try {
      const pinned = localStorage.getItem('dynova.capsule.variant');
      skin.variant = (pinned && pinned !== 'AUTO' && INSTRUMENTS[pinned]) ? pinned : null;
    } catch {}
    window.__dynovaCapsuleSkin = skin;
    skin._start();
  }

  window.__dynovaCapsuleMeta = VARIANT_META;
})();
