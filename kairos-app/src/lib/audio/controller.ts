import { Capacitor, registerPlugin } from '@capacitor/core';
import { soundStudio } from './engine';
import { normalizeMix, type SoundMix } from './layers';
import { recordedWebMixer, splitRecordedMix } from './recordings';
import { getSharedAnalyser } from '../audioContext';

/**
 * One interface, two engines.
 *
 * On Android the sound must outlive the WebView — Android suspends a backgrounded
 * page, which is why a locked screen used to kill the soundscape and the bell.
 * So native owns playback there (AudioTrack in a foreground service), and this
 * controller is the only thing the UI talks to.
 *
 * On the web, recordings are local files; noise and tones use Web Audio.
 */

interface KairosAudioPlugin {
  start(options: { mix: Record<string, number>; master: number }): Promise<{ playing: boolean }>;
  update(options: { mix: Record<string, number>; master: number }): Promise<{ playing: boolean }>;
  pause(): Promise<{ playing: boolean }>;
  resume(): Promise<{ playing: boolean }>;
  stop(): Promise<{ playing: boolean }>;
  playBell(): Promise<{ ok: boolean }>;
  state(): Promise<{ playing: boolean; supported: boolean }>;
  visualLevel(): Promise<{ level: number }>;
}

const NativeAudio = registerPlugin<KairosAudioPlugin>('KairosAudio');

async function applyWeb(mix: SoundMix, master: number): Promise<void> {
  const safeMix = normalizeMix(mix);
  const { generated } = splitRecordedMix(safeMix);
  soundStudio.apply(generated, master);
  await recordedWebMixer.apply(safeMix, master);
}

export type AudioEngine = 'native' | 'web';

function nativeAvailable(): boolean {
  return Capacitor.isNativePlatform() && Capacitor.getPlatform() === 'android';
}

export const audioController = {
  /** Which engine this session is using — shown honestly in the studio. */
  get engine(): AudioEngine {
    return nativeAvailable() ? 'native' : 'web';
  },

  get isNative(): boolean {
    return nativeAvailable();
  },

  async start(mix: SoundMix, master: number): Promise<void> {
    const payload = { mix: mix as Record<string, number>, master };
    if (nativeAvailable()) {
      try {
        await NativeAudio.start(payload);
        return;
      } catch {
        try { await NativeAudio.stop(); } catch { /* already stopped */ }
      }
    }
    await applyWeb(mix, master);
  },

  async update(mix: SoundMix, master: number): Promise<void> {
    const payload = { mix: mix as Record<string, number>, master };
    if (nativeAvailable()) {
      try {
        await NativeAudio.update(payload);
        return;
      } catch {
        try { await NativeAudio.stop(); } catch { /* already stopped */ }
      }
    }
    await applyWeb(mix, master);
  },

  async stop(): Promise<void> {
    if (nativeAvailable()) {
      try {
        await NativeAudio.stop();
      } catch {
        // ignore
      }
    }
    recordedWebMixer.stop();
    soundStudio.stop();
  },

  async pause(): Promise<void> {
    if (nativeAvailable()) {
      try {
        await NativeAudio.pause();
        return;
      } catch {
        // ignore
      }
    }
    recordedWebMixer.stop();
    soundStudio.stop(0.2);
  },

  async resume(mix: SoundMix, master: number): Promise<void> {
    if (nativeAvailable()) {
      try {
        await NativeAudio.resume();
        await NativeAudio.update({ mix: mix as Record<string, number>, master });
        return;
      } catch {
        // ignore
      }
    }
    await applyWeb(mix, master);
  },

  /** A small RMS sample from the real output, used only while the visualizer is visible. */
  async visualLevel(): Promise<number | null> {
    if (nativeAvailable()) {
      try {
        const result = await NativeAudio.visualLevel();
        return Math.max(0, Math.min(1, result.level));
      } catch {
        return null;
      }
    }
    return soundStudio.visualLevel();
  },

  /** Log-spaced live spectrum for the scrolling waterfall visualizer (web output). */
  visualSpectrum(): number[] | null {
    if (nativeAvailable()) return null;
    const analyser = getSharedAnalyser();
    if (!analyser || analyser.context.state !== 'running') return null;
    const bins = new Uint8Array(analyser.frequencyBinCount);
    analyser.getByteFrequencyData(bins);
    const count = 36;
    return Array.from({ length: count }, (_, index) => {
      const low = Math.max(1, Math.floor(Math.pow(index / count, 2.1) * bins.length));
      const high = Math.max(low + 1, Math.floor(Math.pow((index + 1) / count, 2.1) * bins.length));
      let peak = 0;
      for (let bin = low; bin < Math.min(high, bins.length); bin++) peak = Math.max(peak, bins[bin] / 255);
      return Math.min(1, Math.pow(peak, 0.72) * 1.35);
    });
  },

  /** The end-of-session bell. Native on Android, Web Audio elsewhere. */
  async playBell(): Promise<void> {
    if (nativeAvailable()) {
      try {
        await NativeAudio.playBell();
        return;
      } catch {
        // fall through
      }
    }
    const { playLuxuryChime } = await import('@/lib/notifications');
    playLuxuryChime(true);
  },

  /** Cue for the breathing pacer and phase changes (foreground only). */
  cue(frequency: number, seconds = 0.4, level = 0.1): void {
    // Native has no cue channel by design: a pacer tick every few seconds from a
    // service would need its own mix, and the visual pacer is the primary signal.
    if (nativeAvailable()) return;
    soundStudio.cue(frequency, seconds, level);
  },
};
