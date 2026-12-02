package dev.hgallery.app.data

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import dev.hgallery.core.MediaAccess
import dev.hgallery.core.mediaAccess

/**
 * Scoped-storage permission handling.
 *
 * Three regimes have to be supported:
 *  - API 26–32: `READ_EXTERNAL_STORAGE`
 *  - API 33+:   granular `READ_MEDIA_IMAGES` / `READ_MEDIA_VIDEO`
 *  - API 34+:   the user may grant access to *selected* items only, which is a
 *               legitimate state, not an error, and must not be treated as one.
 */
object MediaPermissions {

    /** Android 14: partial ("selected photos") access became a real state. */
    private const val API_UPSIDE_DOWN_CAKE = 34

    /** Android 13: the granular READ_MEDIA_* permissions replaced one grant. */
    private const val API_TIRAMISU = 33

    /** Result of asking the platform whether the gallery may read media. */
    enum class State {
        GRANTED,
        PARTIAL,
        DENIED,
    }

    val required: Array<String>
        get() = when {
            Build.VERSION.SDK_INT >= API_UPSIDE_DOWN_CAKE -> arrayOf(
                Manifest.permission.READ_MEDIA_IMAGES,
                Manifest.permission.READ_MEDIA_VIDEO,
                Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED,
            )
            Build.VERSION.SDK_INT >= API_TIRAMISU -> arrayOf(
                Manifest.permission.READ_MEDIA_IMAGES,
                Manifest.permission.READ_MEDIA_VIDEO,
            )
            else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        }

    fun state(context: Context): State {
        if (Build.VERSION.SDK_INT < API_TIRAMISU) {
            return if (has(context, Manifest.permission.READ_EXTERNAL_STORAGE)) State.GRANTED else State.DENIED
        }

        val images = has(context, Manifest.permission.READ_MEDIA_IMAGES)
        val videos = has(context, Manifest.permission.READ_MEDIA_VIDEO)
        val selected = Build.VERSION.SDK_INT >= API_UPSIDE_DOWN_CAKE &&
            has(context, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
        return when (mediaAccess(images, videos, selected)) {
            MediaAccess.FULL -> State.GRANTED
            MediaAccess.PARTIAL -> State.PARTIAL
            MediaAccess.NONE -> State.DENIED
        }
    }

    fun canReadAnything(context: Context): Boolean = state(context) != State.DENIED

    private fun has(context: Context, permission: String): Boolean =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
}
