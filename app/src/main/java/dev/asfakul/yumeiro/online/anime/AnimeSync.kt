/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.online.anime

import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.R
import android.content.Context
import android.net.Uri
import android.util.Log
import dev.asfakul.yumeiro.network.NetworkClient
import dev.asfakul.yumeiro.online.OnlineDetail
import dev.asfakul.yumeiro.online.OnlineKind
import dev.asfakul.yumeiro.online.OnlineEpisode
import dev.asfakul.yumeiro.online.OnlineSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.Collections

/**
 * Anime extras for online playback: AniSkip intro/outro times for the playing episode, and
 * AniList / MyAnimeList progress updates when an episode is watched (85%).
 */
object AnimeSync {
    private const val TAG = "AnimeSync"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    data class Skips(val key: String, val segments: List<AniSkip.Segment>)
    private val _skips = MutableStateFlow<Skips?>(null)
    val skips: StateFlow<Skips?> = _skips.asStateFlow()

    private val synced = Collections.synchronizedSet(HashSet<String>())

    /** Episode number used by AniSkip / trackers (episode, else its position in the list). */
    fun episodeNumber(episode: OnlineEpisode?, index: Int): Int? = episode?.episode ?: (index + 1).takeIf { episode != null }

    /**
     * Loads skip times for the video now playing: AniSkip for anime (MyAnimeList id), IntroDB for other
     * shows and movies that have an IMDb id (SKIP-2).
     */
    fun load(context: Context, detail: OnlineDetail, episode: OnlineEpisode?, index: Int, durationMs: Long) {
        val anime = AnimeIds.isAnime(detail)
        val imdb = detail.imdbId?.takeIf { it.isNotBlank() && !anime && detail.kind != OnlineKind.LIVE }
        val num = episodeNumber(episode, index)
        // A series episode is IMDb id + season (1 when the source gives none) + episode; a movie the IMDb id alone.
        val tvEpisode = imdb != null && episode != null && detail.kind != OnlineKind.MOVIE
        if (num == null && imdb == null) { _skips.value = null; return }
        val key = keyOf(detail, episode, num)
        if (_skips.value?.key == key) return
        _skips.value = Skips(key, emptyList())
        if (!OnlineSettings.skipIntro.value) return
        if (!anime && imdb == null) return
        if (tvEpisode && episode?.episode == null) return
        val app = context.applicationContext
        scope.launch {
            val client = NetworkClient.get(app)
            // r41 item 54: the exact entry (season, not the movie / a special) and the episode number inside it.
            val target = if (anime) {
                var t: SkipMatch.Target? = null
                for (wait in listOf(0L, 3_000L)) {
                    if (wait > 0) kotlinx.coroutines.delay(wait)
                    val r = runCatching { SkipMatch.target(client, detail.name, detail.year, detail.aniListId, detail.malId, episode?.season?.takeIf { it > 0 }, num ?: return@launch, detail.kind == OnlineKind.MOVIE) }
                    if (r.isSuccess) { t = r.getOrNull(); break }
                }
                t ?: return@launch
            } else null
            android.util.Log.i("YuSkip", "r41-54 ${detail.name} ep=$num season=${episode?.season} -> mal=${target?.malId} ep=${target?.episode}")
            // SKIP-1: every submission is kept; the player picks the one that fits the video's length
            // (known only once it plays). A failed request is tried again twice before giving up.
            var segs: List<AniSkip.Segment>? = null
            for (wait in listOf(0L, 3_000L, 10_000L)) {
                if (wait > 0) kotlinx.coroutines.delay(wait)
                if (_skips.value?.key != key) return@launch
                segs = if (target != null) AniSkip.fetch(client, target.malId, target.episode)
                else IntroDb.fetch(client, imdb!!, if (tvEpisode) episode?.season ?: 1 else null, if (tvEpisode) episode?.episode else null)
                if (segs != null) break
            }
            if (_skips.value?.key == key) _skips.value = Skips(key, segs.orEmpty())
        }
    }

    /** r37 item 22: a downloaded file plays: its saved intro / outro times (from the download) drive Skip as online. */
    fun useOffline(key: String, segments: List<AniSkip.Segment>) {
        _skips.value = if (OnlineSettings.skipIntro.value) Skips(key, segments) else Skips(key, emptyList())
    }

    /** Issue #79: a saved file plays as the title's session: its saved times count for that episode (no lookup). */
    fun useSaved(detail: OnlineDetail, episode: OnlineEpisode?, index: Int, segments: List<AniSkip.Segment>) {
        useOffline(keyOf(detail, episode, episodeNumber(episode, index)), segments)
    }

    /** r37 item 22: the download stopped playing; its times go (online playback loads its own). */
    fun clearOffline(key: String) { if (_skips.value?.key == key) _skips.value = null }

    private fun keyOf(detail: OnlineDetail, episode: OnlineEpisode?, num: Int?) = "${detail.api}|${detail.url}|${num ?: 0}|${episode?.season ?: 0}"

    /** r37 item 13: the picked intro / recap / outro times of what is playing (empty when none are known). */
    fun segmentsFor(detail: OnlineDetail, episode: OnlineEpisode?, index: Int, durationMs: Long): List<AniSkip.Segment> {
        val s = _skips.value ?: return emptyList()
        if (s.key != keyOf(detail, episode, episodeNumber(episode, index))) return emptyList()
        return AniSkip.pick(s.segments, durationMs)
    }

    /**
     * r37 item 15: where the episode counts as fully watched. With known end credits that is where they start
     * (the intro and the outro are not needed), else [OnlineHistory]'s usual near-the-end mark (null).
     * Credits that start before the last quarter (a mid-episode song) do not count.
     */
    fun watchedAt(segments: List<AniSkip.Segment>, durationMs: Long): Long? {
        if (durationMs <= 0) return null
        val outro = segments.lastOrNull { it.kind == AniSkip.Kind.OUTRO || it.kind == AniSkip.Kind.MIXED_OUTRO } ?: return null
        return outro.startMs.takeIf { it >= durationMs * 3 / 4 && it < durationMs }
    }

    private val attempts = java.util.concurrent.ConcurrentHashMap<String, Int>()
    private const val MAX_ATTEMPTS = 3
    private val ANIME_TRACKERS = listOf("anilist", "mal", "kitsu")

    /** A tracker that threw gets its key back (tried again on a later progress tick), at most [MAX_ATTEMPTS] times. */
    private fun failed(key: String, what: String, e: Throwable) {
        Log.w(TAG, what, e)
        val n = attempts.merge(key, 1) { a, b -> a + b } ?: 1
        if (n < MAX_ATTEMPTS) synced.remove(key)
    }

    /**
     * Called with player progress; updates each signed-in tracker once per episode.
     *
     * IG-2: each tracker has its own once-per-episode key and its own failure handling. Before, AniList,
     * MAL and Kitsu ran unguarded ahead of Trakt and Simkl inside one runCatching, so a Kitsu 401 (an
     * expired token) skipped Trakt and Simkl, and the whole episode was retried on every ~5 s progress
     * tick for the rest of playback.
     */
    fun onProgress(context: Context, detail: OnlineDetail, episode: OnlineEpisode?, index: Int, positionMs: Long, durationMs: Long) {
        // TRACK-2: with Tracking V2 switched on, V2 owns tracker writes (disk queue, matching, retries).
        if (dev.asfakul.yumeiro.tracking.v2.TrackV2.onVideo(context, detail, episode, index, positionMs, durationMs)) return
        if (durationMs <= 0 || positionMs < durationMs * dev.asfakul.yumeiro.tracking.TrackThreshold.fraction()) return
        if (dev.asfakul.yumeiro.security.Privacy.incognito.value) return
        val isAnime = AnimeIds.isAnime(detail)
        val trackable = detail.kind != OnlineKind.LIVE && detail.kind != OnlineKind.OTHER
        val wanted = buildList {
            if (isAnime && AniList.signedIn) add("anilist")
            if (isAnime && MyAnimeList.signedIn) add("mal")
            if (isAnime && dev.asfakul.yumeiro.tracking.Kitsu.signedIn) add("kitsu")
            if (trackable && dev.asfakul.yumeiro.tracking.Trakt.signedIn) add("trakt")
            if (trackable && dev.asfakul.yumeiro.tracking.Refract.signedIn) add("refract")
            if (trackable && dev.asfakul.yumeiro.tracking.Simkl.signedIn) add("simkl")
        }
        if (wanted.isEmpty()) return
        val num = episodeNumber(episode, index) ?: if (episode == null) 1 else return
        val key = "${detail.api}|${detail.url}|$num"
        val claimed = wanted.filter { synced.add("$key|$it") }.toSet()
        if (claimed.isEmpty()) return
        val app = context.applicationContext
        scope.launch {
            val client = NetworkClient.get(app)
            fun track(name: String, block: () -> Unit) {
                if (name in claimed) runCatching(block).onFailure { failed("$key|$name", name, it) }
            }
            val needIds = isAnime && (claimed.any { it in ANIME_TRACKERS } || "simkl" in claimed)
            // r39 item 32: the MAL id linked to this series (by hand or an earlier match) wins over a new lookup.
            val malKey = dev.asfakul.yumeiro.tracking.mal.MalTrack.videoKey(detail.api, detail.url)
            val linkedMal = dev.asfakul.yumeiro.tracking.mal.MalTrack.idFor(app, malKey)
            val idsResult = if (needIds) runCatching { AnimeIds.of(client, detail) } else null
            val ids = idsResult?.getOrNull()?.let { if (linkedMal != null) it.copy(mal = linkedMal) else it }
            for (name in ANIME_TRACKERS) track(name) {
                idsResult?.exceptionOrNull()?.let { throw it } // id lookup failed: retry this tracker later
                val i = ids ?: return@track
                when (name) {
                    "anilist" -> i.anilist?.let { AniList.watched(client, it, num, i.episodes) }
                    "mal" -> i.mal?.let { id ->
                        val r = runCatching { MyAnimeList.watched(app, client, id, num, i.episodes) }
                        dev.asfakul.yumeiro.tracking.mal.MalTrack.progressResult(app, malKey, id, false, detail.name,
                            r.getOrNull() == true, r.exceptionOrNull()?.let { dev.asfakul.yumeiro.tracking.mal.MalTrack.friendly(it) }
                                ?: if (MyAnimeList.signedIn) dev.asfakul.yumeiro.tracking.mal.MalTrack.ERR_NOT_FOUND else dev.asfakul.yumeiro.tracking.mal.MalTrack.ERR_SIGNED_OUT,
                            unit = if (r.getOrNull() == true) num else 0)
                        r.getOrThrow()
                    }
                    "kitsu" -> i.mal?.let { dev.asfakul.yumeiro.tracking.Kitsu.watched(app, client, it, num, i.episodes) }
                }
            }
            val ep = if (episode != null) num else null
            track("trakt") { dev.asfakul.yumeiro.tracking.Trakt.watched(app, client, detail.name, detail.year, episode?.season, ep, tmdb = detail.tmdbId, imdb = detail.imdbId) }
            // r53 item 10: Refract, as Trakt (B18: not found / signed out / rejected are not "sent").
            track("refract") { dev.asfakul.yumeiro.tracking.Refract.record(client, dev.asfakul.yumeiro.tracking.Refract.Play(detail.name, detail.year, episode?.season, ep, detail.tmdbId, detail.imdbId)) }
            track("simkl") {
                val match = dev.asfakul.yumeiro.tracking.Simkl.Match(
                    title = detail.name, year = detail.year, mal = ids?.mal ?: detail.malId, anilist = ids?.anilist ?: detail.aniListId,
                    imdb = detail.imdbId, tmdb = detail.tmdbId,
                )
                dev.asfakul.yumeiro.tracking.Simkl.watched(app, client, match, episode?.season, ep)
            }
        }
    }

    /** OAuth redirects (yumeiro://anilist-login, yumeiro://mal-login, yumeiro://mangabaka-login). */
    fun handleRedirect(context: Context, uri: Uri, done: (String) -> Unit): Boolean {
        if (uri.scheme != "yumeiro") return false
        val app = context.applicationContext
        scope.launch {
            val client = NetworkClient.get(app)
            // IG-8: success means this redirect saved a new token. Checking "signed in" alone said
            // "Signed in" after a failed re-sign-in, because the old token was still there.
            val msg = when (uri.host) {
                "anilist-login" -> {
                    val before = OnlineSettings.secret("anilist_token")
                    AniList.handleRedirect(app, uri, client)
                    signInMessage("AniList", before, OnlineSettings.secret("anilist_token"), AniList.user())
                }
                "mal-login" -> {
                    val before = OnlineSettings.secret("mal_token")
                    MyAnimeList.handleRedirect(app, uri, client)
                    // r39 item 32: name + avatar for Settings → Tracking, then send anything that waited for sign-in.
                    if (OnlineSettings.secret("mal_token") != before) {
                        runCatching { dev.asfakul.yumeiro.tracking.mal.MalTrack.refreshProfile(app) }
                        dev.asfakul.yumeiro.tracking.mal.MalTrack.syncNow(app)
                    }
                    signInMessage("MyAnimeList", before, OnlineSettings.secret("mal_token"), MyAnimeList.user())
                }
                "mangabaka-login" -> {
                    val before = OnlineSettings.secret("mangabaka_token")
                    runCatching { dev.asfakul.yumeiro.tracking.MangaBaka.handleRedirect(app, uri, client) }
                    val after = OnlineSettings.secret("mangabaka_token")
                    if (after != null && after != before) dev.asfakul.yumeiro.tracking.v2.TrackV2.syncNow(app)
                    signInMessage("MangaBaka", before, after, dev.asfakul.yumeiro.tracking.MangaBaka.user())
                }
                else -> return@launch
            }
            done(msg)
        }
        return true
    }

    /** The message after an OAuth redirect: success only when a new token was saved. */
    internal fun signInMessage(service: String, before: String?, after: String?, user: String?): String =
        if (after != null && after != before) "Signed in to $service as ${user ?: service}"
        else if (before != null) "$service sign-in failed. You are still signed in as ${user ?: service}"
        else tr(R.string.sign_in_failed, "%1\$s sign-in failed", service)
}
