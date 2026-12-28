/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.stream.debrid

import kotlinx.coroutines.runBlocking
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Collections

/** 22-Dec item 4: each Debrid service's real API flow, on a local server speaking that service's documented JSON. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class R68DebridTest {
    private val server = MockWebServer()
    private val seen = Collections.synchronizedList(mutableListOf<String>())
    private val magnet = "magnet:?xt=urn:btih:0123456789abcdef0123456789abcdef01234567&dn=Show&so=1"

    private fun json(s: String, code: Int = 200) = MockResponse.Builder().code(code).addHeader("Content-Type", "application/json").body(s).build()

    private fun serve(f: (String, RecordedRequest) -> MockResponse) {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val p = request.url.encodedPath
                seen += "${request.method} $p ${request.body?.utf8().orEmpty()} auth=${request.headers["Authorization"].orEmpty()} q=${request.url.query.orEmpty()}"
                return f(p, request)
            }
        }
        server.start()
        Debrid.baseOverride = server.url("/").toString()
    }

    @After fun down() { Debrid.baseOverride = null; server.close() }

    private fun client(s: Debrid.Service) = Debrid.Client(s, "KEY123", OkHttpClient(), waitMs = 100, pollMs = 10)

    @Test fun realDebridAddsSelectsTheAddonsEpisodeAndUnrestricts() {
        var selected = false
        serve { p, r ->
            when (p) {
                "/torrents/addMagnet" -> json("""{"id":"T1","uri":"x"}""")
                "/torrents/info/T1" -> if (!selected) json("""{"id":"T1","status":"waiting_files_selection","files":[{"id":1,"path":"/Show/E01.mkv","bytes":100},{"id":2,"path":"/Show/E02.mkv","bytes":90},{"id":3,"path":"/Show/sample.txt","bytes":5}]}""")
                else json("""{"id":"T1","status":"downloaded","progress":100,"links":["https://real-debrid.com/d/ABC"]}""")
                "/torrents/selectFiles/T1" -> { selected = r.body?.utf8() == "files=2"; MockResponse.Builder().code(204).build() }
                "/unrestrict/link" -> json("""{"download":"https://cdn.rd/E02.mkv","filename":"E02.mkv","filesize":90}""")
                else -> json("{}", 404)
            }
        }
        val r = runBlocking { client(Debrid.Service.REAL_DEBRID).torrent(magnet, Debrid.fileIndexOf(magnet)) }
        assertEquals(Debrid.Result.Ready("https://cdn.rd/E02.mkv", "E02.mkv", 90), r)
        assertTrue("the add-on's file (so=1 → RD id 2) was selected: $seen", selected)
        assertTrue(seen.all { it.contains("auth=Bearer KEY123") })
    }

    @Test fun realDebridNotCachedSaysItIsFetching() {
        serve { p, _ ->
            when (p) {
                "/torrents/addMagnet" -> json("""{"id":"T2"}""")
                "/torrents/info/T2" -> json("""{"id":"T2","status":"downloading","progress":12}""")
                else -> json("{}", 404)
            }
        }
        assertEquals(Debrid.Result.Waiting(12), runBlocking { client(Debrid.Service.REAL_DEBRID).torrent(magnet, 1) })
    }

    @Test fun allDebridReadyMagnetGivesTheLargestVideoUnlocked() {
        serve { p, _ ->
            when (p) {
                "/v4/magnet/upload" -> json("""{"status":"success","data":{"magnets":[{"id":77,"ready":true,"hash":"h","name":"Movie"}]}}""")
                "/v4/magnet/files" -> json("""{"status":"success","data":{"magnets":[{"id":"77","files":[{"n":"Movie","e":[{"n":"Movie.2160p.mkv","s":5000,"l":"https://alldebrid.com/f/big"},{"n":"Movie.nfo","s":2,"l":"https://alldebrid.com/f/nfo"}]}]}]}}""")
                "/v4/link/unlock" -> json("""{"status":"success","data":{"link":"https://cdn.ad/Movie.mkv","filename":"Movie.2160p.mkv","filesize":5000}}""")
                else -> json("{}", 404)
            }
        }
        val r = runBlocking { client(Debrid.Service.ALL_DEBRID).torrent("magnet:?xt=urn:btih:abc", null) }
        assertEquals(Debrid.Result.Ready("https://cdn.ad/Movie.mkv", "Movie.2160p.mkv", 5000), r)
        assertTrue("agent query sent: $seen", seen.all { it.contains("agent=yumeiro") })
        assertTrue(seen.any { it.contains("/v4/link/unlock") && it.contains("alldebrid.com%2Ff%2Fbig") })
    }

    @Test fun allDebridErrorEnvelopeIsShownNotSwallowed() {
        serve { _, _ -> json("""{"status":"error","error":{"code":"AUTH_BAD_APIKEY","message":"The auth apikey is invalid"}}""") }
        val e = runCatching { runBlocking { client(Debrid.Service.ALL_DEBRID).account() } }.exceptionOrNull()
        assertTrue("$e", e is Debrid.DebridException && e.message!!.contains("The auth apikey is invalid") && e.message!!.startsWith("AllDebrid"))
    }

    @Test fun premiumizeDirectDlUsesApikeyParamAndAddonIndex() {
        serve { p, _ ->
            when (p) {
                "/transfer/directdl" -> json("""{"status":"success","content":[{"path":"S/E01.mkv","size":100,"link":"https://pm/1","stream_link":"https://pm/s1"},{"path":"S/E02.mkv","size":80,"link":"https://pm/2","stream_link":""}]}""")
                else -> json("{}", 404)
            }
        }
        val r = runBlocking { client(Debrid.Service.PREMIUMIZE).torrent(magnet, 1) }
        assertEquals(Debrid.Result.Ready("https://pm/2", "E02.mkv", 80), r)
        assertTrue("key as apikey, no Bearer: $seen", seen.all { it.contains("apikey=KEY123") && it.contains("auth= ") })
    }

    @Test fun torBoxCreatesListsAndRequestsTheFile() {
        serve { p, _ ->
            when (p) {
                "/torrents/createtorrent" -> json("""{"success":true,"error":null,"detail":"ok","data":{"torrent_id":42,"hash":"h"}}""")
                "/torrents/mylist" -> json("""{"success":true,"data":{"id":42,"download_present":true,"files":[{"id":0,"name":"S/E01.mkv","short_name":"E01.mkv","size":10},{"id":1,"name":"S/E02.mkv","short_name":"E02.mkv","size":9}]}}""")
                "/torrents/requestdl" -> json("""{"success":true,"data":"https://tb.cdn/E02.mkv"}""")
                else -> json("{}", 404)
            }
        }
        val r = runBlocking { client(Debrid.Service.TORBOX).torrent(magnet, 1) }
        assertEquals(Debrid.Result.Ready("https://tb.cdn/E02.mkv", "E02.mkv", 9), r)
        assertTrue(seen.any { it.contains("/torrents/requestdl") && it.contains("torrent_id=42") && it.contains("file_id=1") })
    }

    @Test fun badKeyIsAPlainSentence() {
        serve { _, _ -> json("""{"error":"bad_token","error_code":8}""", 401) }
        val e = runCatching { runBlocking { client(Debrid.Service.REAL_DEBRID).account() } }.exceptionOrNull()
        assertTrue("$e", e?.message.orEmpty().contains("didn't accept the API key"))
    }

    @Test fun accountsParse() {
        serve { p, _ ->
            when (p) {
                "/user" -> json("""{"username":"ana","type":"premium","expiration":"2027-01-01T00:00:00.000Z"}""")
                "/v4/user" -> json("""{"status":"success","data":{"user":{"username":"bo","isPremium":false,"premiumUntil":0}}}""")
                "/account/info" -> json("""{"status":"success","customer_id":"77","premium_until":1800000000}""")
                "/user/me" -> json("""{"success":true,"data":{"email":"c@x","plan":2,"premium_expires_at":"2027-02-01T00:00:00Z"}}""")
                else -> json("{}", 404)
            }
        }
        val rd = runBlocking { client(Debrid.Service.REAL_DEBRID).account() }
        assertTrue(rd.premium && rd.user == "ana" && rd.premiumUntil > 0)
        assertFalse(runBlocking { client(Debrid.Service.ALL_DEBRID).account() }.premium)
        assertTrue(runBlocking { client(Debrid.Service.PREMIUMIZE).account() }.premium)
        assertTrue(runBlocking { client(Debrid.Service.TORBOX).account() }.premium)
    }

    @Test fun pureHelpers() {
        assertEquals(1, Debrid.fileIndexOf(magnet))
        assertEquals(null, Debrid.fileIndexOf("magnet:?xt=urn:btih:abc"))
        val files = listOf(Debrid.DebridFile(0, "a.mkv", 10, ""), Debrid.DebridFile(1, "b.mp4", 30, ""), Debrid.DebridFile(2, "c.iso", 99, ""))
        assertEquals("b.mp4", Debrid.pick(files, null)?.name)
        assertEquals("a.mkv", Debrid.pick(files, 0)?.name)
        assertEquals("b.mp4", Debrid.pick(files, 9)?.name)
        assertTrue(DebridStreams.isHoster("https://rapidgator.net/file/abc"))
        assertTrue(DebridStreams.isHoster("https://www.1fichier.com/?x"))
        assertFalse(DebridStreams.isHoster("https://example.com/rapidgator.net"))
        assertFalse(DebridStreams.isHoster("https://notrapidgator.net/"))
    }
}
