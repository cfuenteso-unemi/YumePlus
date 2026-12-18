/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r55

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dev.asfakul.yumeiro.backup.Backup
import dev.asfakul.yumeiro.cloud.CloudArchive
import dev.asfakul.yumeiro.cloud.CloudNaming
import dev.asfakul.yumeiro.cloud.CloudSettings
import dev.asfakul.yumeiro.cloud.CloudTarget
import dev.asfakul.yumeiro.cloud.CloudTd
import dev.asfakul.yumeiro.cloud.CloudTd.Companion.documentContent
import dev.asfakul.yumeiro.cloud.CloudThumbs
import dev.asfakul.yumeiro.online.download.CloudSave
import dev.asfakul.yumeiro.online.download.OnlineDownloads
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

/** r55 item 27: the YTG Cloud gaps found in the r55 audit (AUDIT_H_cloud.md). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class R55CloudGapsTest {
    private val ctx get() = ApplicationProvider.getApplicationContext<Context>()

    @Test fun nonMediaFilesKeepTheirType() {
        // Before r55 every one of these was video/mp4 (and offered "Play").
        assertEquals("application/zip", CloudSave.mimeOf("zip", OnlineDownloads.Kind.LINK))
        assertEquals("application/pdf", CloudSave.mimeOf("PDF", OnlineDownloads.Kind.LINK))
        assertEquals("application/vnd.comicbook+zip", CloudSave.mimeOf("cbz", OnlineDownloads.Kind.LINK))
        assertEquals("application/epub+zip", CloudSave.mimeOf("epub", OnlineDownloads.Kind.LINK))
        assertEquals("video/mp4", CloudSave.mimeOf("mp4", OnlineDownloads.Kind.EPISODE))
        assertEquals("audio/mp4", CloudSave.mimeOf("mp4", OnlineDownloads.Kind.YT_AUDIO))
        assertEquals("video/x-matroska", CloudSave.mimeOf("mkv", OnlineDownloads.Kind.EPISODE))
        assertNull(CloudSave.mimeOf("qqq", OnlineDownloads.Kind.LINK))
    }

    @Test fun targetCarriesTheDestinationOverride() {
        val t = CloudTarget("Anime/Frieren", "Ep 1", encrypt = true, dest = CloudTarget.SAVED_DEST)
        assertEquals(t, CloudTarget.decode(t.encode()))
        // A download queued by r54 (three lines) keeps the default destination.
        assertEquals(CloudTarget.DEFAULT_DEST, CloudTarget.decode("0\nAnime\nname")!!.dest)
    }

    @Test fun customAndDateTokensAreFilled() {
        val n = CloudNaming.render("{Title} - {Custom} - {Date}.{ext}", CloudNaming.Fields("Frieren", ext = "mkv", custom = "My rip", date = LocalDate.of(2026, 12, 17)))
        assertEquals("Frieren - My rip - 2026-12-17.mkv", n)
        assertEquals("Frieren.mkv", CloudNaming.render("{Title} - {Custom}.{ext}", CloudNaming.Fields("Frieren", ext = "mkv")))
    }

    @Test fun sealedTelegramAndCloudSecretsStayOutOfTheBackupZip() {
        listOf("telegram_keys", "telegram_account", "telegram_account@p2", CloudSettings.SECRET_PREFS, CloudSettings.SECRET_PREFS + "@p3")
            .forEach { assertFalse(it, Backup.prefIncluded(it)) }
        // The settings themselves still go into a backup.
        assertTrue(Backup.prefIncluded("ytg_cloud"))
        assertTrue(Backup.prefIncluded("ytg_cloud@p2"))
    }

    @Test fun r54PassphrasesMoveOutOfTheSettingsFile() {
        ctx.getSharedPreferences("ytg_cloud", Context.MODE_PRIVATE).edit()
            .putString("pass", "sealed-a").putString("job_pass_x1", "sealed-b").putString("template", "{Title}.{ext}").commit()
        CloudSettings.init(ctx)
        val settings = ctx.getSharedPreferences("ytg_cloud", Context.MODE_PRIVATE)
        val secret = ctx.getSharedPreferences(CloudSettings.SECRET_PREFS, Context.MODE_PRIVATE)
        assertFalse(settings.contains("pass")); assertFalse(settings.contains("job_pass_x1"))
        assertEquals("sealed-a", secret.getString("pass", null))
        assertEquals("sealed-b", secret.getString("job_pass_x1", null))
        assertTrue(CloudSettings.state.value.hasPassphrase)
        assertEquals("{Title}.{ext}", CloudSettings.state.value.template)
    }

    @Test fun telegramThumbnailFitsTheSquare() {
        assertEquals(180 to 320, CloudThumbs.fit(1080, 1920))
        assertEquals(320 to 180, CloudThumbs.fit(1920, 1080))
        assertEquals(200 to 100, CloudThumbs.fit(200, 100))
    }

    @Test fun partCarriesItsPictureOnlyWhenGiven() {
        val with = buildJsonObject { documentContent("/c/p0", "name\nTDMP1 abcdef 1/1 9", CloudTd.Thumb("/t.jpg", 320, 180)) }
        val thumb = with["document"]!!.jsonObject["thumbnail"]!!.jsonObject
        assertEquals("inputThumbnail", thumb["@type"]!!.jsonPrimitive.content)
        assertEquals("/t.jpg", thumb["thumbnail"]!!.jsonObject["path"]!!.jsonPrimitive.content)
        assertEquals(180, thumb["height"]!!.jsonPrimitive.content.toInt())
        val without = buildJsonObject { documentContent("/c/p0", "name", null) }
        assertNull(without["document"]!!.jsonObject["thumbnail"])
        assertEquals("inputMessageDocument", without["@type"]!!.jsonPrimitive.content)
    }

    /** r58 live run 50094512663: TDLib 1.8.70 answered "InputFile is not specified" to the flat shape. */
    @Test fun partMatchesTdlib1870InputDocumentShape() {
        val c = buildJsonObject { documentContent("/c/p0", "cap", null) }
        val doc = c["document"]!!.jsonObject
        assertEquals("inputDocument", doc["@type"]!!.jsonPrimitive.content)
        assertEquals("inputFileLocal", doc["document"]!!.jsonObject["@type"]!!.jsonPrimitive.content)
        assertEquals("/c/p0", doc["document"]!!.jsonObject["path"]!!.jsonPrimitive.content)
        assertEquals("true", doc["disable_content_type_detection"]!!.jsonPrimitive.content)
        assertNull(c["disable_content_type_detection"])
        assertEquals("cap", c["caption"]!!.jsonObject["text"]!!.jsonPrimitive.content)
    }

    @Test fun readingArchiveNamesAndPictureTypes() {
        assertEquals("0001 - Ch. 1 Start", CloudArchive.entryName(0, "Ch. 1: Start"))
        assertEquals("0012 - a b", CloudArchive.entryName(11, "a/b"))
        assertEquals("0003", CloudArchive.entryName(2, "  "))
        val dir = kotlin.io.path.createTempDirectory().toFile()
        fun pic(vararg b: Int) = java.io.File(dir, "p" + b.size + b[0]).apply { writeBytes(ByteArray(b.size) { b[it].toByte() }) }
        assertEquals("jpg", CloudArchive.imageExt(pic(0xFF, 0xD8, 0xFF, 0xE0)))
        assertEquals("png", CloudArchive.imageExt(pic(0x89, 'P'.code, 'N'.code, 'G'.code)))
        assertEquals("webp", CloudArchive.imageExt(pic(*"RIFF\u0000\u0000\u0000\u0000WEBP".map { it.code }.toIntArray())))
        assertEquals("gif", CloudArchive.imageExt(pic(*"GIF89a".map { it.code }.toIntArray())))
    }

    @Test fun archiveWithNothingSavedIsRefused() {
        val c = ApplicationProvider.getApplicationContext<Context>()
        val out = java.io.File(c.cacheDir, "none.cbz")
        assertTrue(runCatching { CloudArchive.pack(c, CloudArchive.Title(true, "p", "u", "t"), out) }.exceptionOrNull() is CloudArchive.NothingSaved)
        assertFalse(out.exists())
    }
}
