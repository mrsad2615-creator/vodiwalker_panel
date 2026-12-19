/**
 * Storage health: how much of the device quota KAIROS uses, and whether the
 * browser/WebView has promised not to evict it under storage pressure.
 *
 * Everything is optional by design. Older WebViews have no StorageManager, and
 * some report an estimate without a persistence flag; callers render only what
 * the platform actually reports and never guess.
 */
export interface StorageHealth {
  /** Bytes used by this origin, when reported. */
  usage: number | null;
  /** Bytes the origin may use, when reported. */
  quota: number | null;
  /** True = eviction-protected, false = best effort, null = unknown. */
  persisted: boolean | null;
  /** True when the platform offers a way to ask for persistence. */
  canPersist: boolean;
}

export function storageHealthSupported(): boolean {
  return typeof navigator !== 'undefined' && typeof navigator.storage?.estimate === 'function';
}

export async function readStorageHealth(): Promise<StorageHealth | null> {
  if (!storageHealthSupported()) return null;
  const storage = navigator.storage;
  let usage: number | null = null;
  let quota: number | null = null;
  try {
    const estimate = await storage.estimate();
    usage = Number.isFinite(estimate.usage) ? Number(estimate.usage) : null;
    quota = Number.isFinite(estimate.quota) && Number(estimate.quota) > 0 ? Number(estimate.quota) : null;
  } catch {
    // An estimate is a nicety; the panel then shows only what remains known.
  }
  let persisted: boolean | null = null;
  try {
    if (typeof storage.persisted === 'function') persisted = await storage.persisted();
  } catch {
    persisted = null;
  }
  return { usage, quota, persisted, canPersist: typeof storage.persist === 'function' };
}

/** Asks for eviction protection. Resolves false when refused or unsupported. */
export async function requestPersistentStorage(): Promise<boolean> {
  try {
    if (typeof navigator === 'undefined' || typeof navigator.storage?.persist !== 'function') return false;
    return await navigator.storage.persist();
  } catch {
    return false;
  }
}

/** Human-readable size in Persian units (بایت، کیلوبایت، مگابایت، گیگابایت). */
export function formatBytes(bytes: number): { value: string; unit: string } {
  const units = ['بایت', 'کیلوبایت', 'مگابایت', 'گیگابایت'];
  let value = Math.max(0, bytes);
  let index = 0;
  while (value >= 1024 && index < units.length - 1) {
    value /= 1024;
    index += 1;
  }
  const digits = index === 0 || value >= 100 ? 0 : value >= 10 ? 1 : 2;
  return { value: value.toFixed(digits), unit: units[index] };
}
