import { oklchToHex } from '@/lib/theme';
import { getLiveState, subscribeLive, type LiveState } from '@/lib/liveMotion';

/**
 * The shell's aurora field (R32): the three drifting glows and the calm centre of
 * the living backdrop, drawn into ONE quarter-resolution canvas.
 *
 * Before: three aurora boxes, a vignette, the atmosphere and the grain were each
 * a composited full-screen layer (the auroras held by will-change and their held
 * animations, the rest by overlap). The GPU blended about nine viewports of
 * translucent layers on every scroll frame, moving or not (measured in R26 and
 * R32). Now the glows are one small texture the compositor scales up: soft
 * gradients lose nothing at a quarter of the resolution, and the field costs one
 * layer.
 *
 * The drift follows the old keyframes (same paths, periods and scales). It draws
 * only while the user reads (awake: 15 fps, drowsy: 8 fps) and freezes in place
 * while they scroll or touch (lib/liveMotion), for reduced motion, the light
 * motion level and in the background.
 */

interface Blob {
  /** Centre and radii in vmax units, relative to the viewport (physical, not logical, sides). */
  cx: (w: number, h: number, vmax: number) => number;
  cy: (w: number, h: number, vmax: number) => number;
  rx: number;
  ry: number;
  stops: Array<[number, number]>; // [offset, alpha]
  color: 'sig' | 'accent' | 'deep';
  /** Keyframes: [t, dx(vmax), dy(vmax), scale]; played alternate, eased. */
  path: Array<[number, number, number, number]>;
  period: number; // seconds per direction (ultra uses `fast`)
  fast: number;
}

// Geometry of the former CSS boxes (dir=rtl: inline-start is the right edge).
const BLOBS: Blob[] = [
  { color: 'sig', rx: 43, ry: 35, stops: [[0, 0.17], [0.55, 0.06], [1, 0]],
    cx: (w, _h, v) => w - 25 * v, cy: (_w, _h, v) => 1 * v,
    path: [[0, 0, 0, 1], [0.5, 9, 5, 1.08], [1, -5, 9, 0.96]], period: 26, fast: 18 },
  { color: 'accent', rx: 39, ry: 32, stops: [[0, 0.13], [0.7, 0], [1, 0]],
    cx: (_w, _h, v) => 13 * v, cy: (_w, h, v) => h - 2 * v,
    path: [[0, 0, 0, 1], [0.5, -10, -6, 1.12], [1, 4, -11, 0.94]], period: 32, fast: 23 },
  { color: 'deep', rx: 32, ry: 27, stops: [[0, 0.26], [0.72, 0], [1, 0]],
    cx: (_w, _h, v) => 2 * v, cy: (_w, h, v) => 0.26 * h + 27 * v,
    path: [[0, 0, 0, 1], [1, -16, 12, 1]], period: 38, fast: 27 },
];

const SCALE = 4; // CSS px per canvas px

const ease = (t: number) => t * t * (3 - 2 * t);

/** Offset and scale of a blob at time `seconds` (alternate playback). */
export function driftAt(blob: Pick<Blob, 'path' | 'period'>, seconds: number): { dx: number; dy: number; s: number } {
  const cycle = (seconds / blob.period) % 2;
  const t = cycle <= 1 ? cycle : 2 - cycle;
  const path = blob.path;
  let i = 0;
  while (i < path.length - 2 && t > path[i + 1][0]) i++;
  const [t0, x0, y0, s0] = path[i];
  const [t1, x1, y1, s1] = path[i + 1];
  const k = ease(Math.min(1, Math.max(0, (t - t0) / Math.max(1e-6, t1 - t0))));
  return { dx: x0 + (x1 - x0) * k, dy: y0 + (y1 - y0) * k, s: s0 + (s1 - s0) * k };
}

type Rgb = readonly [number, number, number];

function rgba(color: Rgb, alpha: number): string {
  return `rgba(${color[0]}, ${color[1]}, ${color[2]}, ${alpha.toFixed(3)})`;
}

/** Parses a computed colour (hex or rgb()) into channels; anything else keeps the fallback. */
export function parseColor(value: string, fallback: Rgb): Rgb {
  const v = value.trim();
  const hex = /^#?([0-9a-f]{3}|[0-9a-f]{6})$/i.exec(v);
  if (hex) {
    const h = hex[1].length === 3 ? hex[1].split('').map((c) => c + c).join('') : hex[1];
    const n = parseInt(h, 16);
    return [(n >> 16) & 255, (n >> 8) & 255, n & 255];
  }
  const rgb = /^rgba?\(\s*([\d.]+)[,\s]+([\d.]+)[,\s]+([\d.]+)/i.exec(v);
  if (rgb) return [Math.round(Number(rgb[1])), Math.round(Number(rgb[2])), Math.round(Number(rgb[3]))];
  return fallback;
}

const fromOklch = (l: number, c: number, h: number): Rgb => parseColor(oklchToHex({ l, c, h }), [124, 92, 255]);

/**
 * Drift frame interval (ms) for a live phase; 0 = hold still. The aurora moves a
 * few pixels a second, so it never needs more than 15 fps, and it freezes during
 * any interaction (the GPU belongs to the scroll or the tap).
 */
export function auroraInterval(live: LiveState): number {
  if (live.scrolling || live.phase === 'hold' || live.phase === 'rest') return 0;
  return live.phase === 'awake' ? 1000 / 15 : 1000 / 8;
}

export interface AuroraField {
  /** Re-reads the section and accent colours (room or theme change) and redraws once. */
  recolor(): void;
  dispose(): void;
}

export function createAuroraField(canvas: HTMLCanvasElement, host: HTMLElement): AuroraField | null {
  if (typeof window === 'undefined' || /jsdom/i.test(navigator.userAgent)) return null;
  const ctx = canvas.getContext('2d', { alpha: true });
  if (!ctx) return null;
  const context: CanvasRenderingContext2D = ctx;

  let colors: Record<'sig' | 'accent' | 'deep' | 'bg', Rgb> = {
    sig: fromOklch(0.74, 0.125, 292), accent: fromOklch(0.6, 0.2, 285), deep: fromOklch(0.44, 0.085, 292), bg: [10, 10, 12],
  };
  let w = 0, h = 0;
  let raf = 0;
  let timer: ReturnType<typeof setTimeout> | null = null;
  let live: LiveState = getLiveState();
  let lastDraw = 0;
  let clock = 0; // seconds of drift actually played (frozen while held)
  let lastTick = 0;
  const media = window.matchMedia?.('(prefers-reduced-motion: reduce)');
  const still = () => media?.matches === true || document.documentElement.getAttribute('data-motion') === 'standard';
  const ultra = () => document.documentElement.getAttribute('data-motion') === 'ultra';

  const readColors = () => {
    const style = getComputedStyle(host);
    const root = getComputedStyle(document.documentElement);
    const hue = Number.parseFloat(style.getPropertyValue('--sig-h'));
    const h0 = Number.isFinite(hue) ? hue : 292;
    colors = {
      sig: fromOklch(0.74, 0.125, h0),
      deep: fromOklch(0.44, 0.085, h0),
      accent: parseColor(root.getPropertyValue('--accent'), colors.accent),
      bg: parseColor(root.getPropertyValue('--bg'), colors.bg),
    };
  };

  const size = () => {
    const cw = Math.max(48, Math.round(window.innerWidth / SCALE));
    const ch = Math.max(96, Math.round(window.innerHeight / SCALE));
    if (cw !== canvas.width) canvas.width = cw;
    if (ch !== canvas.height) canvas.height = ch;
    w = cw; h = ch;
  };

  const draw = () => {
    const vmax = Math.max(w, h) / 100;
    context.setTransform(1, 0, 0, 1, 0, 0);
    context.globalCompositeOperation = 'source-over';
    context.clearRect(0, 0, w, h);
    for (const blob of BLOBS) {
      const period = ultra() ? blob.fast : blob.period;
      const d = driftAt({ path: blob.path, period }, clock);
      const cx = blob.cx(w, h, vmax) + d.dx * vmax;
      const cy = blob.cy(w, h, vmax) + d.dy * vmax;
      const rx = blob.rx * vmax * d.s;
      const ry = blob.ry * vmax * d.s;
      const color = colors[blob.color];
      context.setTransform(rx / ry, 0, 0, 1, cx, cy);
      const g = context.createRadialGradient(0, 0, 0, 0, 0, ry);
      blob.stops.forEach(([offset, alpha]) => g.addColorStop(offset, rgba(color, alpha)));
      context.fillStyle = g;
      context.beginPath();
      context.arc(0, 0, ry, 0, Math.PI * 2);
      context.fill();
    }
    // The calm centre: the reading column stays dark, the edges carry colour.
    context.setTransform(1.2 * w / (0.7 * h), 0, 0, 1, w / 2, h * 0.46);
    const v = context.createRadialGradient(0, 0, 0, 0, 0, 0.7 * h);
    v.addColorStop(0, rgba(colors.bg, 0.62));
    v.addColorStop(0.78, rgba(colors.bg, 0));
    v.addColorStop(1, rgba(colors.bg, 0));
    context.fillStyle = v;
    context.fillRect(-w, -h, 3 * w, 3 * h);
    context.setTransform(1, 0, 0, 1, 0, 0);
  };

  const stop = () => {
    if (raf) { cancelAnimationFrame(raf); raf = 0; }
    if (timer !== null) { clearTimeout(timer); timer = null; }
  };

  const loop = (now: number) => {
    raf = 0;
    const interval = still() ? 0 : auroraInterval(live);
    if (!interval) { lastTick = 0; return; }
    const dt = lastTick ? Math.min(0.25, (now - lastTick) / 1000) : 0;
    lastTick = now;
    clock += dt;
    if (now - lastDraw >= interval - 2) { lastDraw = now; draw(); }
    timer = setTimeout(() => { timer = null; raf = requestAnimationFrame(loop); }, Math.max(0, interval - 4));
  };

  const wake = () => {
    stop();
    lastTick = 0;
    raf = requestAnimationFrame(loop);
  };

  const unsubscribe = subscribeLive((next) => { live = next; wake(); });
  const onResize = () => { size(); draw(); };
  window.addEventListener('resize', onResize, { passive: true });
  const onMotionChange = () => { draw(); wake(); };
  media?.addEventListener?.('change', onMotionChange);

  readColors();
  size();
  draw();
  wake();

  return {
    recolor() {
      // The section's hue is applied by CSS on the next style pass: read it after the frame.
      requestAnimationFrame(() => { readColors(); draw(); });
    },
    dispose() {
      stop();
      unsubscribe();
      window.removeEventListener('resize', onResize);
      media?.removeEventListener?.('change', onMotionChange);
    },
  };
}
