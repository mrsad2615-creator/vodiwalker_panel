package dev.hgallery.core

import kotlin.test.Test
import kotlin.test.assertEquals

class MediaAccessTest {
    @Test
    fun classifiesAllPermissionCombinations() {
        val cases = listOf(
            Triple(false, false, false) to MediaAccess.NONE,
            Triple(false, false, true) to MediaAccess.PARTIAL,
            Triple(false, true, false) to MediaAccess.PARTIAL,
            Triple(false, true, true) to MediaAccess.PARTIAL,
            Triple(true, false, false) to MediaAccess.PARTIAL,
            Triple(true, false, true) to MediaAccess.PARTIAL,
            Triple(true, true, false) to MediaAccess.FULL,
            Triple(true, true, true) to MediaAccess.FULL,
        )
        cases.forEach { (permissions, expected) ->
            assertEquals(expected, mediaAccess(permissions.first, permissions.second, permissions.third))
        }
    }
}
