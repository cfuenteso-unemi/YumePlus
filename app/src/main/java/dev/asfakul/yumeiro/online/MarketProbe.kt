/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.online

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withTimeoutOrNull

/**
 * R28 item 3 (intelligent source switching, last step). When neither the title's own extension nor any installed one
 * has given a playable link after [AFTER_MS], a few extensions from the market that the person has *not* installed are
 * loaded for this one search ([ExtensionManager.probe]): safe files only, at most [cap] (one on a low-RAM phone), each
 * with a [PROBE_MS] budget. Their links join like any other source's (marked with the extension's name), so playback
 * starts without the person doing anything, and the player then offers to install the extension that found it
 * ([Suggestion]). A probe that found nothing is unloaded at once; the one that found something stays loaded until the
 * session ends or it is installed.
 *
 * Studied, not copied: CloudStream and Aniyomi only search installed sources; Hikari and AnymeX send people to an
 * extension list by hand. Nothing here is taken from their code.
 */
object MarketProbe {
    const val AFTER_MS = 6_000L
    const val PROBE_MS = 20_000L
    const val CAP = 3

    /** What the player offers once an uninstalled extension found the episode. */
    data class Suggestion(
        val remote: RemoteExtension,
        val level: ExtensionScanner.Level,
        val summary: String,
        val via: String,
    )

    /** Tests: a fixed list instead of the market (the extensions are still downloaded, checked and loaded for real). */
    @JvmField @Volatile var candidatesOverride: List<RemoteExtension>? = null

    private val VIDEO_TYPES = setOf("Movie", "AnimeMovie", "TvSeries", "Anime", "OVA", "Cartoon", "AsianDrama", "Documentary", "Others", "Live")
    private val MOVIE_TYPES = setOf("Movie", "AnimeMovie", "Anime", "Others", "Documentary")

    /**
     * Pure: which market entries are worth loading for a title of [series] kind. Not installed (by internal name),
     * not marked down, not newer than this app, video sources only, no 18+ source for a normal title; checked
     * (curated) entries first, then the market's own ranking.
     */
    fun pick(available: List<RemoteExtension>, installedNames: Set<String>, series: Boolean?, adult: Boolean, apiVersion: Int, cap: Int = CAP): List<RemoteExtension> =
        available.asSequence()
            .filter { it.internalName !in installedNames && it.status != 0 && it.apiVersion <= apiVersion }
            .filter { r ->
                val t = r.tvTypes.toSet()
                if ("NSFW" in t && !adult) return@filter false
                if (t.isEmpty()) return@filter true
                if (t.none { it in VIDEO_TYPES || it == "NSFW" }) return@filter false
                when (series) {
                    true -> t.any { it in VIDEO_TYPES && it != "Movie" && it != "AnimeMovie" }
                    false -> t.any { it in MOVIE_TYPES }
                    null -> true
                }
            }
            .distinctBy { it.internalName }
            .sortedWith(compareByDescending<RemoteExtension> { it.verified }.thenByDescending { it.score }.thenBy { if (it.rank > 0) it.rank else Int.MAX_VALUE })
            .take(cap.coerceAtLeast(0))
            .toList()

    /** Pure: whether to look outside what is installed yet ([AFTER_MS] passed and still no picture). */
    fun due(sinceStartMs: Long, anyPlayable: Boolean, mode: OtherSources.Mode): Boolean =
        mode != OtherSources.Mode.OFF && !anyPlayable && sinceStartMs >= AFTER_MS

    /**
     * The probe step for one episode: waits until [due] (or returns when a picture arrived first), then loads the
     * picked extensions together and runs the normal [OtherSources.sweep] over them. [loaded] gets every probe that
     * loaded, so the caller can release them; the flow's hits carry each probe provider's name.
     */
    fun sweep(
        context: Context, detail: OnlineDetail, version: String, episode: OnlineEpisode?, adult: Boolean,
        begun: Long, anyPlayable: () -> Boolean, trace: SourceTrace? = null, loaded: (ExtensionManager.Probe) -> Unit,
    ): Flow<OtherSources.Hit> = flow {
        while (true) {
            if (anyPlayable()) return@flow
            if (due(System.currentTimeMillis() - begun, false, OtherSources.mode.value)) break
            if (OtherSources.mode.value == OtherSources.Mode.OFF) return@flow
            delay(250)
        }
        val series = OtherSources.seriesOf(detail.type) ?: when (detail.kind) { OnlineKind.MOVIE -> false; OnlineKind.SERIES -> true; else -> if (episode == null) false else null }
        val installed = ExtensionManager.state.value.installed.map { it.internalName }.toSet()
        val market = candidatesOverride ?: runCatching { ExtensionSources.all(context).items }.getOrDefault(emptyList())
        val picks = pick(market, installed, series, adult, OnlineRuntime.API_VERSION, if (dev.asfakul.yumeiro.DeviceClass.lowEnd) 1 else CAP)
        Log.i(TAG, "looking in ${picks.size} uninstalled: ${picks.joinToString { it.name }}")
        if (picks.isEmpty()) return@flow
        val probes = coroutineScope {
            picks.map { r -> async { withTimeoutOrNull(PROBE_MS) { ExtensionManager.probe(context, r) } } }.awaitAll().filterNotNull()
        }
        probes.forEach(loaded)
        if (probes.isEmpty() || anyPlayable()) return@flow
        emitAll(OtherSources.sweep(detail, version, episode, probes.flatMap { it.apis }, trace = trace))
    }.flowOn(Dispatchers.IO)

    private const val TAG = "MarketProbe"
}
