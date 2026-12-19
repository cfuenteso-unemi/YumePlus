/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.online.download

import android.content.Context
import dev.asfakul.yumeiro.cloud.CloudNaming
import dev.asfakul.yumeiro.cloud.CloudSettings
import dev.asfakul.yumeiro.cloud.CloudTarget
import dev.asfakul.yumeiro.cloud.CloudUpload
import okhttp3.OkHttpClient
import java.io.File
import java.time.LocalDate

/**
 * r53 item 27 (6, 9): the download queue's side of YTG Cloud. A download that carries a [CloudTarget] is uploaded
 * when it is done (or streamed up straight from a direct link), then leaves the phone and the Downloads list; it is
 * in YTG Cloud's index from then on.
 */
internal object CloudSave {
    /** A single direct file: streamed up without saving it first. */
    fun streamable(item: OnlineDownloads.Item): Boolean =
        (item.kind == OnlineDownloads.Kind.LINK || item.kind == OnlineDownloads.Kind.EPISODE) && item.url.isNotBlank() &&
            !item.isHls && !item.isDash && item.audioUrl == null && item.moreAudio.isEmpty()

    fun total(client: OkHttpClient, item: OnlineDownloads.Item): Long? =
        dev.asfakul.yumeiro.cloud.CloudFetch.rangeTotal(client, item.url, item.headers)?.takeIf { it > 0 }

    suspend fun fromLink(context: Context, client: OkHttpClient, item: OnlineDownloads.Item, total: Long, onProgress: (Long, Long) -> Unit) {
        OnlineDownloads.resolved(item.id) { it.copy(stage = STAGE) }
        CloudUpload.uploadUrl(context, client, CloudUpload.Link(item.url, item.headers, total), meta(context, item, extOf(item.fileName.ifBlank { item.url.substringBefore('?') })), onProgress)
        OnlineDownloads.cloudDone(item.id)
    }

    suspend fun fromFile(context: Context, item: OnlineDownloads.Item, file: File, onProgress: (Long, Long) -> Unit) {
        OnlineDownloads.resolved(item.id) { it.copy(stage = STAGE) }
        CloudUpload.uploadFile(context, file, meta(context, item, file.extension), onProgress)
        OnlineDownloads.removeFiles(file)
        OnlineDownloads.cloudDone(item.id)
    }

    /** r62 new 11: a file picked on the device, uploaded from its content:// address (never copied whole). */
    fun deviceFile(item: OnlineDownloads.Item): Boolean = item.cloud != null && item.api == DEVICE_API && item.url.startsWith("content://")

    suspend fun fromUri(context: Context, item: OnlineDownloads.Item, onProgress: (Long, Long) -> Unit) {
        OnlineDownloads.resolved(item.id) { it.copy(stage = STAGE) }
        val uri = android.net.Uri.parse(item.url)
        val total = item.total.takeIf { it > 0 } ?: dev.asfakul.yumeiro.cloud.CloudDeviceFile.info(context, uri).size
        if (total <= 0) throw java.io.IOException("The file can't be read: its size is unknown")
        val name = CloudTarget.decode(item.cloud)?.name.orEmpty().ifBlank { item.title }
        CloudUpload.uploadUri(context, uri, total, meta(context, item, dev.asfakul.yumeiro.cloud.CloudDeviceFile.ext(name)), onProgress)
        dev.asfakul.yumeiro.cloud.CloudDeviceFile.release(context, uri)
        OnlineDownloads.cloudDone(item.id)
    }

    /** The source name of uploads picked on the device (also their queue lane: one at a time). */
    const val DEVICE_API = "device"

    const val STAGE = "cloud"
    private val SE = Regex("""S(\d{1,3})\s*E(\d{1,4})""", RegexOption.IGNORE_CASE)
    private val NUM = Regex("""\d+""")

    private fun extOf(name: String) = name.substringAfterLast('/').substringAfterLast('.', "").takeIf { it.length in 2..4 && it.all(Char::isLetterOrDigit) } ?: "mp4"

    internal fun meta(context: Context, item: OnlineDownloads.Item, ext: String): CloudUpload.Meta {
        CloudSettings.init(context)
        val t = CloudTarget.decode(item.cloud) ?: CloudTarget()
        val fields = CloudNaming.Fields(
            title = item.title, quality = item.quality.orEmpty(), source = item.api, ext = ext, date = LocalDate.now(), custom = CloudSettings.state.value.custom,
            season = item.episodeLabel?.let { SE.find(it)?.groupValues?.get(1)?.toIntOrNull() },
            episode = item.episodeLabel?.let { SE.find(it)?.groupValues?.get(2)?.toIntOrNull() ?: NUM.find(it)?.value?.toIntOrNull() },
        )
        val name = if (t.name.isNotBlank()) CloudNaming.sanitize(CloudNaming.withoutExt(t.name, ext), ext)
            else CloudNaming.render(CloudSettings.state.value.template, fields)
        val mime = mimeOf(ext, item.kind) ?: runCatching { android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext.lowercase()) }.getOrNull() ?: OCTET
        return CloudUpload.Meta(item.id, name, t.folder, item.api + "|" + item.titleUrl, mime, item.api, t.encrypt, savedOnly = t.dest == CloudTarget.SAVED_DEST)
    }

    private const val OCTET = "application/octet-stream"

    /**
     * r55 item 27 (9): the MIME type of a cloud file from its extension. Every file used to be video/mp4 unless it was
     * mkv/webm/m4a/mp3/ts, so a .zip, .pdf or .cbz from the browser was offered "Play". Null = ask the platform. Pure.
     */
    internal fun mimeOf(ext: String, kind: OnlineDownloads.Kind): String? = ext.lowercase().let { e ->
        if ((e == "mp4" || e == "m4v") && kind == OnlineDownloads.Kind.YT_AUDIO) "audio/mp4" else MIMES[e]
    }

    private val MIMES = mapOf(
        "mp4" to "video/mp4", "m4v" to "video/mp4", "mkv" to "video/x-matroska", "webm" to "video/webm", "ts" to "video/mp2t",
        "mov" to "video/quicktime", "avi" to "video/x-msvideo",
        "m4a" to "audio/mp4", "mp3" to "audio/mpeg", "opus" to "audio/ogg", "ogg" to "audio/ogg", "flac" to "audio/flac", "aac" to "audio/aac",
        "cbz" to "application/vnd.comicbook+zip", "cbr" to "application/vnd.comicbook-rar", "epub" to "application/epub+zip",
        "zip" to "application/zip", "pdf" to "application/pdf", "7z" to "application/x-7z-compressed", "rar" to "application/vnd.rar",
        "srt" to "application/x-subrip", "ass" to "text/x-ssa", "vtt" to "text/vtt", "txt" to "text/plain",
    )
}
