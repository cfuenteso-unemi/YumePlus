package dev.asfakul.yumeiro

import android.app.Instrumentation
import android.content.Intent
import android.os.Build
import android.util.Log
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.cloud.CloudCrypt
import dev.asfakul.yumeiro.cloud.CloudEntry
import dev.asfakul.yumeiro.cloud.CloudIndex
import dev.asfakul.yumeiro.cloud.CloudNav
import dev.asfakul.yumeiro.cloud.CloudPart
import dev.asfakul.yumeiro.cloud.CloudPlay
import dev.asfakul.yumeiro.cloud.CloudSettings
import dev.asfakul.yumeiro.cloud.CloudSplit
import dev.asfakul.yumeiro.cloud.CloudStream
import dev.asfakul.yumeiro.cloud.CloudTarget
import dev.asfakul.yumeiro.cloud.XChaCha
import dev.asfakul.yumeiro.online.OnlineLink
import dev.asfakul.yumeiro.online.download.DownloadSettings
import dev.asfakul.yumeiro.online.download.ExternalDownloader
import dev.asfakul.yumeiro.online.download.OnlineDownloads
import dev.asfakul.yumeiro.online.download.OnlineDownloads.Status
import dev.asfakul.yumeiro.online.telegram.td.TgAccountSlots
import dev.asfakul.yumeiro.online.telegram.td.TgAccounts
import dev.asfakul.yumeiro.player.PlaybackDiagnostics
import dev.asfakul.yumeiro.player.PlaybackSession
import dev.asfakul.yumeiro.ui.components.AppMessages
import dev.asfakul.yumeiro.ui.screens.cloud.CloudActions
import dev.asfakul.yumeiro.ui.screens.downloads.CloudPick
import dev.asfakul.yumeiro.ui.screens.downloads.DownloadPrompt
import dev.asfakul.yumeiro.ui.viewmodel.MainViewModel
import kotlinx.coroutines.runBlocking
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicInteger

/**
 * r54 H (items 27 / 31 / 32): YTG Cloud on a real emulator, without a Telegram account. Everything here runs the app's
 * own code paths for real (local range server, TDENC2 decryption, ExoPlayer, WorkManager + DownloadWorker, the
 * Compose screens); only the Telegram transfer itself is left to R54CloudAccountDeviceTest.
 *
 * a) A TDENC2 file sealed in two parts (as an upload cuts it) streams through the local server byte for byte at
 *    any Range (chunk and part edges), plays in the player and seeks to 30 s. Plain two-part file where XChaCha is
 *    missing (API < 28).
 * b) A wrong passphrase says "Wrong passphrase"; a part that can't be read is NOT reported as a wrong passphrase.
 * c) "Save to this phone" respects the downloader picked in Settings (31): another app gets the link; when that app
 *    is missing, the built-in downloader saves the decrypted bytes.
 * d) Files tab: rename keeps the extension ("Ep. 2" -> "Ep. 2.mp4"), move, folder create / rename / delete, title
 *    filter; delete and copy without an account say why and keep the file.
 * e) A download queued for YTG Cloud without an account fails at once with the sign-in text (not "Network error",
 *    no retries), and retrying it doesn't download the file again.
 * f) Download popup: YTG Cloud needs an account (popup stays, Connect opens YTG Cloud settings); the external
 *    downloader takes Offline picks, Yumeiro's takes over when it can't (31).
 * g) Accounts (32): a new account slot becomes the default, a file saved with another slot says so, an unused slot
 *    goes away and the first account is the default again.
 * h) Space (31): YTG Cloud is a Space tile by default; it can be removed and added back from "Add tool".
 */
@RunWith(AndroidJUnit4::class)
class R54CloudDeviceTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val ctx = inst.targetContext.applicationContext
    private val mime = "video/mp4"
    private val pass = "r54 cloud test passphrase"
    private val dir by lazy { File(ctx.cacheDir, "r54cloud").apply { deleteRecursively(); mkdirs() } }
    private var server: MockWebServer? = null
    private var monitor: Instrumentation.ActivityMonitor? = null
    @Volatile private var captured: Intent? = null
    private val published = mutableListOf<String>()

    private fun log(s: String) = Log.i("YuCloudTest", s)

    @Before fun setUp() {
        rule.runOnUiThread { PlaybackSession.releaseNow() }
        PlaybackDiagnostics.reset("")
        CloudIndex.init(ctx)
        CloudSettings.init(ctx)
        DownloadSettings.init(ctx)
        clearIndex()
        log("setup sdk=${Build.VERSION.SDK_INT} xchacha=${XChaCha.available()} signedInHint=${TgAccounts.signedInHint(ctx)} slots=${TgAccountSlots.ids(ctx).size}")
    }

    @After fun tearDown() {
        monitor?.let { inst.removeMonitor(it) }
        rule.runOnUiThread { runCatching { ViewModelProvider(rule.activity)[MainViewModel::class.java].closeVideoPlayer() } }
        published.forEach { TgAccounts.server.unpublish(it) }
        runCatching { server?.close() }
        DownloadSettings.setDownloader(ctx, ExternalDownloader.IN_APP)
        clearIndex()
    }

    private fun clearIndex() {
        CloudIndex.data.value.entries.forEach { CloudIndex.remove(it.id) }
        CloudIndex.data.value.folders.sortedByDescending { it.length }.forEach { CloudIndex.deleteFolder(it) }
    }

    // ---- helpers ----

    private fun clip(): File = File(dir, "clip.mp4").also { f ->
        if (!f.isFile) inst.context.assets.open("r54_cloud_clip.mp4").use { i -> f.outputStream().use { i.copyTo(it) } }
    }

    private fun sha(b: ByteArray) = MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) }

    /** [plain] cut into upload parts of two chunks each, sealed (TDENC2) when [seal]; the part files in order. */
    private fun cut(plain: File, seal: Boolean): List<File> {
        val total = plain.length()
        val bytes = plain.readBytes()
        val h = CloudCrypt.newHeader()
        val s = if (seal) CloudStream.Seal(h, CloudCrypt.key(pass.toCharArray(), h), total) else null
        return CloudSplit.plan(total, 2L * CloudCrypt.CHUNK).mapIndexed { i, r ->
            val slice = File(dir, "slice$i").apply { writeBytes(bytes.copyOfRange(r.first.toInt(), r.last.toInt() + 1)) }
            if (s == null) slice else File(dir, "sealed$i").also { CloudStream.sealPart(slice, it, r.first, s) }
        }
    }

    private fun entryFor(id: String, name: String, parts: List<File>, size: Long, sealed: Boolean, folder: String = "", titleKey: String = "", account: String = "") =
        CloudEntry(
            id = id, name = name, folder = folder, chatId = 0, parts = parts.mapIndexed { i, f -> CloudPart(i + 1L, "", f.length()) },
            size = size, encrypted = sealed, mime = mime, titleKey = titleKey, account = account,
        )

    private fun publish(e: CloudEntry, parts: List<File>, p: String?): String =
        CloudPlay.publish(e, parts.map { CloudStream.Local(it, mime) }, p?.toCharArray()).also { published += it }

    private fun get(url: String, range: String?): Triple<Int, ByteArray, String?> {
        val c = URL(url).openConnection() as HttpURLConnection
        if (range != null) c.setRequestProperty("Range", range)
        c.connectTimeout = 10_000; c.readTimeout = 20_000
        return try { Triple(c.responseCode, c.inputStream.use { it.readBytes() }, c.getHeaderField("Content-Range")) } finally { c.disconnect() }
    }

    private fun waitMs(ms: Long, what: String, ok: () -> Boolean) {
        val until = System.currentTimeMillis() + ms
        while (!ok()) {
            if (System.currentTimeMillis() > until) throw AssertionError("timed out: $what")
            Thread.sleep(200)
        }
    }

    private fun waitItem(id: String, ms: Long, what: String, ok: (OnlineDownloads.Item) -> Boolean): OnlineDownloads.Item {
        var last: OnlineDownloads.Item? = null
        val until = System.currentTimeMillis() + ms
        while (true) {
            val it = OnlineDownloads.get(id)
            last = it
            if (it != null && ok(it)) return it
            if (System.currentTimeMillis() > until) throw AssertionError("timed out waiting for $what: status=${last?.status} stage=${last?.stage} error=${last?.error}")
            Thread.sleep(250)
        }
    }

    private fun message(): String? = AppMessages.current.value?.text
    private fun dismissMessage() { AppMessages.current.value?.let { AppMessages.dismiss(it.id) } }
    private fun waitMessage(ms: Long, text: String) = waitMs(ms, "message \"$text\" (now: ${message()})") { message()?.contains(text) == true }

    private fun has(tag: String) = rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty()
    private fun waitTag(tag: String, ms: Long = 20_000) = rule.waitUntil(ms) { has(tag) }
    private fun click(tag: String) { waitTag(tag); rule.onNodeWithTag(tag, true).performClick(); rule.waitForIdle() }
    private fun menu(rowTag: String, item: String) {
        click(rowTag + "_menu")
        rule.waitUntil(10_000) { rule.onAllNodesWithText(item).fetchSemanticsNodes().isNotEmpty() }
        rule.onAllNodesWithText(item)[0].performClick(); rule.waitForIdle()
    }
    private fun typeAndOk(text: String) {
        waitTag("cloud_text")
        rule.onNodeWithTag("cloud_text", true).performTextReplacement(text)
        click("cloud_confirm")
    }
    private fun entry(id: String) = CloudIndex.data.value.entries.firstOrNull { it.id == id }

    private fun captureIntents() {
        captured = null
        monitor = object : Instrumentation.ActivityMonitor() {
            override fun onStartActivity(intent: Intent): Instrumentation.ActivityResult? {
                if (intent.`package` == ctx.packageName || intent.component?.packageName == ctx.packageName) return null
                captured = intent
                return Instrumentation.ActivityResult(0, null)
            }
        }.also { inst.addMonitor(it) }
    }

    private fun openCloud() {
        FirstRun.toTabs(rule)
        rule.runOnUiThread { CloudNav.open() }
        waitTag("ytg_cloud", 30_000)
    }

    // ---- a) multi-part TDENC2 streaming, play and seek ----

    @Test fun a_sealedPartsStreamExactlyAndPlayWithSeek() {
        val plain = clip()
        val bytes = plain.readBytes()
        val total = bytes.size.toLong()
        val sealed = XChaCha.available()
        val parts = cut(plain, sealed)
        assertTrue("expected 2 parts, got ${parts.size}", parts.size == 2)
        if (sealed) assertEquals(CloudCrypt.encryptedSize(total), parts.sumOf { it.length() })
        val e = entryFor("r54-a", "R54 cloud clip.mp4", parts, total, sealed)
        val url = publish(e, parts, if (sealed) pass else null)
        log("CLOUD_A sealed=$sealed total=$total parts=${parts.map { it.length() }}")

        val full = get(url, null)
        assertEquals(200, full.first)
        assertEquals("whole file", sha(bytes), sha(full.second))
        val c = CloudCrypt.CHUNK.toLong()
        listOf(0L to 99L, c - 50 to c + 49, 2 * c - 10 to 2 * c + 10, 3 * c + 7 to 3 * c + 70_000, total - 100 to total - 1).forEach { (a, b) ->
            val r = get(url, "bytes=$a-$b")
            assertEquals("status for $a-$b", 206, r.first)
            assertEquals("Content-Range for $a-$b", "bytes $a-$b/$total", r.third)
            assertArrayEquals("bytes $a-$b", bytes.copyOfRange(a.toInt(), b.toInt() + 1), r.second)
        }
        val open = get(url, "bytes=3000000-")
        assertArrayEquals("open range", bytes.copyOfRange(3_000_000, bytes.size), open.second)
        log("CLOUD_A ranges ok")

        FirstRun.toTabs(rule)
        rule.runOnUiThread { CloudActions.play(ctx, e, url) }
        rule.waitUntil(90_000) { PlaybackDiagnostics.state.value.firstFrame || PlaybackDiagnostics.state.value.error != null }
        assertTrue("first frame: ${PlaybackDiagnostics.state.value}", PlaybackDiagnostics.state.value.firstFrame)
        var seekable = false
        inst.runOnMainSync { seekable = PlaybackSession.playerForTest?.isCurrentMediaItemSeekable == true }
        assertTrue("cloud stream is seekable", seekable)
        inst.runOnMainSync { PlaybackSession.playerForTest?.apply { seekTo(30_000); play() } }
        var pos = -1L
        waitMs(40_000, "position past 31 s after seeking to 30 s (at $pos, ${PlaybackDiagnostics.state.value})") {
            inst.runOnMainSync { pos = PlaybackSession.playerForTest?.currentPosition ?: -1L }
            pos >= 31_000
        }
        assertNull("player error", PlaybackDiagnostics.state.value.error)
        FirstRun.shot("r54_cloud_a_seek")
        log("CLOUD_A played and seeked: pos=$pos")
    }

    // ---- b) wrong passphrase vs a part that can't be read ----

    @Test fun b_wrongPassphraseIsSaidAndAReadFailureIsNot() {
        assumeTrue("XChaCha20-Poly1305 needs API 28+", XChaCha.available())
        val plain = clip()
        val parts = cut(plain, true)
        val e = entryFor("r54-b", "R54 sealed.mp4", parts, plain.length(), true)
        val wrong = runCatching { publish(e, parts, "not the passphrase") }.exceptionOrNull()
        log("CLOUD_B wrong=${wrong?.javaClass?.simpleName}")
        assertTrue("wrong passphrase gives WrongPassphrase, got $wrong", wrong is CloudPlay.WrongPassphrase)
        assertEquals("Wrong passphrase", CloudActions.failText(wrong!!))

        // The first part is cut short and the second is gone (as a part missing from Telegram / offline).
        val short = File(dir, "short0").apply { writeBytes(parts[0].readBytes().copyOf(CloudCrypt.HEADER + 100)) }
        val gone = File(dir, "gone1").apply { writeBytes(parts[1].readBytes()) }
        val srcs = listOf(CloudStream.Local(short, mime), CloudStream.Local(gone, mime))
        gone.delete()
        val fail = runCatching { CloudPlay.publish(e, srcs, pass.toCharArray()).also { published += it } }.exceptionOrNull()
        log("CLOUD_B readFailure=${fail?.javaClass?.simpleName} text=${fail?.let { CloudActions.failText(it) }}")
        assertTrue("a read failure is an IOException, got $fail", fail is IOException)
        assertFalse("a read failure must not say wrong passphrase", fail is CloudPlay.WrongPassphrase)
        assertTrue("its text says what failed", CloudActions.failText(fail!!) != "Wrong passphrase")
    }

    // ---- c) "Save to this phone" and the downloader picked in Settings (31) ----

    @Test fun c_saveToPhoneUsesThePickedDownloaderOrFallsBack() {
        val plain = clip()
        val sealed = XChaCha.available()
        val parts = cut(plain, sealed)
        val e = entryFor("r54-c", "R54 back to phone.mp4", parts, plain.length(), sealed)
        val url = publish(e, parts, if (sealed) pass else null)
        assertTrue("ADM unexpectedly installed", ExternalDownloader.installed(ctx).none { it.pkg == "com.dv.adm" })

        if (Build.VERSION.SDK_INT >= 26) {
            captureIntents()
            DownloadSettings.setDownloader(ctx, "com.dv.adm")
            val before = OnlineDownloads.items.value.size
            rule.runOnUiThread { CloudActions.download(ctx, e, url) }
            val i = captured
            log("CLOUD_C external pkg=${i?.`package`} data=${i?.dataString == url} msg=${message()}")
            assertNotNull("ADM got the link", i)
            assertEquals("com.dv.adm", i!!.`package`)
            assertEquals(url, i.dataString)
            assertEquals("nothing queued in Yumeiro", before, OnlineDownloads.items.value.size)
            inst.removeMonitor(monitor); monitor = null
        }

        // ADM picked but not installed: it says so and Yumeiro's downloader saves the (decrypted) file.
        DownloadSettings.setDownloader(ctx, "com.dv.adm")
        val messages = mutableListOf<String>()
        val watch = Thread { while (!Thread.currentThread().isInterrupted) { message()?.let { if (it !in messages) messages += it }; try { Thread.sleep(50) } catch (_: InterruptedException) { break } } }
        watch.start()
        rule.runOnUiThread { CloudActions.download(ctx, e, url) }
        Thread.sleep(500); watch.interrupt()
        log("CLOUD_C fallback messages=$messages")
        assertTrue("says ADM is missing: $messages", messages.any { it.contains("isn't installed") })
        val item = OnlineDownloads.items.value.firstOrNull { it.url == url }
        assertNotNull("queued in Yumeiro's downloader", item)
        val done = waitItem(item!!.id, 120_000, "save to phone") { it.status == Status.DONE || it.status == Status.FAILED }
        // r55: a kept download is moved to the phone's media folders (publicUri) on API 29+.
        val bytes = done.publicUri?.let { u -> ctx.contentResolver.openInputStream(android.net.Uri.parse(u))?.use { it.readBytes() } }
            ?: OnlineDownloads.fileOf(ctx, done).takeIf { it.isFile }?.readBytes() ?: ByteArray(0)
        log("CLOUD_C saved status=${done.status} size=${bytes.size} public=${done.publicUri != null} error=${done.error}")
        assertEquals(Status.DONE, done.status)
        assertEquals("saved bytes are the plain file", sha(plain.readBytes()), sha(bytes))
        OnlineDownloads.delete(ctx, done.id)
    }

    // ---- d) Files tab ----

    @Test fun d_filesTabOrganisesAndSaysWhyWithoutAnAccount() {
        val size = 1_234_567L
        val dummy = listOf(File(dir, "dummy").apply { writeBytes(ByteArray(16)) })
        CloudIndex.add(entryFor("r54-d1", "Ep. 1.mp4", dummy, size, false, titleKey = "r54show"))
        CloudIndex.add(entryFor("r54-d2", "Other clip.mkv", dummy, size, false))
        CloudIndex.createFolder("R54 Season")
        openCloud()
        click("cloud_tab_files")
        waitTag("cloud_file_r54-d1"); waitTag("cloud_file_r54-d2"); waitTag("cloud_folder_R54 Season")
        FirstRun.shot("r54_cloud_d_files")

        // Rename: the extension stays even when the new name has a dot in it.
        menu("cloud_file_r54-d1", "Rename")
        typeAndOk("Ep. 2")
        waitMs(10_000, "renamed (now ${entry("r54-d1")?.name})") { entry("r54-d1")?.name != "Ep. 1.mp4" }
        log("CLOUD_D rename -> ${entry("r54-d1")?.name}")
        assertEquals("Ep. 2.mp4", entry("r54-d1")?.name)

        // Move into the folder, see it there, then back at the root.
        menu("cloud_file_r54-d1", "Move")
        click("cloud_to_R54 Season")
        waitMs(10_000, "moved") { entry("r54-d1")?.folder == "R54 Season" }
        rule.waitUntil(10_000) { !has("cloud_file_r54-d1") }
        click("cloud_folder_R54 Season")
        waitTag("cloud_file_r54-d1")
        click("cloud_crumb_root")
        waitTag("cloud_file_r54-d2")

        // New folder, rename it (its file follows), delete it (the file moves up).
        click("cloud_new_folder")
        typeAndOk("R54 New")
        waitTag("cloud_folder_R54 New")
        menu("cloud_file_r54-d2", "Move")
        click("cloud_to_R54 New")
        waitMs(10_000, "moved to new") { entry("r54-d2")?.folder == "R54 New" }
        menu("cloud_folder_R54 New", "Rename")
        typeAndOk("R54 Renamed")
        waitMs(10_000, "folder renamed") { entry("r54-d2")?.folder == "R54 Renamed" }
        assertTrue("R54 Renamed" in CloudIndex.data.value.folders && "R54 New" !in CloudIndex.data.value.folders)
        menu("cloud_folder_R54 Renamed", "Delete")
        click("cloud_confirm")
        waitMs(10_000, "folder deleted") { "R54 Renamed" !in CloudIndex.data.value.folders }
        assertEquals("file moved up", "", entry("r54-d2")?.folder)
        log("CLOUD_D folders ok: ${CloudIndex.data.value.folders}")

        // Delete and copy without an account: a clear message, the file stays.
        dismissMessage()
        menu("cloud_file_r54-d2", "Delete")
        click("cloud_confirm")
        waitMessage(120_000, "Connect your Telegram account")
        log("CLOUD_D delete without account: ${message()}")
        assertNotNull("kept after a failed delete", entry("r54-d2"))
        dismissMessage()
        menu("cloud_file_r54-d2", "Copy")
        click("cloud_to_root")
        waitMessage(120_000, "Connect your Telegram account")
        assertEquals("no copy made", 2, CloudIndex.data.value.entries.size)
        FirstRun.shot("r54_cloud_d_no_account")
    }

    @Test fun d2_titleBadgeOpensOnlyThatTitlesFiles() {
        val dummy = listOf(File(dir, "dummy").apply { writeBytes(ByteArray(16)) })
        CloudIndex.add(entryFor("r54-t1", "Show E1.mp4", dummy, 100, false, folder = "Shows", titleKey = "r54show"))
        CloudIndex.add(entryFor("r54-t2", "Show E2.mp4", dummy, 100, false, titleKey = "r54show"))
        CloudIndex.add(entryFor("r54-t3", "Another.mp4", dummy, 100, false))
        FirstRun.toTabs(rule)
        rule.runOnUiThread { CloudNav.openTitle("r54show", "R54 Show") }
        waitTag("cloud_title_filter", 30_000)
        waitTag("cloud_file_r54-t1"); waitTag("cloud_file_r54-t2")
        assertFalse("other title hidden", has("cloud_file_r54-t3"))
        click("cloud_title_filter")
        waitTag("cloud_file_r54-t3")
        assertFalse("filter chip gone", has("cloud_title_filter"))
    }

    // ---- e) DownloadWorker without an account ----

    private val fileBytes = ByteArray(3 * 1024 * 1024) { (it % 253).toByte() }
    private val plainGets = AtomicInteger()
    private val plainFull = AtomicInteger() // GETs without a Range header: always a whole download
    private val rangeGets = AtomicInteger()

    private fun startServer() {
        server = MockWebServer().apply {
            dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    val path = request.url.encodedPath
                    val range = request.headers["Range"]
                    return when {
                        path.endsWith("/ranged.mp4") -> {
                            rangeGets.incrementAndGet()
                            val m = range?.let { Regex("bytes=(\\d+)-(\\d*)").find(it) }
                            if (m == null) MockResponse.Builder().addHeader("Content-Type", mime).addHeader("Accept-Ranges", "bytes").body(Buffer().write(fileBytes)).build()
                            else {
                                val a = m.groupValues[1].toInt()
                                val b = m.groupValues[2].ifEmpty { "${fileBytes.size - 1}" }.toInt().coerceAtMost(fileBytes.size - 1)
                                MockResponse.Builder().code(206).addHeader("Content-Type", mime).addHeader("Content-Range", "bytes $a-$b/${fileBytes.size}")
                                    .body(Buffer().write(fileBytes.copyOfRange(a, b + 1))).build()
                            }
                        }
                        path.endsWith("/plain.mp4") -> {
                            // r56: every GET counts. A host without ranges answers the bytes=0-0 check with 200 and the
                            // whole body, and the downloader keeps reading that answer as the download (ForceGrab.probe).
                            if (request.method == "GET") plainGets.incrementAndGet()
                            if (request.method == "GET" && range == null) plainFull.incrementAndGet()
                            MockResponse.Builder().addHeader("Content-Type", mime).body(Buffer().write(fileBytes)).build()
                        }
                        else -> MockResponse.Builder().code(404).build()
                    }
                }
            }
            start()
        }
    }

    private fun queueForCloud(path: String, title: String): String {
        val url = server!!.url(path).toString()
        var err: String? = "not run"
        rule.runOnUiThread {
            err = CloudTarget.during(CloudTarget("", "", false)) {
                OnlineDownloads.enqueue(ctx, title, "yu-test", "t-$title", "E1", null, emptyMap(), OnlineLink("Test", "test", url, null, 720, false, false, emptyMap()))
            }
        }
        assertNull("queued", err)
        return OnlineDownloads.items.value.first { it.title == title }.id
    }

    @Test fun e_cloudDownloadWithoutAccountStopsAtOnceAndKeepsTheFile() = runBlocking<Unit> {
        startServer()
        val signIn = "Sign in to Telegram in Settings → YTG Cloud"

        val t0 = System.currentTimeMillis()
        val ranged = queueForCloud("/ranged.mp4", "R54 cloud ranged ${System.currentTimeMillis()}")
        assertNotNull("tagged for YTG Cloud", OnlineDownloads.get(ranged)?.cloud)
        val r = waitItem(ranged, 150_000, "ranged fails") { it.status == Status.FAILED || it.status == Status.DONE }
        log("CLOUD_E ranged status=${r.status} error=${r.error} after=${System.currentTimeMillis() - t0}ms rangeGets=${rangeGets.get()}")
        assertEquals(Status.FAILED, r.status)
        assertTrue("says sign in: ${r.error}", r.error?.contains(signIn) == true)
        assertFalse("not a network error: ${r.error}", r.error?.contains("Network error") == true)
        Thread.sleep(5_000)
        assertEquals("not retried by itself", Status.FAILED, OnlineDownloads.get(ranged)?.status)

        val plain = queueForCloud("/plain.mp4", "R54 cloud plain ${System.currentTimeMillis()}")
        val p = waitItem(plain, 150_000, "plain fails") { it.status == Status.FAILED || it.status == Status.DONE }
        val gets = plainGets.get()
        log("CLOUD_E plain status=${p.status} error=${p.error} gets=$gets file=${OnlineDownloads.fileOf(ctx, p).length()}")
        assertEquals(Status.FAILED, p.status)
        assertTrue("says sign in: ${p.error}", p.error?.contains(signIn) == true)
        assertTrue("downloaded once (a range check that is closed may come first): $gets GETs", gets in 1..2)
        assertEquals("the file stays for the upload", fileBytes.size.toLong(), OnlineDownloads.fileOf(ctx, p).length())

        // Retry: the file on the phone is uploaded, not downloaded again. A size check (bytes=0-0, closed after the
        // headers) may be made; a download would rewrite the file (new modified time) or ask without a Range.
        val kept = OnlineDownloads.fileOf(ctx, p)
        val stamp = kept.lastModified()
        val full = plainFull.get()
        OnlineDownloads.start(ctx, plain)
        Thread.sleep(15_000) // the retry runs (it may fail again at once)
        val again = waitItem(plain, 150_000, "retry fails") { it.status == Status.FAILED || it.status == Status.DONE }
        log("CLOUD_E retry status=${again.status} error=${again.error} gets=${plainGets.get()} full=${plainFull.get()} same=${kept.lastModified() == stamp}")
        assertEquals(Status.FAILED, again.status)
        assertTrue(again.error?.contains(signIn) == true)
        assertEquals("no second whole GET on retry", full, plainFull.get())
        assertEquals("the kept file was not written again", stamp, kept.lastModified())
        assertEquals(fileBytes.size.toLong(), kept.length())
        OnlineDownloads.delete(ctx, ranged); OnlineDownloads.delete(ctx, plain)
    }

    // ---- f) the download popup ----

    private fun request(handOff: (() -> String?)?, onStart: () -> Unit) = DownloadPrompt.Request(
        type = DownloadPrompt.Type.LINK, title = "R54 popup", what = "this video", count = 1, folder = "R54", quality = "720p",
        defaultKeep = false, alwaysAsk = true, handOff = handOff,
    ) { onStart(); null }

    @Test fun f_popupCloudNeedsAnAccountAndTheExternalDownloaderTakesOffline() {
        FirstRun.toTabs(rule)
        var started = 0
        rule.runOnUiThread { DownloadPrompt.ask(rule.activity, request(null) { started++ }) }
        waitTag("download_confirm", 20_000)
        click("download_mode_cloud")
        waitTag("download_cloud_fields")
        waitTag("download_cloud_connect")
        FirstRun.shot("r54_cloud_f_popup")
        dismissMessage()
        click("download_confirm_start")
        waitMessage(10_000, "Connect your Telegram account")
        assertEquals("nothing started", 0, started)
        assertTrue("popup stays open", has("download_confirm"))
        assertEquals("Connect your Telegram account in Settings → YTG Cloud first.", CloudPick.problem(ctx))
        click("download_cloud_connect")
        waitTag("cloud_settings", 30_000)
        assertFalse("popup closed", has("download_confirm"))
        assertTrue("Connect button in YTG Cloud settings", has("cloud_connect"))
        rule.runOnUiThread { CloudPick.reset(ctx) }

        // 31: Offline with ADM picked but missing: says so and Yumeiro's downloader starts it.
        DownloadSettings.setDownloader(ctx, "com.dv.adm")
        var handed = 0
        val link = "https://cdn.example.org/r54/clip.mp4"
        val send = { handed++; ExternalDownloader.send(ctx, DownloadSettings.downloader.value, link, emptyMap(), "R54 clip.mp4") }
        rule.runOnUiThread { DownloadPrompt.ask(rule.activity, request(send) { started++ }) }
        waitTag("download_confirm", 20_000)
        click("download_mode_offline")
        click("download_confirm_start")
        rule.waitUntil(10_000) { started == 1 }
        assertEquals(1, handed)
        log("CLOUD_F fallback handed=$handed started=$started msg=${message()}")
        if (Build.VERSION.SDK_INT >= 26) {
            captureIntents()
            rule.runOnUiThread { DownloadPrompt.ask(rule.activity, request(send) { started++ }) }
            waitTag("download_confirm", 20_000)
            click("download_mode_offline")
            click("download_confirm_start")
            rule.waitUntil(10_000) { captured != null }
            rule.waitForIdle()
            log("CLOUD_F external pkg=${captured?.`package`} started=$started")
            assertEquals("com.dv.adm", captured?.`package`)
            assertEquals("Yumeiro's downloader not used", 1, started)
        }
    }

    // ---- g) accounts (32) ----

    @Test fun g_accountSlotsDefaultAndOtherAccountFiles() = runBlocking<Unit> {
        val first = TgAccountSlots.active(ctx)
        val firstKey = TgAccountSlots.currentKey(ctx)
        val slot = TgAccounts.addAccount(ctx)
        log("CLOUD_G added slot (len=${slot.length}) active=${TgAccountSlots.active(ctx) == slot} ids=${TgAccountSlots.ids(ctx).size}")
        assertTrue("new slot is a new id", slot.isNotEmpty() && slot != first)
        assertEquals("new slot is the default", slot, TgAccountSlots.active(ctx))
        assertTrue("its own TDLib folder", TgAccounts.databaseDir(ctx) != TgAccounts.databaseDir(ctx, firstKey))
        val acc = TgAccounts.accounts(ctx)
        assertTrue("the default is listed", acc.any { it.slot == slot && it.isDefault })

        // A file saved with the first account while the new one is the default.
        val plain = clip()
        val parts = cut(plain, false)
        val e = entryFor("r54-g", "R54 other account.mp4", parts, plain.length(), false, account = first)
        val other = runCatching { CloudPlay.streamUrl(ctx, e, null) }.exceptionOrNull()
        log("CLOUD_G other=${other?.javaClass?.simpleName}")
        assertTrue("OtherAccount, got $other", other is CloudPlay.OtherAccount)
        assertEquals("Saved with another Telegram account. Make it the default in YTG Cloud settings.", CloudActions.failText(other!!))
        val del = runCatching { CloudPlay.delete(ctx, e.also { CloudIndex.add(it) }) }.exceptionOrNull()
        assertTrue("delete refused too", del is CloudPlay.OtherAccount)
        assertNotNull(entry("r54-g"))

        // The channel picked for one account isn't used for the other.
        val s = CloudSettings.state.value.copy(destination = -100123L, destinationAccount = first)
        assertEquals(-100123L, CloudSettings.destinationFor(s, first))
        assertEquals(CloudSettings.SAVED, CloudSettings.destinationFor(s, slot))

        // Left without signing in: the empty slot goes and the first account is the default again.
        TgAccounts.dropUnusedDefault(ctx)
        log("CLOUD_G dropped active=${TgAccountSlots.active(ctx) == first} ids=${TgAccountSlots.ids(ctx).size}")
        assertEquals(first, TgAccountSlots.active(ctx))
        assertFalse(slot in TgAccountSlots.ids(ctx))
        assertEquals(firstKey, TgAccountSlots.currentKey(ctx))
    }

    // ---- h) YTG Cloud is a Space tile by default, removable and added back (31) ----

    @Test fun h_cloudIsASpaceToolThatCanGoAndComeBack() {
        rule.runOnUiThread { dev.asfakul.yumeiro.ui.space.SpacePrefs.reset(ctx) }
        dismissMessage()
        FirstRun.toTabs(rule)
        FirstRun.tapVisible(rule, FirstRun.navTag(rule, "nav_tab_yumix"))
        FirstRun.clickTag(rule, "yumix_logo")
        waitTag("space_tile_cloud", 20_000)
        rule.waitForIdle(); Thread.sleep(1_500)
        FirstRun.shot("r56_cloud_h_space")
        scrollClick("space_add_tool")
        waitTag("space_edit_sheet")
        // The edit sheet scrolls (TV: short screen); a row below the fold must be scrolled to before it is tapped.
        scrollClick("space_remove_cloud")
        waitTag("space_add_cloud")
        assertFalse("removed from Space", dev.asfakul.yumeiro.ui.space.SpacePrefs.current(ctx).any { it.id == "cloud" })
        scrollClick("space_add_cloud")
        waitTag("space_remove_cloud")
        assertTrue("back in Space", dev.asfakul.yumeiro.ui.space.SpacePrefs.current(ctx).any { it.id == "cloud" })
        scrollClick("space_remove_cloud", click = false)
        rule.waitForIdle(); Thread.sleep(1_000)
        FirstRun.shot("r56_cloud_h_space_edit")
    }

    private fun scrollClick(tag: String, click: Boolean = true) {
        waitTag(tag)
        val n = rule.onNodeWithTag(tag, true)
        runCatching { n.performScrollTo() }
        if (click) n.performClick()
        rule.waitForIdle()
    }
}
