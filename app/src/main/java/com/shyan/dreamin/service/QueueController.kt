package com.shyan.dreamin.service

import android.content.Context
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import com.shyan.dreamin.data.local.DownloadRepository
import com.shyan.dreamin.data.model.Song
import com.shyan.dreamin.data.queue.AutoEndAction
import com.shyan.dreamin.data.queue.PlaybackQueueStore
import com.shyan.dreamin.data.queue.QueueTransitions
import com.shyan.dreamin.data.queue.SkipDirection
import com.shyan.dreamin.data.queue.SkipEvent
import com.shyan.dreamin.data.repository.CatalogRepository
import com.shyan.dreamin.data.service.AudioStreamResolver
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

class QueueController(
    private val context: Context,
    private val player: Player,
    private val scope: CoroutineScope,
    private val streamResolver: StreamResolver,
    private val catalog: CatalogRepository,
    private val downloadRepo: DownloadRepository,
    private val store: PlaybackQueueStore = PlaybackQueueStore,
    private val clock: () -> Long = android.os.SystemClock::elapsedRealtime
) : Player.Listener {

    private var advanceJob: Job? = null
    private var preloadJob: Job? = null
    private var extendJob: Job? = null
    private var storeJob: Job? = null
    private var consecutiveFailures = 0
    private var pendingPreloadId: String? = null
    private var retriedSongId: String? = null
    private var retriedAtMs: Long = 0L
    private var isRetryReload = false
    private var lastSkipAtMs = 0L
    var shouldHoldAtEnd: () -> Boolean = { false }
    var onHeldAtEnd: (() -> Unit)? = null

    fun start() {
        player.addListener(this)
        storeJob = scope.launch {
            store.state
                .map { it.currentSong?.id to QueueTransitions.upcomingSong(it)?.id }
                .distinctUntilChanged()
                .drop(1)
                .collect { syncPreload(delayMs = 0L) }
        }
    }

    fun release() {
        player.removeListener(this)
        listOf(storeJob, advanceJob, preloadJob, extendJob).forEach { it?.cancel() }
    }

    fun skipToNext() {
        if (!acceptSkip()) {
            store.emitSkip(SkipEvent(SkipDirection.NEXT, changedTrack = false))
            return
        }
        consecutiveFailures = 0
        val snapshot = store.state.value
        val action = QueueTransitions.onUserNext(snapshot)
        store.emitSkip(SkipEvent(SkipDirection.NEXT, changesTrack(action)))
        val isPreloaded = action is AutoEndAction.Play &&
            action.snapshot.items == snapshot.items &&
            preloadedIdAfterCurrent() == action.song.id
        if (isPreloaded) {
            advanceJob?.cancel()
            player.seekToNextMediaItem()
            player.play()
            return
        }
        perform(action)
    }

    fun skipToPrevious() {
        if (!acceptSkip()) {
            store.emitSkip(SkipEvent(SkipDirection.PREVIOUS, changedTrack = false))
            return
        }
        consecutiveFailures = 0
        val action = QueueTransitions.onUserPrevious(store.state.value, player.currentPosition)
        store.emitSkip(SkipEvent(SkipDirection.PREVIOUS, changesTrack(action)))
        perform(action)
    }

    private fun changesTrack(action: AutoEndAction): Boolean = when (action) {
        is AutoEndAction.Play, is AutoEndAction.ContinueWithRadio -> true
        AutoEndAction.ReplayCurrent, AutoEndAction.Stop -> false
    }

    override fun onPlaybackStateChanged(playbackState: Int) {
        when (playbackState) {
            Player.STATE_ENDED -> {
                consecutiveFailures = 0
                val hold = shouldHoldAtEnd()
                perform(QueueTransitions.onAutoEnd(store.state.value), autoplay = !hold)
                if (hold) onHeldAtEnd?.invoke()
            }
        }
    }

    override fun onPlayerError(error: PlaybackException) {
        android.util.Log.e(TAG, "Playback error: ${error.message}", error)
        val current = store.state.value.currentSong ?: return
        if (player.currentMediaItem?.mediaId != current.id) return
        val currentUrl = player.currentMediaItem?.localConfiguration?.uri?.toString().orEmpty()
        val failedUrl = error.failedUrl() ?: currentUrl
        val failedAtMs = player.currentPosition.coerceAtLeast(0L)
        if (failedUrl != currentUrl && recoverFromUpcomingFailure(error, failedUrl, failedAtMs)) return
        AudioStreamResolver.removeCachedStreamUrl(current.id)
        val isSecondFailure = retriedSongId == current.id && failedAtMs < retriedAtMs + RETRY_PROGRESS_MS
        // The file itself is the problem (often a 320 kbps version that doesn't exist): the lookup
        // below then returns 160 kbps, and after that YouTube, each with its own retry.
        val hasOtherFile = shouldGiveUpOnFile(error.errorCode, error.httpStatus(), failedUrl, isSecondFailure) &&
            AudioStreamResolver.giveUpOnFile(current.id, failedUrl)
        // A second failure close to where the retry started means this song really can't play.
        // A failure much later in the song (another network drop) gets its own retry.
        if (isSecondFailure && !hasOtherFile) {
            skipUnplayable(current)
            return
        }
        retriedSongId = if (hasOtherFile) null else current.id
        retriedAtMs = failedAtMs
        advanceJob?.cancel()
        advanceJob = scope.launch {
            try {
                downloadRepo.deletePrefetch(current.id)
                val url = streamResolver.resolve(current)
                if (store.state.value.currentSong?.id != current.id) return@launch
                isRetryReload = true
                // Pick up where it failed instead of restarting the song.
                player.setMediaItem(MediaItemFactory.build(current, url), failedAtMs)
                player.prepare()
                player.play()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.w(TAG, "Re-resolve failed for '${current.title}': ${e.message}")
                skipUnplayable(current)
            }
        }
    }

    /**
     * Near the end of a song the player opens the next one, and if that fails it stops while the
     * current song still has a moment to play. Finish the current song from where it stopped and look
     * the next one up again, instead of blaming the song that was playing fine.
     */
    private fun recoverFromUpcomingFailure(error: PlaybackException, failedUrl: String, positionMs: Long): Boolean {
        val currentItem = player.currentMediaItem ?: return false
        val nextIndex = player.currentMediaItemIndex + 1
        if (nextIndex >= player.mediaItemCount) return false
        val next = player.getMediaItemAt(nextIndex)
        if (next.localConfiguration?.uri?.toString() != failedUrl) return false
        if (shouldGiveUpOnFile(error.errorCode, error.httpStatus(), failedUrl, alreadyRetried = false)) {
            AudioStreamResolver.giveUpOnFile(next.mediaId, failedUrl)
        }
        AudioStreamResolver.removeCachedStreamUrl(next.mediaId)
        advanceJob?.cancel()
        isRetryReload = true
        player.setMediaItem(currentItem, positionMs)
        player.prepare()
        return true
    }

    /** The next song's file isn't there. Swap it for another version before its turn comes. */
    private fun replaceMissingUpcoming(song: Song, url: String) {
        if (!AudioStreamResolver.giveUpOnFile(song.id, url)) return
        if (preloadedIdAfterCurrent() != song.id) return
        clearItemsAfterCurrent()
        syncPreload(delayMs = 0L)
    }

    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
        pruneItemsBeforeCurrent()
        val id = mediaItem?.mediaId?.takeIf { it.isNotBlank() } ?: return
        val isFreshLoad = reason == Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED && !isRetryReload
        if (id != retriedSongId || isFreshLoad) retriedSongId = null
        isRetryReload = false
        if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) consecutiveFailures = 0
        store.update { QueueTransitions.onItemTransition(it, id) }
        maybeExtend()
        syncPreload(delayMs = PRELOAD_SETTLE_MS)
    }

    private fun perform(action: AutoEndAction, autoplay: Boolean = true) {
        when (action) {
            AutoEndAction.ReplayCurrent -> {
                player.seekTo(0L)
                if (autoplay) player.play() else player.pause()
            }
            is AutoEndAction.Play -> {
                store.publish(action.snapshot)
                play(action.song, autoplay)
            }
            is AutoEndAction.ContinueWithRadio -> continueWithRadio(action, autoplay)
            AutoEndAction.Stop -> Unit
        }
    }

    private fun play(song: Song, autoplay: Boolean = true) {
        advanceJob?.cancel()
        // Finding the new song's stream can take a second. Stop the old song now, or it keeps
        // playing under the new title until the new one loads.
        if (shouldSilenceOldSong(player.currentMediaItem?.mediaId, song.id, player.isPlaying)) {
            player.pause()
        }
        advanceJob = scope.launch {
            try {
                val url = streamResolver.resolve(song)
                if (store.state.value.currentSong?.id != song.id) return@launch
                store.clearHalt()
                player.playWhenReady = autoplay
                player.setMediaItem(MediaItemFactory.build(song, url))
                player.prepare()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.w(TAG, "Could not start '${song.title}': ${e.message}")
                skipUnplayable(song)
            }
        }
    }

    private fun acceptSkip(): Boolean {
        val now = clock()
        if (now - lastSkipAtMs < SKIP_DEBOUNCE_MS) return false
        lastSkipAtMs = now
        return true
    }

    private fun skipUnplayable(song: Song) {
        consecutiveFailures++
        if (consecutiveFailures > MAX_CONSECUTIVE_FAILURES) {
            consecutiveFailures = 0
            android.util.Log.w(TAG, "Giving up after $MAX_CONSECUTIVE_FAILURES unplayable songs in a row")
            store.halt(HALT_UNPLAYABLE)
            return
        }
        val snapshot = store.state.value
        val action = QueueTransitions.skipFailed(snapshot, song.id)
        if (action == AutoEndAction.Stop && snapshot.currentSong?.id == song.id) {
            store.halt(HALT_UNPLAYABLE)
            return
        }
        perform(action)
    }

    private fun continueWithRadio(action: AutoEndAction.ContinueWithRadio, autoplay: Boolean = true) {
        store.publish(action.snapshot)
        advanceJob?.cancel()
        // Finding more songs can take a few seconds, so stop the old song now. When a song ends
        // by itself the player has already stopped, so this only acts on a skip.
        if (player.isPlaying) player.pause()
        advanceJob = scope.launch {
            try {
                if (store.isExtending.value) {
                    withTimeoutOrNull(EXTENSION_WAIT_MS) { store.isExtending.first { !it } }
                }
                val afterExtension = store.state.value
                val queued = afterExtension.items.getOrNull(action.slot)
                if (queued != null) {
                    store.publish(afterExtension.copy(currentIndex = action.slot))
                    play(queued, autoplay)
                    return@launch
                }
                val pick = catalog.findRadioContinuation(action.seed)
                if (pick != null) {
                    store.update { QueueTransitions.playAfterCurrent(it, pick) }
                    play(pick, autoplay)
                } else {
                    replayCurrentIfAny()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.w(TAG, "Radio continuation failed: ${e.message}")
                replayCurrentIfAny()
            }
        }
    }

    /**
     * The queue ran out and no next song could be found (for example offline). Stop at the start of
     * the last song instead of replaying it, which looped it forever while the radio kept failing.
     */
    private fun replayCurrentIfAny() {
        val current = store.state.value.currentSong
        if (current != null && player.currentMediaItem?.mediaId == current.id) {
            player.seekTo(0L)
            player.pause()
        }
        store.halt(HALT_NO_RADIO)
    }

    private fun maybeExtend() {
        val snapshot = store.state.value
        if (!QueueTransitions.needsExtension(snapshot, store.isExtending.value)) return
        val seed = snapshot.currentSong ?: return
        store.setExtending(true)
        extendJob?.cancel()
        extendJob = scope.launch {
            try {
                val items = store.state.value.items
                val tracks = catalog.buildUpNext(seed, items, relatedSeedId = items.lastOrNull()?.id ?: seed.id)
                store.update { QueueTransitions.appendUnique(it, tracks) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.w(TAG, "Queue extension failed: ${e.message}")
            } finally {
                store.setExtending(false)
            }
        }
    }

    private fun syncPreload(delayMs: Long) {
        val snapshot = store.state.value
        val current = snapshot.currentSong
        if (current == null || player.currentMediaItem?.mediaId != current.id) {
            preloadJob?.cancel()
            return
        }
        val next = QueueTransitions.upcomingSong(snapshot)
        if (preloadJob?.isActive == true && pendingPreloadId == next?.id) return
        preloadJob?.cancel()
        val preloadedId = preloadedIdAfterCurrent()
        if (preloadedId == next?.id) return
        if (preloadedId != null) clearItemsAfterCurrent()
        if (next == null) return
        pendingPreloadId = next.id
        preloadJob = scope.launch {
            try {
                if (delayMs > 0L) delay(delayMs)
                val url = resolveUpcoming(next)
                if (url.isNullOrBlank()) return@launch
                val latest = store.state.value
                if (latest.currentSong?.id != current.id) return@launch
                if (QueueTransitions.upcomingSong(latest)?.id != next.id) return@launch
                if (player.currentMediaItem?.mediaId != current.id) return@launch
                if (preloadedIdAfterCurrent() == next.id) return@launch
                clearItemsAfterCurrent()
                player.addMediaItem(MediaItemFactory.build(next, url))
                PreBufferManager.preBufferUpcomingStream(context, next.id, url, scope) {
                    scope.launch { replaceMissingUpcoming(next, url) }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.w(TAG, "Failed to preload '${next.title}': ${e.message}")
            }
        }
    }

    /**
     * Tries again after a failed lookup, because the network can be away for a moment. A song that ends
     * with nothing after it in the player lets Android stop the app while the screen is off.
     */
    private suspend fun resolveUpcoming(next: Song): String? {
        repeat(PRELOAD_TRIES) { attempt ->
            if (attempt > 0) delay(PRELOAD_RETRY_MS)
            try {
                return streamResolver.resolve(next)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.w(TAG, "Failed to preload '${next.title}': ${e.message}")
            }
        }
        return null
    }

    private fun pruneItemsBeforeCurrent() {
        val index = player.currentMediaItemIndex
        if (index > 0) player.removeMediaItems(0, index)
    }

    private fun preloadedIdAfterCurrent(): String? {
        val nextIndex = player.currentMediaItemIndex + 1
        if (nextIndex >= player.mediaItemCount) return null
        return player.getMediaItemAt(nextIndex).mediaId
    }

    private fun clearItemsAfterCurrent() {
        val nextIndex = player.currentMediaItemIndex + 1
        if (nextIndex < player.mediaItemCount) player.removeMediaItems(nextIndex, player.mediaItemCount)
    }

    private companion object {
        const val TAG = "QueueController"
        const val PRELOAD_SETTLE_MS = 1_200L
        const val PRELOAD_TRIES = 5
        const val PRELOAD_RETRY_MS = 20_000L
        const val EXTENSION_WAIT_MS = 2_500L
        const val MAX_CONSECUTIVE_FAILURES = 3
        const val SKIP_DEBOUNCE_MS = 350L
        const val HALT_UNPLAYABLE = "Couldn't play the next songs"
        const val HALT_NO_RADIO = "Couldn't find another song to play"
        const val RETRY_PROGRESS_MS = 15_000L
    }
}

/**
 * Whether the old song has to be stopped before the next one loads: only when something else is
 * still audibly playing. At the natural end of a song nothing is playing, so nothing is paused.
 */
internal fun shouldSilenceOldSong(loadedSongId: String?, nextSongId: String, isPlaying: Boolean): Boolean =
    isPlaying && loadedSongId != nextSongId
