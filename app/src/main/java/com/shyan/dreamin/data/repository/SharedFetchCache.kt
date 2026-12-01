package com.shyan.dreamin.data.repository

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async

/**
 * Shares one in-flight or recent load per key between all callers.
 *
 * Concurrent callers asking for the same key await the same load, and a finished
 * result is reused until [ttlMs] has passed. Loads run in [scope], so a caller that is
 * cancelled does not cancel the load for the others. Failed loads and results that
 * [isCacheable] rejects are not kept, so the next call tries again.
 */
class SharedFetchCache<K : Any, V>(
    private val scope: CoroutineScope,
    private val ttlMs: Long,
    private val maxEntries: Int,
    private val clock: () -> Long = System::currentTimeMillis,
    private val isCacheable: (V) -> Boolean = { true }
) {
    private class Entry<V>(val value: Deferred<V>, val createdAtMs: Long)

    private val lock = Any()
    private val entries = LinkedHashMap<K, Entry<V>>(16, 0.75f, true)

    suspend fun get(key: K, load: suspend () -> V): V {
        val deferred = synchronized(lock) {
            val existing = entries[key]
            if (existing != null && (existing.value.isActive || clock() - existing.createdAtMs < ttlMs)) {
                existing.value
            } else {
                val fresh = scope.async(start = CoroutineStart.LAZY) { load() }
                entries[key] = Entry(fresh, clock())
                while (entries.size > maxEntries) entries.remove(entries.keys.first())
                fresh
            }
        }
        deferred.start()
        val result = try {
            deferred.await()
        } catch (e: CancellationException) {
            if (deferred.isCancelled) evict(key, deferred)
            throw e
        } catch (e: Exception) {
            evict(key, deferred)
            throw e
        }
        if (!isCacheable(result)) evict(key, deferred)
        return result
    }

    fun clear() = synchronized(lock) { entries.clear() }

    private fun evict(key: K, deferred: Deferred<V>) = synchronized(lock) {
        if (entries[key]?.value === deferred) entries.remove(key)
    }
}
