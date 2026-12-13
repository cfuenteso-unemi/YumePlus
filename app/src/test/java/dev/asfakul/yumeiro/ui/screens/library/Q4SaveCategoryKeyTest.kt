/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.library

import dev.asfakul.yumeiro.sources.manga.MangaLibrary
import dev.asfakul.yumeiro.sources.novel.NovelLibrary
import org.junit.Assert.assertEquals
import org.junit.Test

/** Q4 (r52): the save-time category prompt must file a title under the same key its Reading shelf reads. */
class Q4SaveCategoryKeyTest {
    @Test fun mangaKeyMatchesTheShelfKey() {
        val e = MangaLibrary.Entry(providerId = "p.one", url = "/t/1|x", title = "T", cover = null, saved = true)
        assertEquals(mangaCategoryKey(e), mangaCategoryKey("p.one", "/t/1|x"))
    }

    @Test fun novelKeyMatchesTheShelfKey() {
        val e = NovelLibrary.Entry(pluginId = "plug", path = "novel/2", name = "N", cover = null, saved = true)
        assertEquals(novelCategoryKey(e), novelCategoryKey("plug", "novel/2"))
    }
}
