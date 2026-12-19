/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r62

import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import dev.asfakul.yumeiro.cloud.CloudDeviceFile
import dev.asfakul.yumeiro.cloud.CloudSplit
import dev.asfakul.yumeiro.online.download.CloudSave
import dev.asfakul.yumeiro.online.download.OnlineDownloads
import dev.asfakul.yumeiro.ui.screens.cloud.CloudUploads
import dev.asfakul.yumeiro.ui.screens.sites.TelegramHomeTop
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** r62 new 11 (Upload from the device) and new 12 (Telegram Home at the top): the pure rules and the part reader. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class R62CloudUploadTest {
    private val mib = 1024L * 1024

    @Test fun premiumAccountsSendUpTo4GbPerPart() {
        assertEquals(CloudSplit.MAX_OBJECT, CloudSplit.maxObject(false))
        assertEquals(CloudSplit.MAX_OBJECT_PREMIUM, CloudSplit.maxObject(true))
        assertTrue(CloudSplit.MAX_OBJECT_PREMIUM in 3_900 * mib until 4_000 * mib)
        // A 3 GB file: two parts without Premium, one with it.
        val three = 3_000 * mib
        assertEquals(2, CloudSplit.plan(three, CloudSplit.maxObject(false)).size)
        assertEquals(1, CloudSplit.plan(three, CloudSplit.maxObject(true)).size)
        // A 9 GB file with Premium: three parts.
        assertEquals(3, CloudSplit.plan(9_000 * mib, CloudSplit.maxObject(true)).size)
    }

    @Test fun partSizeFollowsTheFreeSpace() {
        val max = CloudSplit.MAX_OBJECT
        val small = 256 * mib
        // Plenty of room: the biggest part Telegram takes.
        assertEquals(max, CloudDeviceFile.partSize(5_000 * mib, 50_000 * mib, max, small))
        // Unknown free space (negative): the biggest part too.
        assertEquals(max, CloudDeviceFile.partSize(5_000 * mib, -1, max, small))
        // A small file only needs room for itself.
        assertEquals(max, CloudDeviceFile.partSize(100 * mib, 200 * mib, max, small))
        // A full phone: small parts.
        assertEquals(small, CloudDeviceFile.partSize(5_000 * mib, 400 * mib, max, small))
        // No room even for one small part.
        assertNull(CloudDeviceFile.partSize(5_000 * mib, 100 * mib, max, small))
    }

    @Test fun deviceFilesKeepTheirOwnExtension() {
        assertEquals("mkv", CloudDeviceFile.ext("Holiday.MKV"))
        assertEquals("", CloudDeviceFile.ext("README"))
        assertEquals("", CloudDeviceFile.ext(".nomedia"))
        assertEquals("", CloudDeviceFile.ext("weird.name with space"))
        assertEquals("Holiday.mkv", CloudDeviceFile.withOwnExt("Holiday", "a.mkv"))
        assertEquals("Holiday.MKV", CloudDeviceFile.withOwnExt("Holiday.MKV", "a.mkv"))
        assertEquals("Notes", CloudDeviceFile.withOwnExt("Notes", "README"))
    }

    @Test fun aPartIsReadFromItsOffset() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val src = File(context.cacheDir, "r62_src.bin").apply { writeBytes(ByteArray(300_000) { (it % 251).toByte() }) }
        val out = File(context.cacheDir, "r62_part.bin")
        val uri = Uri.fromFile(src)
        CloudDeviceFile.slice(context, uri, 100_000L..199_999L, out)
        assertArrayEquals(src.readBytes().copyOfRange(100_000, 200_000), out.readBytes())
        // The last part may be shorter than the others.
        CloudDeviceFile.slice(context, uri, 250_000L..299_999L, out)
        assertEquals(50_000, out.length().toInt())
        assertArrayEquals(src.readBytes().copyOfRange(250_000, 300_000), out.readBytes())
        // A file that got shorter since it was picked fails instead of sending a short part.
        assertTrue(runCatching { CloudDeviceFile.slice(context, uri, 250_000L..349_999L, out) }.isFailure)
    }

    @Test fun deviceItemsAreToldApart() {
        val base = item("a", api = CloudSave.DEVICE_API, url = "content://x/1", cloud = "{}")
        assertTrue(CloudSave.deviceFile(base))
        assertFalse(CloudSave.deviceFile(base.copy(cloud = null)))
        assertFalse(CloudSave.deviceFile(base.copy(api = "gogo")))
        assertFalse(CloudSave.deviceFile(base.copy(url = "https://x/1.mp4")))
    }

    @Test fun theStripShowsOpenCloudSavesOnly() {
        val up = item("up", cloud = "{}")
        val done = item("done", cloud = "{}").copy(status = OnlineDownloads.Status.DONE)
        val local = item("local", cloud = null)
        val failed = item("failed", cloud = "{}").copy(status = OnlineDownloads.Status.FAILED)
        assertEquals(listOf("up", "failed"), CloudUploads.shown(listOf(up, done, local, failed)).map { it.id })
    }

    @Test fun telegramHomeIsPulledBackOnlyUntilTouched() {
        assertTrue(TelegramHomeTop.pullBack(touched = false, index = 3, offset = 0))
        assertTrue(TelegramHomeTop.pullBack(touched = false, index = 0, offset = 40))
        assertFalse(TelegramHomeTop.pullBack(touched = false, index = 0, offset = 0))
        assertFalse(TelegramHomeTop.pullBack(touched = true, index = 3, offset = 0))
    }

    private fun item(id: String, api: String = "gogo", url: String = "https://x/$id", cloud: String?) = OnlineDownloads.Item(
        id = id, title = id, api = api, titleUrl = "", episodeLabel = null, posterUrl = null, posterHeaders = emptyMap(),
        url = url, isHls = false, headers = emptyMap(), fileName = "", cloud = cloud,
    )
}
