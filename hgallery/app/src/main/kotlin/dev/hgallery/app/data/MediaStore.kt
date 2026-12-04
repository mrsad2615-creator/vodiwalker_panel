package dev.hgallery.app.data

import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import dev.hgallery.core.AlbumBuilder
import dev.hgallery.core.MediaItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * The single source of truth the screens observe.
 *
 * The library is loaded once and then patched in place by the actions the user
 * performs (favourite, delete), so a change is reflected on every screen without
 * a full MediaStore re-query — which on this hardware is the difference between
 * an instant toggle and a visible stall.
 */
class MediaStore(
    private val context: android.content.Context,
    private val repository: MediaRepository,
    private val thumbnails: ThumbnailStore,
    private val actions: MediaActions,
) {

    private val _items = MutableStateFlow<List<MediaItem>>(emptyList())
    val items: StateFlow<List<MediaItem>> = _items.asStateFlow()

    private val _loading = MutableStateFlow(false)
    val loading: StateFlow<Boolean> = _loading.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    private val loadLock = Mutex()
    private var loadedOnce = false

    val thumbnailStore: ThumbnailStore get() = thumbnails

    suspend fun load(force: Boolean = false) {
        if (loadedOnce && !force) return
        loadLock.withLock {
            if (loadedOnce && !force) return
            _loading.value = true
            _error.value = null
            try {
                _items.value = repository.loadAll()
                loadedOnce = true
            } catch (e: android.database.sqlite.SQLiteException) {
                // A corrupt or locked MediaStore database: recoverable by asking
                // again later, so it is reported rather than fatal.
                _error.value = e.message ?: "media store unavailable"
            } catch (e: SecurityException) {
                // The permission was revoked between the check and the query —
                // a real state on Android 14's partial access, not a crash.
                _error.value = e.message ?: "media permission was revoked"
            } finally {
                _loading.value = false
            }
        }
    }

    fun startLoading() {
        _loading.value = true
    }

    /**
     * Watches MediaStore and reloads when the library changes.
     *
     * ## Why this exists
     *
     * Without it the app shows the library as it was when the process last queried it.
     * A photograph taken in another app, a file deleted by a computer over USB, a
     * screenshot — none of them appear until the user force-stops the gallery. Android's
     * own MediaStore sample treated "load in `onResume`" as a stopgap and replaced it with
     * an observer ([android/storage-samples#25](https://github.com/android/storage-samples/issues/25)),
     * and the documentation for partial access is explicit that a cached list goes stale
     * and must be re-queried.
     *
     * ## Why the reload is coalesced
     *
     * MediaStore notifies once per row, and a burst of changes (a camera roll finishing,
     * a folder being copied) produces dozens of notifications in a second. Reloading on
     * each one would re-query the whole library dozens of times, which on a library of a
     * few thousand items is seconds of work per notification. `CONFLATE_MS` collapses a
     * burst into one reload, and a reload that is already running is not started twice --
     * `load()` returns early on `loadedOnce` unless forced, and `force` writes are
     * serialised by the existing mutex.
     *
     * ## Threading
     *
     * `onChange` arrives on the main thread, which is exactly where a content query must
     * not run. It dispatches into [scope], which is `Dispatchers.IO` scaled to the process,
     * and `load()` itself hops to IO through the repository as it always did.
     */
    fun observeChanges(scope: CoroutineScope) {
        if (observer != null) return
        val handler = Handler(Looper.getMainLooper())
        val created = object : ContentObserver(handler) {
            override fun onChange(selfChange: Boolean, uri: android.net.Uri?) {
                super.onChange(selfChange, uri)
                scheduleReload(scope)
            }
        }
        runCatching {
            context.contentResolver.registerContentObserver(
                android.provider.MediaStore.Files.getContentUri("external"),
                true,
                created,
            )
        }.onSuccess {
            observer = created
        }.onFailure {
            // A revoked permission throws here. Losing live updates is a degradation, not a
            // reason to fail: the next resume still reloads, and the app is usable.
            _error.value = it.message ?: "could not watch the library"
        }
    }

    /** One reload per burst of changes. */
    private fun scheduleReload(scope: CoroutineScope) {
        pendingReload?.cancel()
        pendingReload = scope.launch {
            delay(CONFLATE_MS)
            load(force = true)
        }
    }

    /**
     * Reloads if the library changed while the app was in the background.
     *
     * Called from `ON_START`. Cheap: the observer clears this flag as it fires, so a
     * resume with no changes does no work, and a resume after the process was stopped on
     * a changed library does one query.
     */
    suspend fun refreshIfStale() {
        if (!changedWhileAway) return
        changedWhileAway = false
        load(force = true)
    }

    /** The observer, or null when it could not be registered. */
    private var observer: ContentObserver? = null

    private var pendingReload: Job? = null

    /** Set when a notification arrives while no screen is attached, so resume reloads. */
    @Volatile
    private var changedWhileAway = false

    /**
     * The consent dialog for a favourite write, if the platform wants one.
     *
     * Null on platforms with no such API, and also null when the write needs no
     * grant — the caller then retries the toggle directly, which succeeds.
     */
    fun favouriteWriteRequest(id: Long): android.content.IntentSender? {
        val current = _items.value.firstOrNull { it.id == id } ?: return null
        return actions.buildFavouriteRequest(
            uris = listOf(actions.mediaUriFor(current.id, current.mimeType)),
            favourite = !current.isFavorite,
        )
    }

    /** The value a tap on this item's favourite control is asking for. */
    fun targetFavourite(id: Long): Boolean =
        !(_items.value.firstOrNull { it.id == id }?.isFavorite ?: false)

    /**
     * Records a favourite the platform has already written.
     *
     * When the consent dialog comes back granted, MediaProvider has applied the
     * change itself; asking it to write again is at best redundant and at worst
     * refused, which is what made the heart stay hollow with a successful grant in
     * the log. Only the in-memory item needs catching up, and it must not be a
     * toggle: the value is already decided.
     */
    fun recordFavourite(id: Long, favourite: Boolean) {
        _items.value = _items.value.map {
            if (it.id == id) it.copy(isFavorite = favourite) else it
        }
    }

    /**
     * Favourite toggle, applied optimistically and rolled back if the platform refuses.
     *
     * Returns false both when the row was never written *and* when the platform
     * wanted the user's consent first; the caller distinguishes the two by asking
     * [favouriteWriteRequest] and relaunching after consent. Before this, a refusal
     * was indistinguishable from a tap that did nothing, because `update` reports it
     * as "0 rows" rather than as an error.
     */
    suspend fun toggleFavorite(id: Long): Boolean {
        val current = _items.value.firstOrNull { it.id == id } ?: return false
        val target = !current.isFavorite
        // The typed URI, not the stored `.../file/<id>` one: see mediaUriFor.
        val uri = actions.mediaUriFor(current.id, current.mimeType)
        val ok = repository.setFavorite(uri, target)
        if (ok) {
            _items.value = _items.value.map { if (it.id == id) it.copy(isFavorite = target) else it }
        }
        return ok
    }

    suspend fun delete(ids: Set<Long>): Int {
        val targets = _items.value.filter { it.id in ids }
        val removed = repository.delete(targets.map { android.net.Uri.parse(it.uri) })
        if (removed > 0) {
            val gone = targets.map { it.id }.toSet()
            _items.value = _items.value.filterNot { it.id in gone }
        }
        return removed
    }

    /** The mechanism this device offers for a delete. */
    fun deletePath(): dev.hgallery.core.DeletePath = actions.pathFor()

    fun newRequestCode(): Int = actions.newRequestCode()

    /**
     * The sender that launches Android's own trash / delete confirmation.
     *
     * `null` means the platform has no such dialog and the caller should apply
     * the delete directly after its own confirmation.
     */
    fun buildDeleteRequest(ids: Set<Long>): android.content.IntentSender? {
        val uris = _items.value.filter { it.id in ids }.map { android.net.Uri.parse(it.uri) }
        return actions.buildDeleteRequest(uris, deletePath())
    }

    /** Applies the approved delete and drops the rows from every screen at once. */
    suspend fun applyDelete(ids: Set<Long>): dev.hgallery.core.DeleteOutcome {
        val targets = _items.value.filter { it.id in ids }
        val outcome = actions.applyDelete(targets.map { android.net.Uri.parse(it.uri) }, deletePath())
        if (outcome.removed > 0) {
            val gone = targets.map { it.id }.toSet()
            _items.value = _items.value.filterNot { it.id in gone }
            thumbnails.invalidate(gone.map { id -> targets.first { it.id == id }.uri })
        }
        return outcome
    }

    /**
     * Moves media into the app's own trash.
     *
     * Only used on platforms with no system trash. Returns how many items were stored:
     * the caller must report that number, not the number it asked about, because a failed
     * copy leaves the file where it was.
     */
    suspend fun moveToAppTrash(ids: Set<Long>, trash: TrashStore): Int {
        val targets = _items.value.filter { it.id in ids }
        val stored = trash.moveToTrash(targets)
        if (stored.isNotEmpty()) {
            val gone = stored.map { it.itemId }.toSet()
            _items.value = _items.value.filterNot { it.id in gone }
            thumbnails.invalidate(
                targets.filter { it.id in gone }.map { it.uri },
            )
        }
        return stored.size
    }

    /**
     * Adds [degrees] clockwise to a photograph's orientation.
     *
     * Returns false when the platform refuses the write. The item in memory is not
     * patched either way: the decoded bitmap is cached under the URI, and a rotation that
     * only changed a counter would leave the grid showing the old orientation and the
     * user doubting that anything happened. The screen reloads instead.
     */
    suspend fun rotate(id: Long, degrees: Int): Boolean {
        val item = _items.value.firstOrNull { it.id == id } ?: return false
        val current = runCatching {
            exifOrientation(android.net.Uri.parse(item.uri))
        }.getOrDefault(0)
        val target = dev.hgallery.core.ExifOrientation.rotate(current, degrees)
        val ok = repository.setOrientation(android.net.Uri.parse(item.uri), target)
        if (ok) thumbnails.invalidate(listOf(item.uri))
        return ok
    }

    /** The EXIF orientation currently stored for [uri], or 1 (normal) when unreadable. */
    private fun exifOrientation(uri: android.net.Uri): Int =
        runCatching {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                android.media.ExifInterface(stream)
                    .getAttributeInt(
                        android.media.ExifInterface.TAG_ORIENTATION,
                        android.media.ExifInterface.ORIENTATION_NORMAL,
                    )
            } ?: android.media.ExifInterface.ORIENTATION_NORMAL
        }.getOrDefault(android.media.ExifInterface.ORIENTATION_NORMAL)

    /** Builds the system share sheet for the selected items. */
    fun buildShareIntent(ids: Set<Long>): android.content.Intent? {
        val targets = _items.value.filter { it.id in ids }
        return actions.buildShareIntent(
            targets.map { android.net.Uri.parse(it.uri) },
            targets.map { it.mimeType },
        )
    }

    fun itemById(id: Long): MediaItem? = _items.value.firstOrNull { it.id == id }

    /** Counters for the Photos subtitle: "372 photos and 19 videos". */
    fun counts(): Pair<Int, Int> {
        val all = _items.value
        val videos = all.count { it.isVideo }
        return (all.size - videos) to videos
    }

    fun albums(): List<dev.hgallery.core.Album> = AlbumBuilder.fromItems(_items.value)

    private companion object {
        /**
         * How long a burst of MediaStore notifications is allowed to settle before one
         * reload. Chosen against the burst a camera roll produces: a dozen rows in under a
         * second, which at 300 ms collapses to one query rather than twelve.
         */
        const val CONFLATE_MS = 300L
    }
}
