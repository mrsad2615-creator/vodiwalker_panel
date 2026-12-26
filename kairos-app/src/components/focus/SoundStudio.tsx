import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { Leaf, Pause, Play, Radio, Volume2, Waves } from '@/components/ui/icons';
import { Numeric } from '@/components/ui/Numeric';
import { audioController } from '@/lib/audio/controller';
import {
  LAYERS,
  SLEEP_TIMER_PRESETS,
  SOUND_PROFILES,
  activeLayerCount,
  formatSleepRemaining,
  normalizeMix,
  type LayerKind,
  type LayerId,
  type SoundMix,
} from '@/lib/audio/layers';
import { SOUND_COMMAND_EVENT, type SoundCommand } from '@/lib/audio/commands';
import {
  BREATH_PATTERNS,
  PHASE_LABEL,
  breathStateAt,
  patternDuration,
  type BreathState,
} from '@/lib/audio/breathing';
import { liveEffectsEnabled } from '@/lib/liveEffects';

const STORAGE_KEY = 'kairos:sound:v1';

interface PersistedSound {
  mix: SoundMix;
  master: number;
  patternId: string;
}

function loadPersisted(): PersistedSound {
  // Opening the studio on an empty mixer is what made the first press of play
  // feel broken: the engine had nothing to play. It now opens on the deep
  // profile — audible in one tap, and still fully editable.
  const fallback: PersistedSound = {
    mix: normalizeMix(SOUND_PROFILES[0].mix),
    master: 0.8,
    patternId: BREATH_PATTERNS[0].id,
  };
  if (typeof window === 'undefined') return fallback;
  try {
    const raw = window.localStorage.getItem(STORAGE_KEY);
    if (!raw) return fallback;
    const parsed = JSON.parse(raw) as Partial<PersistedSound>;
    const storedMix = normalizeMix(parsed.mix);
    return {
      // An explicitly emptied mixer stays empty; a missing one gets the default.
      mix: parsed.mix ? storedMix : fallback.mix,
      master:
        typeof parsed.master === 'number' ? Math.min(1, Math.max(0, parsed.master)) : fallback.master,
      patternId:
        BREATH_PATTERNS.some((p) => p.id === parsed.patternId) && parsed.patternId
          ? parsed.patternId
          : fallback.patternId,
    };
  } catch {
    return fallback;
  }
}

type AuroraPalette = { curtains: [number, number, number][]; wash: [number, number, number]; mote: [number, number, number] };
const AURORA_PALETTES: Record<string, AuroraPalette> = {
  forest: { curtains: [[50,220,134],[103,245,167],[59,181,151],[140,224,111],[61,207,190]], wash: [37,120,82], mote: [187,255,208] },
  ocean: { curtains: [[51,190,236],[80,222,225],[94,146,255],[66,202,189],[125,169,255]], wash: [41,100,162], mote: [190,242,255] },
  fire: { curtains: [[255,111,86],[255,167,77],[245,87,132],[255,201,116],[215,88,171]], wash: [151,67,62], mote: [255,225,186] },
  cafe: { curtains: [[255,166,106],[246,124,123],[255,205,135],[213,119,164],[255,154,105]], wash: [139,77,67], mote: [255,226,196] },
  sleep: { curtains: [[135,132,255],[177,132,255],[109,174,255],[200,143,222],[129,195,236]], wash: [78,72,144], mote: [220,218,255] },
  neutral: { curtains: [[77,211,187],[128,163,255],[232,125,191],[255,181,111],[113,221,226]], wash: [66,83,126], mote: [224,246,255] },
};

function paletteForMix(mix: SoundMix): string {
  const ranked = Object.entries(mix).filter(([, value]) => (value ?? 0) > 0).sort((a, b) => (b[1] ?? 0) - (a[1] ?? 0));
  const dominant = ranked[0]?.[0];
  if (dominant === 'forest') return 'forest';
  if (dominant === 'ocean' || dominant === 'rain' || dominant === 'wind') return dominant === 'ocean' ? 'ocean' : 'forest';
  if (dominant === 'fire') return 'fire';
  if (dominant === 'cafe') return 'cafe';
  if (dominant === 'pink' || dominant === 'binaural' || dominant === 'drone') return 'sleep';
  if (dominant === 'brown' || dominant === 'white') return 'neutral';
  return 'forest';
}

const KIND_LABEL: Record<LayerKind, string> = {
  nature: 'طبیعت',
  noise: 'نویز',
  tone: 'تُن',
};

/**
 * Sound Studio.
 *
 * Six packaged recordings, generated noise and tones, a sleep timer and breathing.
 * Source attribution appears below; headphones requirements are explicit.
 */
export function SoundStudio() {
  const persisted = useMemo(loadPersisted, []);
  const [mix, setMix] = useState<SoundMix>(persisted.mix);
  const [master, setMaster] = useState(persisted.master);
  const [playing, setPlaying] = useState(false);
  const [playbackError, setPlaybackError] = useState(false);
  const visualRef = useRef<HTMLDivElement>(null);
  const visualCanvasRef = useRef<HTMLCanvasElement>(null);
  const visualEnergyRef = useRef(0);
  const visualSpectrumRef = useRef<number[]>(Array(36).fill(0));
  const auroraEnergyRef = useRef(0);
  const [sleepMinutes, setSleepMinutes] = useState(0);
  const [sleepLeft, setSleepLeft] = useState(0);

  const [patternId, setPatternId] = useState(persisted.patternId);
  const pattern = BREATH_PATTERNS.find((p) => p.id === patternId) ?? BREATH_PATTERNS[0];
  const [breathing, setBreathing] = useState(false);
  const [breath, setBreath] = useState<BreathState>(() => breathStateAt(pattern, 0));
  const breathStartRef = useRef(0);
  const lastPhaseRef = useRef<string>('');

  const layerCount = activeLayerCount(mix);
  const activeProfileId = SOUND_PROFILES.find((profile) => JSON.stringify(normalizeMix(profile.mix)) === JSON.stringify(mix))?.id;
  const sleepProgress = sleepMinutes > 0 && sleepLeft > 0 ? sleepLeft / (sleepMinutes * 60) : sleepMinutes > 0 ? 1 : 0;

  // ── persistence ───────────────────────────────────────────────────────────
  useEffect(() => {
    try {
      window.localStorage.setItem(
        STORAGE_KEY,
        JSON.stringify({ mix, master, patternId } satisfies PersistedSound)
      );
    } catch {
      // storage may be full or blocked; the studio still works for this session
    }
  }, [mix, master, patternId]);

  // ── engine ────────────────────────────────────────────────────────────────
  // Start/stop owns the graph's lifetime…
  useEffect(() => {
    if (!playing) return;
    setPlaybackError(false);
    void audioController.start(mix, master).catch(() => { setPlaybackError(true); setPlaying(false); });
    return () => {
      void audioController.stop();
    };
    // `mix`/`master` are read through refs below: a slider drag must not restart
    // the graph, it must crossfade *inside* it.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [playing]);

  // …and level changes only move the faders.
  useEffect(() => {
    if (!playing) return;
    void audioController.update(mix, master).catch(() => { setPlaybackError(true); setPlaying(false); });
  }, [playing, mix, master]);

  // Sample real rendered audio at a modest rate; keep animation updates off React's render path.
  useEffect(() => {
    const node = visualRef.current;
    if (!playing || !node) {
      visualEnergyRef.current = 0;
      node?.style.setProperty('--audio-level', '0');
      node?.style.setProperty('--audio-shift-small', '0px');
      node?.style.setProperty('--audio-shift-medium', '0px');
      node?.style.setProperty('--audio-core-scale', '.45');
      node?.style.setProperty('--audio-core-opacity', '.45');
      node?.style.setProperty('--audio-spark-opacity', '.22');
      node?.style.setProperty('--audio-lift-far', '0px');
      node?.style.setProperty('--audio-lift-mid', '0px');
      node?.style.setProperty('--audio-lift-front', '0px');
      node?.style.setProperty('--audio-scale-far', '1');
      node?.style.setProperty('--audio-scale-mid', '1');
      node?.style.setProperty('--audio-scale-front', '1');
      return;
    }
    let cancelled = false;
    let timer = 0;
    const sample = async () => {
      const [level, spectrum] = await Promise.all([
        audioController.visualLevel().catch(() => null),
        Promise.resolve(audioController.visualSpectrum()),
      ]);
      if (cancelled) return;
      if (spectrum) visualSpectrumRef.current = spectrum;
      else visualSpectrumRef.current = Array.from({ length: 36 }, (_, index) => {
        const focus = Math.exp(-Math.pow((index - 8) / 12, 2)) * 0.72 + 0.18;
        return Math.min(1, Math.pow(Math.max(0, level ?? 0), 0.58) * focus * 1.45);
      });
      // Quiet ambient layers have a low RMS; perceptual compression makes their
      // movement visible without turning gentle sound into a violent pulse.
      const raw = level === null ? 0 : Math.max(0, Math.min(1, level));
      const energy = raw < 0.002 ? 0 : Math.min(1, Math.pow(raw, 0.58) * 1.45);
      visualEnergyRef.current = energy;
      node.style.setProperty('--audio-level', energy.toFixed(3));
      node.style.setProperty('--audio-shift-small', `${(energy * 10).toFixed(2)}px`);
      node.style.setProperty('--audio-shift-medium', `${(energy * 13).toFixed(2)}px`);
      node.style.setProperty('--audio-core-scale', (0.45 + energy * 1.7).toFixed(3));
      node.style.setProperty('--audio-core-opacity', (0.45 + energy * 0.55).toFixed(3));
      node.style.setProperty('--audio-spark-opacity', (0.22 + energy * 0.75).toFixed(3));
      node.style.setProperty('--audio-lift-far', `${(-energy * 8).toFixed(2)}px`);
      node.style.setProperty('--audio-lift-mid', `${(-energy * 16).toFixed(2)}px`);
      node.style.setProperty('--audio-lift-front', `${(-energy * 23).toFixed(2)}px`);
      node.style.setProperty('--audio-scale-far', (1 + energy * 0.08).toFixed(3));
      node.style.setProperty('--audio-scale-mid', (1 + energy * 0.16).toFixed(3));
      node.style.setProperty('--audio-scale-front', (1 + energy * 0.22).toFixed(3));
      timer = window.setTimeout(() => { void sample(); }, 70);
    };
    void sample();
    return () => {
      cancelled = true;
      window.clearTimeout(timer);
      visualEnergyRef.current = 0;
      node.style.setProperty('--audio-level', '0');
      node.style.setProperty('--audio-shift-small', '0px');
      node.style.setProperty('--audio-shift-medium', '0px');
      node.style.setProperty('--audio-core-scale', '.45');
      node.style.setProperty('--audio-core-opacity', '.45');
      node.style.setProperty('--audio-spark-opacity', '.22');
      node.style.setProperty('--audio-lift-far', '0px');
      node.style.setProperty('--audio-lift-mid', '0px');
      node.style.setProperty('--audio-lift-front', '0px');
      node.style.setProperty('--audio-scale-far', '1');
      node.style.setProperty('--audio-scale-mid', '1');
      node.style.setProperty('--audio-scale-front', '1');
    };
  }, [playing]);

  // A dense cinematic aurora field: broad volumetric curtains, layered colour
  // blooms and airborne motes follow live energy and frequency-band movement.
  //
  // R25: the field animates only while it has something to follow. Each frame
  // costs five blurred curtains and 34 glowing motes; without sound its drift
  // (a minute-long period) is imperceptible, so once the energy has settled the
  // last frame simply stays on the canvas, and off screen nothing is drawn.
  // Before, it repainted at 36 fps whenever the Focus room was open — on a
  // software-rendered WebView each of those frames held the GPU for about a
  // second and delayed every tap made while leaving the room.
  const visualPalette = paletteForMix(mix);
  useEffect(() => {
    const canvas = visualCanvasRef.current;
    if (!canvas) return;
    const ctx = canvas.getContext('2d');
    if (!ctx) return;
    let frame = 0;
    let width = 1;
    let height = 1;
    let lastPaint = 0;
    let onScreen = true;
    // The bitmap needs a paint: first run, a real size change (which clears
    // it) or a new palette (the effect re-runs). Observers report the initial
    // size and visibility too; neither may trigger a second, identical paint.
    let dirty = true;
    const resize = () => {
      const rect = canvas.getBoundingClientRect();
      const dpr = Math.min(window.devicePixelRatio || 1, 1.5);
      width = Math.max(1, rect.width);
      height = Math.max(1, rect.height);
      const pixelWidth = Math.round(width * dpr);
      const pixelHeight = Math.round(height * dpr);
      if (canvas.width !== pixelWidth || canvas.height !== pixelHeight) {
        canvas.width = pixelWidth;
        canvas.height = pixelHeight;
        dirty = true;
      }
      ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
      if (dirty) kick();
    };
    const draw = (time: number) => {
      frame = 0;
      if (time - lastPaint < 1000 / 36) { frame = window.requestAnimationFrame(draw); return; }
      lastPaint = time;
      dirty = false;
      const target = playing ? visualEnergyRef.current : 0;
      let energy = auroraEnergyRef.current;
      energy += (target - energy) * (target > energy ? 0.16 : 0.035);
      auroraEnergyRef.current = energy;
      const t = time * 0.00015;
      ctx.clearRect(0, 0, width, height);
      ctx.globalCompositeOperation = 'screen';
      const palette = AURORA_PALETTES[visualPalette] ?? AURORA_PALETTES.forest;
      const wash = ctx.createRadialGradient(width * (0.48 + Math.sin(t) * 0.06), height * 0.5, 2, width * 0.5, height * 0.55, width * 0.7);
      wash.addColorStop(0, `rgba(${palette.wash.join(',')},${0.18 + energy * 0.15})`);
      wash.addColorStop(0.48, 'rgba(82,54,112,.10)');
      wash.addColorStop(1, 'rgba(7,12,26,0)');
      ctx.fillStyle = wash;
      ctx.fillRect(0, 0, width, height);

      const curtains = [
        { color: palette.curtains[0], x: -0.08, y: 0.42, amp: 19, phase: 0.2, band: 3 },
        { color: palette.curtains[1], x: 0.16, y: 0.55, amp: 23, phase: 1.8, band: 8 },
        { color: palette.curtains[2], x: 0.38, y: 0.38, amp: 21, phase: 3.7, band: 15 },
        { color: palette.curtains[3], x: 0.62, y: 0.53, amp: 24, phase: 5.2, band: 23 },
        { color: palette.curtains[4], x: 0.82, y: 0.43, amp: 18, phase: 6.8, band: 31 },
      ];
      for (const curtain of curtains) {
        const bandEnergy = visualSpectrumRef.current[curtain.band] ?? energy;
        const intensity = Math.min(1, energy * 0.58 + bandEnergy * 0.62);
        const drift = t * (0.7 + intensity * 1.5) + curtain.phase;
        const centerY = height * curtain.y + Math.sin(drift) * 10;
        const centerX = width * curtain.x;
        const span = width * 0.40;
        const amplitude = curtain.amp * (0.6 + intensity * 1.1);
        const thickness = height * (0.28 + intensity * 0.13);
        const gradient = ctx.createLinearGradient(0, centerY - thickness, 0, centerY + thickness);
        gradient.addColorStop(0, `rgba(${curtain.color.join(',')},0)`);
        gradient.addColorStop(0.36, `rgba(${curtain.color.join(',')},${0.09 + intensity * 0.12})`);
        gradient.addColorStop(0.5, `rgba(${curtain.color.join(',')},${0.16 + intensity * 0.22})`);
        gradient.addColorStop(0.64, `rgba(${curtain.color.join(',')},${0.08 + intensity * 0.1})`);
        gradient.addColorStop(1, `rgba(${curtain.color.join(',')},0)`);
        ctx.fillStyle = gradient;
        ctx.filter = 'blur(12px)';
        ctx.beginPath();
        const steps = 18;
        for (let i = 0; i <= steps; i++) {
          const u = i / steps;
          const x = centerX - span / 2 + u * span;
          const y = centerY + Math.sin(u * 6.2 + drift) * amplitude + Math.sin(u * 12 + drift * 0.7) * amplitude * 0.24;
          if (i === 0) ctx.moveTo(x, y - thickness);
          else ctx.lineTo(x, y - thickness);
        }
        for (let i = steps; i >= 0; i--) {
          const u = i / steps;
          const x = centerX - span / 2 + u * span;
          const y = centerY + Math.sin(u * 6.2 + drift) * amplitude + Math.sin(u * 12 + drift * 0.7) * amplitude * 0.24;
          ctx.lineTo(x, y + thickness);
        }
        ctx.closePath();
        ctx.fill();
      }
      ctx.filter = 'none';
      // Fine suspended lights add scale and richness without turning into a graph.
      for (let i = 0; i < 34; i++) {
        const seed = i * 127.1;
        const x = ((seed * 0.618033) % 1) * width;
        const y = height * (0.17 + ((seed * 0.3721) % 1) * 0.66);
        const twinkle = 0.18 + 0.42 * (0.5 + 0.5 * Math.sin(t * 5 + i * 2.13)) + energy * 0.25;
        const radius = 0.45 + ((i * 7) % 4) * 0.22;
        ctx.fillStyle = `rgba(${palette.mote.join(',')},${twinkle})`;
        ctx.shadowColor = `rgba(${palette.mote.join(',')},.8)`;
        ctx.shadowBlur = 5 + energy * 9;
        ctx.beginPath();
        ctx.arc(x, y, radius, 0, Math.PI * 2);
        ctx.fill();
      }
      ctx.shadowBlur = 0;
      ctx.globalCompositeOperation = 'source-over';
      // R28: no live effects → one still picture per change, no animation loop.
      if (liveEffectsEnabled() && onScreen && (playing || energy > 0.004)) frame = window.requestAnimationFrame(draw);
    };
    function kick() {
      if (!frame) frame = window.requestAnimationFrame(draw);
    }
    resize();
    const observer = new ResizeObserver(resize);
    observer.observe(canvas);
    const visibility = typeof IntersectionObserver === 'function'
      ? new IntersectionObserver((entries) => {
          onScreen = entries.some((entry) => entry.isIntersecting);
          if (onScreen && (dirty || playing || auroraEnergyRef.current > 0.004)) kick();
        })
      : null;
    visibility?.observe(canvas);
    return () => {
      if (frame) window.cancelAnimationFrame(frame);
      observer.disconnect();
      visibility?.disconnect();
    };
  }, [playing, visualPalette]);

  // ── sleep timer ───────────────────────────────────────────────────────────
  useEffect(() => {
    if (!playing || sleepMinutes <= 0) {
      setSleepLeft(0);
      return;
    }
    setSleepLeft(sleepMinutes * 60);
    const timer = window.setInterval(() => {
      setSleepLeft((left) => {
        if (left <= 1) {
          window.clearInterval(timer);
          setPlaying(false);
          void audioController.stop();
          return 0;
        }
        return left - 1;
      });
    }, 1000);
    return () => window.clearInterval(timer);
  }, [playing, sleepMinutes]);

  // ── breathing pacer (stateless clock, so a slow frame cannot drift) ───────
  useEffect(() => {
    if (!breathing) return;
    breathStartRef.current = Date.now();
    lastPhaseRef.current = '';

    let frame = 0;
    const tick = () => {
      const state = breathStateAt(pattern, Date.now() - breathStartRef.current);
      setBreath(state);
      const key = `${state.cycles}:${state.stepIndex}`;
      if (lastPhaseRef.current !== key) {
        lastPhaseRef.current = key;
        // A soft cue on each phase change; 396 Hz settles, 528 Hz lifts.
        audioController.cue(state.phase === 'inhale' ? 528 : state.phase === 'exhale' ? 396 : 330, 0.35, 0.1);
      }
      frame = window.requestAnimationFrame(tick);
    };
    frame = window.requestAnimationFrame(tick);
    return () => window.cancelAnimationFrame(frame);
  }, [breathing, pattern]);

  // ── handlers ──────────────────────────────────────────────────────────────
  const toggleLayer = (id: LayerId) => {
    setMix((prev) => {
      const next = { ...prev };
      if (next[id]) delete next[id];
      else next[id] = 0.4;
      return normalizeMix(next);
    });
  };

  const setLevel = (id: LayerId, level: number) => {
    setMix((prev) => normalizeMix({ ...prev, [id]: level }));
  };

  const applyProfile = (profileIdValue: string) => {
    const profile = SOUND_PROFILES.find((p) => p.id === profileIdValue);
    if (!profile) return;
    setMix(normalizeMix(profile.mix));
    setPlaying(true);
  };

  const clearAll = useCallback(() => {
    setMix({});
    setPlaying(false);
    void audioController.stop();
  }, []);

  const togglePlay = () => {
    if (playing) {
      setPlaying(false);
      void audioController.stop();
      return;
    }
    if (layerCount === 0) {
      applyProfile('deep');
      return;
    }
    setPlaying(true);
  };

  // Cinema mode drives the same engine through a window command.
  useEffect(() => {
    const onCommand = (event: Event) => {
      const detail = (event as CustomEvent<SoundCommand>).detail;
      if (!detail) return;
      event.preventDefault();
      if (detail.type === 'stop') {
        setMix({});
        setPlaying(false);
        return;
      }
      const profile = SOUND_PROFILES.find((p) => p.id === detail.profileId);
      if (profile) {
        setMix(normalizeMix(profile.mix));
        setPlaying(true);
      }
    };
    window.addEventListener(SOUND_COMMAND_EVENT, onCommand);
    return () => window.removeEventListener(SOUND_COMMAND_EVENT, onCommand);
  }, []);

  const ringRadius = 34;
  const ringCircumference = 2 * Math.PI * ringRadius;

  return (
    <section aria-labelledby="sound-studio-title" className={`sound-studio-root space-y-3 ${playing ? 'is-playing' : ''}`}>
      <div className={`sound-console ${playing ? 'is-playing' : ''}`}>
        <div className="sound-console__head">
          <div className="sound-console__identity">
            <span className="sound-console__glyph"><Waves aria-hidden="true" /></span>
            <div><h3 id="sound-studio-title">فضای صوتی تمرکز (آفلاین)</h3><p>میکس آفلاین · {layerCount ? `${layerCount} لایه` : 'آمادهٔ پخش'}</p></div>
          </div>
          <div className="sound-console__head-actions">
            <span className={`sound-console__status ${playing ? 'is-live' : ''}`}><i />{playing ? 'در حال پخش' : layerCount ? 'آماده' : 'خاموش'}</span>
            {layerCount > 0 && <button type="button" className="sound-console__clear" onClick={clearAll}>پاک‌سازی</button>}
          </div>
        </div>
        <div ref={visualRef} data-palette={visualPalette} className="sound-console__visual soundscape-visual" aria-hidden="true">
          <div className="soundscape-visual__aurora soundscape-visual__aurora--mint" /><div className="soundscape-visual__aurora soundscape-visual__aurora--violet" />
          <div className="soundscape-visual__meta"><span>{playing ? 'SOUND IN MOTION / LIVE' : 'SOUND IN MOTION / READY'}</span><i>{String(layerCount).padStart(2,'0')} LAYERS</i></div>
          <canvas ref={visualCanvasRef} data-palette={visualPalette} className="soundscape-visual__field" aria-hidden="true" />
          <div className="soundscape-visual__grain" />
          <div className="soundscape-visual__foot"><span>AMBIENT · LIVE RESPONSE</span></div>
        </div>
        <div className="sound-console__controls">
          <button type="button" onClick={togglePlay} className="sound-console__play" aria-label={playing ? 'توقف صدا' : 'پخش ترکیب'}>{playing ? <Pause aria-hidden="true" /> : <Play aria-hidden="true" />}<span>{playing ? 'توقف' : 'پخش'}</span></button>
          <label className="sound-console__master"><span className="sound-console__master-label"><Volume2 aria-hidden="true" /> حجم میکس</span><input type="range" min={0} max={100} step={5} value={Math.round(master * 100)} onChange={(event) => setMaster(Number(event.target.value) / 100)} aria-label="صدای کلی" className="sound-range min-h-11 min-w-0 flex-1 accent-[var(--accent)]" /><Numeric value={Math.round(master * 100)} variant="geo" className="sound-console__volume-value" /></label>
        </div>
      </div>
      <p className="sound-console__engine-note">{audioController.isNative ? 'پخش اندروید از سرویس استفاده می‌کند؛ عملکرد پس‌زمینه به محدودیت‌های گوشی بستگی دارد.' : 'موتور مرورگر: صدا تا وقتی این صفحه باز است پخش می‌شود.'}</p>
      {playbackError && <p role="alert" className="text-xs text-[var(--danger)]">پخش صدا شروع نشد؛ دوباره تلاش کنید و صدای دستگاه را بررسی کنید.</p>}

      {/* Profiles */}
      <div className="no-scrollbar -mx-1 flex gap-1.5 overflow-x-auto px-1">
        {SOUND_PROFILES.map((profile) => (
          <button
            key={profile.id}
            type="button"
            onClick={() => applyProfile(profile.id)}
            aria-pressed={activeProfileId === profile.id}
            className={`sound-profile-card min-h-11 shrink-0 rounded-xl border border-[var(--border)] px-3 py-1.5 text-start transition-colors hover:border-[var(--accent-fg)]/50 ${activeProfileId === profile.id ? 'is-selected' : ''}`}
          >
            <span className="block text-xs font-medium text-[var(--text)]">{profile.label}</span>
            <span className="block text-xs text-[var(--text-2)]">{profile.hint}</span>
          </button>
        ))}
      </div>

      <div className="sound-sleep-panel">
        <div className="sound-sleep-panel__dial" role="img" aria-label={sleepLeft > 0 ? `زمان باقی‌مانده ${formatSleepRemaining(sleepLeft)}` : sleepMinutes > 0 ? `تایمر ${sleepMinutes} دقیقه` : 'تایمر خواب خاموش'}>
          <svg viewBox="0 0 54 54" aria-hidden="true"><circle cx="27" cy="27" r="23" /><circle className="sound-sleep-panel__progress" cx="27" cy="27" r="23" style={{ strokeDashoffset: 144.5 * (1 - sleepProgress) }} /></svg>
          <span>{sleepLeft > 0 ? formatSleepRemaining(sleepLeft) : sleepMinutes > 0 ? `${sleepMinutes}د` : '∞'}</span>
        </div>
        <div className="sound-sleep-panel__body">
          <div className="sound-sleep-panel__heading"><strong>تایمر خواب</strong><small>{sleepLeft > 0 ? 'تا توقف خودکار صدا' : 'مدت پخش را انتخاب کن'}</small></div>
          <div className="sound-sleep-panel__presets">{SLEEP_TIMER_PRESETS.map((minutes) => <button key={minutes} type="button" onClick={() => setSleepMinutes(minutes)} aria-pressed={sleepMinutes === minutes}>{minutes === 0 ? 'خاموش' : `${minutes} دقیقه`}</button>)}</div>
        </div>
      </div>

      <details className="sound-mixer-details">
        <summary>میکسر لایه‌ها <span>{layerCount} فعال از {LAYERS.length}</span></summary>
        <div className="sound-mixer-details__body">
          {(['nature', 'noise', 'tone'] as LayerKind[]).map((kind) => {
            const groupLayers = LAYERS.filter((layer) => layer.kind === kind);
            const activeInGroup = groupLayers.filter((layer) => (mix[layer.id] ?? 0) > 0).length;
            const GroupIcon = kind === 'nature' ? Leaf : kind === 'noise' ? Waves : Radio;
            return <section key={kind} className={`sound-layer-group sound-layer-group--${kind}`}>
              <header className="sound-layer-group__head"><span className="sound-layer-group__mark"><GroupIcon aria-hidden="true" /></span><div><h4>{KIND_LABEL[kind]}</h4><p>{kind === 'nature' ? 'بافت‌های ضبط‌شده' : kind === 'noise' ? 'طیف نویز' : 'تون‌های پایدار'}</p></div><span className="sound-layer-group__count">{activeInGroup}<i>/{groupLayers.length}</i></span></header>
              <div className="sound-layer-group__items">{groupLayers.map((layer, index) => {
                const level = mix[layer.id] ?? 0;
                return <div key={layer.id} className={`sound-layer-row ${level > 0 ? 'is-on' : ''}`} style={{ '--layer-index': index } as React.CSSProperties}>
                  <button type="button" onClick={() => toggleLayer(layer.id)} aria-pressed={level > 0} aria-label={`${layer.label} — ${level > 0 ? 'روشن' : 'خاموش'}`} className="sound-layer-toggle"><i aria-hidden="true" /><span>{layer.label}</span><small><span>{level > 0 ? 'روشن' : 'خاموش'}</span><b className="sound-layer-mini-meter" aria-hidden="true"><i /><i /><i /></b></small></button>
                  <div className="sound-layer-control"><input type="range" min={0} max={100} step={5} value={Math.round(level * 100)} onChange={(event) => setLevel(layer.id, Number(event.target.value) / 100)} aria-label={`سطح ${layer.label}`} className="sound-layer-range" style={{ '--level': `${Math.round(level * 100)}%` } as React.CSSProperties} /><Numeric value={Math.round(level * 100)} variant="geo" className="sound-layer-value" /></div>
                </div>;
              })}</div>
            </section>;
          })}
        </div>
      </details>

      <p className="text-xs leading-4 text-[var(--text-3)]">
        باران، موج، باد، پرندگان، آتش و کافه ضبط‌شده و همراه برنامه‌اند؛ نویز و تُن ساخته می‌شوند. «بیت دوگوشی» به هدفون نیاز دارد و اثر درمانی ثابت‌شده‌ای ادعا نمی‌شود. با صدای کم شروع کنید. تایمر خواب به صفحه وابسته است و در پس‌زمینه ممکن است دیر متوقف کند. منابع و مجوزها در گزارش نسخه و بخش منابع صدا ثبت شده‌اند.
      </p>

      <details className="text-xs leading-5 text-[var(--text-3)]"><summary className="min-h-11 cursor-pointer py-3 text-[var(--text-2)]">منابع صداها</summary><p>ضبط‌ها از پروژهٔ Blanket هستند: باران alex36917 و موج Luftrum با مجوز CC BY؛ باد felix.blume و پرندگان kvgarlic با CC0؛ آتش ezwa و کافه stephan بنا بر فهرست Blanket در مالکیت عمومی‌اند. نسخهٔ دقیق مجوز CC BY در فهرست Blanket مشخص نشده و صفحات اصلی در این محیط مستقل بررسی نشده‌اند.</p><p dir="ltr" className="mt-2 break-all">https://github.com/rafaelmardojai/blanket/blob/2eaca9ba5a1b624adf90b6ccee1008efc46f0273/SOUNDS_LICENSING.md</p><p dir="ltr" className="break-all">https://freesound.org/people/alex36917/sounds/524605/ · https://freesound.org/people/Luftrum/sounds/48412/</p><p>فهرست کامل منابع و هش فایل‌ها در sounds/CREDITS.txt همراه برنامه است.</p></details>
      {/* Breathing pacer */}
      <div className="border-t border-[var(--border)] pt-3">
        <div className="flex items-center justify-between">
          <span className="inline-flex items-center gap-1.5 text-[10.5px] font-medium text-[var(--text-2)]">
            <Waves className="h-3 w-3 text-[var(--accent-fg)]" />
            پیسر تنفس (خودآگاهی)
          </span>
          <button
            type="button"
            onClick={() => setBreathing((v) => !v)}
            className="min-h-11 min-w-11 text-xs font-medium text-[var(--accent-fg)]"
          >
            {breathing ? 'پایان' : 'شروع'}
          </button>
        </div>

        <div className="no-scrollbar mt-1.5 flex gap-1.5 overflow-x-auto">
          {BREATH_PATTERNS.map((p) => (
            <button
              key={p.id}
              type="button"
              onClick={() => {
                setPatternId(p.id);
                setBreath(breathStateAt(p, 0));
              }}
              aria-pressed={p.id === patternId}
              className={`min-h-11 shrink-0 rounded-full border px-2 py-2 text-xs transition-colors ${
                p.id === patternId
                  ? 'border-[var(--accent)] text-[var(--text)]'
                  : 'border-[var(--border)] text-[var(--text-3)]'
              }`}
            >
              {p.label}
            </button>
          ))}
        </div>

        <div className="mt-2 flex items-center gap-3">
          <div className="relative h-[84px] w-[84px] shrink-0">
            <svg viewBox="0 0 84 84" className="h-full w-full -rotate-90">
              <circle cx="42" cy="42" r={ringRadius} fill="none" stroke="var(--border)" strokeWidth="3" />
              <circle
                cx="42"
                cy="42"
                r={ringRadius}
                fill="none"
                stroke="var(--accent)"
                strokeWidth="3"
                strokeLinecap="round"
                strokeDasharray={ringCircumference}
                strokeDashoffset={ringCircumference * (1 - (breathing ? breath.progress : 0))}
                style={{ transition: 'stroke-dashoffset 120ms linear' }}
              />
            </svg>
            <div className="absolute inset-0 flex flex-col items-center justify-center">
              <Numeric
                value={breathing ? breath.secondsLeft : patternDuration(pattern)}
                variant="display"
                className="text-[16px] font-bold text-[var(--text)]"
              />
              <span className="text-xs text-[var(--text-3)]">
                {breathing ? PHASE_LABEL[breath.phase] : 'ثانیه'}
              </span>
            </div>
          </div>

          <div className="min-w-0 flex-1 text-xs leading-4 text-[var(--text-3)]">
            <p className="text-[var(--text-2)]">{pattern.hint}</p>
            <p className="mt-0.5">
              چرخهٔ کامل: <Numeric value={patternDuration(pattern)} variant="geo" /> ثانیه
              {breathing && (
                <>
                  {' · '}
                  <Numeric value={breath.cycles} variant="geo" /> چرخه
                </>
              )}
            </p>
            <p className="mt-0.5">
              {breathing
                ? 'با نشانه‌های صوتی نرم همراه است؛ شانه‌ها را رها کن.'
                : 'یک الگو را انتخاب و شروع کن؛ هر مرحله با یک تُن نرم اعلام می‌شود.'}
            </p>
          </div>
        </div>
      </div>
    </section>
  );
}
