package com.shyan.dreamin.service

import android.os.SystemClock
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import com.shyan.dreamin.data.model.Song
import com.shyan.dreamin.util.logIgnored
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Where heard songs are kept. */
interface PlayLog {
    /** Saves a play that began at [startedAt], and returns its number in the history. */
    suspend fun add(song: Song, startedAt: Long, heardMs: Long): Long

    /** The play with this number went on, and has been heard for [heardMs] by now. */
    suspend fun goesOn(historyId: Long, startedAt: Long, heardMs: Long)
}

/**
 * Keeps the play history from where the music plays, so it is right with the app closed too.
 *
 * A song is saved when it ends, when another one takes its place, and when the music is paused, by hand,
 * by a call or by the sleep timer. It carries the time it began. A pause that turns out to be short only
 * makes the same play longer.
 */
class PlayRecorder(
    private val player: Player,
    private val queuedSong: () -> Song?,
    private val log: PlayLog,
    private val scope: CoroutineScope,
    private val clock: () -> Long = System::currentTimeMillis,
    private val uptime: () -> Long = SystemClock::elapsedRealtime
) : Player.Listener {

    private class Listen(val song: Song) {
        var startedAt = 0L
        var heardMs = 0L
        var playingSince: Long? = null
        var durationMs = song.duration
        /** Set and read only under the lock of the log. */
        var historyId: Long? = null
        var savedMs = 0L
    }

    private var listen: Listen? = null
    private val order = Mutex()

    fun start() {
        player.addListener(this)
        if (player.isPlaying) onIsPlayingChanged(true)
    }

    fun release() {
        player.removeListener(this)
        finish()
    }

    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
        // The same song loaded again from another source goes on where it was.
        if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED && mediaItem != null && mediaItem.mediaId == listen?.song?.id) return
        finish()
        if (player.isPlaying) runOn()
    }

    override fun onIsPlayingChanged(isPlaying: Boolean) {
        if (isPlaying) {
            runOn()
        } else {
            val current = listen ?: return
            rest(current)
            // Waiting for the network is no pause.
            if (!player.playWhenReady) save(current)
        }
    }

    override fun onPlaybackStateChanged(playbackState: Int) {
        if (playbackState == Player.STATE_ENDED) finish()
    }

    override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) {
        val isRestart = reason == Player.DISCONTINUITY_REASON_SEEK &&
            oldPosition.mediaItemIndex == newPosition.mediaItemIndex &&
            newPosition.positionMs < RESTART_WINDOW_MS && oldPosition.positionMs >= RESTART_MIN_PLAYED_MS
        if (!isRestart) return
        finish()
        if (player.isPlaying) runOn()
    }

    private fun runOn() {
        val item = player.currentMediaItem ?: return
        val current = listen?.takeIf { it.song.id == item.mediaId } ?: run {
            finish()
            val song = queuedSong()?.takeIf { it.id == item.mediaId } ?: item.toSong() ?: return
            Listen(song).also { it.startedAt = clock(); listen = it }
        }
        if (current.playingSince == null) current.playingSince = uptime()
        player.duration.takeIf { it > 0 && it != C.TIME_UNSET }?.let { current.durationMs = it }
    }

    private fun rest(current: Listen) {
        current.playingSince?.let { current.heardMs += (uptime() - it).coerceAtLeast(0L) }
        current.playingSince = null
    }

    private fun finish() {
        val current = listen ?: return
        rest(current)
        listen = null
        save(current)
    }

    private fun save(current: Listen) {
        val heardMs = current.heardMs
        if (!countsAsPlay(heardMs, current.durationMs)) return
        scope.launch {
            order.withLock {
                if (heardMs <= current.savedMs) return@withLock
                try {
                    val id = current.historyId
                    if (id == null) current.historyId = log.add(current.song, current.startedAt, heardMs)
                    else log.goesOn(id, current.startedAt, heardMs)
                    current.savedMs = heardMs
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    e.logIgnored("PlayRecorder")
                }
            }
        }
    }

    private fun MediaItem.toSong(): Song? {
        val title = mediaMetadata.title?.toString()?.takeIf { it.isNotBlank() } ?: return null
        return Song(id = mediaId, title = title, artist = mediaMetadata.artist?.toString().orEmpty(), artworkUrl = mediaMetadata.artworkUri?.toString().orEmpty())
    }

    companion object {
        private const val RESTART_WINDOW_MS = 1_000L
        private const val RESTART_MIN_PLAYED_MS = 3_000L
        private const val COUNTS_FROM_MS = 30_000L

        /** A song counts as played after 30 seconds, or half of a shorter one. */
        fun countsAsPlay(heardMs: Long, durationMs: Long): Boolean =
            heardMs >= COUNTS_FROM_MS || (heardMs > 0L && durationMs > 0L && heardMs >= durationMs / 2L)
    }
}
