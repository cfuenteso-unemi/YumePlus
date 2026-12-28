/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.service

import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import dev.asfakul.yumeiro.MainActivity
import dev.asfakul.yumeiro.player.equalizer.EqualizerManager

@OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {
    /** r41 item 57: preference lookups go through the application (per-profile settings, ProfilePrefs). */
    override fun getSharedPreferences(name: String?, mode: Int): android.content.SharedPreferences =
        applicationContext?.takeIf { it !== this }?.getSharedPreferences(name, mode) ?: super.getSharedPreferences(name, mode)


    private var mediaSession: MediaSession? = null

    companion object {
        @Volatile
        var sharedPlayer: ExoPlayer? = null
            private set

        /**
         * G6-WL: wake mode for the item about to play. Streams (YouTube Music `mtyt:`, http/https/…)
         * need `WAKE_MODE_NETWORK` (wake lock + Wi-Fi lock) or Wi-Fi may enter power save with the
         * screen off and the song stalls; device files keep `WAKE_MODE_LOCAL` (no Wi-Fi lock, less
         * battery). Same rule as the video/stream player (StreamMediaFactory).
         */
        internal fun wakeModeFor(uri: String?): Int =
            if (uri != null && (uri.trim().startsWith(dev.asfakul.yumeiro.youtube.YouTubeAudioDataSource.SCHEME + ":", ignoreCase = true) ||
                    dev.asfakul.yumeiro.stream.StreamMediaFactory.isNetworkUri(uri))) C.WAKE_MODE_NETWORK else C.WAKE_MODE_LOCAL

        /**
         * Tests only: forget the process player so a test can start from a cold process. Not
         * released: ExoPlayer.release() waits for its playback thread against SystemClock, which
         * Robolectric's paused clock never advances (CI 43831093449 hung in the unit tests).
         */
        @androidx.annotation.VisibleForTesting
        internal fun forgetSharedPlayerForTest() = synchronized(this) { sharedPlayer = null }

        /**
         * GATE-1-MUSIC-START: told (on the main thread, next message) when the process player is built
         * by someone else (the session service for a headset Play), so a screen that waits for its
         * first command still shows that music.
         */
        private val builtListeners = java.util.concurrent.CopyOnWriteArrayList<(ExoPlayer) -> Unit>()
        private val mainHandler by lazy { android.os.Handler(android.os.Looper.getMainLooper()) }

        fun whenBuilt(listener: (ExoPlayer) -> Unit) { builtListeners += listener }
        fun stopWhenBuilt(listener: (ExoPlayer) -> Unit) { builtListeners -= listener }

        internal const val MUSIC_START_BUFFER_MS = 750
        internal const val MUSIC_REBUFFER_MS = 2_000
        private const val WARM_NEXT_DELAY_MS = 4_000L
        @Volatile private var warmContext: android.content.Context? = null
        private val warmNext = Runnable {
            val p = sharedPlayer ?: return@Runnable
            val ctx = warmContext ?: return@Runnable
            val next = p.nextMediaItemIndex.takeIf { it != C.INDEX_UNSET } ?: return@Runnable
            val id = dev.asfakul.yumeiro.youtube.YouTubeAudioDataSource.videoIdOf(p.getMediaItemAt(next).localConfiguration?.uri) ?: return@Runnable
            dev.asfakul.yumeiro.youtube.YouTube.warm(ctx, id)
        }

        private fun songOf(item: androidx.media3.common.MediaItem?): String? =
            dev.asfakul.yumeiro.youtube.YouTubeAudioDataSource.videoIdOf(item?.localConfiguration?.uri)

        fun getOrCreatePlayer(context: android.content.Context): ExoPlayer {
            val existing = sharedPlayer
            if (existing != null) return existing
            synchronized(this) {
                val current = sharedPlayer
                if (current != null) return current
                // mtyt:// (YouTube Music) URIs resolve to fresh stream URLs on the loader thread.
                val sources = androidx.media3.exoplayer.source.DefaultMediaSourceFactory(
                    dev.asfakul.yumeiro.youtube.YouTubeAudioDataSource.Factory(context.applicationContext)
                )
                val player = ExoPlayer.Builder(context.applicationContext, dev.asfakul.yumeiro.player.DynamicRangeCompressor.musicRenderers(context.applicationContext))
                    .setMediaSourceFactory(sources)
                    // r44 music (click to play): ExoPlayer waited for 2.5 s of audio before the first sound; music
                    // starts after 0.75 s (after a stall, 2 s, so a weak signal does not stutter on and off).
                    .setLoadControl(
                        androidx.media3.exoplayer.DefaultLoadControl.Builder()
                            .setBufferDurationsMs(
                                androidx.media3.exoplayer.DefaultLoadControl.DEFAULT_MIN_BUFFER_MS,
                                androidx.media3.exoplayer.DefaultLoadControl.DEFAULT_MAX_BUFFER_MS,
                                MUSIC_START_BUFFER_MS, MUSIC_REBUFFER_MS,
                            ).build()
                    )
                    .build().apply {
                    val audioAttributes = AudioAttributes.Builder()
                        .setUsage(C.USAGE_MEDIA)
                        .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                        .build()
                    setAudioAttributes(audioAttributes, true)
                    setHandleAudioBecomingNoisy(true)
                    setWakeMode(C.WAKE_MODE_LOCAL)
                }

                player.addAnalyticsListener(object : AnalyticsListener {
                    override fun onAudioSessionIdChanged(
                        eventTime: AnalyticsListener.EventTime,
                        audioSessionId: Int
                    ) {
                        if (audioSessionId > 0) {
                            EqualizerManager.getInstance(context).attachAudioSession(audioSessionId)
                        }
                    }
                })

                val app = context.applicationContext
                warmContext = app
                player.addListener(object : androidx.media3.common.Player.Listener {
                    private var lastSong: String? = null

                    override fun onIsPlayingChanged(isPlaying: Boolean) {
                        dev.asfakul.yumeiro.player.ListeningTime.playerIsPlaying(app, isPlaying)
                        // 22-Dec item 17: a paused song keeps loading into the cache later (skipped if it plays again).
                        if (!isPlaying) dev.asfakul.yumeiro.youtube.music.SongCacheFill.later(app, songOf(player.currentMediaItem))
                    }

                    override fun onMediaItemTransition(mediaItem: androidx.media3.common.MediaItem?, reason: Int) {
                        // 22-Dec item 17: the song just left is finished into the cache in the background.
                        lastSong?.takeIf { it != songOf(mediaItem) }?.let { dev.asfakul.yumeiro.youtube.music.SongCacheFill.later(app, it, 0) }
                        lastSong = songOf(mediaItem)
                        player.setWakeMode(wakeModeFor(mediaItem?.localConfiguration?.uri?.toString()))
                        // r44 music: the next YouTube Music song is worked out while this one plays, so Next and the
                        // automatic move to it start at once. Delayed so it never competes with this song's start.
                        mainHandler.removeCallbacks(warmNext)
                        mainHandler.postDelayed(warmNext, WARM_NEXT_DELAY_MS)
                    }
                })

                // R16: scrobbling follows the shared player, not the screen (see BackgroundPlaybackWatch).
                dev.asfakul.yumeiro.player.BackgroundPlaybackWatch.attach(app, player)
                // r34 item 10: a YouTube Music song that fails to load gets a fresh link, then the next song.
                dev.asfakul.yumeiro.youtube.music.YmRecovery.attach(app, player)

                sharedPlayer = player
                if (builtListeners.isNotEmpty()) mainHandler.post { builtListeners.forEach { it(player) } }
                return player
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        val player = getOrCreatePlayer(this)

        // Attach audio session if already initialized
        val sessionId = player.audioSessionId
        if (sessionId > 0) {
            EqualizerManager.getInstance(this).attachAudioSession(sessionId)
        }

        // Item 50: the tap opens Now Playing, not only the app.
        val intent = Intent(this, MainActivity::class.java).apply {
            action = dev.asfakul.yumeiro.ui.navigation.PlayerNav.ACTION_MUSIC
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }

        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        mediaSession = MediaSession.Builder(this, player)
            .setSessionActivity(pendingIntent)
            .build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? {
        return mediaSession
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = mediaSession?.player
        // 22-Dec item 17: the app closed mid-song: the song still ends up whole in the cache.
        dev.asfakul.yumeiro.youtube.music.SongCacheFill.later(applicationContext, songOf(player?.currentMediaItem), 0)
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0) {
            // Nothing is playing: stop the paused player and the service when the app is swiped away.
            runCatching { player?.stop() }
            stopSelf()
        }
    }

    override fun onDestroy() {
        // Only the session is released. The ExoPlayer is process-wide and still referenced by
        // MusicPlayerManager; releasing it here left the UI driving a dead player (silent
        // failures and crashes after the service was recreated).
        mediaSession?.release()
        mediaSession = null
        super.onDestroy()
    }
}
