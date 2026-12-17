/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 */
package dev.asfakul.yumeiro.sources.local

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalMediaRulesTest {
    @Test
    fun recognizesLocalImagesArchivesAndVideoTypes() {
        assertTrue(LocalMediaRules.isImage("page-01.PNG"))
        assertTrue(LocalMediaRules.isImage("cover", "image/jpeg"))
        assertTrue(LocalMediaRules.isArchive("chapter.cbz"))
        assertTrue(LocalMediaRules.isArchive("chapter.zip"))
        assertTrue(LocalMediaRules.isVideo("episode.mkv"))
        assertTrue(LocalMediaRules.isVideo("clip", "video/mp4"))
        assertFalse(LocalMediaRules.isImage("notes.txt"))
        assertFalse(LocalMediaRules.isArchive("chapter.cbr"))
        assertFalse(LocalMediaRules.isVideo("poster.png"))
    }

    @Test
    fun stripsOnlyTheFinalExtension() {
        assertEquals("Chapter 01 (Final)", LocalMediaRules.withoutExtension("Chapter 01 (Final).cbz"))
        assertEquals("My Story", LocalMediaRules.withoutExtension("My Story"))
    }
}
