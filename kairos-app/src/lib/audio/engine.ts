import { getAudioContext, getSharedAnalyser } from '../audioContext';
import { fillNoise, type NoiseColor } from './noise';
import { normalizeMix, type LayerId, type SoundMix } from './layers';

/**
 * The Sound Studio engine.
 *
 * One graph, one master gain, one teardown path. Every layer is built from
 * oscillators and generated noise buffers — nothing is downloaded, nothing is
 * licensed, and stopping really stops (sources are stopped and disconnected, so
 * a long session cannot leak nodes into a WebView that only allows a handful of
 * audio contexts).
 */

interface LayerHandle {
  gain: GainNode;
  sources: AudioScheduledSourceNode[];
  timers: number[];
}

function noiseSource(ctx: AudioContext, color: NoiseColor): AudioBufferSourceNode {
  const seconds = 4;
  const buffer = ctx.createBuffer(1, Math.floor(ctx.sampleRate * seconds), ctx.sampleRate);
  fillNoise(buffer.getChannelData(0), color, color === 'brown' ? 7 : color === 'pink' ? 13 : 29);

  const source = ctx.createBufferSource();
  source.buffer = buffer;
  source.loop = true;
  return source;
}

/** A slow sine LFO wired into an AudioParam (gain or filter frequency). */
function lfo(ctx: AudioContext, param: AudioParam, frequency: number, depth: number, sources: AudioScheduledSourceNode[]) {
  const osc = ctx.createOscillator();
  const amount = ctx.createGain();
  osc.frequency.value = frequency;
  osc.type = 'sine';
  amount.gain.value = depth;
  osc.connect(amount).connect(param);
  osc.start();
  sources.push(osc);
  return osc;
}

interface ChainParts {
  input: AudioNode[];
  output: AudioNode;
}

function buildLayer(ctx: AudioContext, id: LayerId, handleTimers: number[], modulators: AudioScheduledSourceNode[]): ChainParts {
  switch (id) {
    case 'rain': {
      const source = noiseSource(ctx, 'white');
      const band = ctx.createBiquadFilter();
      band.type = 'highpass';
      band.frequency.value = 1200;
      const soft = ctx.createBiquadFilter();
      soft.type = 'lowpass';
      soft.frequency.value = 7800;
      source.connect(band).connect(soft);
      lfo(ctx, soft.frequency, 0.12, 900, modulators);
      return { input: [source], output: soft };
    }

    case 'ocean': {
      const source = noiseSource(ctx, 'brown');
      const low = ctx.createBiquadFilter();
      low.type = 'lowpass';
      low.frequency.value = 620;
      const swell = ctx.createGain();
      swell.gain.value = 0.55;
      lfo(ctx, swell.gain, 0.08, 0.4, modulators);
      source.connect(low).connect(swell);
      return { input: [source], output: swell };
    }

    case 'wind': {
      const source = noiseSource(ctx, 'pink');
      const band = ctx.createBiquadFilter();
      band.type = 'bandpass';
      band.frequency.value = 500;
      band.Q.value = 0.9;
      lfo(ctx, band.frequency, 0.05, 320, modulators);
      source.connect(band);
      return { input: [source], output: band };
    }

    case 'fire': {
      const source = noiseSource(ctx, 'brown');
      const low = ctx.createBiquadFilter();
      low.type = 'lowpass';
      low.frequency.value = 1100;
      source.connect(low);

      // Crackles: short bursts of filtered noise, scheduled at human-random gaps.
      const crackle = () => {
        const burst = noiseSource(ctx, 'white');
        const gain = ctx.createGain();
        const band = ctx.createBiquadFilter();
        band.type = 'bandpass';
        band.frequency.value = 2400 + Math.random() * 1800;
        band.Q.value = 1.6;
        burst.connect(band).connect(gain);
        gain.connect(low);
        const now = ctx.currentTime;
        gain.gain.setValueAtTime(0.0001, now);
        gain.gain.exponentialRampToValueAtTime(0.6 + Math.random() * 0.5, now + 0.01);
        gain.gain.exponentialRampToValueAtTime(0.0001, now + 0.06 + Math.random() * 0.09);
        burst.start(now);
        burst.stop(now + 0.2);
        handleTimers.push(
          window.setTimeout(crackle, 180 + Math.random() * 900) as unknown as number
        );
      };
      handleTimers.push(window.setTimeout(crackle, 400) as unknown as number);

      return { input: [source], output: low };
    }

    case 'forest': {
      const source = noiseSource(ctx, 'pink');
      const leaves = ctx.createBiquadFilter();
      leaves.type = 'bandpass';
      leaves.frequency.value = 3200;
      leaves.Q.value = 0.7;
      source.connect(leaves);
      lfo(ctx, leaves.frequency, 0.09, 700, modulators);

      return { input: [source], output: leaves };
    }

    case 'cafe': {
      const source = noiseSource(ctx, 'pink');
      const low = ctx.createBiquadFilter();
      low.type = 'lowpass';
      low.frequency.value = 780;
      const murmur = ctx.createGain();
      murmur.gain.value = 0.7;
      lfo(ctx, murmur.gain, 0.21, 0.25, modulators);
      source.connect(low).connect(murmur);
      return { input: [source], output: murmur };
    }

    case 'brown':
    case 'pink':
    case 'white': {
      const source = noiseSource(ctx, id);
      return { input: [source], output: source };
    }

    case 'drone': {
      const a = ctx.createOscillator();
      const b = ctx.createOscillator();
      a.type = 'sine';
      b.type = 'triangle';
      a.frequency.value = 110;
      b.frequency.value = 110.7;
      const low = ctx.createBiquadFilter();
      low.type = 'lowpass';
      low.frequency.value = 420;
      a.connect(low);
      b.connect(low);
      a.start();
      b.start();
      return { input: [a, b], output: low };
    }

    case 'stream': {
      const source = noiseSource(ctx, 'brown');
      const band = ctx.createBiquadFilter();
      band.type = 'bandpass';
      band.frequency.value = 900;
      band.Q.value = 0.45;
      const flow = ctx.createGain();
      flow.gain.value = 0.6;
      lfo(ctx, band.frequency, 0.17, 380, modulators);
      lfo(ctx, flow.gain, 0.11, 0.25, modulators);
      source.connect(band).connect(flow);
      return { input: [source], output: flow };
    }

    case 'night': {
      const source = noiseSource(ctx, 'pink');
      const band = ctx.createBiquadFilter();
      band.type = 'bandpass';
      band.frequency.value = 4200;
      band.Q.value = 5;
      const shimmer = ctx.createGain();
      shimmer.gain.value = 0.24;
      lfo(ctx, band.frequency, 0.09, 650, modulators);
      lfo(ctx, shimmer.gain, 0.13, 0.16, modulators);
      source.connect(band).connect(shimmer);
      return { input: [source], output: shimmer };
    }

    case 'vinyl': {
      const source = noiseSource(ctx, 'pink');
      const low = ctx.createBiquadFilter();
      low.type = 'lowpass';
      low.frequency.value = 5200;
      const texture = ctx.createGain();
      texture.gain.value = 0.24;
      source.connect(low).connect(texture);
      const crackle = () => {
        const click = ctx.createOscillator();
        const gain = ctx.createGain();
        click.type = 'triangle';
        click.frequency.value = 900 + Math.random() * 2600;
        click.connect(gain).connect(texture);
        const now = ctx.currentTime;
        gain.gain.setValueAtTime(0.0001, now);
        gain.gain.exponentialRampToValueAtTime(0.08, now + 0.002);
        gain.gain.exponentialRampToValueAtTime(0.0001, now + 0.018);
        click.start(now);
        click.stop(now + 0.025);
        handleTimers.push(window.setTimeout(crackle, 90 + Math.random() * 900) as unknown as number);
      };
      handleTimers.push(window.setTimeout(crackle, 350) as unknown as number);
      return { input: [source], output: texture };
    }

    case 'space': {
      const a = ctx.createOscillator();
      const b = ctx.createOscillator();
      const c = ctx.createOscillator();
      const filter = ctx.createBiquadFilter();
      const pad = ctx.createGain();
      a.type = 'sine'; b.type = 'triangle'; c.type = 'sine';
      a.frequency.value = 55; b.frequency.value = 82.41; c.frequency.value = 110.3;
      filter.type = 'lowpass'; filter.frequency.value = 540;
      pad.gain.value = 0.23;
      a.connect(filter); b.connect(filter); c.connect(filter);
      filter.connect(pad);
      a.start(); b.start(); c.start();
      lfo(ctx, pad.gain, 0.035, 0.12, modulators);
      lfo(ctx, filter.frequency, 0.025, 160, modulators);
      return { input: [a, b, c], output: pad };
    }

    case 'binaural': {
      // Honest implementation: two pure tones, one per ear. The beat frequency
      // is the difference (10 Hz). Without headphones each ear hears both, so
      // the effect does not exist — the UI says so.
      const left = ctx.createOscillator();
      const right = ctx.createOscillator();
      left.type = 'sine';
      right.type = 'sine';
      left.frequency.value = 200;
      right.frequency.value = 210;

      const panL = ctx.createStereoPanner();
      const panR = ctx.createStereoPanner();
      panL.pan.value = -1;
      panR.pan.value = 1;

      left.connect(panL);
      right.connect(panR);
      left.start();
      right.start();

      const merge = ctx.createGain();
      panL.connect(merge);
      panR.connect(merge);
      return { input: [left, right], output: merge };
    }

    default:
      throw new Error(`unknown layer: ${id}`);
  }
}

class SoundStudioEngine {
  private ctx: AudioContext | null = null;
  private master: GainNode | null = null;
  private limiter: DynamicsCompressorNode | null = null;
  private layers = new Map<LayerId, LayerHandle>();
  private masterLevel = 0.8;

  /** True when the platform can actually make sound. */
  isSupported(): boolean {
    return typeof window !== 'undefined' && Boolean(getAudioContext());
  }

  /**
   * Applies a mix: builds layers that are new, fades layers that changed,
   * tears down layers that were removed. Safe to call on every slider move.
   */
  apply(mix: SoundMix, master = this.masterLevel): void {
    const wanted = normalizeMix(mix);
    this.masterLevel = Math.min(1, Math.max(0, master));

    if (Object.keys(wanted).length === 0) {
      this.stop();
      return;
    }

    const ctx = this.ensureContext();
    if (!ctx || !this.master) return;

    const now = ctx.currentTime;
    this.master.gain.cancelScheduledValues(now);
    // 0.9 → 1.0 of the user's level: the limiter absorbs the peaks, so the
    // slider's top is actually loud instead of politely quiet.
    this.master.gain.setTargetAtTime(Math.max(0.0001, this.masterLevel), now, 0.08);

    // Remove layers that are no longer wanted.
    for (const [id, handle] of [...this.layers.entries()]) {
      if (!(id in wanted)) {
        this.disposeLayer(id, handle);
      }
    }

    // Build or update the rest.
    for (const [id, level] of Object.entries(wanted) as [LayerId, number][]) {
      let handle = this.layers.get(id);
      if (!handle) {
        const timers: number[] = [];
        const modulators: AudioScheduledSourceNode[] = [];
        const parts = buildLayer(ctx, id, timers, modulators);
        const gain = ctx.createGain();
        gain.gain.value = 0.0001;
        // Route the processed output, not the raw source, through the layer fader.
        parts.output.connect(gain);
        // Oscillators start when built; noise buffers must be started here.
        parts.input.forEach((node) => {
          if ('buffer' in node && 'start' in node) (node as AudioBufferSourceNode).start();
        });
        gain.connect(this.master);
        handle = { gain, sources: [...modulators, ...parts.input.filter((n) => 'start' in n) as AudioScheduledSourceNode[]], timers };
        this.layers.set(id, handle);
      }
      handle.gain.gain.cancelScheduledValues(now);
      // 0.24 s time constant: a slider drag becomes a crossfade, never a click.
      handle.gain.gain.setTargetAtTime(Math.max(0.0001, level * 0.95), now, 0.24);
    }
  }

  /** Fades out and tears everything down. */
  stop(fadeSeconds = 0.45): void {
    const ctx = this.ctx;
    const layers = [...this.layers.entries()];
    this.layers.clear();

    if (!ctx) return;
    const now = ctx.currentTime;

    for (const [, handle] of layers) {
      try {
        handle.gain.gain.cancelScheduledValues(now);
        handle.gain.gain.setValueAtTime(Math.max(0.0001, handle.gain.gain.value), now);
        handle.gain.gain.exponentialRampToValueAtTime(0.0001, now + fadeSeconds);
      } catch {
        // already stopped
      }
    }

    window.setTimeout(() => {
      for (const [, handle] of layers) {
        handle.timers.forEach((timer) => window.clearTimeout(timer));
        handle.sources.forEach((source) => {
          try {
            source.stop();
          } catch {
            // already stopped
          }
          try {
            source.disconnect();
          } catch {
            // already disconnected
          }
        });
        try {
          handle.gain.disconnect();
        } catch {
          // already disconnected
        }
      }
    }, Math.round(fadeSeconds * 1000) + 40);
  }

  /** Exposes the live context state so the UI can say "silent" honestly. */
  state(): AudioContextState | 'unsupported' {
    if (!this.ctx) return getAudioContext() ? 'suspended' : 'unsupported';
    return this.ctx.state;
  }

  /** RMS from the actual output path, sampled by the UI only while playing. */
  visualLevel(): number {
    const analyser = getSharedAnalyser();
    if (!analyser || analyser.context.state !== 'running') return 0;
    const samples = new Uint8Array(analyser.fftSize);
    analyser.getByteTimeDomainData(samples);
    let energy = 0;
    for (const sample of samples) {
      const normalized = (sample - 128) / 128;
      energy += normalized * normalized;
    }
    return Math.min(1, Math.sqrt(energy / samples.length) * 3.5);
  }

  /** Called from a real gesture (the play button) — resume and warm the graph. */
  async unlock(): Promise<boolean> {
    const ctx = this.ensureContext();
    if (!ctx) return false;
    if (ctx.state === 'suspended') {
      try {
        await ctx.resume();
      } catch {
        return false;
      }
    }
    return ctx.state === 'running';
  }

  /** Short, gentle cue used by the breathing pacer and phase changes. */
  cue(frequency = 440, seconds = 0.5, level = 0.12): void {
    const ctx = this.ensureContext();
    if (!ctx) return;
    const osc = ctx.createOscillator();
    const gain = ctx.createGain();
    const now = ctx.currentTime;
    osc.type = 'sine';
    osc.frequency.setValueAtTime(frequency, now);
    gain.gain.setValueAtTime(0.0001, now);
    gain.gain.exponentialRampToValueAtTime(level, now + 0.06);
    gain.gain.exponentialRampToValueAtTime(0.0001, now + seconds);
    osc.connect(gain).connect(this.master ?? ctx.destination);
    osc.start(now);
    osc.stop(now + seconds + 0.05);
  }

  private disposeLayer(id: LayerId, handle: LayerHandle): void {
    this.layers.delete(id);
    handle.timers.forEach((timer) => window.clearTimeout(timer));
    handle.sources.forEach((source) => {
      try {
        source.stop();
      } catch {
        // already stopped
      }
      try {
        source.disconnect();
      } catch {
        // already disconnected
      }
    });
    try {
      handle.gain.disconnect();
    } catch {
      // already disconnected
    }
  }

  private ensureContext(): AudioContext | null {
    if (!this.ctx) {
      this.ctx = getAudioContext();
      if (this.ctx && !this.master) {
        // master → limiter → output. The limiter is the difference between
        // "noise in a tab" and a soundscape: it lets each layer sit at a real
        // level without the sum clipping when four of them play at once.
        this.master = this.ctx.createGain();
        this.master.gain.value = 0.0001;

        this.limiter = this.ctx.createDynamicsCompressor();
        this.limiter.threshold.value = -10;
        this.limiter.knee.value = 6;
        this.limiter.ratio.value = 12;
        this.limiter.attack.value = 0.004;
        this.limiter.release.value = 0.22;

        this.master.connect(this.limiter);
        this.limiter.connect(getSharedAnalyser() ?? this.ctx.destination);
      }
    }
    if (this.ctx?.state === 'suspended') void this.ctx.resume().catch(() => undefined);
    return this.ctx;
  }
}

export const soundStudio = new SoundStudioEngine();
