package dev.hgallery.app.data

import android.content.IntentSender
import dev.hgallery.core.MediaItem

/**
 * Favouriting a row this app may not own.
 *
 * ## Why this is not a one-line update
 *
 * Writing `IS_FAVORITE` through `MediaStore` needs a consent dialog for media the app did not
 * create, and `ContentResolver.update` reports a refused write as **"0 rows affected"**, not
 * as an exception. A toggle that treats that as success does nothing and says nothing, which
 * is exactly what happened here: the heart never filled and no log line said why.
 *
 * So there are four distinct outcomes and four distinct calls:
 *
 *  - the write succeeded: [toggle] returns true;
 *  - the write was refused but a dialog would grant it: the caller asks [request], launches
 *    it, and on a granted result calls [record] — **not** [toggle], because the dialog has
 *    already applied the value and toggling again would undo it;
 *  - the write was refused and there is no dialog to ask for: the caller says so;
 *  - the row is gone: nothing to do, and nothing to say.
 *
 * Every function takes the row it acts on and returns a new list rather than holding state.
 * That is deliberate: a cached copy of "which rows are favourited" here would be a second
 * source of truth beside the store's, and the two would drift.
 *
 * ## Why it is separate from `MediaStore`
 *
 * One job, and it is the only writer of the favourite column. Keeping it beside the library,
 * selection, deletion, rotation and sharing is what put `MediaStore` past the point where the
 * class had one job.
 *
 * @param repository writes the column.
 * @param actions builds the consent request and the typed URI.
 */
class Favourites(
    private val repository: MediaRepository,
    private val actions: MediaActions,
) {

    /**
     * Records a favourite the platform has already written.
     *
     * Called when the consent dialog comes back granted. MediaProvider has applied the
     * change itself; asking it to write again is at best redundant and at worst refused,
     * which is what made the heart stay hollow with a successful grant in the log.
     *
     * @return the list with this row's flag set, or the same list if the row is gone.
     */
    fun record(items: List<MediaItem>, id: Long, favourite: Boolean): List<MediaItem> =
        items.map { if (it.id == id) it.copy(isFavorite = favourite) else it }

    /**
     * The value a tap on this row is asking for.
     *
     * Named rather than inlined because toggling a row that is not in the list has no
     * answer, and the caller has to be able to see that it gets `false` rather than an
     * exception.
     */
    fun requestedValue(row: MediaItem?): Boolean = !(row?.isFavorite ?: false)

    /**
     * The consent dialog for this row, if the platform wants one.
     *
     * Null on platforms with no such API, and also null when the write needs no grant — the
     * caller then retries [toggle] directly, which succeeds.
     */
    fun request(row: MediaItem?): IntentSender? {
        if (row == null) return null
        return actions.buildFavouriteRequest(
            uris = listOf(actions.mediaUriFor(row.id, row.mimeType)),
            favourite = requestedValue(row),
        )
    }

    /**
     * Toggle, applied optimistically through the repository.
     *
     * Returns false both when the row was never written *and* when the platform wanted the
     * user's consent first; the caller distinguishes the two by asking [request] and
     * relaunching after consent.
     *
     * @return true if the platform accepted the write.
     */
    suspend fun toggle(row: MediaItem?): Boolean {
        if (row == null) return false
        // The typed URI, not the stored `.../file/<id>` one: see mediaUriFor.
        return repository.setFavorite(
            actions.mediaUriFor(row.id, row.mimeType),
            requestedValue(row),
        )
    }
}
