package io.github.immaghzbad.aetherst.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class BoundedLruCacheTest {
    @Test
    fun evictsOnlyTheLeastRecentlyUsedEntryAndPreservesHotClients() {
        val evicted = mutableListOf<String>()
        val cache = BoundedLruCache<String, String>(maxEntries = 2, onEvicted = evicted::add)

        val first = cache.getOrPut("first") { "client-first" }
        cache.getOrPut("second") { "client-second" }
        assertSame(first, cache.getOrPut("first") { "unexpected-replacement" })
        cache.getOrPut("third") { "client-third" }

        assertEquals(listOf("client-second"), evicted)
        assertEquals(2, cache.size)
        assertSame(first, cache.getOrPut("first") { "unexpected-replacement" })
    }

    @Test
    fun removesAndDisposesEveryMatchingRouteEntry() {
        val evicted = mutableListOf<String>()
        val cache = BoundedLruCache<String, String>(maxEntries = 4, onEvicted = evicted::add)
        cache.getOrPut("1820:4") { "old-core" }
        cache.getOrPut("1821:4") { "other-core" }
        cache.getOrPut("1820:12") { "old-core-slow-timeout" }

        assertEquals(2, cache.removeWhere({ it.startsWith("1820:") }).size)
        assertEquals(listOf("old-core", "old-core-slow-timeout"), evicted)
        assertEquals(1, cache.size)
        assertEquals("other-core", cache.getOrPut("1821:4") { "unexpected-replacement" })
    }
}
