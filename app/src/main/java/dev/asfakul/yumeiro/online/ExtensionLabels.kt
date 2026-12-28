/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.online

import com.lagradost.cloudstream3.MainAPI
import dev.asfakul.yumeiro.sources.SourceHub

/**
 * F-21: one label for every extension row (market, installed list, "Show videos from" sheet), so two
 * extensions with the same name from different repositories or ecosystems can be told apart:
 * `HDHub4u` `HI` / `3 sources • CloudStream • Phisher Repo`. Pure parts are unit-tested.
 */
object ExtensionLabels {
    data class Label(val title: String, val lang: String?, val line: String)

    fun build(title: String, language: String?, sources: Int?, ecosystem: String?, repo: String?, extra: List<String> = emptyList()): Label {
        val parts = buildList {
            sources?.takeIf { it > 0 }?.let { add(if (it == 1) "1 source" else "$it sources") }
            ecosystem?.trim()?.takeIf { it.isNotEmpty() }?.let(::add)
            repo?.trim()?.takeIf { it.isNotEmpty() && !it.equals(ecosystem?.trim(), true) }?.let(::add)
            extra.map { it.trim() }.filter { it.isNotEmpty() }.forEach(::add)
        }
        return Label(title.trim(), langCode(language), parts.joinToString(" • "))
    }

    /** "hi", "en-US", "pt_BR" → HI, EN, PT; "multi"/"mul" → MULTI; anything else → null. */
    fun langCode(language: String?): String? {
        val l = language?.trim()?.lowercase().orEmpty()
        if (l == "mul" || l == "multi" || l == "all") return "MULTI"
        val base = l.substringBefore('-').substringBefore('_')
        return base.takeIf { it.length in 2..3 && it.all { c -> c in 'a'..'z' } }?.uppercase()
    }

    /** Label for a provider shown by name (filter sheet): its extension's language, source count and repo. */
    fun forApi(api: MainAPI): Label {
        val ext = runCatching { ExtensionManager.extensionOf(api) }.getOrNull()
        val count = ext?.let { e -> runCatching { ExtensionManager.state.value.info(e.key).providers.size }.getOrNull() }
        val eco = runCatching { SourceHub.ecosystemOf(api).label }.getOrNull()
        val lang = runCatching { api.lang }.getOrNull()?.takeIf { it.isNotBlank() } ?: ext?.language
        return build(api.name, lang, count, eco, repoOf(api))
    }

    /**
     * 22-Dec item 79 (owner: the repository's name next to the provider's): the repository's declared name, or,
     * when it has none (blank or just its link), where it lives ("GitHub · owner/repo", else the host). Pure.
     */
    fun repoLabel(name: String?, url: String?): String? {
        val n = name?.trim().orEmpty()
        val u = url?.trim().orEmpty()
        val meaningful = n.isNotEmpty() && !n.equals(u, true) && !n.contains("://") && !n.startsWith("www.", true)
        return if (meaningful) n.take(MAX_REPO) else dev.asfakul.yumeiro.ui.screens.online.repoOrigin(u.ifEmpty { n })?.take(MAX_REPO)
    }

    private const val MAX_REPO = 64

    /** Item 79: the repository [api] was installed from, for any ecosystem (CloudStream, Vega, SkyStream…); null = none. */
    fun repoOf(api: MainAPI): String? = runCatching {
        ExtensionManager.extensionOf(api)?.let { return@runCatching repoLabel(it.repoName, it.repoUrl) }
        val plugin = api.sourcePlugin.orEmpty()
        if (!plugin.startsWith(BRIDGE)) return@runCatching null
        val key = plugin.removePrefix(BRIDGE).substringAfter(':')
        val st = dev.asfakul.yumeiro.sources.ecosystem.EcosystemRegistry.state.value
        val p = st.installed.firstOrNull { it.key == key } ?: return@runCatching null
        repoLabel(st.repos.firstOrNull { it.url == p.repoUrl }?.name, p.repoUrl)
    }.getOrNull()

    /** Item 79: [repoOf] for a provider known only by its shown name (player source groups, Source Status). */
    fun repoOfName(name: String): String? = runCatching { ExtensionManager.allProviders().firstOrNull { it.name == name } }.getOrNull()?.let(::repoOf)

    private const val BRIDGE = "yumeiro-bridge:"
}
