package dev.asfakul.yumeiro.r72

import dev.asfakul.yumeiro.online.LiveGuide
import dev.asfakul.yumeiro.sources.servers.HomeServers.Kind
import dev.asfakul.yumeiro.sources.servers.JellyfinClient
import dev.asfakul.yumeiro.sources.servers.JellyfinLayout
import dev.asfakul.yumeiro.stream.EpgGuide.Programme
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** r72 item 47: Jellyfin 12 sign-in, library / Collections / Playlists / Live TV rows and the channel guide. */
class R72JellyfinTest {
    private val auth = "MediaBrowser Client=\"Yumeiro\", Device=\"Android\", DeviceId=\"d\", Version=\"1\", Token=\"t\""

    @Test fun a_jellyfinSendsOnlyTheAuthorizationHeaderAndApiKey() {
        // Jellyfin 12 refuses any request that still carries X-Emby-Token or X-Emby-Authorization.
        val h = JellyfinClient.headers(Kind.JELLYFIN, auth, "t")
        assertEquals(listOf("Authorization" to auth), h)
        assertEquals("ApiKey", JellyfinClient.tokenParam(Kind.JELLYFIN))
    }

    @Test fun b_embyKeepsTheLegacyForms() {
        val h = JellyfinClient.headers(Kind.EMBY, auth, "t").toMap()
        assertEquals("t", h["X-Emby-Token"])
        assertEquals(auth, h["X-Emby-Authorization"])
        assertEquals("api_key", JellyfinClient.tokenParam(Kind.EMBY))
        // Before sign-in there is no token to send.
        assertFalse(JellyfinClient.headers(Kind.EMBY, auth, null).toMap().containsKey("X-Emby-Token"))
    }

    @Test fun c_videoLibrariesGetRowsInTheServerOrder() {
        // The shape of a real Jellyfin 12.4 /Users/{id}/Views answer (demo.jellyfin.org, 24 Dec 2026).
        val views = Json.parseToJsonElement(
            """{"Items":[
              {"Name":"Shows","Id":"a1","CollectionType":"tvshows","Type":"CollectionFolder"},
              {"Name":"Movies","Id":"b2","CollectionType":"movies","Type":"CollectionFolder"},
              {"Name":"Playlists","Id":"c3","CollectionType":"playlists","Type":"UserView"},
              {"Name":"Music","Id":"d4","CollectionType":"music","Type":"CollectionFolder"},
              {"Name":"Live TV","Id":"e5","CollectionType":"livetv","Type":"UserView"},
              {"Name":"Home videos","Id":"f6","CollectionType":"homevideos","Type":"CollectionFolder"},
              {"Name":"Books","Id":"g7","CollectionType":"books","Type":"CollectionFolder"}]}""",
        ).jsonObject["Items"]!!.jsonArray.map { it.jsonObject }
        val libs = JellyfinLayout.librariesFrom(views)
        assertEquals(listOf("Shows", "Movies", "Home videos"), libs.map { it.name })
        assertEquals(listOf("a1", "b2", "f6"), libs.map { it.id })
    }

    @Test fun d_homeRowsIncludeLibrariesCollectionsPlaylistsAndLiveTv() {
        val libs = listOf(JellyfinLayout.Library("a1", "Shows"), JellyfinLayout.Library("b2", "Movies"))
        val withLive = JellyfinLayout.rows(JellyfinLayout.Layout(libs, liveTv = true)).map { it.data }
        assertEquals(listOf("resume", "latest", "view:a1", "view:b2", "collections", "playlists", "livetv", "views"), withLive)
        val noLive = JellyfinLayout.rows(JellyfinLayout.Layout(libs, liveTv = false)).map { it.data }
        assertFalse("no Live TV row without channels", "livetv" in noLive)
        // A server Yumeiro has not read yet still gets the fixed rows.
        assertEquals(listOf("resume", "latest", "collections", "playlists", "views"), JellyfinLayout.rows(JellyfinLayout.Layout()).map { it.data })
    }

    @Test fun e_guideTimesAndNowNext() {
        assertEquals(1_798_092_000_000L, LiveGuide.isoTime("2026-12-24T06:00:00.0000000Z"))
        assertEquals(1_798_092_000_000L, LiveGuide.isoTime("2026-12-24T06:00:00Z"))
        assertEquals(1_798_092_000_000L, LiveGuide.isoTime("2026-12-24T12:00:00+06:00"))
        assertNull(LiveGuide.isoTime("yesterday"))
        val h = 3_600_000L
        val a = Programme(0, h, "A"); val b = Programme(h, 2 * h, "B"); val c = Programme(2 * h, 3 * h, "C")
        assertEquals(b to c, LiveGuide.nowNext(listOf(c, a, b), h + 1))
        assertEquals(null to a, LiveGuide.nowNext(listOf(b, a), -5))
        assertTrue(LiveGuide.nowNext(emptyList(), 0) == (null to null))
    }
}
