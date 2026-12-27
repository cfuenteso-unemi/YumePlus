/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.components

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp

/**
 * R70 item 6 (owner, 2026-12-23): "use real icon not the text/first letter as icon". A logo-less source,
 * site, channel, person or poster shows a real glyph, never a letter, the same way the apps in this
 * space do it (Mihon `BrowseIcons.kt`: default-source icon as placeholder and error; CloudStream
 * `PluginAdapter.kt`: `ic_baseline_extension_24` when the icon is blank or fails). Icon addresses
 * follow CloudStream's plugin format, where `%size%` and `%exact_size%` are filled in by the client.
 */
object LogoUrls {
    /** Pure: [url] with CloudStream's size placeholders filled in. */
    fun sized(url: String, px: Int): String = url.replace("%exact_size%", "$px").replace("%size%", "$px")

    /** Pure: the host of an http(s) address, or null. */
    fun hostOf(url: String?): String? {
        val u = url?.trim()?.takeIf { it.startsWith("http://") || it.startsWith("https://") } ?: return null
        return runCatching { java.net.URI(u).host }.getOrNull()?.takeIf { it.isNotBlank() }
    }

    /**
     * Pure: logo addresses for a source, best first. The extension's own icon, then the site's icon
     * as Google's favicon service resolves it (it reads the page's declared icons), then the site's
     * `/favicon.ico`. Empty: show the glyph.
     */
    fun candidates(iconUrl: String?, mainUrl: String?, px: Int = 128): List<String> {
        val out = ArrayList<String>(3)
        iconUrl?.trim()?.takeIf { it.startsWith("http://") || it.startsWith("https://") }?.let { out += sized(it, px) }
        val site = mainUrl?.trim()?.takeIf { it.startsWith("http://") || it.startsWith("https://") }
        val origin = site?.let { runCatching { java.net.URI(it) }.getOrNull() }?.takeIf { !it.host.isNullOrBlank() }
        if (origin != null) {
            out += "https://www.google.com/s2/favicons?domain=${origin.host}&sz=$px"
            out += "${origin.scheme}://${origin.host}${if (origin.port > 0) ":${origin.port}" else ""}/favicon.ico"
        }
        return out.distinct()
    }
}

/** The glyph shown where a picture is missing: [icon] at about half of [box], in [tint]. */
@Composable
fun LogoGlyph(icon: ImageVector, tint: Color, box: Dp, modifier: Modifier = Modifier, fraction: Float = 0.5f) {
    Icon(icon, null, tint = tint, modifier = modifier.size(box * fraction).testTag("logo_glyph"))
}
