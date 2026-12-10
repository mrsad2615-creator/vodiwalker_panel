package com.dynova.testing

import com.dynova.domain.model.usableMediaArtist
import org.junit.Assert.*
import org.junit.Test

class MediaMetadataPresentationTests {
    @Test fun mediaStoreUnknownDoesNotAppearAsAnArtist() {
        assertNull(usableMediaArtist("  <unknown> "))
        assertNull(usableMediaArtist("<UNKNOWN>"))
        assertNull(usableMediaArtist("  "))
        assertEquals("Unknown Artist", usableMediaArtist("Unknown Artist"))
        assertEquals("A Name", usableMediaArtist(" A Name "))
    }
}
