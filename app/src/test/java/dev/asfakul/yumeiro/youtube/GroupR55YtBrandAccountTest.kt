/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.youtube

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * r55 item 19: a Google account whose YouTube is a brand channel, and an account with more playlists than one page.
 * youtube.com names the channel the session acts as in its page config (`DELEGATED_SESSION_ID`, `DATASYNC_ID`
 * "<page>||<user>") and sends it as `X-Goog-PageId`; without it the library is the personal channel's.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class GroupR55YtBrandAccountTest {
    private val ctx: Context = ApplicationProvider.getApplicationContext()
    private fun fixture(name: String) = requireNotNull(javaClass.classLoader?.getResource("ytlib/$name")).readText()
    private val url = "https://www.youtube.com/youtubei/v1/browse"

    @After fun tearDown() { YtAccount.signOut(ctx) }

    private fun page(cfg: String) = "<html><script>ytcfg.set({\"LOGGED_IN\":true,$cfg,\"X\":1});</script></html>"

    @Test fun pageIdComesFromTheSignedInPage() {
        assertEquals("112233445566778899", YtAccount.pageIdFrom(page("\"DELEGATED_SESSION_ID\":\"112233445566778899\"")))
        assertEquals("112233445566778899", YtAccount.pageIdFrom(page("\"DATASYNC_ID\":\"112233445566778899||998877665544332211\"")))
        // The personal channel: "<user>||", no page id.
        assertNull(YtAccount.pageIdFrom(page("\"DATASYNC_ID\":\"998877665544332211||\"")))
        assertNull(YtAccount.pageIdFrom(page("\"DATASYNC_ID\":\"not-a-number||x\"")))
        assertNull(YtAccount.pageIdFrom("<html></html>"))
    }

    @Test fun aBrandChannelsRequestsSayWhichChannel() {
        assertTrue(YtAccount.save(ctx, "SAPISID=fakeSapisid; SID=fakeSid"))
        assertNull(YtAccount.libraryHeadersFor(url)["X-Goog-PageId"])
        var asked = 0
        YtAccount.ensureIdentity({ asked++; page("\"DATASYNC_ID\":\"112233445566778899||998877665544332211\"") })
        assertEquals("112233445566778899", YtAccount.libraryHeadersFor(url)["X-Goog-PageId"])
        // Once per account: the next request does not read the page again.
        YtAccount.ensureIdentity({ asked++; null })
        assertEquals(1, asked)
        // A new sign-in forgets the old account's channel.
        assertTrue(YtAccount.save(ctx, "SAPISID=fakeSapisid2; SID=fakeSid2"))
        assertNull(YtAccount.libraryHeadersFor(url)["X-Goog-PageId"])
    }

    @Test fun aPersonalChannelOrASignInPageSendsNoPageId() {
        assertTrue(YtAccount.save(ctx, "SAPISID=fakeSapisid; SID=fakeSid"))
        YtAccount.ensureIdentity({ "<html>{\"LOGGED_IN\":false,\"DATASYNC_ID\":\"112233445566778899||998877665544332211\"}</html>" })
        assertNull(YtAccount.pageId)
        // A page that was not signed in told nothing: it is read again later (not at once).
        var asked = 0
        YtAccount.ensureIdentity({ asked++; page("\"DATASYNC_ID\":\"998877665544332211||\"") })
        assertEquals(0, asked)
        YtAccount.ensureIdentity({ asked++; page("\"DATASYNC_ID\":\"998877665544332211||\"") }, now = System.currentTimeMillis() + 6 * 60_000L)
        assertEquals(1, asked)
        assertNull(YtAccount.libraryHeadersFor(url)["X-Goog-PageId"])
    }

    @Test fun signedOutNeverReadsThePage() {
        var asked = 0
        YtAccount.ensureIdentity({ asked++; page("\"DELEGATED_SESSION_ID\":\"112233445566778899\"") })
        assertEquals(0, asked)
        assertTrue(YtAccount.libraryHeadersFor(url).isEmpty())
    }

    @Test fun everyPageOfPlaylistsIsRead() {
        val first = YtWebLibraryParser.playlistsPage(fixture("web_playlists_paged.json"))
        // The grid's next page, not the filter chip's token.
        assertEquals("PL_NEXT_PAGE", first.next)
        val asked = ArrayList<String?>()
        val all = YtAccountLibrary.allPlaylists { token ->
            asked += token
            if (token == null) fixture("web_playlists_paged.json") else fixture("web_playlists_more.json")
        }
        assertEquals(listOf(null, "PL_NEXT_PAGE"), asked)
        assertEquals(5, all.size)
        assertEquals(listOf("R55 Road trip", "R55 Night drive"), all.takeLast(2).map { it.title })
        assertFalse(all.any { it.id.startsWith("RD") })
    }

    @Test fun aFailedLaterPageKeepsTheFirst() {
        val all = YtAccountLibrary.allPlaylists { token -> if (token == null) fixture("web_playlists_paged.json") else error("offline") }
        assertEquals(3, all.size)
    }
}
