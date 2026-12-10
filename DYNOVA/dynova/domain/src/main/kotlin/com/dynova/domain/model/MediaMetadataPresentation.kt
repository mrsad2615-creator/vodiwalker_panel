package com.dynova.domain.model

/** Android's MediaStore uses the literal placeholder <unknown> for missing metadata. */
fun usableMediaArtist(value: String?): String? = value?.trim()?.takeIf {
    it.isNotEmpty() && !it.equals("<unknown>", ignoreCase = true)
}
