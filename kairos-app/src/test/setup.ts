import 'fake-indexeddb/auto';
import '@testing-library/jest-dom/vitest';
import { cleanup, configure } from '@testing-library/react';
import { afterEach } from 'vitest';
import { resetLiveTablesForTests } from '@/lib/liveTable';
import { resetRoomScrollForTests } from '@/lib/roomScroll';
import { resetRoomPrefetchForTests } from '@/lib/roomPrefetch';
import { setLiveEffects } from '@/lib/liveEffects';

// The app runs without live effects (R28: no entrances, loops, springs or WebGL
// fields). The suite keeps exercising those code paths, so it turns them on;
// liveEffects.test.tsx covers the shipped default, off.
setLiveEffects(true);

// Every room is a lazy chunk (components/layout/RoomHost), and the assistant has
// its own since R24: the first visit in a test imports and transforms the module,
// which can take more than the default second on a CI runner (a findBy on the
// assistant's input timed out in the APK workflow while passing everywhere else).
// Waits still require the element; only the patience changes.
configure({ asyncUtilTimeout: 5000 });

// Shared live tables (lib/liveTable) keep their last rows between readers; each
// test starts from a clean cache, after its components have unmounted.
afterEach(() => {
  cleanup();
  resetLiveTablesForTests();
  // Per-room scroll positions and the learnt navigation graph live in modules (R25).
  resetRoomScrollForTests();
  resetRoomPrefetchForTests();
});

// The device the app tests model: a typical capable phone (lib/deviceTier reads
// these; jsdom reports the CI machine's cores and no memory). Tests of the
// device tiers pass their own signals.
if (typeof navigator !== 'undefined') {
  Object.defineProperty(navigator, 'deviceMemory', { configurable: true, value: 8 });
  Object.defineProperty(navigator, 'hardwareConcurrency', { configurable: true, value: 8 });
}

// Mock scrollTo and matchMedia for JSDOM
if (typeof window !== 'undefined') {
  window.scrollTo = () => {};
  Object.defineProperty(window, 'matchMedia', {
    writable: true,
    value: (query: string) => ({
      matches: false,
      media: query,
      onchange: null,
      addListener: () => {},
      removeListener: () => {},
      addEventListener: () => {},
      removeEventListener: () => {},
      dispatchEvent: () => false,
    }),
  });
}

// Canvas rendering is browser-only; return no context in JSDOM without noisy not-implemented logs.
if (typeof HTMLCanvasElement !== 'undefined') {
  HTMLCanvasElement.prototype.getContext = (() => null) as typeof HTMLCanvasElement.prototype.getContext;
}
if (typeof globalThis.ResizeObserver === 'undefined') {
  globalThis.ResizeObserver = class ResizeObserver {
    observe() {}
    unobserve() {}
    disconnect() {}
  } as unknown as typeof ResizeObserver;
}

// jsdom has no media playback. Tests model a successful browser gesture here;
// codec, audio output, and Android playback must be verified separately.
if (typeof HTMLMediaElement !== 'undefined') {
  HTMLMediaElement.prototype.play = () => Promise.resolve();
  HTMLMediaElement.prototype.pause = () => {};
}
