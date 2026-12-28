package com.shyan.dreamin.service

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import com.google.gson.Gson
import com.shyan.dreamin.data.local.AppDatabase
import com.shyan.dreamin.data.local.DownloadRepository
import com.shyan.dreamin.data.local.SongDownloader
import com.shyan.dreamin.data.model.DownloadPlan
import com.shyan.dreamin.data.model.Song
import com.shyan.dreamin.data.network.NetworkService
import com.shyan.dreamin.util.isOffline
import com.shyan.dreamin.util.isOnMeteredNetwork
import com.shyan.dreamin.util.logIgnored
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Downloads many songs one after another. The list is kept in a file and Android is told about it, so
 * it goes on in the background, and waits for the connection it needs.
 */
class DownloadQueue internal constructor(
    private val file: File,
    private val canDownload: (DownloadPlan) -> Boolean,
    private val schedule: (DownloadPlan?) -> Unit,
    private val scope: CoroutineScope,
    private val download: suspend (Song) -> Boolean
) {
    /** How a list of downloads ended. */
    data class Outcome(val saved: Int, val failed: Int)

    private val _plan = MutableStateFlow<DownloadPlan?>(null)
    val plan: StateFlow<DownloadPlan?> = _plan
    private val _isDownloading = MutableStateFlow(false)
    val isDownloading: StateFlow<Boolean> = _isDownloading
    private val _outcomes = MutableSharedFlow<Outcome>(extraBufferCapacity = 4)
    val outcomes: SharedFlow<Outcome> = _outcomes

    private val lock = Mutex()
    private var isLoaded = false
    private var run: Job? = null
    private var saved = 0
    private var failed = 0
    private val busy = ConcurrentHashMap.newKeySet<String>()
    private val tries = ConcurrentHashMap<String, Int>()

    /** Goes on with what was left when the app was closed. */
    suspend fun resume() {
        val left = lock.withLock { load(); _plan.value } ?: return
        schedule(left)
        start()
    }

    suspend fun add(songs: List<Song>, onlyOnWifi: Boolean) {
        if (songs.isEmpty()) return
        change { (it ?: DownloadPlan()).with(songs, onlyOnWifi) }?.let(schedule)
        start()
    }

    /** Stops waiting for Wi-Fi. */
    suspend fun useAnyConnection() {
        change { it?.copy(onlyOnWifi = false) }?.let(schedule)
        start()
    }

    /** Forgets the songs that are not on the phone yet. One that is on its way still arrives. */
    suspend fun cancel() {
        change { null }
        schedule(null)
    }

    /** Downloads while the connection is right. A run that is already going is joined. */
    fun start(): Job = synchronized(this) {
        run?.takeIf { it.isActive } ?: scope.launch { work() }.also { run = it }
    }

    private suspend fun work() {
        lock.withLock { load() }
        try {
            coroutineScope { repeat(SongDownloader.AT_ONCE) { launch { while (true) handle(take() ?: break) } } }
        } finally {
            _isDownloading.value = false
        }
    }

    private suspend fun take(): Song? = lock.withLock {
        val plan = _plan.value?.takeIf(canDownload) ?: return@withLock null
        plan.songs.firstOrNull { it.id !in busy }?.also {
            busy += it.id
            _isDownloading.value = true
        }
    }

    private suspend fun handle(song: Song) {
        try {
            val isSaved = download(song)
            val plan = _plan.value
            // Without a connection it is not the song's fault. It gets its turn when there is one again.
            if (!isSaved && plan != null && !canDownload(plan)) return
            if (!isSaved && tries.merge(song.id, 1, Int::plus)!! < TRIES) return
            tries.remove(song.id)
            change(finished = isSaved) { it?.without(song.id) }
        } finally {
            busy -= song.id
        }
    }

    private suspend fun change(finished: Boolean? = null, edit: (DownloadPlan?) -> DownloadPlan?): DownloadPlan? = lock.withLock {
        load()
        val before = _plan.value
        val after = edit(before)
        if (finished == true) saved++ else if (finished == false) failed++
        _plan.value = after
        save(after)
        if (after == null) {
            if (before != null && finished != null) {
                schedule(null)
                _outcomes.tryEmit(Outcome(saved, failed))
            }
            saved = 0
            failed = 0
        }
        after
    }

    private fun load() {
        if (isLoaded) return
        isLoaded = true
        runCatching { if (file.exists()) _plan.value = Gson().fromJson(file.readText(), DownloadPlan::class.java)?.takeIf { it.songs.isNotEmpty() } }
            .onFailure { it.logIgnored("DownloadQueue") }
    }

    private fun save(plan: DownloadPlan?) {
        runCatching {
            if (plan == null) file.delete()
            else File(file.path + ".new").let { new -> new.writeText(Gson().toJson(plan)); new.renameTo(file) }
        }.onFailure { it.logIgnored("DownloadQueue") }
    }

    companion object {
        private const val TRIES = 2
        private const val JOB_ID = 4101
        @Volatile private var instance: DownloadQueue? = null

        fun get(context: Context): DownloadQueue = instance ?: synchronized(this) {
            instance ?: create(context.applicationContext).also { instance = it }
        }

        private fun create(app: Context): DownloadQueue {
            val repository = DownloadRepository(app, AppDatabase.getInstance(app).downloadDao())
            val downloader = SongDownloader(repository, StreamResolver(repository, NetworkService.api))
            return DownloadQueue(
                file = File(app.filesDir, "download_plan.json"),
                canDownload = { plan -> !app.isOffline() && !(plan.onlyOnWifi && app.isOnMeteredNetwork()) },
                schedule = { plan -> app.schedule(plan) },
                scope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
                download = downloader::download
            )
        }

        private fun Context.schedule(plan: DownloadPlan?) {
            val jobs = getSystemService(Context.JOB_SCHEDULER_SERVICE) as? JobScheduler ?: return
            if (plan == null) return jobs.cancel(JOB_ID)
            val job = JobInfo.Builder(JOB_ID, ComponentName(this, DownloadJobService::class.java))
                .setRequiredNetworkType(if (plan.onlyOnWifi) JobInfo.NETWORK_TYPE_UNMETERED else JobInfo.NETWORK_TYPE_ANY)
                .build()
            runCatching { jobs.schedule(job) }.onFailure { it.logIgnored("DownloadQueue") }
        }
    }
}

/** Android starts this when the connection that the [DownloadQueue] waits for is there. */
class DownloadJobService : JobService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var waiting: Job? = null

    override fun onStartJob(params: JobParameters): Boolean {
        val queue = DownloadQueue.get(this)
        waiting = scope.launch {
            queue.start().join()
            jobFinished(params, queue.plan.value != null)
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        waiting?.cancel()
        return DownloadQueue.get(this).plan.value != null
    }
}
