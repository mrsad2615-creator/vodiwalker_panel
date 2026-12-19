package io.github.immaghzbad.aetherst.core

import java.util.LinkedHashMap

/**
 * A small, synchronized access-order cache. Adding an entry evicts only the least-recently-used value,
 * never flushes the whole cache; evicted values are disposed outside the lock.
 */
internal class BoundedLruCache<K : Any, V : Any>(
    private val maxEntries: Int,
    private val onEvicted: (V) -> Unit = {},
) {
    private val lock = Any()
    private val entries = LinkedHashMap<K, V>(maxEntries.coerceAtLeast(1) + 1, 0.75f, true)

    init {
        require(maxEntries > 0) { "maxEntries must be positive" }
    }

    fun getOrPut(key: K, create: () -> V): V {
        var evicted: V? = null
        val value = synchronized(lock) {
            entries[key] ?: create().also { created ->
                entries[key] = created
                if (entries.size > maxEntries) {
                    val eldest = entries.entries.iterator().next()
                    entries.remove(eldest.key)
                    evicted = eldest.value
                }
            }
        }
        evicted?.let(onEvicted)
        return value
    }

    /** Remove matching keys and return their values; disposal runs outside the cache lock. */
    fun removeWhere(predicate: (K) -> Boolean, disposeRemoved: Boolean = true): List<V> {
        val removed = synchronized(lock) {
            val values = ArrayList<V>()
            val iterator = entries.entries.iterator()
            while (iterator.hasNext()) {
                val entry = iterator.next()
                if (predicate(entry.key)) {
                    values += entry.value
                    iterator.remove()
                }
            }
            values
        }
        if (disposeRemoved) removed.forEach(onEvicted)
        return removed
    }

    val size: Int get() = synchronized(lock) { entries.size }
}
