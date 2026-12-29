/**
 * Idle-time scheduling (R25): requestIdleCallback where the WebView has it, a
 * short timer where it does not. Work scheduled here never runs inside a tap's
 * frame; `timeout` bounds how long it may wait on a busy main thread.
 */
export interface IdleHandle {
  cancel: () => void;
}

type IdleWindow = Window & {
  requestIdleCallback?: (callback: () => void, options?: { timeout: number }) => number;
  cancelIdleCallback?: (id: number) => void;
};

export function whenIdle(task: () => void, timeout: number): IdleHandle {
  const w = typeof window !== 'undefined' ? (window as IdleWindow) : null;
  if (w?.requestIdleCallback) {
    const id = w.requestIdleCallback(task, { timeout });
    return { cancel: () => w.cancelIdleCallback?.(id) };
  }
  const id = setTimeout(task, Math.min(timeout, 600));
  return { cancel: () => clearTimeout(id) };
}
