/**
 * Recovery from a stale web build.
 *
 * On the web, the precache service worker updates itself: after a new build is
 * deployed, the new worker takes over and drops the old precache. A tab that is
 * still running the old build then fails to load any lazy part it had not loaded
 * yet (a room, Home's journal sheet), because that file no longer exists. Vite
 * reports this as a cancelable `vite:preloadError` event on `window`.
 *
 * Instead of the error screen, reload once to pick up the new build. A second
 * failure within a minute falls through to the ErrorBoundary as before, so a file
 * that is really missing can never cause a reload loop. Inside the APK the files
 * ship in the package and no worker is registered, so this never fires there in
 * practice; a single reload would be harmless if it did.
 */

const STORAGE_KEY = 'kairos:stale-build-reload';
export const STALE_BUILD_WINDOW_MS = 60_000;

let reloading = false;

/** True once a reload for a stale build has started; the ErrorBoundary then stays quiet. */
export function isReloadingForStaleBuild(): boolean {
  return reloading;
}

function sessionStore(): Storage | null {
  try {
    return typeof window === 'undefined' ? null : window.sessionStorage;
  } catch {
    return null;
  }
}

/**
 * Whether this failure may reload the page. It records the attempt in the tab's
 * session storage, which survives the reload. Without storage there is no loop
 * guard, so the answer is no.
 */
export function claimStaleBuildReload(now: number = Date.now(), storage: Storage | null = sessionStore()): boolean {
  if (!storage) return false;
  try {
    const last = Number(storage.getItem(STORAGE_KEY));
    if (Number.isFinite(last) && last > 0 && now - last < STALE_BUILD_WINDOW_MS) return false;
    storage.setItem(STORAGE_KEY, String(now));
    return true;
  } catch {
    return false;
  }
}

export function installStaleBuildRecovery(
  target: Window = window,
  reload: () => void = () => target.location.reload(),
): () => void {
  const onPreloadError = (event: Event) => {
    if (reloading) {
      event.preventDefault();
      return;
    }
    if (!claimStaleBuildReload()) return; // second failure: let it reach the ErrorBoundary
    reloading = true;
    event.preventDefault();
    reload();
  };
  target.addEventListener('vite:preloadError', onPreloadError);
  return () => target.removeEventListener('vite:preloadError', onPreloadError);
}

/** Test seam: forget an earlier reload in this module instance. */
export function resetStaleBuildRecoveryForTests(): void {
  reloading = false;
}
