/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.sources.novel

import android.content.Context
import android.util.Log
import dev.asfakul.yumeiro.data.SafeJsonFile
import dev.asfakul.yumeiro.network.NetworkClient
import dev.asfakul.yumeiro.online.OnlineRuntime
import dev.asfakul.yumeiro.profiles.ProfileScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import okhttp3.Request
import java.io.File

/**
 * NOVEL-1 (owner item 26): novel sources = LNReader plugins. Same shape as Yumeiro's other ecosystems
 * (JsSources): the user adds a repository (an LNReader `plugins.min.json`), installs plugins from it, and each
 * installed plugin's code is kept in filesDir/novel. Lists are written atomically (SafeJsonFile) and follow
 * profiles (ProfileScope, NOVEL_REPOS / NOVEL_PLUGINS). Nothing is bundled: Yumeiro ships no novel source.
 */
object NovelSources {
    private const val TAG = "NovelSources"
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    data class State(val repos: List<String> = emptyList(), val installed: List<NovelPlugin> = emptyList())

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    private val lock = Any()
    @Volatile private var loaded = false
    private var otherRepos: List<String> = emptyList()
    private var otherInstalled: List<NovelPlugin> = emptyList()
    private val engines = LinkedHashMap<String, NovelEngine>(8, 0.75f, true)

    // R28 item 39: sources installed on other screens (Sora novel modules in Script sources, Mangayomi novel
    // sources) are listed here too, read through their own backend. They are never written to plugins.json.
    private val external = LinkedHashMap<String, List<Pair<NovelPlugin, NovelBackend>>>()
    private val legado = HashMap<String, NovelBackend>()

    private fun withExternal(own: List<NovelPlugin>): List<NovelPlugin> {
        val ext = synchronized(external) { external.values.flatten().map { it.first } }
        return own.filter { it.owner == null } + ext.filter { e -> own.none { it.id == e.id } }
    }

    /** R28 item 39: [bridge]'s novel sources, replacing what it published before (an empty list removes them). */
    fun publishExternal(bridge: String, sources: List<Pair<NovelPlugin, NovelBackend>>) {
        synchronized(external) { if (sources.isEmpty()) external.remove(bridge) else external[bridge] = sources.map { (p, b) -> p.copy(owner = bridge) to b } }
        synchronized(lock) { _state.value = _state.value.copy(installed = withExternal(_state.value.installed)) }
    }

    /** The backend of a non-LNReader source, or null for an LNReader plugin (read by [NovelEngine]). */
    fun backend(context: Context, p: NovelPlugin): NovelBackend? {
        synchronized(external) { external.values.flatten().firstOrNull { it.first.id == p.id }?.let { return it.second } }
        if (p.format == NovelBackends.LEGADO) return synchronized(legado) {
            legado.getOrPut(p.id) { LegadoBackend(context.applicationContext, p.id, LegadoSource.parse(p.meta ?: error("${p.name} has no rules")) ?: error("${p.name} isn't a Legado book source")) }
        }
        return null
    }

    private fun dir(c: Context) = File(c.applicationContext.filesDir, "novel").apply { mkdirs() }
    private fun codeFile(c: Context, id: String) = File(dir(c), "${safe(id)}.js")
    private val UNSAFE = Regex("[^A-Za-z0-9._-]")
    private fun safe(id: String) = id.replace(UNSAFE, "_")

    /** Reads the saved lists. Blocking file I/O: call off the main thread. */
    fun ensureLoaded(context: Context) = synchronized(lock) {
        if (loaded) return@synchronized
        val d = dir(context)
        val repos = SafeJsonFile.read(File(d, "repos.json")) { t ->
            (json.parseToJsonElement(t) as JsonArray).mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
        }.value.orEmpty()
        val installed = SafeJsonFile.read(File(d, "plugins.json")) { t ->
            (json.parseToJsonElement(t) as JsonArray).mapNotNull { (it as? JsonObject)?.let(NovelPlugin::from) }
        }.value.orEmpty()
        val (myRepos, theirRepos, _) = ProfileScope.splitAll(context, ProfileScope.NOVEL_REPOS, repos) { it }
        val (mine, theirs, gone) = ProfileScope.splitAll(context, ProfileScope.NOVEL_PLUGINS, installed.distinctBy { it.id }) { it.id }
        otherRepos = theirRepos; otherInstalled = theirs
        gone.forEach { codeFile(context, it.id).delete() }
        _state.value = State(myRepos.distinct(), withExternal(mine))
        loaded = true
    }

    /** Tests only: show these lists without disk or network (UI tests of the sources pages). */
    @Volatile internal var availableForTest: List<NovelPlugin>? = null

    @androidx.annotation.VisibleForTesting
    internal fun setForTest(state: State, available: List<NovelPlugin>? = null) = synchronized(lock) {
        loaded = true; otherRepos = emptyList(); otherInstalled = emptyList()
        _state.value = state; availableForTest = available
    }

    private fun change(context: Context, f: (State) -> State) = synchronized(lock) {
        ensureLoaded(context)
        _state.value = f(_state.value)
        SafeJsonFile.write(File(dir(context), "repos.json"), JsonArray((_state.value.repos + (otherRepos - _state.value.repos.toSet())).map(::JsonPrimitive)).toString())
        SafeJsonFile.write(File(dir(context), "plugins.json"), JsonArray((_state.value.installed.filter { it.owner == null } + otherInstalled.filter { o -> _state.value.installed.none { it.id == o.id } }).map { it.toJson() }).toString())
    }

    fun normalizeRepo(raw: String): String {
        var u = raw.trim()
        if (!u.startsWith("http")) u = "https://$u"
        return u
    }

    suspend fun addRepo(context: Context, raw: String): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            var url = normalizeRepo(raw)
            val own = runCatching { fetchIndex(context, url).size }
            var n = own.getOrDefault(0)
            if (n == 0) {
                // r73 item 48: a Tsundoku / NovelSourcery repository (Mihon-format novel extensions).
                val ts = runCatching { dev.asfakul.yumeiro.sources.tachiyomi.TsundokuNovels.addRepo(context, raw) }
                ts.onSuccess { (base, count) -> url = base; n = count }
                if (ts.isFailure && own.isFailure) throw own.exceptionOrNull()!!
            }
            require(n > 0) { "That link has no novel sources (an LNReader plugins.min.json, Legado book sources or a Tsundoku repository are expected)" }
            val saved = url
            change(context) { otherRepos = otherRepos - saved; it.copy(repos = (it.repos - saved) + saved) }
            ProfileScope.claim(context, ProfileScope.NOVEL_REPOS, url)
            n
        }
    }

    fun removeRepo(context: Context, url: String) {
        if (dev.asfakul.yumeiro.sources.tachiyomi.TsundokuNovels.isRepo(url)) dev.asfakul.yumeiro.diagnostics.OffMain.block("novel: remove repo") { dev.asfakul.yumeiro.sources.tachiyomi.TsundokuNovels.removeRepo(context, url) }
        val kept = ProfileScope.release(context, ProfileScope.NOVEL_REPOS, url)
        change(context) { if (kept) otherRepos = otherRepos - url + url; it.copy(repos = it.repos - url) }
    }

    suspend fun fetchIndex(context: Context, url: String): List<NovelPlugin> = withContext(Dispatchers.IO) {
        if (dev.asfakul.yumeiro.sources.tachiyomi.TsundokuNovels.isRepo(url)) return@withContext dev.asfakul.yumeiro.sources.tachiyomi.TsundokuNovels.index(context, url)
        val body = NetworkClient.get(context).newCall(Request.Builder().url(url).build()).execute().use { r ->
            if (!r.isSuccessful) error("Repository answered HTTP ${r.code}")
            r.body.string()
        }
        indexOf(url, json.parseToJsonElement(body))
    }

    /**
     * R28 item 39: what a novel repository link lists. An LNReader index (`[{id, url, ...}]`) gives plugins with code;
     * Legado book sources (one object or a list with `bookSourceUrl`) are sources made of rules, kept with the plugin.
     * Legado sources that are not text (audio, comics, files) are left out.
     */
    fun indexOf(url: String, root: kotlinx.serialization.json.JsonElement): List<NovelPlugin> {
        val objects = when (root) { is JsonArray -> root.mapNotNull { it as? JsonObject }; is JsonObject -> listOf(root); else -> emptyList() }
        val books = objects.filter { LegadoSource.isBookSource(it) }
        if (books.isNotEmpty()) return books.mapNotNull { o -> LegadoSource.parse(o)?.takeIf { it.isText }?.let { it.plugin(url, o) } }.distinctBy { it.id }
        return (root as? JsonArray).orEmpty().mapNotNull { (it as? JsonObject)?.let(NovelPlugin::from) }
    }

    /** Every plugin in the added repositories (a repository that fails is skipped, not fatal). */
    suspend fun available(context: Context, perRepository: Boolean = false): List<NovelPlugin> = withContext(Dispatchers.IO) {
        availableForTest?.let { return@withContext it }
        ensureLoaded(context)
        coroutineScope {
            _state.value.repos.map { r -> async { runCatching { fetchIndex(context, r).map { it.copy(repoUrl = r) } }.onFailure { Log.w(TAG, "index: ${it.message}") }.getOrDefault(emptyList()) } }
                .flatMap { it.await() }
        }.let { offers -> if (perRepository) offers.distinctBy { Triple(it.id, it.repoUrl, it.version) } else offers.distinctBy { it.id } }
            .sortedWith(compareBy({ it.language.lowercase() }, { it.name.lowercase() }))
    }

    suspend fun install(context: Context, p: NovelPlugin): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            if (p.format == NovelBackends.TSUNDOKU) { dev.asfakul.yumeiro.sources.tachiyomi.TsundokuNovels.install(context, p); return@runCatching }
            require(p.owner == null) { "${p.name} is installed from another screen" }
            if (p.format == NovelBackends.LEGADO) {
                // A Legado source is its rules: nothing to download. They must read before it is listed.
                LegadoSource.parse(p.meta ?: error("${p.name} has no rules")) ?: error("${p.name} isn't a Legado book source")
                synchronized(legado) { legado.remove(p.id) }
                change(context) { otherInstalled = otherInstalled.filterNot { x -> x.id == p.id }; it.copy(installed = it.installed.filterNot { x -> x.id == p.id } + p) }
                ProfileScope.claim(context, ProfileScope.NOVEL_PLUGINS, p.id)
                return@runCatching
            }
            val code = NetworkClient.get(context).newCall(Request.Builder().url(p.url).build()).execute().use { r ->
                if (!r.isSuccessful) error("Download failed (HTTP ${r.code})")
                r.body.string()
            }
            require("exports" in code) { "This file isn't an LNReader plugin" }
            // R28 item 44: the version being replaced is kept so it can be rolled back.
            val file = codeFile(context, p.id)
            _state.value.installed.firstOrNull { it.id == p.id && it.owner == null }?.let { old ->
                if (file.isFile && file.readText() != code) runCatching { dev.asfakul.yumeiro.addons.AddonBackups.save(context, BACKUP_CAT, old.id, old.version, old.toJson().toString(), file) }
            }
            file.writeText(code)
            synchronized(engines) { engines.remove(p.id)?.close() }
            change(context) { otherInstalled = otherInstalled.filterNot { x -> x.id == p.id }; it.copy(installed = it.installed.filterNot { x -> x.id == p.id } + p) }
            ProfileScope.claim(context, ProfileScope.NOVEL_PLUGINS, p.id)
        }
    }

    const val BACKUP_CAT = "novel"

    /** R28 item 43: Novels' own plugins whose repository lists a newer version. */
    suspend fun updates(context: Context): List<Pair<NovelPlugin, NovelPlugin>> = withContext(Dispatchers.IO) {
        ensureLoaded(context)
        updatesFrom(_state.value.installed, available(context))
    }

    /** Pure: installed (Novels' own, not ones another screen manages) → newer offer with the same id. Unit-tested. */
    fun updatesFrom(installed: List<NovelPlugin>, offered: List<NovelPlugin>): List<Pair<NovelPlugin, NovelPlugin>> {
        val byId = offered.associateBy { it.id }
        return installed.filter { it.owner == null }.mapNotNull { i -> byId[i.id]?.takeIf { dev.asfakul.yumeiro.addons.AddonVersions.newer(it.version, i.version) }?.let { i to it } }
    }

    fun previous(context: Context, id: String) = dev.asfakul.yumeiro.addons.AddonBackups.read(context, BACKUP_CAT, id)

    /** R28 item 44: puts the kept earlier version back; the current one is kept instead, so this can be undone. */
    suspend fun rollback(context: Context, id: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val saved = previous(context, id) ?: error("No earlier version is kept for this plugin")
            val old = (Json.parseToJsonElement(saved.meta) as? JsonObject)?.let(NovelPlugin::from) ?: error("The kept copy is damaged")
            val current = plugin(id)?.takeIf { it.owner == null } ?: error("This plugin isn't installed")
            val file = codeFile(context, id)
            val code = dev.asfakul.yumeiro.addons.AddonBackups.payload(context, BACKUP_CAT, id).readText()
            runCatching { dev.asfakul.yumeiro.addons.AddonBackups.save(context, BACKUP_CAT, id, current.version, current.toJson().toString(), file) }
            file.writeText(code)
            synchronized(engines) { engines.remove(id)?.close() }
            change(context) { it.copy(installed = it.installed.map { x -> if (x.id == id) old else x }) }
        }
    }

    fun sizeOf(context: Context, id: String): Long = codeFile(context, id).takeIf { it.isFile }?.length() ?: 0L

    fun uninstall(context: Context, id: String) {
        // r73 item 48: a Tsundoku extension is removed with all its sources (the file is kept by TachiyomiExtensions).
        if (plugin(id)?.owner == dev.asfakul.yumeiro.sources.tachiyomi.TsundokuNovels.BRIDGE) { dev.asfakul.yumeiro.diagnostics.OffMain.block("novel: uninstall") { dev.asfakul.yumeiro.sources.tachiyomi.TsundokuNovels.uninstall(context, id) }; return }
        if (plugin(id)?.owner != null) return // removed where it was installed (Script sources / Mangayomi sources)
        synchronized(legado) { legado.remove(id) }
        val kept = ProfileScope.release(context, ProfileScope.NOVEL_PLUGINS, id)
        if (!kept) codeFile(context, id).delete()
        synchronized(engines) { engines.remove(id)?.close() }
        change(context) { s ->
            if (kept) s.installed.firstOrNull { it.id == id }?.let { e -> otherInstalled = otherInstalled.filterNot { it.id == id } + e }
            s.copy(installed = s.installed.filterNot { it.id == id })
        }
    }

    fun plugin(id: String): NovelPlugin? = _state.value.installed.firstOrNull { it.id == id }

    /** The engine for [p]; at most [MAX_ENGINES] stay open (least recently used is closed). */
    fun engine(context: Context, p: NovelPlugin): NovelEngine = synchronized(engines) {
        engines[p.id] ?: run {
            OnlineRuntime.init(context) // browser-check passes (VERIFY-1/2) apply to novel sources too
            val code = codeFile(context, p.id).takeIf { it.isFile }?.readText() ?: error("${p.name} isn't installed any more")
            NovelEngine(context.applicationContext, p, code, OnlineRuntime.extensionClient(context)).also {
                engines[p.id] = it
                while (engines.size > MAX_ENGINES) engines.entries.first().let { e -> e.value.close(); engines.remove(e.key) }
            }
        }
    }

    private fun need(context: Context, id: String): NovelPlugin { ensureLoaded(context); return plugin(id) ?: error("This novel source isn't installed") }

    suspend fun popular(context: Context, id: String, page: Int, latest: Boolean = false): List<NovelItem> = withContext(Dispatchers.IO) {
        val p = need(context, id)
        backend(context, p)?.let { b -> return@withContext b.popular(page, latest).map { it.copy(pluginId = id) } }
        val e = engine(context, p)
        val opts = buildJsonObject { put("showLatestNovels", latest) }
        explained(p, e, page) { NovelParse.items(id, e.site, e.call("popularNovels", listOf(JsonPrimitive(page), opts))) }
    }

    /**
     * B7 (beta chapter): a source behind a Cloudflare check (Scribble Hub) or one whose site now redirects elsewhere
     * (MTL Novel) answered "no novels": the plugin parsed the check or ad page as an empty list, so the Novel page
     * showed "listed no novels" and no banner, with nothing to do about it. An empty first page now says why, and
     * a check page gets the usual "Open <site>" button.
     */
    private suspend fun explained(p: NovelPlugin, e: NovelEngine, page: Int, load: suspend () -> List<NovelItem>): List<NovelItem> {
        val since = System.currentTimeMillis()
        e.clearAway()
        val items = load()
        if (items.isNotEmpty() || page > 1) return items
        val bc = dev.asfakul.yumeiro.online.web.BrowserCheck
        val why = NovelSiteCheck.emptyReason(p.name, bc.challengedSince(e.site, since), e.awayHost, blocked = bc.blockedSince(e.site, since))
        return if (why != null) throw IllegalStateException(why) else items
    }

    suspend fun search(context: Context, id: String, query: String, page: Int = 1): List<NovelItem> = withContext(Dispatchers.IO) {
        val p = need(context, id)
        backend(context, p)?.let { b -> return@withContext b.search(query, page).map { it.copy(pluginId = id) } }
        val e = engine(context, p)
        explained(p, e, page) { NovelParse.items(id, e.site, e.call("searchNovels", listOf(JsonPrimitive(query), JsonPrimitive(page)))) }
    }

    /** One result group per source; a source that fails or takes longer than [perSourceMs] is reported, not waited for. */
    data class SearchGroup(val plugin: NovelPlugin, val items: List<NovelItem>, val error: String?)

    suspend fun searchAll(context: Context, query: String, perSourceMs: Long = 25_000L, only: Set<String>? = null): List<SearchGroup> = withContext(Dispatchers.IO) {
        ensureLoaded(context)
        coroutineScope {
            _state.value.installed.filter { only == null || it.id in only }.map { p ->
                async {
                    val r = withTimeoutOrNull(perSourceMs) { runCatching { search(context, p.id, query) } }
                    when {
                        r == null -> SearchGroup(p, emptyList(), "took too long")
                        r.isFailure -> SearchGroup(p, emptyList(), r.exceptionOrNull()?.message ?: "failed")
                        else -> SearchGroup(p, r.getOrThrow(), null)
                    }
                }
            }.map { it.await() }
        }
    }

    /**
     * Group X (B4): one page of Popular / Latest from every installed source at once (the "All sources" feed).
     * Each source answers on its own; one that fails or takes too long is reported and does not hold up the rest.
     * [only] limits the call to sources that still have pages.
     */
    suspend fun popularAll(context: Context, page: Int, latest: Boolean, only: Set<String>? = null, perSourceMs: Long = 25_000L): List<SearchGroup> = withContext(Dispatchers.IO) {
        ensureLoaded(context)
        coroutineScope {
            _state.value.installed.filter { only == null || it.id in only }.map { p ->
                async {
                    val r = withTimeoutOrNull(perSourceMs) { runCatching { popular(context, p.id, page, latest) } }
                    when {
                        r == null -> SearchGroup(p, emptyList(), "took too long")
                        r.isFailure -> SearchGroup(p, emptyList(), r.exceptionOrNull()?.message ?: "failed")
                        else -> SearchGroup(p, r.getOrThrow(), null)
                    }
                }
            }.map { it.await() }
        }
    }

    private val detailCache = android.util.LruCache<String, NovelDetails>(24)

    /** Details opened in this run (the reader reuses them for Previous / Next without asking the site again). */
    fun cachedDetails(id: String, path: String): NovelDetails? = detailCache.get(NovelLibrary.key(id, path))

    fun rememberDetails(d: NovelDetails) { detailCache.put(NovelLibrary.key(d.pluginId, d.path), d) }

    suspend fun details(context: Context, id: String, path: String): NovelDetails = withContext(Dispatchers.IO) {
        val p = need(context, id)
        backend(context, p)?.let { b -> return@withContext b.details(path).copy(pluginId = id).also(::rememberDetails) }
        val e = engine(context, p)
        (NovelParse.details(id, e.site, path, e.call("parseNovel", listOf(JsonPrimitive(path)))) ?: error("${p.name} returned no details"))
            .also(::rememberDetails)
    }

    /** LNReader `parsePage(path, page)`: the chapters of page [page] (novels whose list is split in pages). */
    suspend fun chapterPage(context: Context, id: String, path: String, page: Int): List<NovelChapter> = withContext(Dispatchers.IO) {
        val p = need(context, id)
        backend(context, p)?.let { b -> return@withContext b.chapterPage(path, page) }
        val e = engine(context, p)
        val o = e.call("parsePage", listOf(JsonPrimitive(path), JsonPrimitive(page.toString()))) as? JsonObject
        NovelParse.chapters(o?.get("chapters"))
    }

    /** The chapter as HTML. */
    suspend fun chapterHtml(context: Context, id: String, path: String): String = withContext(Dispatchers.IO) {
        val p = need(context, id)
        backend(context, p)?.let { b -> return@withContext NovelBackends.asHtml(b.chapterHtml(path)) }
        val e = engine(context, p)
        (e.call("parseChapter", listOf(JsonPrimitive(path))) as? JsonPrimitive)?.contentOrNull ?: error("${p.name} returned no text for this chapter")
    }

    fun webUrl(context: Context, id: String, path: String): String? {
        val p = plugin(id) ?: return null
        runCatching { backend(context, p) }.getOrNull()?.let { return it.webUrl(path) ?: NovelParse.absolute(p.site, path) }
        val site = synchronized(engines) { engines[id]?.site } ?: p.site
        return NovelParse.absolute(site, path)
    }

    const val MAX_ENGINES = 4
    /** The LNReader project's own plugin index (shown as a suggestion; the user decides to add it). */
    const val LNREADER_INDEX = "https://raw.githubusercontent.com/LNReader/lnreader-plugins/plugins/v3.0.0/.dist/plugins.min.json"
}
