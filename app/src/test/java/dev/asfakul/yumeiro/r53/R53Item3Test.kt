/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r53

import dev.asfakul.yumeiro.backup.Backup
import dev.asfakul.yumeiro.profiles.Profiles
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** r53 item 3 (lossless own backup): chapter counts and local-title covers are Library data and restore back. */
class R53Item3Test {
    @Test fun chapterCountsAndLocalCoversAreLibrary() {
        assertEquals(Backup.Section.LIBRARY, Backup.sectionOf("files/reading/chapter_counts.json"))
        assertEquals(Backup.Section.LIBRARY, Backup.sectionOf("files/local_covers/abc_1.img"))
        val root = File(System.getProperty("java.io.tmpdir"), "r53i3").apply { mkdirs() }
        assertNotNull(Backup.safeTarget(root, "files/reading/chapter_counts.json"))
        assertNotNull(Backup.safeTarget(root, "files/local_covers/abc_1.img"))
        assertTrue("per profile", "reading/chapter_counts.json" in Profiles.PROFILE_FILES)
    }
}
