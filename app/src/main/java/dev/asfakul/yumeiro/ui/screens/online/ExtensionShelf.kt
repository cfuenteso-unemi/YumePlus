/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.online

import android.content.Context
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.TvType
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.online.ExtensionManager
import dev.asfakul.yumeiro.sources.SourceHub
import dev.asfakul.yumeiro.sources.ecosystem.EcosystemRegistry
import dev.asfakul.yumeiro.sources.ecosystem.logoUrl
import dev.asfakul.yumeiro.sources.ecosystem.SoraAdapter
import dev.asfakul.yumeiro.sources.js.JsSources
import dev.asfakul.yumeiro.sources.novel.NovelBackends
import dev.asfakul.yumeiro.sources.novel.NovelSources
import dev.asfakul.yumeiro.sources.stremio.StremioAddons
import dev.asfakul.yumeiro.sources.tachiyomi.TachiyomiExtensions

/**
 * R31 §7 (group E2): the Extensions page as media shelves (Anime, Streaming, Manga, Novel). Every installed extension of every
 * provider becomes one [Row] with its provider tag; [page] picks a shelf, applies the provider filter and search.
 * CloudStream rows keep their full card on the page; the others open their provider's own page.
 */
object ExtensionShelf {
    enum class Media(val tag: String) { ANIME("anime"), STREAMING("streaming"), MANGA("manga"), NOVEL("novel") }

    /** Where a provider's own page lives: a Sources hub tab, the Novel sources page, or this page (CloudStream). */
    sealed interface Opens {
        data object Here : Opens
        data class HubTab(val tab: Int) : Opens
        data object Novels : Opens
    }

    /**
     * [logo]: the ecosystem's own logo, shown when one of its extensions has no icon (R70 item 6, owner: "use real
     * icon … if there is no icon, download logo images"). Loaded from the project's own GitHub organisation avatar or
     * repository at run time and cached, nothing third-party is bundled; null where the project no longer publishes
     * one (Mangayomi and Sora repositories are gone, Legado's icon is an XML vector, Hikari only ships layers), and
     * then a glyph is drawn, never a two-letter monogram.
     */
    enum class Provider(val label: String, val tint: Long, val opens: Opens, val logo: String? = null) {
        CLOUDSTREAM("CloudStream", 0xFF4F8CFF, Opens.Here, "https://github.com/recloudstream.png?size=128"),
        ANIYOMI("Aniyomi", 0xFF2DB3A0, Opens.HubTab(0), "https://github.com/aniyomiorg.png?size=128"),
        MIHON("Mihon", 0xFF5C6BC0, Opens.HubTab(1), "https://github.com/mihonapp.png?size=128"),
        STREMIO("Stremio", 0xFF7B5BD6, Opens.HubTab(2), "https://github.com/Stremio.png?size=128"),
        MANGAYOMI("Mangayomi", 0xFFE0794A, Opens.HubTab(3), null),
        SORA("Sora", 0xFF3FA7D6, Opens.HubTab(5), null),
        // #109 item 6: MiruTime Lua plugins.
        MIRUTIME("MiruTime", 0xFFD0697A, Opens.HubTab(5), "https://raw.githubusercontent.com/HnDK0/MiruTime/main/app/src/main/res/mipmap-xxhdpi/ic_launcher.png"),
        // r72 item 44: Seanime content extensions (streaming, manga, torrents, custom sources).
        SEANIME("Seanime", 0xFF6C5CE7, Opens.HubTab(5), "https://raw.githubusercontent.com/5rahim/seanime/main/seanime-web/public/icons/android-chrome-192x192.png"),
        VEGA("Vega", 0xFFD65B7B, Opens.HubTab(5), "https://raw.githubusercontent.com/Zenda-Cross/vega-app/main/assets/vega-icon.png"),
        NUVIO("Nuvio", 0xFF4CAF7A, Opens.HubTab(5), "https://raw.githubusercontent.com/tapframe/NuvioStreaming/cmp-rewrite/composeApp/src/androidMain/res/mipmap-xxhdpi/ic_launcher.webp"),
        SKYSTREAM("SkyStream", 0xFF5AA0E6, Opens.HubTab(5), "https://raw.githubusercontent.com/akashdh11/skystream/master/Website/apple-touch-icon.png"),
        ZANGETSU("Zangetsu", 0xFF9A7BD0, Opens.HubTab(5), "https://raw.githubusercontent.com/Spyou/zangetsu/main/android/app/src/main/res/mipmap-xxhdpi/ic_launcher.png"),
        HIKARI("Hikari", 0xFFE6B54A, Opens.HubTab(5), null),
        LNREADER("LNReader", 0xFF6D8BD6, Opens.Novels, "https://github.com/LNReader.png?size=128"),
        LEGADO("Legado", 0xFFC9894A, Opens.Novels, null),
        // r55 item 33: websites added by their address (Sources → Websites manages them).
        WEBSITE("Website", 0xFF4FB0A8, Opens.HubTab(6), null),
    }

    data class Row(
        val key: String,
        val name: String,
        val version: String,
        val provider: Provider,
        val media: Media,
        val iconUrl: String? = null,
        val lang: String? = null,
        val repoName: String? = null,
        val repoUrl: String? = null,
        val author: String? = null,
        val androidPackage: String? = null,
    )

    data class Repo(val url: String, val name: String, val provider: Provider, val media: Media?)

    /**
     * 22-Dec item 80: a Mihon / Aniyomi package names its language ("eu.kanade.tachiyomi.extension.en.mangadex",
     * "…animeextension.all.consumet"); null when the package doesn't follow that pattern.
     */
    fun tachiLang(pkg: String): String? {
        val parts = pkg.split('.')
        val i = parts.indexOfFirst { it == "extension" || it == "animeextension" }
        return parts.getOrNull(i + 1)?.takeIf { i >= 0 && i + 2 < parts.size && it.length in 2..5 }
    }

    fun mediaLabel(m: Media): String = when (m) {
        Media.ANIME -> tr(R.string.ext_shelf_anime, "Anime")
        Media.STREAMING -> "Streaming"
        Media.MANGA -> tr(R.string.ext_shelf_manga, "Manga")
        Media.NOVEL -> tr(R.string.ext_shelf_novel, "Novel")
    }

    fun videoMedia(api: MainAPI): Media = when (api) {
        is dev.asfakul.yumeiro.sources.tachiyomi.AniyomiProvider,
        is dev.asfakul.yumeiro.sources.local.LocalAnimeProvider -> Media.ANIME
        else -> Media.STREAMING
    }

    internal fun mediaForVideoTypes(types: Set<TvType>): Media {
        val animeTypes = setOf(TvType.Anime, TvType.AnimeMovie, TvType.OVA)
        return if (types.isNotEmpty() && types.all { it in animeTypes }) Media.ANIME else Media.STREAMING
    }

    fun providerOf(e: SourceHub.Ecosystem): Provider? = when (e) {
        SourceHub.Ecosystem.SORA -> Provider.SORA
        SourceHub.Ecosystem.MIRUTIME -> Provider.MIRUTIME
        SourceHub.Ecosystem.SEANIME -> Provider.SEANIME
        SourceHub.Ecosystem.VEGA -> Provider.VEGA
        SourceHub.Ecosystem.NUVIO -> Provider.NUVIO
        SourceHub.Ecosystem.SKYSTREAM -> Provider.SKYSTREAM
        SourceHub.Ecosystem.ZANGETSU -> Provider.ZANGETSU
        SourceHub.Ecosystem.HIKARI -> Provider.HIKARI
        SourceHub.Ecosystem.CLOUDSTREAM -> Provider.CLOUDSTREAM
        SourceHub.Ecosystem.ANIYOMI -> Provider.ANIYOMI
        SourceHub.Ecosystem.MIHON -> Provider.MIHON
        SourceHub.Ecosystem.STREMIO -> Provider.STREMIO
        SourceHub.Ecosystem.JAVASCRIPT -> Provider.MANGAYOMI
        else -> null
    }

    fun novelProvider(format: String): Provider = when (format) {
        NovelBackends.LEGADO -> Provider.LEGADO
        NovelBackends.SORA -> Provider.SORA
        NovelBackends.MIRUTIME -> Provider.MIRUTIME
        NovelBackends.MANGAYOMI -> Provider.MANGAYOMI
        else -> Provider.LNREADER
    }

    /** Mangayomi item types: 0 manga, 1 anime / video, 2 novel. */
    fun jsMedia(itemType: Int): Media = when (itemType) { 0 -> Media.MANGA; 1 -> Media.STREAMING; else -> Media.NOVEL }

    fun soraMedia(k: SoraAdapter.Kind): Media = when (k) { SoraAdapter.Kind.MANGA -> Media.MANGA; SoraAdapter.Kind.NOVEL -> Media.NOVEL; else -> Media.STREAMING }

    /** Everything installed, from each manager's current state (no network). */
    fun rows(tachi: TachiyomiExtensions.State = TachiyomiExtensions.state.value): List<Row> {
        val out = ArrayList<Row>()
        runCatching {
            ExtensionManager.state.value.installed.forEach { e ->
                out += Row("cs:" + e.key, e.name, "v" + e.version, Provider.CLOUDSTREAM, Media.STREAMING, e.iconUrl, e.language,
                    e.repoName, e.repoUrl, e.authors.takeIf { it.isNotEmpty() }?.joinToString(", "))
            }
        }
        runCatching {
            val configured = tachi.repos.associateBy { it.kind to it.url }
            tachi.installed.forEach { e ->
                val anime = e.kind == TachiyomiExtensions.Kind.ANIME
                val offer = tachi.origins[e.pkg]
                val repoUrl = e.repoUrl ?: offer?.repo?.url
                val repoName = repoUrl?.let { url ->
                    configured[e.kind to url]?.name?.takeIf(String::isNotBlank)
                        ?: offer?.repo?.name?.takeIf(String::isNotBlank)
                        ?: repoLabel(url)
                } ?: "Local"
                out += Row("ty:" + e.pkg, e.name, e.versionName, if (anime) Provider.ANIYOMI else Provider.MIHON,
                    if (anime) Media.ANIME else Media.MANGA, e.iconUrl ?: offer?.iconUrl,
                    e.languages.singleOrNull() ?: offer?.entry?.lang, repoName, repoUrl,
                    androidPackage = e.pkg.takeIf { e.installedInAndroid })
            }
        }
        runCatching {
            JsSources.state.value.installed.forEach { e ->
                val media = jsMedia(e.itemType)
                out += Row("js:" + e.id, e.name, e.version, Provider.MANGAYOMI, media, e.iconUrl, e.lang,
                    e.codeUrl.takeIf { it.startsWith("https://") || it.startsWith("http://") }?.let(::repoLabel),
                    e.codeUrl.takeIf { it.startsWith("https://") || it.startsWith("http://") })
            }
        }
        runCatching {
            EcosystemRegistry.state.value.installed.forEach { p ->
                val prov = providerOf(p.ecosystem) ?: return@forEach
                val media = if (p.ecosystem == SourceHub.Ecosystem.SORA && SoraAdapter.kind(p) != SoraAdapter.Kind.VIDEO) {
                    soraMedia(SoraAdapter.kind(p))
                } else {
                    Media.STREAMING
                }
                out += Row("eco:" + p.key, p.name, p.version, prov, media, p.logoUrl(), p.lang,
                    EcosystemRegistry.state.value.repos.firstOrNull { it.url == p.repoUrl }?.name?.takeIf(String::isNotBlank) ?: repoLabel(p.repoUrl), p.repoUrl)
            }
        }
        runCatching {
            NovelSources.state.value.installed.filter { it.owner == null }.forEach { p ->
                out += Row("nv:" + p.id, p.name, p.version, novelProvider(p.format), Media.NOVEL, p.iconUrl.takeIf { it.isNotBlank() }, p.languageCode ?: p.language,
                    repoLabel(p.repoUrl ?: p.url), p.repoUrl, p.author)
            }
        }
        runCatching {
            StremioAddons.addons.value.forEach { a -> out += Row("st:" + a.manifestUrl, a.name, a.version, Provider.STREMIO, Media.STREAMING, a.logo,
                repoName = repoLabel(a.manifestUrl), repoUrl = a.manifestUrl) }
        }
        runCatching { out += websiteRows() }
        return out
    }

    /** r55 item 33: added websites, as video, manga or novel sources. */
    private fun websiteRows(): List<Row> = dev.asfakul.yumeiro.sources.websites.WebsiteSources.sites.value.map { w ->
        val media = when (w.media) {
            dev.asfakul.yumeiro.sources.websites.SiteProbe.Media.MANGA -> Media.MANGA
            dev.asfakul.yumeiro.sources.websites.SiteProbe.Media.NOVEL -> Media.NOVEL
            dev.asfakul.yumeiro.sources.websites.SiteProbe.Media.VIDEO -> Media.ANIME
        }
        Row("ws:" + w.base, w.shown, host(w.base), Provider.WEBSITE, media, w.icon)
    }

    /** One shelf: rows of [media] from the [providers] picked (empty = all) whose name matches [query]. */
    fun page(rows: List<Row>, media: Media, providers: Set<Provider> = emptySet(), query: String = ""): List<Row> {
        val q = query.trim()
        return rows.filter { r ->
            r.media == media && (providers.isEmpty() || r.provider in providers) &&
                (q.isEmpty() || r.name.contains(q, true) || r.provider.label.contains(q, true) ||
                    r.repoName.orEmpty().contains(q, true) || r.author.orEmpty().contains(q, true))
        }.sortedWith(compareBy({ it.provider.ordinal }, { it.name.lowercase() }))
    }

    /** Providers that have something on [media] (the filter only offers these). */
    fun providersOn(rows: List<Row>, media: Media): List<Provider> = rows.filter { it.media == media }.map { it.provider }.distinct().sortedBy { it.ordinal }

    /** Every repository the user added, across providers ("All repos"). */
    fun repos(): List<Repo> {
        val out = ArrayList<Repo>()
        runCatching { ExtensionManager.state.value.repos.forEach { out += Repo(it.url, it.name, Provider.CLOUDSTREAM, Media.STREAMING) } }
        runCatching {
            TachiyomiExtensions.state.value.repos.forEach {
                val anime = it.kind == TachiyomiExtensions.Kind.ANIME
                val media = when (it.kind) { TachiyomiExtensions.Kind.ANIME -> Media.ANIME; TachiyomiExtensions.Kind.NOVEL -> Media.NOVEL; else -> Media.MANGA }
                out += Repo(it.url, it.name.ifBlank { host(it.url) }, if (anime) Provider.ANIYOMI else Provider.MIHON, media)
            }
        }
        runCatching { JsSources.state.value.repos.forEach { out += Repo(it, host(it), Provider.MANGAYOMI, null) } }
        runCatching {
            EcosystemRegistry.state.value.repos.forEach { r -> providerOf(r.ecosystem)?.let { out += Repo(r.url, r.name.ifBlank { host(r.url) }, it, if (it == Provider.SORA) null else Media.STREAMING) } }
        }
        runCatching { NovelSources.state.value.repos.forEach { out += Repo(it, host(it), Provider.LNREADER, Media.NOVEL) } }
        return out.distinctBy { it.provider to it.url }.sortedWith(compareBy({ it.provider.ordinal }, { it.name.lowercase() }))
    }

    /**
     * Remove one repository with its provider's own manager. Item 70: off the main thread (the Remove button calls it
     * from the screen's scope, and the novel and Tsundoku managers write files and wait for them).
     */
    suspend fun removeRepo(c: Context, r: Repo) = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        when (r.provider) {
            Provider.CLOUDSTREAM -> ExtensionManager.removeRepository(c, r.url)
            Provider.ANIYOMI, Provider.MIHON -> TachiyomiExtensions.removeRepo(c, r.url)
            Provider.MANGAYOMI -> JsSources.removeRepo(c, r.url)
            Provider.LNREADER, Provider.LEGADO -> NovelSources.removeRepo(c, r.url)
            else -> EcosystemRegistry.removeRepo(c, r.url)
        }
    }

    internal fun originLabel(repoName: String?, repoUrl: String?, author: String?): String {
        val repo = repoName?.takeIf(String::isNotBlank)
            ?: repoUrl?.takeIf(String::isNotBlank)?.let(::repoLabel)
            ?: "Local"
        return listOfNotNull(repo, author?.takeIf(String::isNotBlank))
            .map { it.removePrefix("@") }.distinct().joinToString(" · ") { "@$it" }
    }

    internal fun repoLabel(url: String): String = when (host(url).lowercase()) {
        "github.com", "raw.githubusercontent.com" -> url.substringAfter("://").substringAfter('/').substringBefore('/').ifBlank { host(url) }
        else -> host(url)
    }

    internal fun host(url: String): String = url.substringAfter("://").substringBefore('/').ifBlank { url }
}
