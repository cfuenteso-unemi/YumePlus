/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.sources.hub

import android.content.Context
import com.lagradost.cloudstream3.HomePageResponse
import com.lagradost.cloudstream3.LoadResponse
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.MainPageData
import com.lagradost.cloudstream3.MainPageRequest
import com.lagradost.cloudstream3.SearchResponse
import com.lagradost.cloudstream3.SearchResponseList
import com.lagradost.cloudstream3.SubtitleFile
import com.lagradost.cloudstream3.newSearchResponseList
import com.lagradost.cloudstream3.utils.ExtractorLink
import dev.asfakul.yumeiro.FeatureFlags
import dev.asfakul.yumeiro.sources.SourceHub
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withTimeoutOrNull

/**
 * OWN-13 (owner 2026-11-22: "it should provide everything without installing a single extension, all in one, not
 * different and separate installation"): the built-in sources are one source, "Yumeiro".
 *
 * It holds the official parts (today Yumeiro Drama: short dramas; Yumeiro Classics: public-domain films,
 * documentaries, cartoons, TV and films by country from the Internet Archive) and shows them as one extension
 * with one switch: one home with every shelf, one search over every part, and titles open and play through the
 * part they came from (ids keep their part's prefix, `drama:` / `classics:`).
 * Titles saved before (history, bookmarks with the old source names) still open: see [aliasOf].
 * Only legal sources: no piracy sites, no DRM or paywall bypass, no 18+.
 */
object YumeiroHub {
    const val NAME = "Yumeiro"
    const val BRIDGE = "yumeiro"

    /** The part names a saved title may carry from before OWN-13. */
    val PART_NAMES = setOf(dev.asfakul.yumeiro.sources.drama.YumeiroDrama.NAME, dev.asfakul.yumeiro.sources.classics.YumeiroClassics.NAME, dev.asfakul.yumeiro.sources.anime.YumeiroAnime.NAME)

    private val _enabled = MutableStateFlow(true)
    /** On when any part is on (the one switch turns all of them on or off). */
    val enabled: StateFlow<Boolean> = _enabled.asStateFlow()

    @Volatile private var drama: MainAPI? = null
    @Volatile private var classics: MainAPI? = null
    @Volatile private var catalog: MainAPI? = null
    @Volatile private var anime: MainAPI? = null

    fun on(): Boolean = FeatureFlags.isOn(FeatureFlags.Flag.YUMEIRO_HUB)

    /** A part publishes itself here instead of as its own source (null = the part is off). */
    @Synchronized fun setDrama(api: MainAPI?) { drama = api; publish() }
    @Synchronized fun setClassics(api: MainAPI?) { classics = api; publish() }
    /** ANIME-1: official free anime from the rights holders' own YouTube channels. */
    @Synchronized fun setAnime(api: MainAPI?) { anime = api; publish() }
    /** E1-A: the catalog part (Yumeiro Cloud shelves + play through the user's installed sources). First, so Home opens full. */
    @Synchronized fun setCatalog(api: MainAPI?) { catalog = api; publish() }

    /** Group O (F5/F6/F9): discovery cards open as catalog titles, so they are shown only while the catalog part is on. */
    fun catalogOn(): Boolean = catalog != null

    /** E1-C: official parts that can also play a catalog title (public-domain films from the Internet Archive). */
    @Synchronized fun resolvers(): List<MainAPI> = listOfNotNull(classics)

    private fun publish() {
        val parts = listOfNotNull(catalog, drama, anime, classics)
        _enabled.value = parts.isNotEmpty()
        if (parts.isEmpty()) SourceHub.remove(BRIDGE)
        else SourceHub.publishVideo(BRIDGE, SourceHub.Ecosystem.YUMEIRO, listOf(YumeiroHubProvider(parts)))
    }

    /** The one switch. */
    fun setEnabled(context: Context, on: Boolean) {
        dev.asfakul.yumeiro.sources.drama.YumeiroDrama.setEnabled(context, on)
        dev.asfakul.yumeiro.sources.classics.YumeiroClassics.setEnabled(context, on)
        dev.asfakul.yumeiro.sources.anime.YumeiroAnime.setEnabled(context, on)
        context.getSharedPreferences(CATALOG_PREFS, Context.MODE_PRIVATE).edit().putBoolean("enabled", on).apply()
        startCatalog(context)
        dev.asfakul.yumeiro.sources.wwe.YumeiroWwe.start(context) // 22-Dec item 39: follows the one switch
    }

    private const val CATALOG_PREFS = "yumeiro_catalog"

    /** The prefs files holding each part's own switch (key "enabled"). */
    internal val PART_PREFS = listOf("yumeiro_drama", "yumeiro_classics", "yumeiro_anime")

    /**
     * r33 item 35: the Yumeiro extension is OFF on a fresh install; the user turns it on. An update keeps what the
     * user had (on, unless they had turned it off). Decided once, before the parts start ([Bridges.start]).
     * [fresh] = the app was installed, not updated (first install time == last update time).
     */
    fun defaultFor(hasSavedChoice: Boolean, savedChoice: Boolean, fresh: Boolean): Boolean =
        if (hasSavedChoice) savedChoice else !fresh

    fun seedDefault(context: Context) {
        val p = context.getSharedPreferences(CATALOG_PREFS, Context.MODE_PRIVATE)
        if (p.contains("enabled")) return
        val fresh = runCatching {
            val pi = context.packageManager.getPackageInfo(context.packageName, 0)
            pi.firstInstallTime == pi.lastUpdateTime
        }.getOrDefault(true)
        // An update from before item 35 has no catalog key, but a part may carry the user's old switch.
        val parts = PART_PREFS.map { context.getSharedPreferences(it, Context.MODE_PRIVATE) }
        val saved = parts.firstOrNull { it.contains("enabled") }
        val on = defaultFor(saved != null, saved?.getBoolean("enabled", true) ?: true, fresh && saved == null)
        p.edit().putBoolean("enabled", on).apply()
        parts.forEach { if (!it.contains("enabled")) it.edit().putBoolean("enabled", on).apply() }
    }

    /** r31 §3 / r33 item 35: the user's one switch (off on a fresh install, see [seedDefault]). Yumix shows its feed only while it is on. */
    fun switchedOn(context: Context): Boolean =
        !on() || seedDefault(context).let { true } && context.getSharedPreferences(CATALOG_PREFS, Context.MODE_PRIVATE).getBoolean("enabled", false)

    /** E1-A / E1-E: the catalog part is on for fresh installs (flag hub_catalog) and follows the one switch. */
    fun startCatalog(context: Context) {
        val on = YumeiroCatalog.on() && context.getSharedPreferences(CATALOG_PREFS, Context.MODE_PRIVATE).getBoolean("enabled", true)
        setCatalog(if (on) YumeiroCatalogProvider() else null)
    }

    /** A saved title with an old part name opens with the hub. */
    fun aliasOf(name: String): String? = if (on() && name in PART_NAMES) NAME else null
}

/** The CloudStream-compatible face of [YumeiroHub]. Pure routing; the parts do the work. */
class YumeiroHubProvider(private val parts: List<MainAPI>) : MainAPI() {
    override var name = YumeiroHub.NAME
    override var mainUrl = "https://yumeiro.click"
    override var lang = "en"
    override val hasMainPage = true
    override val hasQuickSearch = false
    override val supportedTypes = parts.flatMap { it.supportedTypes }.toSet()

    init { sourcePlugin = "yumeiro-builtin:hub" }

    /**
     * ANIME-1: the parts' shelves take turns (first shelf of each part, then the second of each, …). A home asks a
     * source for its first four shelves only (OnlineRepository.ROWS_PER_PROVIDER), so in part order the catalog
     * and drama shelves filled that batch and Yumeiro Anime was never asked (field probes 45393777649, 45399656311).
     */
    override val mainPage: List<MainPageData> = interleave(parts.withIndex().map { (i, p) -> p.mainPage.map { MainPageData(it.name, "$i$SEP${it.data}") } })

    override suspend fun getMainPage(page: Int, request: MainPageRequest): HomePageResponse? {
        val (part, data) = shelf(request.data) ?: return null
        return part.getMainPage(page, MainPageRequest(request.name, data, request.horizontalImages))
    }

    override suspend fun search(query: String, page: Int): SearchResponseList {
        // ANIME-2 (probe 45421421959): a part may not take the whole search budget, or the app's own 25 s limit ended the
        // hub's search first and every part's results were lost ("Yumeiro (!)"). The parts that answer in time are shown.
        val lists = coroutineScope {
            parts.map { p ->
                async {
                    val t0 = System.currentTimeMillis()
                    val r = withTimeoutOrNull(PART_MS) { runCatching { p.search(query, page) }.getOrNull() }
                    runCatching { android.util.Log.w("YuHub", "search ${p.name}: ${r?.items?.size ?: "timeout/fail"} in ${System.currentTimeMillis() - t0} ms") }
                    r
                }
            }.awaitAll()
        }
        return newSearchResponseList(interleave(lists.map { it?.items.orEmpty() }).distinctBy { it.url }, lists.any { it?.hasNext == true })
    }

    override suspend fun search(query: String): List<SearchResponse> = search(query, 1).items

    override suspend fun load(url: String): LoadResponse? = partFor(url)?.load(url)

    override suspend fun loadLinks(data: String, isCasting: Boolean, subtitleCallback: (SubtitleFile) -> Unit, callback: (ExtractorLink) -> Unit): Boolean =
        partFor(data)?.loadLinks(data, isCasting, subtitleCallback, callback) ?: false

    /**
     * Which part a title id belongs to: by the part key in the id (`drama:`, `classics:`), else the only part.
     * Finds the key anywhere, because CloudStream's fixUrl() may have put a host in front of a saved id.
     */
    fun partFor(id: String): MainAPI? {
        val t = id.trim()
        val hit = parts.map { p -> p to t.indexOf(p.sourcePlugin.orEmpty().substringAfter("yumeiro-builtin:") + ":") }
            .filter { it.second >= 0 }.minByOrNull { it.second }?.first
        return hit ?: parts.singleOrNull()
    }

    private fun shelf(data: String): Pair<MainAPI, String>? {
        val i = data.substringBefore(SEP, "").toIntOrNull() ?: return null
        return parts.getOrNull(i)?.let { it to data.substringAfter(SEP) }
    }

    companion object {
        private const val SEP = "\u001F"

        /** Below OnlineRepository's shortest search limit (ExtensionSpeed.MIN_SEARCH_MS), so the hub always answers. */
        internal const val PART_MS = 7_000L

        /** One result from each part in turn, so a slow or long part doesn't bury the others. */
        fun <T> interleave(lists: List<List<T>>): List<T> {
            val out = ArrayList<T>(lists.sumOf { it.size })
            val max = lists.maxOfOrNull { it.size } ?: 0
            for (i in 0 until max) lists.forEach { l -> l.getOrNull(i)?.let(out::add) }
            return out
        }
    }
}
