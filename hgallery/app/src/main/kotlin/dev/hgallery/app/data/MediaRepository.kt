package dev.hgallery.app.data

import android.content.ContentResolver
import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import dev.hgallery.core.MediaItem
import dev.hgallery.core.PageCursor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Reads the device's own media through MediaStore.
 *
 * Only the columns the UI actually renders are projected: a full row on a
 * 20 000-photo library costs measurable time and memory on this class of
 * hardware, and none of the extra columns are used.
 */
class MediaRepository(private val context: Context) {

    private val resolver: ContentResolver get() = context.contentResolver

    private val projection = buildList {
        add(MediaStore.MediaColumns._ID)
        add(MediaStore.MediaColumns.DISPLAY_NAME)
        add(MediaStore.MediaColumns.MIME_TYPE)
        add(MediaStore.MediaColumns.SIZE)
        add(MediaStore.MediaColumns.DATE_TAKEN)
        add(MediaStore.MediaColumns.DATE_ADDED)
        add(MediaStore.MediaColumns.WIDTH)
        add(MediaStore.MediaColumns.HEIGHT)
        add(MediaStore.MediaColumns.BUCKET_ID)
        add(MediaStore.MediaColumns.BUCKET_DISPLAY_NAME)
        add(MediaStore.MediaColumns.DURATION)
        add(MediaStore.MediaColumns.RELATIVE_PATH)
        if (Build.VERSION.SDK_INT >= 30) add(MediaStore.MediaColumns.IS_FAVORITE)
    }.toTypedArray()

    /** Images and videos, newest first, with metadata already normalised. */
    suspend fun loadAll(): List<MediaItem> = withContext(Dispatchers.IO) {
        val collection = if (Build.VERSION.SDK_INT >= API_Q) {
            MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Files.getContentUri("external")
        }

        val mediaType = MediaStore.Files.FileColumns.MEDIA_TYPE
        val selection = "($mediaType=? OR $mediaType=?)"
        val args = arrayOf(
            MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE.toString(),
            MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO.toString(),
        )

        val items = ArrayList<MediaItem>(INITIAL_CAPACITY)
        // Page through the library.
        //
        // A single unbounded `query` is truncated by the platform: the CursorWindow that
        // backs a cursor holds about 2 MB, and a row here is roughly 300 bytes of strings,
        // so a library of more than a few thousand items silently loses the remainder --
        // the oldest photographs, because the sort is newest-first. Nothing indicates the
        // truncation: the query returns what it has and the grid draws it, so the loss looks
        // like the files are missing. `ContentResolver.QUERY_ARG_LIMIT` and
        // `QUERY_ARG_OFFSET` (API 26+, which is this app's minimum) make the paging explicit.
        var offset = 0
        while (true) {
            val read = readPage(collection, projection, selection, args, offset, items)
            if (PageCursor.isDone(read, PAGE_SIZE)) break
            offset = PageCursor.advance(offset, read)
        }
        items
    }

    /** Reads one page and appends it. Returns how many rows it added. */
    private fun readPage(
        collection: Uri,
        projection: Array<String>,
        selection: String,
        args: Array<String>,
        offset: Int,
        items: MutableList<MediaItem>,
    ): Int {
        val queryArgs = android.os.Bundle().apply {
            putString(android.content.ContentResolver.QUERY_ARG_SQL_SELECTION, selection)
            putStringArray(android.content.ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS, args)
            putString(
                android.content.ContentResolver.QUERY_ARG_SQL_SORT_ORDER,
                "${MediaStore.MediaColumns.DATE_TAKEN} DESC, ${MediaStore.MediaColumns._ID} DESC",
            )
            putInt(android.content.ContentResolver.QUERY_ARG_LIMIT, PAGE_SIZE)
            putInt(android.content.ContentResolver.QUERY_ARG_OFFSET, offset)
        }
        var added = 0
        resolver.query(collection, projection, queryArgs, null)
            ?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
                val nameCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
                val mimeCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.MIME_TYPE)
                val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
                val takenCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_TAKEN)
                val addedCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_ADDED)
                val widthCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.WIDTH)
                val heightCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.HEIGHT)
                val bucketIdCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.BUCKET_ID)
                val bucketNameCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.BUCKET_DISPLAY_NAME)
                val durationCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DURATION)
                val pathCol = cursor.getColumnIndex(MediaStore.MediaColumns.RELATIVE_PATH)
                val favCol = if (Build.VERSION.SDK_INT >= API_R) {
                    cursor.getColumnIndex(MediaStore.MediaColumns.IS_FAVORITE)
                } else {
                    -1
                }

                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idCol)
                    // DATE_TAKEN is 0 for plenty of files (screenshots, downloads,
                    // anything copied without EXIF); DATE_ADDED is the sane fallback.
                    val taken = cursor.getLong(takenCol).takeIf { it > 0L }
                        ?: (cursor.getLong(addedCol) * MILLIS_PER_SECOND)

                    items += MediaItem(
                        id = id,
                        uri = ContentUris.withAppendedId(collection, id).toString(),
                        displayName = cursor.getString(nameCol) ?: "unknown",
                        mimeType = cursor.getString(mimeCol) ?: "image/*",
                        sizeBytes = cursor.getLong(sizeCol),
                        dateTakenMs = taken,
                        width = cursor.getInt(widthCol),
                        height = cursor.getInt(heightCol),
                        durationMs = cursor.getLong(durationCol),
                        bucketId = cursor.getLong(bucketIdCol),
                        bucketName = cursor.getString(bucketNameCol) ?: "Other",
                        relativePath = if (pathCol >= 0) cursor.getString(pathCol) ?: "" else "",
                        isFavorite = favCol >= 0 && cursor.getInt(favCol) == 1,
                    )
                    added++
                }
            }
        return added
    }

    suspend fun delete(uris: List<Uri>): Int = withContext(Dispatchers.IO) {
        var removed = 0
        for (uri in uris) {
            val row = runCatching { resolver.delete(uri, null, null) }.getOrDefault(0)
            if (row > 0) removed++
        }
        removed
    }

    /**
     * Writes a new orientation into a photograph's EXIF.
     *
     * The pixels are not re-encoded: only the orientation tag changes, which every viewer
     * already honours. Re-encoding would cost a full decode and encode of a 12-megapixel
     * file and could change its quality, so it is not done.
     *
     * Returns false when the file cannot be opened for writing, which is the ordinary
     * outcome when the platform has not granted the write.
     */
    suspend fun setOrientation(uri: Uri, orientation: Int): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val stream = resolver.openFileDescriptor(uri, "rw") ?: return@runCatching false
            stream.use {
                val exif = android.media.ExifInterface(it.fileDescriptor)
                exif.setAttribute(
                    android.media.ExifInterface.TAG_ORIENTATION,
                    orientation.toString(),
                )
                exif.saveAttributes()
                true
            }
        }.getOrDefault(false)
    }

    suspend fun setFavorite(uri: Uri, favorite: Boolean): Boolean = withContext(Dispatchers.IO) {
        if (Build.VERSION.SDK_INT < API_R) return@withContext false
        val values = android.content.ContentValues().apply {
            put(MediaStore.MediaColumns.IS_FAVORITE, if (favorite) 1 else 0)
        }
        runCatching { resolver.update(uri, values, null, null) > 0 }.getOrDefault(false)
    }

    private companion object {
        /** Android 10: scoped storage and the `VOLUME_EXTERNAL` content URI. */
        const val API_Q = 29

        /** Android 11: `IS_FAVORITE`, trash, and no write permission needed. */
        const val API_R = 30

        /** `DATE_ADDED` is in seconds; every other column here is milliseconds. */
        const val MILLIS_PER_SECOND = 1000L

        /** Typical library size, so the list does not reallocate while filling. */
        const val INITIAL_CAPACITY = 512

        /**
         * Rows per query.
         *
         * Sized against the CursorWindow: a page this large stays well inside the 2 MB
         * window even with long display names, so a page is never itself truncated. 500 is
         * also small enough that the first page can be shown while the rest loads.
         */
        const val PAGE_SIZE = 500
    }
}
