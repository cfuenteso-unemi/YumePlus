/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.sources.tachiyomi

import android.content.Context
import dev.asfakul.yumeiro.sources.novel.NovelBackend
import dev.asfakul.yumeiro.sources.novel.NovelBackends
import dev.asfakul.yumeiro.sources.novel.NovelChapter
import dev.asfakul.yumeiro.sources.novel.NovelDetails
import dev.asfakul.yumeiro.sources.novel.NovelItem
import dev.asfakul.yumeiro.sources.novel.NovelPlugin
import dev.asfakul.yumeiro.sources.novel.NovelSources
import eu.kanade.tachiyomi.source.CatalogueSource
import eu.kanade.tachiyomi.source.model.Page
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import java.io.File
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Method
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.Continuation
import kotlin.coroutines.intrinsics.suspendCoroutineUninterceptedOrReturn

/**
 * r73 item 48: novel extensions in the Mihon format (Tsundoku / NovelSourcery, `tachiyomi.novelextension`).
 *
 * They are Mihon 1.6 sources whose chapters are text: a chapter's pages are read with the extension's own
 * `fetchPageText(Page)` instead of loading images. Their repositories are kept by [TachiyomiExtensions]
 * (kind [TachiyomiExtensions.Kind.NOVEL]) and listed, installed and removed in Novels → Novel sources; the
 * loaded sources join Novels' list through [NovelSources.publishExternal] under the bridge [BRIDGE].
 *
 * Ids: an extension is `tsundoku:<package>` (its first source uses that id, so the install row and the
 * source are one row); an extension with more sources lists the others as `tsundoku:<package>:<source id>`.
 */
object TsundokuNovels {
    const val BRIDGE = "tsundoku"
    private const val PREFIX = "tsundoku:"

    fun isNovelPackage(pkg: String) = pkg.contains(".novelextension.")

    fun idOf(pkg: String) = PREFIX + pkg

    /** The package an id from this bridge belongs to, or null for any other source. */
    fun packageOf(id: String): String? = id.takeIf { it.startsWith(PREFIX) }?.removePrefix(PREFIX)?.substringBefore(':')

    /** Pure: an index entry as a row of Novels' Available list. Unit-tested. */
    fun pluginOf(a: TachiyomiExtensions.Available): NovelPlugin = NovelPlugin(
        id = idOf(a.entry.pkg), name = a.displayName, site = "", lang = langName(a.entry.lang), version = a.entry.version,
        url = a.apkUrl, iconUrl = a.iconUrl, format = NovelBackends.TSUNDOKU,
        meta = JsonObject(mapOf("pkg" to JsonPrimitive(a.entry.pkg), "repo" to JsonPrimitive(a.repo.url))),
    )

    /** Tachiyomi indexes write ISO codes; Novels shows names (its language filter groups by them). */
    internal fun langName(code: String): String = when (code.lowercase()) {
        "", "all", "multi" -> "Multi"
        else -> runCatching { java.util.Locale.forLanguageTag(code).getDisplayLanguage(java.util.Locale.ENGLISH) }.getOrNull()
            ?.takeIf { it.isNotBlank() && !it.equals(code, true) } ?: code
    }

    // What the Available list last offered, so Install can download the same entry without a second index read.
    private val offered = ConcurrentHashMap<String, TachiyomiExtensions.Available>()

    fun isRepo(url: String): Boolean = TachiyomiExtensions.state.value.repos.any { it.kind == TachiyomiExtensions.Kind.NOVEL && it.url == url }

    /** Adds a Tsundoku repository (fails when the link isn't one); returns its saved address and its extension count. */
    suspend fun addRepo(context: Context, raw: String): Pair<String, Int> {
        val n = TachiyomiExtensions.addRepo(context, raw, TachiyomiExtensions.Kind.NOVEL).getOrThrow()
        return TachiyomiExtensions.normalizeRepo(raw) to n
    }

    suspend fun removeRepo(context: Context, url: String) = TachiyomiExtensions.removeRepo(context, url)

    /** The extensions [url] offers, as Novels rows (adult ones only with the adult switch on). */
    suspend fun index(context: Context, url: String): List<NovelPlugin> {
        val all = TachiyomiExtensions.available(context, TachiyomiExtensions.Kind.NOVEL).filter { it.repo.url == url }
        all.forEach { offered[idOf(it.entry.pkg)] = it }
        return all.map(::pluginOf)
    }

    suspend fun install(context: Context, p: NovelPlugin) {
        val pkg = packageOf(p.id) ?: error("${p.name} isn't a Tsundoku extension")
        val item = offered[idOf(pkg)] ?: run {
            val repo = (p.meta?.get("repo") as? JsonPrimitive)?.contentOrNull
            TachiyomiExtensions.available(context, TachiyomiExtensions.Kind.NOVEL)
                .firstOrNull { it.entry.pkg == pkg && (repo == null || it.repo.url == repo) }
        } ?: error("${p.name} is no longer in its repository")
        TachiyomiExtensions.install(context, item).getOrThrow()
        val now = TachiyomiExtensions.state.value.installed.firstOrNull { it.pkg == pkg }
        now?.error?.let { error(it) }
        if (now != null && !now.trusted) error("${now.name} isn't signed with its repository's key, so it wasn't loaded")
    }

    suspend fun uninstall(context: Context, id: String) {
        TachiyomiExtensions.uninstall(context, packageOf(id) ?: return)
    }

    suspend fun trust(context: Context, id: String) {
        val pkg = packageOf(id) ?: return
        val e = TachiyomiExtensions.state.value.installed.firstOrNull { it.pkg == pkg } ?: return
        TachiyomiExtensions.trust(context, pkg, e.signature ?: return)
    }

    /** Whether the installed extension behind [id] waits for the user to trust its signature. */
    fun needsTrust(id: String): Boolean {
        val pkg = packageOf(id) ?: return false
        val e = TachiyomiExtensions.state.value.installed.firstOrNull { it.pkg == pkg } ?: return false
        return !e.trusted && e.signature != null && e.error == null
    }

    /**
     * Called by [TachiyomiExtensions] after every load: the Novel extensions and the sources they made.
     * An extension that didn't load (untrusted, wrong library, an error) is still listed, so it can be
     * trusted or removed; opening it says why it can't be read.
     */
    internal fun publish(context: Context, loaded: List<Pair<TachiyomiExtensions.Installed, List<CatalogueSource>>>) {
        val out = ArrayList<Pair<NovelPlugin, NovelBackend>>()
        for ((ext, sources) in loaded) {
            val base = NovelPlugin(idOf(ext.pkg), ext.name, "", "", ext.versionName, "", ext.iconUrl.orEmpty(), NovelBackends.TSUNDOKU,
                JsonObject(mapOf("pkg" to JsonPrimitive(ext.pkg))))
            if (sources.isEmpty()) {
                val why = ext.error ?: if (!ext.trusted) "Trust this extension to read it" else "This extension has no sources"
                out += base to Unavailable(why)
                continue
            }
            sources.forEachIndexed { i, src ->
                val id = if (i == 0) base.id else base.id + ":" + src.id
                val name = if (sources.size == 1) ext.name else "${ext.name} (${src.lang})"
                val site = runCatching { (src as? eu.kanade.tachiyomi.source.online.HttpSource)?.baseUrl }.getOrNull().orEmpty()
                val memo = MemoStore(File(context.filesDir, "tachiyomi/memo/${src.id}.json"))
                out += base.copy(id = id, name = name, site = site, lang = langName(src.lang)) to TsundokuNovelBackend(id, src, memo)
            }
        }
        NovelSources.publishExternal(BRIDGE, out)
    }

    private class Unavailable(private val why: String) : NovelBackend {
        override suspend fun popular(page: Int, latest: Boolean): List<NovelItem> = error(why)
        override suspend fun search(query: String, page: Int): List<NovelItem> = error(why)
        override suspend fun details(path: String): NovelDetails = error(why)
        override suspend fun chapterHtml(path: String): String = error(why)
    }

    /** The extension's `fetchPageText(Page)` (a suspend function, so it takes a Continuation), or null. */
    internal fun textMethod(cls: Class<*>): Method? = runCatching {
        cls.getMethod("fetchPageText", Page::class.java, Continuation::class.java)
    }.getOrNull()

    /** Calls [m] as the suspend function it is; the extension's own exception comes out, not the reflection wrapper. */
    internal suspend fun callText(m: Method, target: Any, page: Page): String {
        val r = suspendCoroutineUninterceptedOrReturn<Any?> { cont ->
            try { m.invoke(target, page, cont) } catch (e: InvocationTargetException) { throw e.targetException ?: e }
        }
        return r as? String ?: error("The source gave no text for this chapter")
    }
}

/**
 * One Tsundoku source behind Novels. Lists, details and chapters are the Mihon calls ([MihonMangaProvider]
 * keeps memos and the 1.6 details+chapters request); a chapter is its pages' text joined in order.
 */
internal class TsundokuNovelBackend(private val pluginId: String, private val source: CatalogueSource, memos: MemoStore) : NovelBackend {
    private val manga = MihonMangaProvider(source, memos)
    private val text: Method? = TsundokuNovels.textMethod(source.javaClass)

    override suspend fun popular(page: Int, latest: Boolean): List<NovelItem> =
        (if (latest && source.supportsLatest) manga.latest(page) else manga.popular(page)).items.map { NovelItem(pluginId, it.title, it.url, it.cover) }

    override suspend fun search(query: String, page: Int): List<NovelItem> =
        manga.search(query, page).items.map { NovelItem(pluginId, it.title, it.url, it.cover) }

    override suspend fun details(path: String): NovelDetails {
        val d = manga.details(path)
        // Mihon sources list the newest chapter first; Novels wants reading order.
        val chapters = manga.chapters(path).asReversed().map {
            NovelChapter(it.name, it.url, it.number.takeIf { n -> n >= 0f }?.toDouble(),
                it.dateUpload.takeIf { t -> t > 0 }?.let { t -> java.text.DateFormat.getDateInstance().format(java.util.Date(t)) })
        }
        return NovelDetails(pluginId, path, d.title, d.cover, d.author, d.status, d.description, d.genres, chapters)
    }

    override suspend fun chapterHtml(path: String): String = withContext(Dispatchers.IO) {
        val m = text ?: error("${source.name} doesn't give chapter text (it isn't a novel source)")
        val pages = manga.pages(path)
        require(pages.isNotEmpty()) { "This chapter has no pages" }
        val parts = ArrayList<String>(pages.size)
        for (p in pages.sortedBy { it.index }) parts += TsundokuNovels.callText(m, source, Page(p.index, p.url, p.imageUrl))
        parts.joinToString("\n")
    }

    override fun webUrl(path: String): String? = manga.webUrl(path)
}
