/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.online

import androidx.compose.ui.graphics.compositeOver
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.asfakul.yumeiro.online.ExtensionManager
import dev.asfakul.yumeiro.ui.theme.LocalMtPalette
import dev.asfakul.yumeiro.ui.theme.yuRound
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

/**
 * R28 item 22: the logo for a source shown on Home (and wherever a title says where it is from).
 * Order: the extension's own icon from its repository → the provider site's icon (`/favicon.ico` of its
 * address; for built-in providers and extensions without an icon) → a puzzle glyph on a tinted tile (R70 item 6:
 * a real icon, never a letter, like Mihon's default-source icon and CloudStream's extension icon).
 * Lookups run off the main thread (a provider's `mainUrl` can run extension code) and are cached per
 * extension generation, so a scrolling Home never asks twice.
 */
object ExtensionLogos {
    private data class Key(val api: String, val generation: Int)
    private val cache = ConcurrentHashMap<Key, String>()
    private const val NONE = ""

    /** Pure: the logo address for an extension icon and/or a provider address (null: glyph only). */
    fun pick(iconUrl: String?, mainUrl: String?): String? {
        iconUrl?.trim()?.takeIf { it.startsWith("http://") || it.startsWith("https://") }?.let { return dev.asfakul.yumeiro.ui.components.LogoUrls.sized(it, 64) }
        val site = mainUrl?.trim()?.takeIf { it.startsWith("http://") || it.startsWith("https://") } ?: return null
        val origin = runCatching { java.net.URI(site) }.getOrNull()?.takeIf { !it.host.isNullOrBlank() } ?: return null
        return "${origin.scheme}://${origin.host}${if (origin.port > 0) ":${origin.port}" else ""}/favicon.ico"
    }

    /** Item 68: the logo addresses fetched so far (for Clear logo cache). */
    fun knownUrls(): Set<String> = cache.values.filter { it.isNotEmpty() }.toSet()

    /** Item 68: forget the looked-up addresses, so the next screen asks again. */
    fun forget() = cache.clear()

    /** Blocking (call off the main thread). */
    fun urlFor(api: String, generation: Int): String? {
        if (api.isBlank()) return null
        // Item 68 A/D: the user's own logo for this provider comes first.
        dev.asfakul.yumeiro.ui.components.ProviderLogoSettings.overrideFor(api)?.let { return it }
        val k = Key(api, generation)
        cache[k]?.let { return it.ifEmpty { null } }
        val provider = runCatching { ExtensionManager.provider(api) }.getOrNull()
        val icon = (provider as? dev.asfakul.yumeiro.sources.ecosystem.EcosystemLogo)?.logoUrl
            ?: provider?.let { p -> runCatching { ExtensionManager.extensionOf(p)?.iconUrl }.getOrNull() }
        val main = provider?.let { p -> runCatching { p.mainUrl }.getOrNull() }
        val url = pick(icon, main)
        if (cache.size > 400) cache.clear()
        cache[k] = url ?: NONE
        return url
    }
}

@Composable
internal fun ExtensionLogo(api: String, size: Dp = 26.dp, modifier: Modifier = Modifier) {
    val p = LocalMtPalette.current
    val generation = ExtensionManager.state.collectAsState().value.generation
    // Item 68 D: "Show provider logos" off keeps the glyph; an override change looks the address up again.
    val showLogos by dev.asfakul.yumeiro.ui.components.ProviderLogoSettings.show.collectAsState()
    val overrides by dev.asfakul.yumeiro.ui.components.ProviderLogoSettings.overrides.collectAsState()
    val url by produceState<String?>(null, api, generation, showLogos, overrides[api]) {
        value = if (!showLogos) null else withContext(Dispatchers.Default) { ExtensionLogos.urlFor(api, generation) }
    }
    var loaded by remember(url) { mutableStateOf(false) }
    Box(
        modifier.size(size).clip(yuRound((size.value * 0.3f).toInt().coerceAtLeast(3))).background(p.accent.copy(alpha = 0.16f))
            .clearAndSetSemantics { testTag = if (loaded) "ext_logo" else "ext_logo_glyph" },
        contentAlignment = Alignment.Center,
    ) {
        // The glyph until a logo has really loaded (a failed or missing image leaves it).
        if (!loaded) dev.asfakul.yumeiro.ui.components.LogoGlyph(dev.asfakul.yumeiro.ui.icons.HugeIcons.Puzzle, p.accent, size, fraction = 0.56f)
        if (url != null) dev.asfakul.yumeiro.ui.components.AdaptiveLogo(
            url, null, Modifier.fillMaxSize().padding(size * 0.04f), onSuccess = { loaded = true },
            shape = yuRound((size.value * 0.26f).toInt().coerceAtLeast(3)), inset = size * 0.06f,
            surface = p.accent.copy(alpha = 0.16f).compositeOver(p.surface),
        )
    }
}
