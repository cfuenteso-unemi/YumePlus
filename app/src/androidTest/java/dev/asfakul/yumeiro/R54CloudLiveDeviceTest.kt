/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.util.Log
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.cloud.CloudEntry
import dev.asfakul.yumeiro.cloud.CloudIndex
import dev.asfakul.yumeiro.cloud.CloudJobs
import dev.asfakul.yumeiro.cloud.CloudNav
import dev.asfakul.yumeiro.cloud.CloudPlay
import dev.asfakul.yumeiro.cloud.CloudSettings
import dev.asfakul.yumeiro.cloud.CloudTarget
import dev.asfakul.yumeiro.cloud.CloudTd
import dev.asfakul.yumeiro.cloud.CloudUpload
import dev.asfakul.yumeiro.cloud.XChaCha
import dev.asfakul.yumeiro.network.NetworkClient
import dev.asfakul.yumeiro.online.OnlineLink
import dev.asfakul.yumeiro.online.download.OnlineDownloads
import dev.asfakul.yumeiro.online.telegram.td.TgAccounts
import dev.asfakul.yumeiro.online.telegram.td.TgAuthState
import dev.asfakul.yumeiro.player.PlaybackDiagnostics
import dev.asfakul.yumeiro.player.PlaybackSession
import dev.asfakul.yumeiro.ui.components.AppMessages
import dev.asfakul.yumeiro.ui.viewmodel.MainViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okio.Buffer
import org.junit.After
import org.junit.AfterClass
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.FixMethodOrder
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.Collections

/**
 * r54 H (root, 17 Dec): the real YTG Cloud end to end with the real test account (TG_TEST_PHONE, production DC) in
 * ONE instrumentation run on one emulator: sign in (the code is relayed during the run), then every account step,
 * then log out so the session ends on Telegram's side. Nothing is kept (no session export).
 *
 * a) sign in;  b) a download saved to YTG Cloud through the download queue (link streamed up in 1 MiB parts);
 * c) an encrypted save (file downloaded, then sealed and uploaded);  d) the Files tab lists both, plays the
 * multi-part file from Telegram with a seek, the sealed one decrypts and a wrong passphrase is said;
 * e) rename (name with a dot) reaches the Telegram captions, copy and delete remove the parts from Telegram;
 * f) an upload interrupted after two parts goes on from the third (and leaves no extra message, r56);
 * g) r56: the list wiped as after a reinstall comes back from Telegram ("Find my files in Telegram");
 * z) the test clips are deleted, log out.
 */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class R54CloudLiveDeviceTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val ctx = inst.targetContext.applicationContext
    private val mime = "video/mp4"
    private var server: MockWebServer? = null
    private val ranges = Collections.synchronizedList(mutableListOf<Long>())
    @Volatile private var fullGets = 0

    companion object {
        const val TAG = "YuCloudLive"
        @Volatile var signedIn = false
        val made: MutableSet<String> = Collections.synchronizedSet(mutableSetOf())
        @Volatile var chat = 0L
        const val PASS = "r54 live passphrase"

        /** Whatever happened, the test clips go and the session ends on Telegram's side. */
        @AfterClass @JvmStatic fun endSession() = runBlocking {
            val ctx = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext
            runCatching { withTimeout(180_000) { cleanUp(ctx) } }.onFailure { Log.i(TAG, "CLEANUP failed: ${it.javaClass.simpleName}") }
            val out = runCatching { withTimeout(180_000) { TgSessionKit.logOut(ctx) } }.getOrDefault(false)
            Log.i(TAG, "END logged out=$out")
            signedIn = false
        }

        /** Deletes every index entry and any message in the chat carrying one of this run's TDMP1 set ids. */
        suspend fun cleanUp(ctx: android.content.Context) {
            if (TgAccounts.session(ctx)?.state?.value != TgAuthState.Ready) return
            CloudIndex.init(ctx)
            CloudIndex.data.value.entries.forEach { e -> made += e.setId; runCatching { CloudPlay.delete(ctx, e) } }
            if (chat == 0L) return
            val client = CloudPlay.client(ctx)
            val h = client.call("getChatHistory") { put("chat_id", chat); put("from_message_id", 0); put("offset", 0); put("limit", 100); put("only_local", false) }
            val ids = (h["messages"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }.filter { m ->
                val cap = ((m["content"] as? JsonObject)?.get("caption") as? JsonObject)?.get("text")?.jsonPrimitive?.content.orEmpty()
                made.any { it.isNotBlank() && cap.contains("TDMP1 $it ") }
            }.mapNotNull { it["id"]?.jsonPrimitive?.longOrNull }
            CloudTd(client).delete(chat, ids)
            Log.i(TAG, "CLEANUP deleted ${ids.size} leftover messages")
        }
    }

    private fun log(s: String) = Log.i(TAG, s)

    @Before fun setUp() {
        rule.runOnUiThread { PlaybackSession.releaseNow() }
        PlaybackDiagnostics.reset("")
        CloudIndex.init(ctx); CloudSettings.init(ctx)
        CloudUpload.streamPart = 1L * 1024 * 1024
    }

    @After fun tearDown() {
        rule.runOnUiThread { runCatching { ViewModelProvider(rule.activity)[MainViewModel::class.java].closeVideoPlayer() } }
        runCatching { server?.close() }
        CloudUpload.streamPart = CloudUpload.STREAM_PART
    }

    // ---- helpers ----

    private val clip: ByteArray by lazy { inst.context.assets.open("r54_cloud_clip.mp4").use { it.readBytes() } }
    private fun sha(b: ByteArray) = MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) }

    private fun startServer() {
        ranges.clear(); fullGets = 0
        server = MockWebServer().apply {
            dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    val path = request.url.encodedPath
                    val m = request.headers["Range"]?.let { Regex("bytes=(\\d+)-(\\d*)").find(it) }
                    if (path.endsWith("/plain.mp4") || m == null) {
                        if (request.method == "GET") fullGets++
                        return MockResponse.Builder().addHeader("Content-Type", mime).body(Buffer().write(clip)).build()
                    }
                    val a = m.groupValues[1].toInt()
                    val b = m.groupValues[2].ifEmpty { "${clip.size - 1}" }.toInt().coerceAtMost(clip.size - 1)
                    if (b > a) ranges += a.toLong()
                    return MockResponse.Builder().code(206).addHeader("Content-Type", mime).addHeader("Content-Range", "bytes $a-$b/${clip.size}")
                        .body(Buffer().write(clip.copyOfRange(a, b + 1))).build()
                }
            }
            start()
        }
    }

    private fun queue(path: String, name: String, encrypt: Boolean): String {
        val url = server!!.url(path).toString()
        val title = "$name ${System.currentTimeMillis()}"
        var err: String? = "not run"
        rule.runOnUiThread {
            err = CloudTarget.during(CloudTarget("", name, encrypt)) {
                OnlineDownloads.enqueue(ctx, title, "yu-test", "t-$title", null, null, emptyMap(), OnlineLink("Test", "test", url, null, 720, false, false, emptyMap()))
            }
        }
        assertNull("queued", err)
        return OnlineDownloads.items.value.first { it.title == title }.id
    }

    /** Waits for queue item [id] to land in YTG Cloud (it leaves the queue, an index entry with its id appears). */
    private fun awaitSaved(id: String, ms: Long): CloudEntry {
        val until = System.currentTimeMillis() + ms
        var last = 0L
        while (true) {
            CloudIndex.data.value.entries.firstOrNull { it.id == id }?.let { e -> made += e.setId; return e }
            val it = OnlineDownloads.get(id)
            if (it?.status == OnlineDownloads.Status.FAILED) throw AssertionError("save failed: ${it.error}")
            val now = System.currentTimeMillis()
            if (now - last > 10_000) { last = now; log("waiting for $id: status=${it?.status} stage=${it?.stage} bytes=${it?.bytes}/${it?.total}") }
            if (now > until) throw AssertionError("timed out: status=${it?.status} stage=${it?.stage} error=${it?.error}")
            Thread.sleep(500)
        }
    }

    private fun entry(id: String) = CloudIndex.data.value.entries.firstOrNull { it.id == id }
    private fun has(tag: String) = rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty()
    private fun waitTag(tag: String, ms: Long = 30_000) = rule.waitUntil(ms) { has(tag) }
    private fun click(tag: String) { waitTag(tag); rule.onNodeWithTag(tag, true).performClick(); rule.waitForIdle() }
    private fun menu(rowTag: String, item: String) {
        click(rowTag + "_menu")
        rule.waitUntil(10_000) { rule.onAllNodesWithText(item).fetchSemanticsNodes().isNotEmpty() }
        rule.onAllNodesWithText(item)[0].performClick(); rule.waitForIdle()
    }
    private fun waitMs(ms: Long, what: String, ok: () -> Boolean) {
        val until = System.currentTimeMillis() + ms
        while (!ok()) { if (System.currentTimeMillis() > until) throw AssertionError("timed out: $what"); Thread.sleep(300) }
    }
    private fun message() = AppMessages.current.value?.text

    private fun openFiles() {
        FirstRun.toTabs(rule)
        rule.runOnUiThread { CloudNav.open() }
        waitTag("ytg_cloud"); click("cloud_tab_files")
    }

    private fun get(url: String): ByteArray = (URL(url).openConnection() as HttpURLConnection).run {
        connectTimeout = 15_000; readTimeout = 120_000
        try { inputStream.use { it.readBytes() } } finally { disconnect() }
    }

    private suspend fun caption(e: CloudEntry, i: Int): String? = runCatching {
        val m = CloudPlay.client(ctx).call("getMessage") { put("chat_id", e.chatId); put("message_id", e.parts[i].messageId) }
        ((m["content"] as? JsonObject)?.get("caption") as? JsonObject)?.get("text")?.jsonPrimitive?.content
    }.getOrNull()

    private fun need() = assumeTrue("not signed in (a_signIn failed)", signedIn)

    private fun playAndSeek(what: String) {
        rule.waitUntil(150_000) { PlaybackDiagnostics.state.value.firstFrame || PlaybackDiagnostics.state.value.error != null }
        assertTrue("$what first frame: ${PlaybackDiagnostics.state.value}", PlaybackDiagnostics.state.value.firstFrame)
        inst.runOnMainSync { PlaybackSession.playerForTest?.apply { seekTo(30_000); play() } }
        var pos = -1L
        waitMs(90_000, "$what past 31 s after the seek (at $pos, ${PlaybackDiagnostics.state.value})") {
            inst.runOnMainSync { pos = PlaybackSession.playerForTest?.currentPosition ?: -1L }
            pos >= 31_000
        }
        assertNull("$what player error", PlaybackDiagnostics.state.value.error)
        log("LIVE $what played, seeked to 30 s, now at $pos")
        rule.runOnUiThread { ViewModelProvider(rule.activity)[MainViewModel::class.java].closeVideoPlayer() }
    }

    // ---- steps ----

    @Test fun a_signIn() = runBlocking<Unit> {
        signedIn = TgSessionKit.signIn(ctx)
        assertTrue("signed in", signedIn)
        chat = CloudTd(CloudPlay.client(ctx)).savedMessages()
        log("LIVE signed in, Saved Messages found=${chat != 0L}")
        CloudIndex.data.value.entries.forEach { CloudIndex.remove(it.id) }
    }

    @Test fun b_downloadSavedToCloudInParts() {
        need()
        startServer()
        val id = queue("/ranged.mp4", "R54 live clip.mp4", false)
        val e = awaitSaved(id, 600_000)
        log("LIVE b saved: parts=${e.parts.size} size=${e.size} fullGets=$fullGets name=${e.name}")
        assertEquals("R54 live clip.mp4", e.name)
        assertEquals(clip.size.toLong(), e.size)
        assertEquals("1 MiB parts", (clip.size + (1 shl 20) - 1) / (1 shl 20), e.parts.size)
        assertEquals("streamed, never fetched whole", 0, fullGets)
        assertTrue("every part is a message", e.parts.all { it.messageId != 0L })
        assertEquals(chat, e.chatId)
        // r55 item 27 (8, 14): the facts read from part 1 and the hash for duplicates, on the real account too.
        log("LIVE b facts: duration=${e.durationSec} ${e.width}x${e.height} mime=${e.mime} sha=${e.sha256.take(8)}")
        assertEquals("SHA-256 made on the way up", sha(clip), e.sha256)
        assertEquals("video/mp4", e.mime)
    }

    @Test fun c_encryptedSave() {
        need()
        assumeTrue("XChaCha20-Poly1305 needs API 28+", XChaCha.available())
        CloudSettings.setEncrypt(CloudSettings.Encrypt.STANDARD)
        assertTrue("passphrase kept", CloudSettings.rememberPassphrase(PASS))
        startServer()
        val id = queue("/plain.mp4", "R54 live sealed.mp4", true)
        val e = awaitSaved(id, 600_000)
        log("LIVE c saved: parts=${e.parts.size} encrypted=${e.encrypted} partBytes=${e.parts.sumOf { it.size }}")
        assertTrue(e.encrypted)
        assertEquals(dev.asfakul.yumeiro.cloud.CloudCrypt.encryptedSize(clip.size.toLong()), e.parts.sumOf { it.size })
    }

    @Test fun d_filesTabStreamsFromTelegram() = runBlocking<Unit> {
        need()
        val plain = CloudIndex.data.value.entries.firstOrNull { !it.encrypted }
        assertNotNull("plain file saved in b", plain)
        openFiles()
        waitTag("cloud_file_" + plain!!.id)
        CloudIndex.data.value.entries.forEach { waitTag("cloud_file_" + it.id) }
        FirstRun.shot("r54_live_files")

        // The whole file, joined from its parts in Telegram, is byte for byte the clip.
        val url = CloudPlay.streamUrl(ctx, plain, null, window = 0L)
        assertEquals("multi-part stream", sha(clip), sha(get(url)))
        TgAccounts.server.unpublish(url)

        click("cloud_file_" + plain.id) // plays
        playAndSeek("plain")

        val sealed = CloudIndex.data.value.entries.firstOrNull { it.encrypted } ?: return@runBlocking
        val wrong = runCatching { CloudPlay.streamUrl(ctx, sealed, "not the passphrase".toCharArray(), window = 0L) }.exceptionOrNull()
        log("LIVE d wrong passphrase -> ${wrong?.javaClass?.simpleName}")
        assertTrue("wrong passphrase said, got $wrong", wrong is CloudPlay.WrongPassphrase)
        val sUrl = CloudPlay.streamUrl(ctx, sealed, null, window = 0L)
        assertEquals("sealed file decrypts to the clip", sha(clip), sha(get(sUrl)))
        TgAccounts.server.unpublish(sUrl)
        PlaybackDiagnostics.reset("")
        click("cloud_file_" + sealed.id)
        playAndSeek("sealed")
    }

    @Test fun e_renameCopyDeleteInTelegram() = runBlocking<Unit> {
        need()
        val e = CloudIndex.data.value.entries.first { !it.encrypted }
        openFiles()
        menu("cloud_file_" + e.id, "Rename")
        waitTag("cloud_text")
        rule.onNodeWithTag("cloud_text", true).performTextReplacement("Ep. 2")
        click("cloud_confirm")
        waitMs(10_000, "renamed") { entry(e.id)?.name == "Ep. 2.mp4" }
        var cap: String? = null
        waitMs(120_000, "caption follows (now $cap)") { cap = runBlocking { caption(e, 0) }; cap?.lines()?.firstOrNull()?.startsWith("Ep. 2.mp4") == true }
        log("LIVE e rename caption ok: ${cap?.lines()?.firstOrNull()}")
        assertTrue("TDMP1 tag kept", cap!!.lines().any { it.startsWith("TDMP1 ") })

        // Copy (new messages), then delete the copy: its parts leave Telegram.
        val before = CloudIndex.data.value.entries.map { it.id }.toSet()
        menu("cloud_file_" + e.id, "Copy")
        click("cloud_to_root")
        waitMs(300_000, "copied (${message()})") { CloudIndex.data.value.entries.any { it.id !in before } }
        val copy = CloudIndex.data.value.entries.first { it.id !in before }
        made += copy.setId
        assertEquals(e.parts.size, copy.parts.size)
        assertTrue("copy has its own messages", copy.parts.none { p -> e.parts.any { it.messageId == p.messageId } })
        waitTag("cloud_file_" + copy.id)
        menu("cloud_file_" + copy.id, "Delete")
        click("cloud_confirm")
        waitMs(120_000, "deleted (${message()})") { entry(copy.id) == null }
        val gone = copy.parts.map { p -> CloudTd(CloudPlay.client(ctx)).fileOf(copy.chatId, p.messageId) }
        log("LIVE e copy deleted, parts left in Telegram=${gone.count { it != null }}")
        assertTrue("copy's parts gone from Telegram", gone.all { it == null })
        assertNotNull("original kept", entry(e.id))
    }

    @Test fun f_interruptedUploadGoesOnFromTheNextPart() = runBlocking<Unit> {
        need()
        startServer()
        val id = "r54live-resume-" + System.currentTimeMillis().toString(36)
        val meta = CloudUpload.Meta(id, "R54 resume.mp4", "", "", mime, "test", false)
        val link = CloudUpload.Link(server!!.url("/ranged.mp4").toString(), emptyMap(), clip.size.toLong())
        val http = NetworkClient.get(ctx)
        val job = launch(Dispatchers.IO) { CloudUpload.uploadUrl(ctx, http, link, meta) { _, _ -> } }
        waitMs(300_000, "two parts sent") { (CloudJobs.load(ctx, id)?.parts?.size ?: 0) >= 2 }
        job.cancelAndJoin()
        val half = CloudJobs.load(ctx, id)
        assertNotNull("upload record kept", half)
        made += half!!.setId
        val sent = half.parts.size
        log("LIVE f interrupted after $sent parts")
        ranges.clear()
        val e = CloudUpload.uploadUrl(ctx, http, link, meta) { _, _ -> }
        made += e.setId
        val first = ranges.minOrNull()
        log("LIVE f resumed: parts=${e.parts.size} firstRange=$first expected=${sent * (1L shl 20)}")
        assertEquals("same upload set", half.setId, e.setId)
        assertEquals("kept the parts already sent", half.parts, e.parts.take(sent))
        assertEquals("went on from the next part", sent * (1L shl 20), first)
        val url = CloudPlay.streamUrl(ctx, e, null, window = 0L)
        assertArrayEquals("resumed file is the clip", clip, get(url))
        TgAccounts.server.unpublish(url)
        // r56 GAP-B: the part that was being sent when the upload stopped left no second message behind.
        val tagged = CloudTd(CloudPlay.client(ctx)).recent(e.chatId).count { m ->
            ((m["content"] as? JsonObject)?.get("caption") as? JsonObject)?.get("text")?.jsonPrimitive?.content.orEmpty().contains("TDMP1 ${e.setId} ")
        }
        log("LIVE f messages with the set tag=$tagged parts=${e.parts.size}")
        assertEquals("one message per part, no leftovers", e.parts.size, tagged)
    }

    /**
     * r56 GAP-A: the list is wiped (as after a reinstall); "Find my files in Telegram" on the empty Files tab puts the
     * files back from their captions: same messages, names, sizes, sealed flag, and the sealed one still decrypts.
     */
    @Test fun g_listComesBackFromTelegram() = runBlocking<Unit> {
        need()
        val before = CloudIndex.data.value.entries
        assertTrue("files saved by b..f", before.isNotEmpty())
        before.forEach { CloudIndex.remove(it.id) }
        openFiles()
        click("cloud_restore")
        fun back() = before.all { b -> CloudIndex.data.value.entries.any { it.parts.map { p -> p.messageId } == b.parts.map { p -> p.messageId } } }
        // Telegram's search can lag a few seconds behind a fresh upload: ask again a few times.
        var tries = 0
        waitMs(180_000, "restored ${CloudIndex.data.value.entries.size}/${before.size} (${message()})") {
            if (!back() && ++tries % 50 == 0) runBlocking { runCatching { dev.asfakul.yumeiro.cloud.CloudRestore.run(ctx) } }
            back()
        }
        FirstRun.shot("r56_live_restored")
        before.forEach { b ->
            val r = CloudIndex.data.value.entries.first { it.parts.map { p -> p.messageId } == b.parts.map { p -> p.messageId } }
            made += r.setId
            log("LIVE g restored ${r.name} parts=${r.parts.size} enc=${r.encrypted}")
            assertEquals("name", b.name, r.name); assertEquals("size", b.size, r.size); assertEquals("sealed", b.encrypted, r.encrypted)
        }
        CloudIndex.data.value.entries.firstOrNull { it.encrypted }?.let { sealed ->
            val u = CloudPlay.streamUrl(ctx, sealed, null, window = 0L)
            assertEquals("restored sealed file decrypts", sha(clip), sha(get(u)))
            TgAccounts.server.unpublish(u)
        }
    }

    /**
     * r54 (root + media_designer, 17 Dec): the YTG Cloud marketing shots in Tsuki Night, taken from this signed-in
     * run after real uploads land (Anime/Solo Leveling x3, one sealed; Anime/Demon Slayer x1). The phone number is
     * never on these screens (the account rows show the name and "Signed in"). Each shot is best effort: a miss is
     * logged as R54M_SHOT ... missing and never fails the account steps; z deletes the uploads afterwards.
     */
    @Test fun y_marketingShots() {
        need()
        startServer()
        CloudSettings.setEncrypt(CloudSettings.Encrypt.STANDARD)
        CloudSettings.rememberPassphrase(PASS)
        val ups = listOf(
            Triple("Anime/Solo Leveling", "Solo Leveling - S01E01 - 1080p - HiAnime.mkv", false),
            Triple("Anime/Solo Leveling", "Solo Leveling - S01E02 - 1080p - HiAnime.mkv", XChaCha.available()),
            Triple("Anime/Solo Leveling", "Solo Leveling - S01E03 - 1080p - HiAnime.mkv", false),
            Triple("Anime/Demon Slayer", "Demon Slayer - S01E01 - 1080p - HiAnime.mkv", false),
        )
        ups.forEach { (folder, name, enc) ->
            val id = queueTo(folder, name, enc)
            runCatching { awaitSaved(id, 600_000) }.onFailure { log("R54M upload $name failed: ${it.message?.take(160)}") }
        }
        R54CloudShots(rule, ctx, ::log).all()
    }

    private fun queueTo(folder: String, name: String, encrypt: Boolean): String {
        val url = server!!.url("/plain.mp4").toString()
        val title = "$name ${System.currentTimeMillis()}"
        var err: String? = "not run"
        rule.runOnUiThread {
            err = CloudTarget.during(CloudTarget(folder, name, encrypt)) {
                OnlineDownloads.enqueue(ctx, title, "yu-test", "t-$title", null, null, emptyMap(), OnlineLink("Test", "test", url, null, 1080, false, false, emptyMap()))
            }
        }
        assertNull("queued", err)
        return OnlineDownloads.items.value.first { it.title == title }.id
    }

    @Test fun z_deleteTheClipsAndLogOut() = runBlocking<Unit> {
        need()
        openFiles()
        val e = CloudIndex.data.value.entries.first()
        menu("cloud_file_" + e.id, "Delete")
        click("cloud_confirm")
        waitMs(120_000, "deleted via the Files tab (${message()})") { entry(e.id) == null }
        assertTrue("its parts left Telegram", e.parts.all { p -> CloudTd(CloudPlay.client(ctx)).fileOf(e.chatId, p.messageId) == null })
        cleanUp(ctx)
        assertTrue("index empty", CloudIndex.data.value.entries.isEmpty())
        assertTrue("logged out", TgSessionKit.logOut(ctx))
        signedIn = false
    }
}
