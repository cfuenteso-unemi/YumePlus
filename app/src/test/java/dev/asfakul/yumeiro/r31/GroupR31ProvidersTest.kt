/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r31

import dev.asfakul.yumeiro.sources.SourceHub.Ecosystem
import dev.asfakul.yumeiro.ui.screens.settings.SettingsCatalog
import dev.asfakul.yumeiro.ui.screens.sources.ProvidersPage
import dev.asfakul.yumeiro.ui.screens.sources.ProvidersPage.Entry
import dev.asfakul.yumeiro.ui.screens.sources.ProvidersPage.Section
import dev.asfakul.yumeiro.ui.screens.sources.SourcePage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** r31 §7 (group E3): "Source" becomes Providers, listing every provider by what it plays. */
class GroupR31ProvidersTest {
    private fun section(s: Section) = ProvidersPage.shown(hasCloudStream = true, hasNovels = true).filter { it.section == s }

    @Test fun a_renamedToProviders() {
        assertEquals("Providers", SourcePage.HOME.title)
        assertEquals("Providers", SettingsCatalog.Category.SOURCES.title)
        assertTrue("old name still finds it", "sources" in SettingsCatalog.Category.SOURCES.keywords)
    }

    @Test fun b_videoProvidersInTheWrittenOrder() {
        assertEquals(
            listOf(Entry.CLOUDSTREAM, Entry.ANIYOMI, Entry.SORA, Entry.MIRUTIME, Entry.SEANIME, Entry.MANGAYOMI, Entry.STREMIO, Entry.NUVIO, Entry.VEGA, Entry.LEGACY, Entry.SERVERS, Entry.WEBSITES), // r54 item 33 adds Websites; r72 item 44 adds Seanime
            section(Section.VIDEO),
        )
    }

    @Test fun c_mangaAndNovelProviders() {
        assertEquals(listOf(Entry.MIHON, Entry.MANGAYOMI_MANGA, Entry.SORA_MANGA, Entry.MIRUTIME_MANGA, Entry.SEANIME_MANGA), section(Section.MANGA))
        assertEquals(listOf(Entry.LNREADER, Entry.LEGADO, Entry.MANGAYOMI_NOVEL, Entry.SORA_NOVEL, Entry.MIRUTIME_NOVEL), section(Section.NOVEL))
        assertEquals("every row has its own tag", Entry.entries.size, Entry.entries.map { it.tag }.toSet().size)
    }

    @Test fun d_rowsLeadToTheirPages() {
        assertEquals(setOf(Ecosystem.SKYSTREAM, Ecosystem.ZANGETSU, Ecosystem.HIKARI), ProvidersPage.ecosystems(Entry.LEGACY))
        assertEquals(SourcePage.SCRIPTS, Entry.SORA.page)
        assertEquals(SourcePage.JS, Entry.MANGAYOMI.page)
        assertEquals(SourcePage.SERVERS, Entry.SERVERS.page)
        for (e in section(Section.NOVEL)) assertTrue(e.name, ProvidersPage.novelFormat(e) != null)
        val bare = ProvidersPage.shown(hasCloudStream = false, hasNovels = false)
        assertFalse(Entry.CLOUDSTREAM in bare)
        assertTrue(bare.none { it.section == Section.NOVEL })
    }
}
