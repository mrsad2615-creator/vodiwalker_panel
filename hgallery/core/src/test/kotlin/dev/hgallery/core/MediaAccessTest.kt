package dev.hgallery.core

import kotlin.test.Test
import kotlin.test.assertEquals

class MediaAccessTest {
    @Test
    fun classifiesAllPermissionCombinations() {
        for (images in listOf(false, true)) {
            for (videos in listOf(false, true)) {
                for (selected in listOf(false, true)) {
                    val expected = when {
                        images && videos -> MediaAccess.FULL
                        images || videos || selected -> MediaAccess.PARTIAL
                        else -> MediaAccess.NONE
                    }
                    assertEquals(expected, mediaAccess(images, videos, selected))
                }
            }
        }
    }
}
