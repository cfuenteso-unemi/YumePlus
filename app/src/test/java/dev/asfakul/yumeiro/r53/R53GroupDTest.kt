/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r53

import dev.asfakul.yumeiro.library.ChapterUpdates
import dev.asfakul.yumeiro.notify.TitleLinks
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** r53 item 23: chapter / episode notifications carry an open-this-title link. */
class R53GroupDTest {
    @Test fun chapterNotificationsLinkTheirTitle() {
        assertEquals("open:m:mangadex|https://x/t/1", ChapterUpdates.linkFor("m|mangadex|https://x/t/1"))
        assertEquals("open:n:plug\u0001/novel/2", ChapterUpdates.linkFor("n|plug\u0001/novel/2"))
        assertNull(ChapterUpdates.linkFor("x|y"))
        assertEquals("open:o:api|https://a/b", TitleLinks.online("api|https://a/b"))
    }

    @Test fun onlyTitleLinksAreTitleLinks() {
        assertTrue(TitleLinks.isTitleLink("open:m:a|b"))
        assertFalse(TitleLinks.isTitleLink("https://evil.example"))
        assertFalse(TitleLinks.isTitleLink("update"))
        assertFalse(TitleLinks.isTitleLink("open:"))
        assertFalse(TitleLinks.isTitleLink(null))
    }
}
