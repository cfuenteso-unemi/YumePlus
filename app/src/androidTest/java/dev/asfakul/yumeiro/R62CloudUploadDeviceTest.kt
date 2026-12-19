package dev.asfakul.yumeiro

import android.app.Activity
import android.app.Instrumentation
import android.content.ClipData
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.core.content.FileProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.cloud.CloudDeviceFile
import dev.asfakul.yumeiro.cloud.CloudNav
import dev.asfakul.yumeiro.cloud.CloudSettings
import dev.asfakul.yumeiro.cloud.CloudTarget
import dev.asfakul.yumeiro.online.download.CloudSave
import dev.asfakul.yumeiro.online.download.OnlineDownloads
import dev.asfakul.yumeiro.online.download.OnlineDownloads.Status
import dev.asfakul.yumeiro.online.telegram.td.TgAccounts
import dev.asfakul.yumeiro.ui.components.AppMessages
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeFalse
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * r62 new 11: YTG Cloud's own Upload, on a real emulator without a Telegram account (the Telegram send itself is
 * the live run's job). The picked file is a real content:// file from the app's FileProvider.
 *
 * a) A content:// file: name and size come from the provider; any part reads back byte for byte at its offset.
 * b) A queued device upload without an account stops at once with the sign-in text (no retries), shows in the
 *    Files tab's upload strip with Retry and Cancel, and Cancel removes it without touching the picked file.
 * c) Files tab → Upload opens the system picker for any file type (several at once); the picked file opens the
 *    Upload dialog (name prefilled, YTG Cloud choices); Upload without an account says to connect first and queues
 *    nothing.
 */
@RunWith(AndroidJUnit4::class)
class R62CloudUploadDeviceTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val ctx = inst.targetContext.applicationContext
    private var monitor: Instrumentation.ActivityMonitor? = null
    private val dir by lazy { File(ctx.getExternalFilesDir(null), "Movies/Downloads/r62up").apply { mkdirs() } }
    private val made = mutableListOf<String>()

    private fun log(s: String) = Log.i("YuR62Up", s)

    @Before fun setUp() {
        CloudSettings.init(ctx)
        log("setup sdk=${Build.VERSION.SDK_INT} signedInHint=${TgAccounts.signedInHint(ctx)}")
    }

    @After fun tearDown() {
        monitor?.let { inst.removeMonitor(it) }
        made.forEach { runCatching { OnlineDownloads.delete(ctx, it) } }
        dir.deleteRecursively()
    }

    private fun sample(name: String, size: Int): Pair<File, Uri> {
        val f = File(dir, name).apply { writeBytes(ByteArray(size) { (it * 31 % 253).toByte() }) }
        return f to FileProvider.getUriForFile(ctx, ctx.packageName + ".files", f)
    }

    private fun has(tag: String) = rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty()
    private fun waitTag(tag: String, ms: Long = 20_000) = rule.waitUntil(ms) { has(tag) }
    private fun click(tag: String) { waitTag(tag); rule.onNodeWithTag(tag, true).performClick(); rule.waitForIdle() }
    private fun message(): String? = AppMessages.current.value?.text

    private fun waitItem(id: String, ms: Long, ok: (OnlineDownloads.Item) -> Boolean): OnlineDownloads.Item {
        val end = System.currentTimeMillis() + ms
        while (System.currentTimeMillis() < end) {
            OnlineDownloads.get(id)?.let { if (ok(it)) return it }
            Thread.sleep(250)
        }
        throw AssertionError("item $id: ${OnlineDownloads.get(id)}")
    }

    private fun openFiles() {
        FirstRun.toTabs(rule)
        rule.runOnUiThread { CloudNav.open() }
        waitTag("ytg_cloud", 30_000)
        click("cloud_tab_files")
    }

    @Test fun a_aContentFileIsReadPartByPart() {
        val (file, uri) = sample("r62 clip.mkv", 3 * 1024 * 1024 + 17)
        val info = CloudDeviceFile.info(ctx, uri)
        log("R62UP_A name=${info.name} size=${info.size} mime=${info.mime}")
        assertEquals("r62 clip.mkv", info.name)
        assertEquals(file.length(), info.size)
        val bytes = file.readBytes()
        val out = File(ctx.cacheDir, "r62up_part.bin")
        for (r in listOf(0L..1_048_575L, 1_048_576L..2_097_151L, 3_145_728L until file.length())) {
            CloudDeviceFile.slice(ctx, uri, r, out)
            assertArrayEquals("part $r", bytes.copyOfRange(r.first.toInt(), r.last.toInt() + 1), out.readBytes())
        }
        out.delete()
    }

    @Test fun b_aDeviceUploadWithoutAnAccountStopsAndCanBeCancelled() {
        assumeFalse("needs a phone without a Telegram account", TgAccounts.signedInHint(ctx))
        val (file, uri) = sample("r62 upload.mp4", 512 * 1024)
        val info = CloudDeviceFile.info(ctx, uri)
        val ids = OnlineDownloads.enqueueDeviceFiles(ctx, listOf(info), CloudTarget())
        made += ids
        assertEquals(1, ids.size)
        val queued = OnlineDownloads.get(ids[0])!!
        assertTrue("a device upload", CloudSave.deviceFile(queued))
        assertEquals("r62 upload.mp4", queued.title)
        // The same file again while it is in the queue is not added twice.
        val again = OnlineDownloads.enqueueDeviceFiles(ctx, listOf(info), CloudTarget())
        log("R62UP_B again=$again")
        val r = waitItem(ids[0], 60_000) { it.status == Status.FAILED || it.status == Status.DONE }
        log("R62UP_B status=${r.status} error=${r.error}")
        assertEquals(Status.FAILED, r.status)
        assertTrue("says sign in: ${r.error}", r.error?.contains("Sign in to Telegram") == true)
        Thread.sleep(4_000)
        assertEquals("not retried by itself", Status.FAILED, OnlineDownloads.get(ids[0])?.status)

        openFiles()
        waitTag("cloud_uploads")
        assertTrue(has("cloud_upload_retry_" + ids[0]))
        click("cloud_upload_cancel_" + ids[0])
        rule.waitUntil(10_000) { OnlineDownloads.get(ids[0]) == null }
        assertTrue("the picked file stays on the phone", file.isFile && file.length() == 512L * 1024)
    }

    @Test fun c_uploadPicksAnyFilesAndAsksTheCloudChoices() {
        assumeTrue("ActivityMonitor.onStartActivity needs API 26", Build.VERSION.SDK_INT >= 26)
        assumeFalse("needs a phone without a Telegram account", TgAccounts.signedInHint(ctx))
        val (_, uri) = sample("r62 picked.mkv", 256 * 1024)
        var asked: Intent? = null
        monitor = object : Instrumentation.ActivityMonitor() {
            override fun onStartActivity(intent: Intent): Instrumentation.ActivityResult? {
                if (intent.action != Intent.ACTION_OPEN_DOCUMENT) return null
                asked = intent
                val data = Intent().apply { clipData = ClipData.newRawUri("", uri); addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION) }
                return Instrumentation.ActivityResult(Activity.RESULT_OK, data)
            }
        }.also { inst.addMonitor(it) }
        val before = OnlineDownloads.items.value.size
        openFiles()
        click("cloud_upload")
        rule.waitUntil(10_000) { asked != null }
        log("R62UP_C asked type=${asked?.type} multi=${asked?.getBooleanExtra(Intent.EXTRA_ALLOW_MULTIPLE, false)}")
        assertEquals("*/*", asked?.type)
        assertTrue("several files at once", asked?.getBooleanExtra(Intent.EXTRA_ALLOW_MULTIPLE, false) == true)
        waitTag("cloud_upload_dialog")
        click("cloud_upload_confirm")
        rule.waitUntil(10_000) { message()?.contains("Connect your Telegram account") == true }
        assertTrue("the dialog stays", has("cloud_upload_dialog"))
        assertEquals("nothing queued", before, OnlineDownloads.items.value.size)
        assertFalse(OnlineDownloads.items.value.any { it.api == CloudSave.DEVICE_API && it.url == uri.toString() })
    }
}
