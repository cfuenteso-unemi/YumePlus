/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.player

import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.R
import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import dev.asfakul.yumeiro.data.model.AudioTrack
import dev.asfakul.yumeiro.data.model.PlaybackState
import dev.asfakul.yumeiro.data.model.PlayerRepeatMode
import dev.asfakul.yumeiro.service.PlaybackService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

@OptIn(UnstableApi::class)
class MusicPlayerManager(
    private val context: Context,
    private val onTrackChanged: ((String) -> Unit)? = null
) {
    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private var progressJob: Job? = null

    /**
     * ST-18: the shared ExoPlayer, attached to this manager on first use. Building it (ExoPlayer,
     * media source and extractor factories, ~150 media3 classes to load and verify) ran inside the
     * first Home frame because the ViewModel is created during the first composition (Perfetto,
     * device-check 43828509434). When no player exists yet nothing is playing, so [init] defers the
     * build to the next main-loop message, after the first frame; any command before that attaches
     * it synchronously here. Main thread only, like every caller of this class.
     */
    private var attached: ExoPlayer? = null
    private var recorderReleased = false
    // B-27: counted at most once, and never after release. A manager released before its deferred
    // attach, then touched (a late seek or pause), attached and counted itself with no release left
    // to undo it; screenRecorders stayed above 0 and the background watch stopped saving plays and
    // Home Continue for the rest of the process.
    private var recorderCounted = false
    private val player: ExoPlayer
        get() = attached ?: attach(PlaybackService.getOrCreatePlayer(context), fromCommand = true)

    private val _playbackState = MutableStateFlow(PlaybackState())
    val playbackState: StateFlow<PlaybackState> = _playbackState.asStateFlow()

    /**
     * R16 (G6): kept for the whole process like the player itself. It lived on this screen-scoped
     * manager, so after Back-exit and reopening while music played the queue was empty: no
     * now-playing bar, and "Play next" replaced the playing queue.
     */
    private var currentQueue: List<AudioTrack>
        get() = processQueue
        set(v) { processQueue = v }

    /**
     * A MediaController bound to [PlaybackService]. Binding keeps the media session alive and
     * lets Media3 promote the service to foreground itself when playback starts. The old code
     * called startForegroundService() manually, which crashed with
     * ForegroundServiceDidNotStartInTimeException whenever playback did not start (bad file,
     * pause, error) within the system deadline.
     */
    private var controllerFuture: ListenableFuture<MediaController>? = null

    /** Decoder name from the analytics callback (the Format alone doesn't carry it). */
    private var audioDecoderName: String? = null

    private fun refreshCodec() {
        val selected = runCatching {
            player.currentTracks.groups.firstOrNull { it.type == androidx.media3.common.C.TRACK_TYPE_AUDIO && it.isSelected }
                ?.let { g -> (0 until g.length).firstOrNull { g.isTrackSelected(it) }?.let { g.getTrackFormat(it) } }
        }.getOrNull()
        val decoded = runCatching { player.audioFormat }.getOrNull()
        // The decoded format knows the real sample rate and PCM depth; the track format the bitrate.
        val a = AudioCodecInfo.from(selected, audioDecoderName)
        val b = AudioCodecInfo.from(decoded, audioDecoderName)
        val info = when {
            a == null -> b
            b == null -> a
            else -> a.copy(
                mime = a.mime ?: b.mime, codecs = a.codecs ?: b.codecs, bitrate = a.bitrate ?: b.bitrate,
                sampleRate = a.sampleRate ?: b.sampleRate, channels = a.channels ?: b.channels, bitDepth = a.bitDepth ?: b.bitDepth,
            )
        }
        if (info != _playbackState.value.audioCodec) _playbackState.update { it.copy(audioCodec = info) }
    }

    private val analyticsListener = object : androidx.media3.exoplayer.analytics.AnalyticsListener {
        override fun onAudioDecoderInitialized(
            eventTime: androidx.media3.exoplayer.analytics.AnalyticsListener.EventTime,
            decoderName: String, initializedTimestampMs: Long, initializationDurationMs: Long,
        ) { audioDecoderName = decoderName; refreshCodec() }

        override fun onAudioInputFormatChanged(
            eventTime: androidx.media3.exoplayer.analytics.AnalyticsListener.EventTime,
            format: androidx.media3.common.Format,
            decoderReuseEvaluation: androidx.media3.exoplayer.DecoderReuseEvaluation?,
        ) { refreshCodec() }
    }

    private val playerListener = object : Player.Listener {
        override fun onTracksChanged(tracks: androidx.media3.common.Tracks) { refreshCodec() }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _playbackState.update { it.copy(isPlaying = isPlaying) }
            dev.asfakul.yumeiro.online.PlayingNow.music(isPlaying) // FE-P
            if (isPlaying) {
                startProgressTracker()
            } else {
                stopProgressTracker()
                updateCurrentPosition()
            }
        }

        override fun onPlaybackStateChanged(state: Int) {
            when (state) {
                Player.STATE_READY -> {
                    _playbackState.update {
                        it.copy(
                            durationMs = player.duration.coerceAtLeast(0L),
                            bufferedPositionMs = player.bufferedPosition.coerceAtLeast(0L),
                            errorMessage = null
                        )
                    }
                }
                Player.STATE_ENDED -> {
                    _playbackState.update {
                        it.copy(
                            isPlaying = false,
                            currentPositionMs = it.durationMs
                        )
                    }
                }
                Player.STATE_BUFFERING -> {}
                Player.STATE_IDLE -> {}
            }
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            val currentIndex = player.currentMediaItemIndex
            noteTasteOutcome(reason)
            if (currentIndex in currentQueue.indices) {
                val track = currentQueue[currentIndex]
                _playbackState.update {
                    it.copy(
                        currentTrack = track,
                        currentQueueIndex = currentIndex,
                        currentPositionMs = 0L,
                        durationMs = if (track.durationMs > 0) track.durationMs else 0L,
                        errorMessage = null,
                        audioCodec = null,
                    )
                }
                // playTrack() already records the first track of a newly loaded queue.
                if (reason != Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED) {
                    onTrackChanged?.invoke(track.id)
                }
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            // r34 item 10: a YouTube Music song is being reloaded / skipped (YmRecovery runs first); no error flash.
            if (dev.asfakul.yumeiro.youtube.music.YmRecovery.isRecovering()) return
            val yt = dev.asfakul.yumeiro.youtube.music.YmRecovery.finalMessage(player, error)
            val message = if (yt != null) yt else when (error.errorCode) {
                PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND -> tr(R.string.audio_file_not_found_on_device, "Audio file not found on device")
                PlaybackException.ERROR_CODE_DECODING_FAILED -> tr(R.string.unsupported_audio_format, "Unsupported audio format")
                else -> "Playback error: ${error.localizedMessage ?: "File unplayable"}"
            }
            _playbackState.update {
                it.copy(
                    isPlaying = false,
                    errorMessage = message
                )
            }
        }

        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
            _playbackState.update { it.copy(isShuffleEnabled = shuffleModeEnabled) }
        }

        override fun onRepeatModeChanged(repeatMode: Int) {
            val mode = when (repeatMode) {
                Player.REPEAT_MODE_ONE -> PlayerRepeatMode.ONE
                Player.REPEAT_MODE_ALL -> PlayerRepeatMode.ALL
                else -> PlayerRepeatMode.OFF
            }
            _playbackState.update { it.copy(repeatMode = mode) }
        }
    }

    /** GATE-1-MUSIC-START: the player was built elsewhere (headset Play); attach so this screen shows it. */
    private val onPlayerBuilt: (ExoPlayer) -> Unit = { p -> if (attached == null && !recorderReleased) attach(p) }

    /**
     * GATE-1-MUSIC-START-2: [fromCommand] is true when a music command (playTrack) builds the player.
     * The command has already set the new track and queue; restoring an empty player's state then
     * cleared them, so the first song tap after a cold start showed no now-playing screen
     * (AppNavigationCrashTest.darkThemeRenders, CI 44976838656). An empty player has nothing to restore.
     */
    private fun attach(p: ExoPlayer, fromCommand: Boolean = false): ExoPlayer {
        PlaybackService.stopWhenBuilt(onPlayerBuilt)
        attached = p
        p.addListener(playerListener)
        // G5-PC1: while this listener records plays, the process-wide watch does not.
        if (onTrackChanged != null && !recorderReleased && !recorderCounted) {
            recorderCounted = true
            dev.asfakul.yumeiro.data.MusicPlayHistory.screenRecorders.incrementAndGet()
        }
        runCatching { p.addAnalyticsListener(analyticsListener) }
        refreshCodec()
        // If music is already playing (activity recreated), reconnect to the session now;
        // otherwise connect lazily on first playback.
        if (p.mediaItemCount > 0) connectSession()
        // Restore playback state if player was already playing in background
        val keepCommandState = fromCommand && p.mediaItemCount == 0 &&
            dev.asfakul.yumeiro.FeatureFlags.isOn(dev.asfakul.yumeiro.FeatureFlags.Flag.MUSIC_PLAYER_ON_USE)
        if (!keepCommandState) restoreExistingState()
        return p
    }

    /** True once the shared player is attached (tests). */
    internal val isAttached: Boolean get() = attached != null

    init {
        // An existing player (music playing in the background, activity recreated) is attached
        // now so the now-playing bar is right on the first frame; it costs no player build.
        // GATE-1-MUSIC-START: with no player alive nothing plays, so the build waits for the first
        // command ([player]); the deferred build still blocked the main thread 1.6-3.9 s right after
        // start on api33-lowram (device-check 44973946688 / 44973948479, getOrCreatePlayer:60).
        if (PlaybackService.sharedPlayer != null) attach(PlaybackService.getOrCreatePlayer(context))
        else if (dev.asfakul.yumeiro.FeatureFlags.isOn(dev.asfakul.yumeiro.FeatureFlags.Flag.MUSIC_PLAYER_ON_USE))
            PlaybackService.whenBuilt(onPlayerBuilt)
        else scope.launch { if (attached == null) attach(PlaybackService.getOrCreatePlayer(context)) }
        // Last.fm scrobbling is watched by the shared player (BackgroundPlaybackWatch), so it keeps
        // working after this screen-scoped manager is released. Queued listens are sent now.
        scope.launch(Dispatchers.IO) { runCatching { dev.asfakul.yumeiro.scrobble.Scrobbler.flush(context) } }
    }

    private fun connectSession() {
        if (controllerFuture != null) return
        // Robolectric's bindService shadow hands Media3 a null ComponentName; unit tests run
        // without the session service (real devices always bind).
        if (android.os.Build.FINGERPRINT == "robolectric") return
        controllerFuture = runCatching {
            val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
            MediaController.Builder(context, token).buildAsync()
        }.onFailure { Log.w(TAG, "Unable to connect media session", it) }.getOrNull()
    }

    /** Runs a player command, never letting an exception reach the UI thread. */
    private inline fun safely(action: String, block: () -> Unit) {
        try {
            block()
        } catch (e: Exception) {
            Log.w(TAG, "Player command failed: $action", e)
            _playbackState.update { it.copy(errorMessage = "Playback error: ${e.localizedMessage ?: action}") }
        }
    }

    private fun restoreExistingState() {
        val isPlaying = player.isPlaying
        val duration = player.duration.coerceAtLeast(0L)
        val position = player.currentPosition.coerceAtLeast(0L)
        val repeat = when (player.repeatMode) {
            Player.REPEAT_MODE_ONE -> PlayerRepeatMode.ONE
            Player.REPEAT_MODE_ALL -> PlayerRepeatMode.ALL
            else -> PlayerRepeatMode.OFF
        }

        val count = player.mediaItemCount
        if (count > 0) {
            val items = (0 until count).map { player.getMediaItemAt(it) }
            if (currentQueue.map { it.id } != items.map { it.mediaId }) currentQueue = items.map(::trackFrom)
        } else currentQueue = emptyList()
        val index = player.currentMediaItemIndex.takeIf { count > 0 && it in currentQueue.indices } ?: -1

        _playbackState.update {
            it.copy(
                currentTrack = currentQueue.getOrNull(index),
                queue = currentQueue,
                currentQueueIndex = index,
                isPlaying = isPlaying,
                durationMs = duration,
                currentPositionMs = position,
                isShuffleEnabled = player.shuffleModeEnabled,
                repeatMode = repeat
            )
        }

        if (isPlaying) {
            startProgressTracker()
        }
    }

    private fun startProgressTracker() {
        progressJob?.cancel()
        progressJob = scope.launch {
            while (isActive) {
                updateCurrentPosition()
                // Round 2: 300 ms on screen, 2 s in the background, slower when the phone is warm.
                delay(HeatGuard.interval(300, dev.asfakul.yumeiro.update.AppVisibility.isForeground))
            }
        }
    }

    private fun stopProgressTracker() {
        progressJob?.cancel()
        progressJob = null
    }

    private fun updateCurrentPosition() {
        val pos = player.currentPosition.coerceAtLeast(0L)
        val dur = player.duration.let { if (it > 0) it else _playbackState.value.durationMs }
        val buf = player.bufferedPosition.coerceAtLeast(0L)
        _playbackState.update {
            it.copy(
                currentPositionMs = pos,
                durationMs = dur,
                bufferedPositionMs = buf
            )
        }
    }

    /** Rebuilds a queue entry from the player when the process-wide queue does not match it. */
    internal fun trackFrom(item: MediaItem): AudioTrack {
        val m = item.mediaMetadata
        return AudioTrack(
            id = item.mediaId, title = m.title?.toString().orEmpty(), artist = m.artist?.toString().orEmpty(),
            album = m.albumTitle?.toString().orEmpty(), durationMs = 0L,
            // r50 item 41: a music-server song keeps its unsigned yusub: id / art (the signed URLs carry a token).
            uri = if (item.mediaId.startsWith("${dev.asfakul.yumeiro.music.server.MusicServer.SCHEME}:")) item.mediaId else item.localConfiguration?.uri?.toString().orEmpty(),
            albumArtUri = m.extras?.getString(ART_EXTRA) ?: m.artworkUri?.toString(),
        )
    }

    /** r44 music: after "Edit song", the queue, the player page and the notification show the new names. */
    fun refreshNames() = safely("refresh names") {
        val edited = currentQueue.map { dev.asfakul.yumeiro.music.SongEdits.apply(it) }
        if (edited == currentQueue) return@safely
        val changed = edited.indices.filter { edited[it] != currentQueue[it] }
        currentQueue = edited
        val cur = _playbackState.value.currentTrack?.let { dev.asfakul.yumeiro.music.SongEdits.apply(it) }
        _playbackState.update { it.copy(currentTrack = cur, queue = currentQueue) }
        // Same URI, new names: Media3 updates the item in place (playback is not restarted).
        changed.filter { it < player.mediaItemCount }.forEach { i -> runCatching { player.replaceMediaItem(i, createMediaItem(edited[i])) } }
        persistQueue()
    }

    private fun createMediaItem(track: AudioTrack): MediaItem {
        val metadata = MediaMetadata.Builder()
            .setTitle(track.title)
            .setArtist(track.artist)
            .setAlbumTitle(track.album)
            .apply { track.albumArtUri?.let { setExtras(android.os.Bundle().apply { putString(ART_EXTRA, it) }) } }
            .apply {
                track.albumArtUri?.let { artUri ->
                    // r50 item 41: music-server art / streams are signed only here, never stored.
                    setArtworkUri(Uri.parse(dev.asfakul.yumeiro.music.server.MusicServer.resolve(context, artUri)))
                }
            }
            .build()

        return MediaItem.Builder()
            .setUri(Uri.parse(dev.asfakul.yumeiro.music.server.MusicServer.resolve(context, track.uri)))
            .setMediaId(track.id)
            .setMediaMetadata(metadata)
            .build()
    }

    fun playTrack(picked: AudioTrack, queue: List<AudioTrack> = listOf(picked), startMs: Long = 0L) {
        connectSession()
        // r44 music ("Edit song"): the names the user gave a song are the ones the player and notification show.
        val track = dev.asfakul.yumeiro.music.SongEdits.apply(picked)
        currentQueue = if (queue.isNotEmpty()) playable(queue, track.id).map { dev.asfakul.yumeiro.music.SongEdits.apply(it) } else listOf(track)
        val startIndex = currentQueue.indexOfFirst { it.id == track.id }.coerceAtLeast(0)

        val mediaItems = currentQueue.map { createMediaItem(it) }

        _playbackState.update {
            it.copy(
                currentTrack = track,
                queue = currentQueue,
                currentQueueIndex = startIndex,
                currentPositionMs = startMs,
                durationMs = track.durationMs,
                errorMessage = null
            )
        }

        persistQueue(track)
        try {
            player.setMediaItems(mediaItems, startIndex, startMs.coerceAtLeast(0L))
            player.prepare()
            player.play()
            onTrackChanged?.invoke(track.id)
        } catch (e: Exception) {
            _playbackState.update {
                it.copy(errorMessage = "Failed to load audio: ${e.localizedMessage}")
            }
        }
    }

// 22-Dec items 60-E / 61: the song that was playing and since when, to tell a full play from an early skip.
    private var tasteTrack: AudioTrack? = null
    private var tasteSince = 0L

    private fun noteTasteOutcome(reason: Int) {
        val prev = tasteTrack
        val now = android.os.SystemClock.elapsedRealtime()
        if (prev != null && reason != Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED) {
            val o = dev.asfakul.yumeiro.intel.MusicTaste.outcome(
                now - tasteSince,
                ended = reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO,
                repeated = reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT,
            )
            dev.asfakul.yumeiro.intel.MusicTaste.record(context, prev.id, prev.artist, o)
        }
        tasteTrack = currentQueue.getOrNull(player.currentMediaItemIndex)
        tasteSince = now
    }

        fun playNext(picked: AudioTrack) = safely("play next") {
        val track = dev.asfakul.yumeiro.music.SongEdits.apply(picked)
        if (currentQueue.isEmpty() || player.mediaItemCount == 0) {
            playTrack(track, listOf(track))
            return@safely
        }
        val insertIndex = (player.currentMediaItemIndex + 1).coerceIn(0, currentQueue.size)
        currentQueue = currentQueue.toMutableList().apply { add(insertIndex, track) }
        player.addMediaItem(insertIndex.coerceAtMost(player.mediaItemCount), createMediaItem(track))
        _playbackState.update { it.copy(queue = currentQueue) }
        persistQueue()
    }

    fun addToQueue(track: AudioTrack) = addMultipleToQueue(listOf(track))

    fun addMultipleToQueue(picked: List<AudioTrack>) = safely("add to queue") {
        val tracks = (if (picked.size > 1) playable(picked, null) else picked).map { dev.asfakul.yumeiro.music.SongEdits.apply(it) }
        if (tracks.isEmpty()) return@safely
        if (currentQueue.isEmpty() || player.mediaItemCount == 0) {
            playTrack(tracks.first(), tracks)
            return@safely
        }
        currentQueue = currentQueue + tracks
        player.addMediaItems(tracks.map { createMediaItem(it) })
        _playbackState.update { it.copy(queue = currentQueue) }
        persistQueue()
    }

    /** 22-Dec items 60-B/C: songs marked Don't play again or snoozed leave a queue (not the one picked by hand). */
    private fun playable(queue: List<AudioTrack>, picked: String?): List<AudioTrack> = runCatching {
        dev.asfakul.yumeiro.intel.Interest.playable(dev.asfakul.yumeiro.intel.Interest.snapshot(context), queue, picked, System.currentTimeMillis()) { it.id to it.artist }
    }.getOrDefault(queue)

/** 22-Dec item 60-A: Play next / Move to end of a queued song (the playing one keeps playing). */
    fun moveInQueue(from: Int, target: Int) = safely("move in queue") {
        val to = if (target < 0) currentQueue.lastIndex else target // -1 = Move to end
        val inRange = from in currentQueue.indices && to in currentQueue.indices && maxOf(from, to) < player.mediaItemCount
        if (inRange && from != to) {
            currentQueue = dev.asfakul.yumeiro.music.QueueSwipe.moved(currentQueue, from, to)
            player.moveMediaItem(from, to)
            _playbackState.update { it.copy(queue = currentQueue, currentQueueIndex = player.currentMediaItemIndex) }
            persistQueue()
        }
    }

        fun removeFromQueue(index: Int) = safely("remove from queue") {
        if (index in currentQueue.indices && index < player.mediaItemCount) {
            currentQueue = currentQueue.toMutableList().apply { removeAt(index) }
            player.removeMediaItem(index)
            _playbackState.update { it.copy(queue = currentQueue) }
            persistQueue()
        }
    }

    /**
     * G6-QP: saves the queue for Home Continue after a process death (ADR-019). Called by each
     * queue change made here; the sync from the player in restoreExistingState is not a change.
     */
    private fun persistQueue(current: AudioTrack? = _playbackState.value.currentTrack) {
        runCatching { LastPlayed.saveQueue(context, currentQueue, current) }
            .onFailure { Log.w(TAG, "queue not saved: ${it.javaClass.simpleName}") }
    }

    fun togglePlayPause() = safely("play/pause") {
        if (player.playbackState == Player.STATE_IDLE && currentQueue.isNotEmpty()) {
            val track = _playbackState.value.currentTrack ?: currentQueue.first()
            playTrack(track, currentQueue)
            return@safely
        }
        if (player.isPlaying) {
            player.pause()
        } else {
            if (player.playbackState == Player.STATE_ENDED) player.seekTo(player.currentMediaItemIndex, 0L)
            connectSession()
            player.play()
        }
    }

    /** Stops playback, clears the queue and resets the UI state (mini player disappears). */
    fun stop() = safely("stop") {
        stopProgressTracker()
        player.stop()
        player.clearMediaItems()
        currentQueue = emptyList()
        val keep = _playbackState.value
        _playbackState.value = PlaybackState(
            isShuffleEnabled = keep.isShuffleEnabled,
            repeatMode = keep.repeatMode
        )
    }

    /** Player volume 0..1 (used by the sleep timer fade-out; separate from the system volume). */
    fun setPlayerVolume(v: Float) = safely("volume") { player.volume = v.coerceIn(0f, 1f) }

    fun pause() {
        if (player.isPlaying) {
            player.pause()
        }
    }

    fun seekTo(positionMs: Long) = safely("seek") {
        player.seekTo(positionMs.coerceAtLeast(0L))
        _playbackState.update { it.copy(currentPositionMs = positionMs) }
    }

    fun next() = safely("next") {
        if (player.hasNextMediaItem()) {
            player.seekToNextMediaItem()
        } else if (_playbackState.value.repeatMode == PlayerRepeatMode.ALL && currentQueue.isNotEmpty()) {
            player.seekTo(0, 0L)
        }
    }

    fun previous() = safely("previous") {
        if (player.currentPosition > 3000L) {
            player.seekTo(0L)
        } else if (player.hasPreviousMediaItem()) {
            player.seekToPreviousMediaItem()
        } else {
            player.seekTo(0L)
        }
    }

    fun toggleShuffle() = safely("shuffle") {
        val newShuffle = !player.shuffleModeEnabled
        player.shuffleModeEnabled = newShuffle
        _playbackState.update { it.copy(isShuffleEnabled = newShuffle) }
    }

    fun cycleRepeatMode() = safely("repeat") {
        val nextMode = when (player.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
        player.repeatMode = nextMode
    }

    fun playQueueIndex(index: Int) = safely("queue index") {
        if (index in currentQueue.indices && index < player.mediaItemCount) {
            player.seekTo(index, 0L)
            player.play()
        }
    }

    fun clearError() {
        _playbackState.update { it.copy(errorMessage = null) }
    }

    fun release() {
        PlaybackService.stopWhenBuilt(onPlayerBuilt)
        stopProgressTracker()
        // Not attached yet: nothing to detach, and no reason to build the player now.
        attached?.let { p ->
            p.removeListener(playerListener)
            runCatching { p.removeAnalyticsListener(analyticsListener) }
        }
        if (!recorderReleased) {
            recorderReleased = true
            if (recorderCounted) dev.asfakul.yumeiro.data.MusicPlayHistory.screenRecorders.decrementAndGet()
        }
        scope.cancel()
        controllerFuture?.let { future -> runCatching { MediaController.releaseFuture(future) } }
        controllerFuture = null
        // The shared player itself is not released so background playback continues.
    }

    internal companion object {
        /** r50 item 41: the unsigned art URI kept with a queue entry. */
        const val ART_EXTRA = "yu_art"
        @Volatile private var processQueue: List<AudioTrack> = emptyList()
        private const val TAG = "MusicPlayerManager"

        /** G5-PC2: the full track (album art, album id) for a queued [id], if it is in the queue. */
        fun queuedTrack(id: String): AudioTrack? = processQueue.firstOrNull { it.id == id }
    }
}
