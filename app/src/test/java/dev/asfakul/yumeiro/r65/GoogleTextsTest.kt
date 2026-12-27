/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r65

import androidx.test.core.app.ApplicationProvider
import dev.asfakul.yumeiro.sources.manga.MangaTlEngineKind
import dev.asfakul.yumeiro.sources.manga.MangaTlOnline
import dev.asfakul.yumeiro.sources.manga.MangaTranslate
import kotlinx.coroutines.runBlocking
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import org.json.JSONArray
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * #109 item 1: Google Translate for novels and subtitles. Many texts go in few requests (one per line), the novel
 * path follows the engine picked in the translation settings, and a reply with the wrong number of lines falls back
 * to one request per text. A local server stands in for Google.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class GoogleTextsTest {
    private val c get() = ApplicationProvider.getApplicationContext<android.content.Context>()
    private val server = MockWebServer()
    private val asked = java.util.Collections.synchronizedList(ArrayList<String>())
    /** When true the server merges two lines into one (a reply that cannot be matched up). */
    @Volatile private var mangle = false

    private fun start() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val q = request.body?.utf8().orEmpty().substringAfter("q=").let { java.net.URLDecoder.decode(it, "UTF-8") }
                asked += q
                var out = q.split('\n').joinToString("\n") { "EN[$it]" }
                if (mangle && q.contains('\n')) out = out.replaceFirst("\n", " ")
                val body = JSONArray().put(JSONArray().put(JSONArray().put(out).put(q))).put(org.json.JSONObject.NULL).put("es")
                return MockResponse.Builder().body(body.toString()).build()
            }
        }
        server.start()
        MangaTlOnline.googleBase = server.url("/translate_a/single").toString()
    }

    @After fun tearDown() { MangaTlOnline.googleBase = MangaTlOnline.GOOGLE_BASE; server.close() }

    @Test fun manyTextsGoInFewRequestsAndComeBackInOrder() = runBlocking {
        start()
        val texts = (1..120).map { "Párrafo $it con texto." }
        val out = MangaTranslate.texts(c, texts, "es", MangaTranslate.Settings(on = true, from = "es", dst = "en", wifiOnly = false, engine = MangaTlEngineKind.GOOGLE))
        assertEquals(texts.map { "EN[$it]" }, out)
        assertTrue("${asked.size} requests for 120 texts", asked.size in 1..3)
    }

    @Test fun aReplyThatDoesNotLineUpIsDoneTextByText() = runBlocking {
        start(); mangle = true
        val texts = listOf("uno", "", "dos", "tres")
        val out = MangaTlOnline.googleTexts(texts, "es", "en")
        assertEquals(listOf("EN[uno]", "", "EN[dos]", "EN[tres]"), out)
    }

    @Test fun packsStayUnderTheLimit() {
        val packs = MangaTlOnline.googlePacks(listOf("a".repeat(30), "b".repeat(30), "c".repeat(30), "d".repeat(100)), max = 64)
        assertEquals(listOf(2, 1, 1), packs.map { it.size })
        assertEquals(4, packs.sumOf { it.size })
    }
}
