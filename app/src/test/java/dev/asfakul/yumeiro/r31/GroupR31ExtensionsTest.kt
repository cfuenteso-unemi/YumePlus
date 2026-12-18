/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r31

import dev.asfakul.yumeiro.ui.screens.online.ExtensionShelf
import dev.asfakul.yumeiro.ui.screens.online.ExtensionShelf.Media
import dev.asfakul.yumeiro.ui.screens.online.ExtensionShelf.Provider
import dev.asfakul.yumeiro.ui.screens.online.ExtensionShelf.Row
import dev.asfakul.yumeiro.ui.screens.online.ProviderHelps
import com.lagradost.cloudstream3.TvType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** r31 §7 (group E2): media shelves, provider tags + filter, tools sheet, help for every provider, built-in on top, All repos. */
class GroupR31ExtensionsTest {
    private fun src(rel: String) = (java.io.File(rel).takeIf { it.exists() } ?: java.io.File("app/$rel")).readText()
    private val screen get() = src("src/main/java/dev/asfakul/yumeiro/ui/screens/online/ExtensionsScreen.kt")

    private val rows = listOf(
        Row("a", "Zeta", "1", Provider.VEGA, Media.ANIME),
        Row("b", "Alpha", "1", Provider.CLOUDSTREAM, Media.ANIME),
        Row("c", "MangaDex", "1", Provider.MIHON, Media.MANGA),
        Row("d", "Komga", "1", Provider.MANGAYOMI, Media.MANGA),
        Row("e", "NovelBin", "1", Provider.LNREADER, Media.NOVEL),
        Row("f", "Beta", "1", Provider.ANIYOMI, Media.ANIME),
        Row("g", "Movies", "1", Provider.CLOUDSTREAM, Media.STREAMING),
    )

    @Test fun a_pagesSplitByMediaAndSortByProvider() {
        assertEquals(listOf("Alpha", "Beta", "Zeta"), ExtensionShelf.page(rows, Media.ANIME).map { it.name })
        assertEquals(listOf("Movies"), ExtensionShelf.page(rows, Media.STREAMING).map { it.name })
        assertEquals(listOf("MangaDex", "Komga"), ExtensionShelf.page(rows, Media.MANGA).map { it.name })
        assertEquals(listOf("NovelBin"), ExtensionShelf.page(rows, Media.NOVEL).map { it.name })
    }

    @Test fun b_providerFilterAndQuery() {
        assertEquals(listOf("Zeta"), ExtensionShelf.page(rows, Media.ANIME, setOf(Provider.VEGA)).map { it.name })
        assertEquals(listOf("Zeta"), ExtensionShelf.page(rows, Media.ANIME, query = "vega").map { it.name })
        assertEquals(listOf("Beta"), ExtensionShelf.page(rows, Media.ANIME, query = "bet").map { it.name })
        assertTrue(ExtensionShelf.page(rows, Media.NOVEL, setOf(Provider.VEGA)).isEmpty())
        assertEquals(listOf(Provider.MIHON, Provider.MANGAYOMI), ExtensionShelf.providersOn(rows, Media.MANGA))
    }

    @Test fun c_mediaMappings() {
        assertEquals(Media.MANGA, ExtensionShelf.jsMedia(0))
        assertEquals(Media.STREAMING, ExtensionShelf.jsMedia(1))
        assertEquals(Media.NOVEL, ExtensionShelf.jsMedia(2))
        assertEquals(Provider.LNREADER, ExtensionShelf.novelProvider("unknown"))
        assertEquals(Media.ANIME, ExtensionShelf.mediaForVideoTypes(setOf(TvType.Anime, TvType.OVA)))
        assertEquals(Media.STREAMING, ExtensionShelf.mediaForVideoTypes(setOf(TvType.Movie, TvType.TvSeries)))
    }

    @Test fun apkUpdatesRequireTheSameSignerAndNewerVersionCode() {
        val extensions = dev.asfakul.yumeiro.sources.tachiyomi.TachiyomiExtensions
        val kind = dev.asfakul.yumeiro.sources.tachiyomi.TachiyomiExtensions.Kind.ANIME
        val installed = dev.asfakul.yumeiro.sources.tachiyomi.TachiyomiExtensions.Installed(
            "example.extension", "Example", kind, "16.8", 8, 16.0, false, "aabb", true, 1,
        )
        val entry = dev.asfakul.yumeiro.sources.tachiyomi.TachiyomiExtensions.IndexEntry(
            "Example", installed.pkg, "example.apk", code = 9,
        )
        val offer = dev.asfakul.yumeiro.sources.tachiyomi.TachiyomiExtensions.Available(
            dev.asfakul.yumeiro.sources.tachiyomi.TachiyomiExtensions.Repo(
                "https://example.com", kind, fingerprint = "AA:BB",
            ),
            entry,
        )
        assertTrue(extensions.isUpdate(installed, offer))
        assertFalse(extensions.isUpdate(installed, offer.copy(repo = offer.repo.copy(fingerprint = "ccdd"))))
        assertFalse(extensions.isUpdate(installed, offer.copy(repo = offer.repo.copy(fingerprint = null))))
        assertFalse(extensions.isUpdate(installed, offer.copy(entry = entry.copy(code = 8))))
    }

    @Test fun d_helpCoversEveryProvider() {
        val covered = ProviderHelps.all().flatMap { it.providers }.toSet()
        assertEquals(Provider.entries.toSet(), covered)
        ProviderHelps.all().forEach { assertTrue(it.id, it.title.isNotBlank() && it.text.isNotBlank()) }
    }

    @Test fun e_headerKeepsOnlySelectMarketTools() {
        val s = screen
        assertTrue("tools button", s.contains("\"extensions_tools\""))
        assertTrue("tools sheet", s.contains("ExtensionToolsSheet("))
        for (gone in listOf("\"extensions_sources_hub\"", "\"extensions_add\"", "\"extensions_filter\"", "\"guide_cloudstream_help\"",
            "\"extensions_more_sources\"", "\"extensions_script_sources\"")) assertFalse("$gone still on the page", s.contains(gone))
        assertTrue("shelf tabs", s.contains("ShelfTabs("))
        assertTrue("All repos card", s.contains("\"extensions_all_repos\""))
    }

    @Test fun f_builtInSitsAboveUpdates() {
        val s = screen
        val builtIn = s.indexOf("item(\"official_header\")")
        val updates = s.indexOf("item(\"updates\")")
        assertTrue("built-in present", builtIn > 0)
        assertTrue("built-in before updates", updates < 0 || builtIn < updates)
    }

    @Test fun g_apkSettingsAreSeparateFromTheMarket() {
        val rowUi = src("src/main/java/dev/asfakul/yumeiro/ui/screens/online/ExtensionShelfUi.kt")
        val s = screen
        assertTrue("settings action on extension row", rowUi.contains("onSettings: (() -> Unit)? = null"))
        assertTrue("Aniyomi preferences", s.contains("AniyomiSourceSettingsSheet(target.provider)"))
        assertTrue("Mihon preferences", s.contains("SourceSettingsSheet(target.provider)"))
        assertTrue("market stays a separate action", s.contains("onClick = onOpenMarket"))
    }
}
