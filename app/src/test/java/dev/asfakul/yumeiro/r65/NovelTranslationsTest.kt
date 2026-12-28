/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r65

import androidx.test.core.app.ApplicationProvider
import dev.asfakul.yumeiro.sources.novel.NovelTranslations
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** #109 item 2: a chapter's translation is kept per chapter and language, tied to the text it was made from. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class NovelTranslationsTest {
    private val c get() = ApplicationProvider.getApplicationContext<android.content.Context>()
    private val src = listOf("Hola.", "", "Adiós.")
    private val es = listOf("Hello.", "", "Goodbye.")

    @Test fun savedTranslationComesBackForTheSameChapterAndLanguageOnly() {
        assertTrue(NovelTranslations.save(c, NovelTranslations.Key("p", "/ch/1", "en"), src, es))
        assertTrue(NovelTranslations.has(c, NovelTranslations.Key("p", "/ch/1", "en")))
        assertEquals(es, NovelTranslations.load(c, NovelTranslations.Key("p", "/ch/1", "en"), src))
        assertNull(NovelTranslations.load(c, NovelTranslations.Key("p", "/ch/1", "fr"), src))
        assertNull(NovelTranslations.load(c, NovelTranslations.Key("p", "/ch/2", "en"), src))
        assertNull(NovelTranslations.load(c, NovelTranslations.Key("q", "/ch/1", "en"), src))
    }

    @Test fun changedChapterTextIsNotShownTheOldTranslation() {
        NovelTranslations.save(c, NovelTranslations.Key("p", "/ch/1", "en"), src, es)
        assertNull(NovelTranslations.load(c, NovelTranslations.Key("p", "/ch/1", "en"), src + "Nuevo."))
        assertNull(NovelTranslations.load(c, NovelTranslations.Key("p", "/ch/1", "en"), listOf("Hola!", "", "Adiós.")))
    }

    @Test fun deleteRemovesItAndOnlyCompleteTranslationsAreKept() {
        NovelTranslations.save(c, NovelTranslations.Key("p", "/ch/1", "en"), src, es)
        assertTrue(NovelTranslations.delete(c, NovelTranslations.Key("p", "/ch/1", "en")))
        assertFalse(NovelTranslations.has(c, NovelTranslations.Key("p", "/ch/1", "en")))
        assertNull(NovelTranslations.load(c, NovelTranslations.Key("p", "/ch/1", "en"), src))
        assertTrue(NovelTranslations.complete(src, es))
        assertFalse(NovelTranslations.complete(src, listOf("Hello.", "", "")))
        assertFalse(NovelTranslations.save(c, NovelTranslations.Key("p", "/ch/1", "en"), src, es.take(2)))
    }
}
