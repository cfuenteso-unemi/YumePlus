/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.youtube

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dev.asfakul.yumeiro.youtube.music.YmItem
import dev.asfakul.yumeiro.youtube.music.YmParser
import dev.asfakul.yumeiro.youtube.music.YmShelf
import dev.asfakul.yumeiro.youtube.music.YtMusicApi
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
 * r54 item 19: the signed-in account's library, on recorded answer shapes (real structure, public content, tokens
 * replaced by placeholders): youtube.com liked videos (lockupViewModel rows, continuationItemViewModel next page), its
 * playlists, YouTube Music's Library page, and the account headers those requests need in every account mode.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class GroupR54YtAccountLibraryTest {
    private val ctx: Context = ApplicationProvider.getApplicationContext()
    private fun fixture(name: String) = requireNotNull(javaClass.classLoader?.getResource("ytlib/$name")).readText()

    @After fun tearDown() { YtAccount.signOut(ctx) }

    @Test fun likedVideosFirstPage() {
        val page = YtWebLibraryParser.videos(fixture("web_liked.json"))
        assertEquals(listOf("fOT0BUpITw8", "NFvDHYMzj9U", "8c7KOGxeY3w", "jWdxXdp8sZI"), page.items.map { it.id })
        assertTrue(page.items.all { it.title.isNotBlank() && it.channel.isNotBlank() && it.durationSec > 0 && it.thumbnail != null })
        assertEquals("Peso Pluma", page.items.first().channel)
        assertEquals(235L, page.items.first().durationSec) // 3:55
        assertTrue(page.items.first().channelUrl!!.startsWith("https://www.youtube.com/"))
        assertEquals("LL_NEXT_PAGE", page.next)
        assertFalse(page.refused)
    }

    @Test fun likedVideosNextPageEndsTheList() {
        val page = YtWebLibraryParser.videos(fixture("web_liked_more.json"))
        assertEquals(3, page.items.size)
        assertNull(page.next)
    }

    @Test fun signedOutLikedIsRefusedNotEmpty() {
        val page = YtWebLibraryParser.videos(fixture("web_liked_signed_out.json"))
        assertTrue(page.items.isEmpty())
        assertTrue(page.refused)
        assertTrue(YtWebLibraryParser.videos("not json").items.isEmpty())
    }

    @Test fun accountPlaylistsSkipStationsAndKeepTheirSize() {
        val lists = YtWebLibraryParser.playlists(fixture("web_playlists.json"))
        assertEquals(3, lists.size)
        assertEquals("Top 100 Songs United States", lists.first().title)
        assertEquals("100 videos", lists.first().count)
        assertTrue(lists.all { it.thumbnail?.startsWith("https://") == true })
        assertTrue(lists.none { it.id.startsWith("RD") })
    }

    @Test fun likedVideosIsAlwaysFirst() {
        val mine = YtAccountPlaylist("PLmine", "Road trip")
        assertEquals(listOf(YtAccountLibrary.LIKED, "PLmine"), YtAccountLibrary.withLiked(listOf(mine)).map { it.id })
        val listed = YtAccountPlaylist(YtAccountLibrary.LIKED, "Liked videos", count = "12 videos")
        assertEquals(listOf(listed, mine), YtAccountLibrary.withLiked(listOf(mine, listed)))
    }

    @Test fun signedOutLibraryIsTheSignInWall() {
        val page = YmParser.parse(fixture("ym_library_signed_out.json"))
        assertTrue(page.signInWall)
        assertTrue(page.shelves.isEmpty())
        assertTrue(YtMusicApi.libraryPage(null, page).signInWall)
    }

    @Test fun musicLibraryPageShowsLikedSongsThenPlaylists() {
        val liked = YmParser.parse(fixture("ym_liked_music.json"))
        val lists = YmParser.parse(fixture("ym_library.json"))
        val more = YmParser.parse(fixture("ym_library_more.json")).shelves
        val page = YtMusicApi.libraryPage(liked, lists, more)
        assertEquals(listOf("Liked songs", "Playlists"), page.shelves.map { it.title })
        assertEquals(YmShelf.Style.LIST, page.shelves[0].style)
        assertEquals("VLLM", page.shelves[0].more?.browseId)
        assertEquals(6, page.shelves[0].items.size)
        assertEquals(6, page.shelves[1].items.filterIsInstance<YmItem.Collection>().size) // 4 + 2 from the next grid page
        assertFalse(page.signInWall)
    }

    @Test fun libraryRequestsCarryTheAccountInEveryMode() {
        assertTrue(YtAccount.libraryHeadersFor("https://music.youtube.com/youtubei/v1/browse").isEmpty())
        assertTrue(YtAccount.save(ctx, "SAPISID=fakeSapisid; SID=fakeSid"))
        YtAccount.setMode(ctx, YtAccount.Mode.WHEN_BLOCKED)
        val h = YtAccount.libraryHeadersFor("https://music.youtube.com/youtubei/v1/browse", nowSec = 1_700_000_000)
        assertTrue(h["Cookie"].orEmpty().contains("SAPISID=fakeSapisid"))
        assertTrue(h["Authorization"].orEmpty().startsWith("SAPISIDHASH 1700000000_"))
        assertEquals("https://music.youtube.com", h["X-Origin"])
        // The rest of the app stays anonymous in this mode.
        assertTrue(YtAccount.headersFor("https://music.youtube.com/youtubei/v1/browse").isEmpty())
    }

    @Test fun onlyTheAccountsOwnPagesUseTheAccount() {
        assertTrue(YtAccount.save(ctx, "SAPISID=fakeSapisid; SID=fakeSid"))
        assertTrue(YtMusicApi.usesAccount(YtMusicApi.LIBRARY))
        assertTrue(YtMusicApi.usesAccount(YtMusicApi.LIKED_MUSIC))
        assertFalse(YtMusicApi.usesAccount("FEmusic_home"))
        YtMusicApi.rememberAccountPage(YmParser.parse(fixture("ym_library.json")))
        assertTrue(YtMusicApi.usesAccount("VLRDCLAK5uy_lSeZWjHbMAVEQnRkHF1YYeCuOGbdMrBgY")) // a playlist from the library
        YtAccount.signOut(ctx)
        assertFalse(YtMusicApi.usesAccount(YtMusicApi.LIBRARY))
        assertTrue(YtAccountLibrary.playlists.value.isEmpty())
    }
}
