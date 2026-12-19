/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.sources.websites

import android.content.Context
import android.util.Log
import dev.asfakul.yumeiro.profiles.ProfileScope
import dev.asfakul.yumeiro.sources.SourceHub
import dev.asfakul.yumeiro.sources.novel.NovelBackends
import dev.asfakul.yumeiro.sources.novel.NovelPlugin
import dev.asfakul.yumeiro.sources.novel.NovelSources
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext

/**
 * Item 33, Universal Web Extension: websites the user added as sources ("Add anything" or
 * Sources → Websites). Each becomes a [WebsiteProvider] in every place a video source shows
 * (browse, search, details, player, history). Kept in filesDir/websites/sites.json per profile
 * (same rules as Stremio add-ons); nothing is pre-installed. Removing a site removes its source.
 */
object WebsiteSources {
    private const val TAG = "WebsiteSources"
    internal const val PLUGIN_PREFIX = "yumeiro-bridge:website:"
    private const val BRIDGE = "websites"

    private val _sites = MutableStateFlow<List<SiteProbe.Profile>>(emptyList())
    val sites: StateFlow<List<SiteProbe.Profile>> = _sites.asStateFlow()

    private val lock = Any()
    @Volatile private var started = false
    @Volatile private var appContext: Context? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    internal fun contextOrNull(): Context? = appContext

    fun start(context: Context) {
        if (started) return
        started = true
        val app = context.applicationContext
        appContext = app
        scope.launch {
            val saved = SiteStore.load(app)
            val (mine, _, gone) = ProfileScope.splitAll(app, ProfileScope.WEBSITES, saved) { it.base }
            synchronized(lock) {
                if (gone.isNotEmpty()) SiteStore.save(app, saved - gone.toSet())
                _sites.update { cur -> (mine + cur).distinctBy { it.base } }
            }
            publish()
        }
    }

    /**
     * Checks [raw] with [SiteValidator] and adds it as a source only when the verdict passes. Fails with the verdict's
     * reason (no titles, no player, copy-protected, sign-in only, unreachable); a passing site with warnings (no search,
     * a per-play human check) is added and its warnings are in [verdictOf].
     */
    suspend fun add(context: Context, raw: String): Result<SiteProbe.Profile> = withContext(Dispatchers.IO) {
        runCatching {
            if (!started) start(context)
            val v = SiteValidator.validate(raw)
            val p = v.profile?.takeIf { v.ok } ?: throw SiteRefused(v)
            verdicts[p.base] = v
            p.also { keep(context, it) }
        }
    }

    /** r62 item 2A: a website the validator turned down; the message is its reason. */
    class SiteRefused(val verdict: SiteValidator.Verdict) : dev.asfakul.yumeiro.online.ExtensionManager.ExtensionException(verdict.reason)

    private val verdicts = java.util.concurrent.ConcurrentHashMap<String, SiteValidator.Verdict>()

    /** The verdict of each site added in this run, by its base address (an added site's warnings). */
    val verdictOf: Map<String, SiteValidator.Verdict> get() = verdicts

    /**
     * r55 item 33: reads the site again (a moved domain, a new menu, a new icon) and keeps what the user chose
     * (name, content type, pin). The old entry is replaced when the site now lives at another address.
     */
    suspend fun refresh(context: Context, base: String): Result<SiteProbe.Profile> = withContext(Dispatchers.IO) {
        runCatching {
            val old = _sites.value.firstOrNull { it.base == base } ?: error("Not added")
            val fresh = SiteReader.read("$base/").let { p ->
                p.copy(custom = old.custom, pinned = old.pinned, media = if (old.mediaSet) old.media else p.media, mediaSet = old.mediaSet)
            }
            if (fresh.base != base) remove(context, base)
            keep(context, fresh)
            fresh
        }
    }

    /** r55 item 33: show (or stop showing) the site as a tile in Spaces. */
    fun setPinned(context: Context, base: String, pinned: Boolean) = edit(context, base) { it.copy(pinned = pinned) }

    /** r55 item 33: changes one site (its name, content type) and keeps the change. */
    fun edit(context: Context, base: String, change: (SiteProbe.Profile) -> SiteProbe.Profile) {
        val cur = _sites.value.firstOrNull { it.base == base } ?: return
        keep(context, change(cur))
    }

    private fun keep(context: Context, p: SiteProbe.Profile) {
        synchronized(lock) {
            _sites.update { cur -> cur.filterNot { it.base == p.base } + p }
            SiteStore.save(context, SiteStore.load(context).filterNot { it.base == p.base } + p)
        }
        ProfileScope.claim(context, ProfileScope.WEBSITES, p.base)
        publish()
    }

    fun remove(context: Context, base: String) {
        apiName(base)?.let { forgetSite(context, it) }
        synchronized(lock) {
            if (!ProfileScope.release(context, ProfileScope.WEBSITES, base)) SiteStore.save(context, SiteStore.load(context).filterNot { it.base == base })
            _sites.update { cur -> cur.filterNot { it.base == base } }
        }
        publish()
    }

    @Volatile private var apiNames: Map<String, String> = emptyMap()

    /** The name a video site is published under (unique among all video sources), or null before it is published. */
    fun apiName(base: String): String? = apiNames[base]

    private fun publish() {
        val taken = HashSet<String>()
        val all = _sites.value
        val apis = all.filter { it.media == SiteProbe.Media.VIDEO }.map { WebsiteProvider(it, SourceHub.uniqueName(it.shown, null, taken).also(taken::add)) }
        apiNames = apis.associate { it.profile.base to it.name }
        SourceHub.publishVideo(BRIDGE, SourceHub.Ecosystem.WEBSITE, apis)
        // r55 item 33: manga and novel sites open in Yumeiro's own readers, like their other sources.
        val app = appContext
        if (app != null) {
            SourceHub.publishManga(BRIDGE, all.filter { it.media == SiteProbe.Media.MANGA }.map { WebsiteManga(app, it) })
            NovelSources.publishExternal(
                BRIDGE,
                all.filter { it.media == SiteProbe.Media.NOVEL }.map { p ->
                    NovelPlugin(SiteTraits.idOf(p), p.shown, p.base, "", "1", p.base, p.icon.orEmpty(), format = NovelBackends.WEBSITE) to WebsiteNovel(p)
                },
            )
        }
        Log.i(TAG, "published ${all.size} websites (${apis.size} video)")
    }
}

/** r57 item 33b: a removed site leaves no Yumix pin, default or pick behind (as if it never was added). */
private fun forgetSite(context: Context, name: String) {
    runCatching {
        val pins = dev.asfakul.yumeiro.online.PinnedExtensions
        pins.init(context)
        if (pins.isPinned(name)) pins.toggle(context, name)
        val d = dev.asfakul.yumeiro.online.YumixDefaults
        d.init(context)
        if (name in d.names.value) d.set(context, d.names.value - name)
        if (d.picked.value == name) d.setPicked(context, null)
    }
}
