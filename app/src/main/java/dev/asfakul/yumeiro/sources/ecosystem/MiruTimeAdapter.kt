/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.sources.ecosystem

import android.content.Context
import com.lagradost.cloudstream3.MainAPI
import dev.asfakul.yumeiro.FeatureFlags
import dev.asfakul.yumeiro.sources.SourceHub
import dev.asfakul.yumeiro.sources.novel.NovelBackends
import dev.asfakul.yumeiro.sources.novel.NovelPlugin
import dev.asfakul.yumeiro.sources.novel.NovelSources
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import java.io.File

/**
 * #109 item 6 (owner decision 2026-12-23 "do it"): MiruTime (NoveLA) Lua plugins. A repository is an `index.yaml`
 * (or a single `.lua`); each plugin is one Lua file that defines `getCatalogList`, `getCatalogSearch`, the
 * `getBook…` functions, `getChapterList` / `parsePage` and `getChapterText` (novels), `getPageList` (manga,
 * `content_type = "manga"`) or `getVideoList` (`content_type = "video"`). Shared libraries (`require_lib`) are
 * downloaded with the plugin and checked against the hash the index lists. Novels show in Novels, manga in Manga,
 * video in Home / search / the player like every other source. Written from the public plugin guide; no MiruTime
 * code is used. Filters (`getFilterList`) and plugin settings (`getSettingsSchema`) are not offered in this version.
 */
object MiruTimeAdapter : ReaderAdapter {
    override val ecosystem = SourceHub.Ecosystem.MIRUTIME
    override val flag = FeatureFlags.Flag.SCRIPTS_MIRUTIME
    const val KIND = SoraAdapter.KIND
    const val BASE = "miruBase"
    const val REFERER = "miruReferer"
    const val ORIGIN = "miruOrigin"
    const val LIB_DIR = "libs"

    override fun required(p: PluginEntry): Set<String> = setOf(MiruIndexParser.FILE)

    fun extraStr(p: EcosystemRegistry.Installed, k: String): String? = (p.extra[k] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }

    fun kindOf(declared: String?): SoraAdapter.Kind = when (declared?.lowercase()?.trim()) {
        "video", "anime", "movie" -> SoraAdapter.Kind.VIDEO
        "manga", "comic", "manhwa" -> SoraAdapter.Kind.MANGA
        else -> SoraAdapter.Kind.NOVEL
    }

    fun kind(p: EcosystemRegistry.Installed): SoraAdapter.Kind =
        extraStr(p, KIND)?.let { k -> SoraAdapter.Kind.entries.firstOrNull { it.name == k } } ?: SoraAdapter.Kind.NOVEL

    /** The kind of any script plugin that has one (Sora modules and MiruTime plugins). */
    fun kindOf(p: EcosystemRegistry.Installed): SoraAdapter.Kind = if (p.ecosystem == ecosystem) kind(p) else SoraAdapter.kind(p)

    /** "[string \"x\"]:12: boom" → "boom" (line numbers mean nothing to a reader). */
    fun cleanError(m: String?): String = m.orEmpty().replace(LUA_WHERE, "").trim().ifBlank { "The source failed" }
    private val LUA_WHERE = Regex("^(\\S+:\\d+:\\s*)+")

    /**
     * Downloads the libraries the plugin (and those libraries) load with `require_lib`, then loads the plugin once so
     * a broken one fails at install, and keeps what the readers need: kind, base URL, image Referer / Origin.
     */
    override suspend fun prepare(context: Context, plugin: EcosystemRegistry.Installed, dir: File): JsonObject = withContext(Dispatchers.IO) {
        val code = File(dir, MiruIndexParser.FILE).readText()
        val meta = plugin.extra["meta"] as? JsonObject
        val libs = meta?.get(MiruIndexParser.LIBS) as? JsonObject ?: MiruLibs.rootLibs(context, plugin.repoUrl, code)
        MiruLibs.fetch(context, code, libs, File(dir, LIB_DIR))
        val globals = MiruPlugin(context, plugin, dir).run { listOf("baseUrl", "content_type", "referer", "image_origin").associateWith { global(it) } }
        val declared = with(RepoFormats) { meta?.s("content_type") } ?: globals["content_type"]
        JsonObject(listOfNotNull(
            KIND to JsonPrimitive(kindOf(declared).name),
            globals["baseUrl"]?.let { BASE to JsonPrimitive(it) },
            globals["referer"]?.let { REFERER to JsonPrimitive(it) },
            globals["image_origin"]?.let { ORIGIN to JsonPrimitive(it) },
        ).toMap())
    }

    override fun build(context: Context, plugin: EcosystemRegistry.Installed, dir: File, displayName: String): MainAPI? {
        if (kind(plugin) != SoraAdapter.Kind.VIDEO) return null
        require(File(dir, MiruIndexParser.FILE).let { it.isFile && it.length() > 0 }) { "This plugin has no code" }
        return MiruVideoProvider(MiruPlugin(context, plugin, dir), displayName, EcosystemRegistry.isAdult(plugin))
    }

    override fun publishReaders(context: Context, installed: List<EcosystemRegistry.Installed>, dirOf: (EcosystemRegistry.Installed) -> File) {
        val app = context.applicationContext
        val manga = installed.filter { kind(it) == SoraAdapter.Kind.MANGA }.map { MiruManga(MiruPlugin(app, it, dirOf(it))) }
        SourceHub.publishManga(EcosystemRegistry.bridgeKey(ecosystem), manga)
        val novels = installed.filter { kind(it) == SoraAdapter.Kind.NOVEL }.map { p ->
            NovelPlugin("mirutime:" + p.key, p.name, extraStr(p, BASE).orEmpty(), p.lang.orEmpty(), p.version, p.repoUrl, p.logoUrl().orEmpty(),
                format = NovelBackends.MIRUTIME) to MiruNovel(MiruPlugin(app, p, dirOf(p)))
        }
        NovelSources.publishExternal(EcosystemRegistry.bridgeKey(ecosystem), novels)
    }

    /** Headers for the plugin's images: its `referer` / `image_origin`, else the site itself. */
    fun imageHeaders(p: EcosystemRegistry.Installed, pageUrl: String? = null): Map<String, String> {
        val ref = extraStr(p, REFERER) ?: extraStr(p, BASE)?.trimEnd('/')?.plus("/") ?: pageUrl?.let { RepoFormats.resolve(it, "/") }
        return listOfNotNull(ref?.let { "Referer" to it }, extraStr(p, ORIGIN)?.let { "Origin" to it }).toMap()
    }
}
