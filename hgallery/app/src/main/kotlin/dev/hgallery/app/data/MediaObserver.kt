package dev.hgallery.app.data

import android.content.ContentResolver
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Watches `MediaStore` and triggers a reload when the library changes.
 *
 * ## Why this exists
 *
 * Without it the app shows the library as it was when the process last queried it. A
 * photograph taken in another app, a file deleted by a computer over USB, a screenshot —
 * none of them appear until the user force-stops the gallery. Android's own MediaStore
 * sample treated "load in `onResume`" as a stopgap and replaced it with an observer
 * ([android/storage-samples#25](https://github.com/android/storage-samples/issues/25)), and
 * the documentation for partial access is explicit that a cached list goes stale and must be
 * re-queried.
 *
 * ## Why the reload is coalesced
 *
 * `MediaStore` notifies once per row, and a burst of changes — a camera roll finishing, a
 * folder being copied — produces dozens of notifications in a second. Reloading on each one
 * would re-query the whole library dozens of times, which on a library of a few thousand
 * items is seconds of work per notification. [CONFLATE_MS] collapses a burst into one
 * reload.
 *
 * ## Threading
 *
 * `onChange` arrives on the main thread, which is exactly where a content query must not
 * run. It dispatches into the supplied scope, which is `Dispatchers.IO`, and the reload
 * itself hops to IO through the repository.
 *
 * ## Why it is not part of `MediaStore`
 *
 * It has its own lifetime, its own threading and its own failure mode, and putting it inside
 * `MediaStore` pushed that class past the point where it had one job. This is a small class
 * whose whole contract is three functions, which is the shape the test can exercise.
 *
 * @param resolver the resolver to register on.
 * @param reload what to call when the library changed. Must be safe to call concurrently
 *   with itself; `MediaStore` serialises writes with a mutex and returns early on an
 *   unchanged library.
 * @param onError called when registration fails — a revoked permission throws here. Losing
 *   live updates is a degradation, not a reason to crash: the next resume still reloads.
 */
class MediaObserver(
    private val resolver: ContentResolver,
    private val reload: suspend () -> Unit,
    private val onError: (String) -> Unit,
) {

    /** The observer, or null when it could not be registered. */
    private var observer: ContentObserver? = null

    private var pendingReload: Job? = null

    /** Set when a notification arrives, so the next resume reloads. */
    @Volatile
    private var changedWhileAway = false

    /**
     * Starts watching. Idempotent: a second call does nothing.
     *
     * @return true if watching, false if registration failed (the error has been reported).
     */
    fun observe(scope: CoroutineScope): Boolean {
        if (observer != null) return true
        val handler = Handler(Looper.getMainLooper())
        val created = object : ContentObserver(handler) {
            override fun onChange(selfChange: Boolean, uri: Uri?) {
                super.onChange(selfChange, uri)
                changedWhileAway = true
                scheduleReload(scope)
            }
        }
        return runCatching {
            resolver.registerContentObserver(
                MediaStore.Files.getContentUri("external"),
                true,
                created,
            )
        }.onSuccess {
            observer = created
        }.onFailure {
            onError(it.message ?: "could not watch the library")
        }.isSuccess
    }

    /** One reload per burst of changes. */
    private fun scheduleReload(scope: CoroutineScope) {
        pendingReload?.cancel()
        pendingReload = scope.launch {
            delay(CONFLATE_MS)
            changedWhileAway = false
            reload()
        }
    }

    /**
     * Reloads if the library changed since the last reload.
     *
     * Called from `ON_START`. Cheap: the flag is cleared by the reload that follows a
     * notification, so a resume with no changes does no work, and a resume after the
     * process was stopped on a changed library does one query.
     */
    suspend fun refreshIfStale() {
        if (!changedWhileAway) return
        changedWhileAway = false
        reload()
    }

    /** Stops watching. Safe to call when not watching. */
    fun stop() {
        pendingReload?.cancel()
        pendingReload = null
        observer?.let { runCatching { resolver.unregisterContentObserver(it) } }
        observer = null
    }

    private companion object {
        /**
         * Long enough to swallow a burst of per-row notifications, short enough that a
         * photograph taken elsewhere appears while the user is still looking at the screen.
         */
        const val CONFLATE_MS = 300L
    }
}
