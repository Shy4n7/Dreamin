package com.shyan.dreamin.data.repository

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SharedFetchCacheTest {

    /** Same as production: a supervisor scope, so one failed load does not fail the others. */
    private fun TestScope.loadScope() = CoroutineScope(SupervisorJob() + StandardTestDispatcher(testScheduler))

    @Test
    fun `concurrent callers share one load`() = runTest {
        val gate = CompletableDeferred<Unit>()
        var loads = 0
        val cache = SharedFetchCache<String, Int>(loadScope(), ttlMs = 1_000L, maxEntries = 4)
        val a = async { cache.get("seed") { loads++; gate.await(); 7 } }
        val b = async { cache.get("seed") { loads++; gate.await(); 8 } }
        testScheduler.runCurrent()
        gate.complete(Unit)
        assertEquals(7, a.await())
        assertEquals(7, b.await())
        assertEquals(1, loads)
    }

    @Test
    fun `result is reused within the ttl and reloaded after it`() = runTest {
        var now = 0L
        var loads = 0
        val cache = SharedFetchCache<String, Int>(loadScope(), ttlMs = 100L, maxEntries = 4, clock = { now })
        assertEquals(1, cache.get("k") { ++loads })
        now = 99L
        assertEquals(1, cache.get("k") { ++loads })
        now = 100L
        assertEquals(2, cache.get("k") { ++loads })
    }

    @Test
    fun `uncacheable results and failures are retried`() = runTest {
        var loads = 0
        val cache = SharedFetchCache<String, List<Int>>(
            loadScope(), ttlMs = 1_000L, maxEntries = 4, isCacheable = { it.isNotEmpty() }
        )
        assertEquals(emptyList<Int>(), cache.get("k") { loads++; emptyList() })
        assertEquals(listOf(1), cache.get("k") { loads++; listOf(1) })
        assertEquals(2, loads)

        val failing = SharedFetchCache<String, Int>(loadScope(), ttlMs = 1_000L, maxEntries = 4)
        val error = runCatching { failing.get("k") { throw IllegalStateException("boom") } }.exceptionOrNull()
        assertTrue(error is IllegalStateException)
        assertEquals(5, failing.get("k") { 5 })
    }

    @Test
    fun `oldest entry is evicted past the size cap`() = runTest {
        var loads = 0
        val cache = SharedFetchCache<String, Int>(loadScope(), ttlMs = 1_000L, maxEntries = 2)
        cache.get("a") { ++loads }
        cache.get("b") { ++loads }
        cache.get("c") { ++loads }
        assertEquals(4, cache.get("a") { ++loads })
        assertEquals(3, cache.get("c") { ++loads })
    }
}
