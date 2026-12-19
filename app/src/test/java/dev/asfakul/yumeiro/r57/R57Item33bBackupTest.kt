/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r57

import dev.asfakul.yumeiro.backup.Backup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** r57 item 33b: added websites (filesDir/websites/sites.json) are part of a backup, in the Sources section. */
class R57Item33bBackupTest {
    @Test fun addedWebsitesAreBackedUp() {
        assertTrue("websites is a data folder", "websites" in Backup.dataDirs)
        assertEquals(Backup.Section.SOURCES, Backup.sectionOf("files/websites/sites.json"))
    }
}
