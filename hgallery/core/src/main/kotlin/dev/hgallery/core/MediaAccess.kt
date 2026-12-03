package dev.hgallery.core

/** Result of checking access to the device media library. */
enum class MediaAccess { FULL, PARTIAL, NONE }

/**
 * Classify independent permissions. Selected access is not required for full
 * access; Android may grant one media type without granting the other.
 */
fun mediaAccess(images: Boolean, videos: Boolean, selected: Boolean): MediaAccess = when {
    images && videos -> MediaAccess.FULL
    images || videos || selected -> MediaAccess.PARTIAL
    else -> MediaAccess.NONE
}
