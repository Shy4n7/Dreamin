package com.shyan.dreamin.service

import com.shyan.dreamin.data.model.DownloadPlan
import com.shyan.dreamin.data.model.Song
import java.io.File
import java.util.Collections
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DownloadQueueTest {
    @get:Rule val folder = TemporaryFolder()

    private val file by lazy { File(folder.root, "plan.json") }
    private val asked = Collections.synchronizedList(mutableListOf<String>())
    private val scheduled = Collections.synchronizedList(mutableListOf<DownloadPlan?>())
    private val atOnce = AtomicInteger()
    private val most = AtomicInteger()
    @Volatile private var isOnWifi = true
    @Volatile private var failing = emptySet<String>()

    private fun songs(count: Int, from: Int = 0) = List(count) { Song(id = "s${it + from}", title = "Song ${it + from}", artist = "Artist") }

    private fun queue() = DownloadQueue(
        file = file,
        canDownload = { isOnWifi || !it.onlyOnWifi },
        schedule = { scheduled += it },
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
        download = { song ->
            most.accumulateAndGet(atOnce.incrementAndGet(), ::maxOf)
            delay(5)
            atOnce.decrementAndGet()
            asked += song.id
            song.id !in failing
        }
    )

    @Test
    fun `downloads each song once, a few at a time, and forgets the list`() = runBlocking {
        val queue = queue()
        val outcome = async { queue.outcomes.first() }
        delay(50)
        queue.add(songs(20) + songs(5), onlyOnWifi = false)
        assertEquals(DownloadQueue.Outcome(saved = 20, failed = 0), outcome.await())
        queue.start().join()
        assertEquals(20, asked.size)
        assertTrue("${most.get()} at once", most.get() in 1..3)
        assertNull(queue.plan.value)
        assertTrue(!file.exists())
        assertNull(scheduled.last())
    }

    @Test
    fun `waits for Wi-Fi, also after a restart`() = runBlocking {
        isOnWifi = false
        val before = queue()
        before.add(songs(4), onlyOnWifi = true)
        before.start().join()
        assertTrue(asked.isEmpty())
        assertEquals(4, scheduled.last()?.songs?.size)

        val after = queue()
        after.resume()
        after.start().join()
        assertEquals(4, after.plan.value?.songs?.size)
        assertTrue(asked.isEmpty())
        isOnWifi = true
        after.start().join()
        assertEquals(4, asked.size)
        assertNull(after.plan.value)
    }

    @Test
    fun `the person can stop waiting`() = runBlocking {
        isOnWifi = false
        val queue = queue()
        queue.add(songs(3), onlyOnWifi = true)
        queue.start().join()
        queue.useAnyConnection()
        queue.start().join()
        assertEquals(3, asked.size)
    }

    @Test
    fun `a song that fails is tried again once and then left out`() = runBlocking {
        failing = setOf("s1")
        val queue = queue()
        val outcome = async { queue.outcomes.first() }
        delay(50)
        queue.add(songs(3), onlyOnWifi = false)
        assertEquals(DownloadQueue.Outcome(saved = 2, failed = 1), outcome.await())
        assertEquals(2, asked.count { it == "s1" })
    }

    @Test
    fun `cancelling drops what is left`() = runBlocking {
        isOnWifi = false
        val queue = queue()
        queue.add(songs(3), onlyOnWifi = true)
        queue.cancel()
        isOnWifi = true
        queue.start().join()
        assertTrue(asked.isEmpty())
        assertTrue(!file.exists())
    }

    @Test
    fun `more songs join the list that is there`() {
        val plan = DownloadPlan().with(songs(4), onlyOnWifi = true).without("s0")!!.with(songs(4, from = 2), onlyOnWifi = false)
        assertEquals(listOf("s1", "s2", "s3", "s4", "s5"), plan.songs.map { it.id })
        assertEquals(6, plan.total)
        assertEquals(1, plan.done)
        assertEquals(false, plan.onlyOnWifi)
    }
}
