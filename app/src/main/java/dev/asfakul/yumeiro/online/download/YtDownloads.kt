/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.online.download

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import dev.asfakul.yumeiro.youtube.YouTube
import dev.asfakul.yumeiro.youtube.YouTubeStreams
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.schabi.newpipe.extractor.MediaFormat
import org.schabi.newpipe.extractor.stream.AudioTrackType
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.Stream
import org.schabi.newpipe.extractor.stream.StreamInfo
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import kotlin.coroutines.coroutineContext

/** YouTube / YouTube Music downloads: quality list, chunked fetch, muxing and saving to the phone. */
object YtDownloads {
    /** googlevideo throttles one big request; 8 MB ranges keep full speed (NewPipe does the same). */
    private const val CHUNK = 8L * 1024 * 1024
    /** G8 (R17): connection drops in a row with no bytes before a download gives up. */
    private const val MAX_DROPS = 4

    private fun containerOf(s: Stream): String? = when (s.format) {
        MediaFormat.MPEG_4, MediaFormat.M4A -> if (s.format == MediaFormat.M4A) "m4a" else "mp4"
        MediaFormat.WEBM, MediaFormat.WEBMA, MediaFormat.WEBMA_OPUS -> "webm"
        else -> null
    }

    /**
     * The stream's byte count: YouTube's `contentLength`, else r62 item 5 the `clen` the googlevideo link carries (the
     * same number, present on links whose format JSON left it out), else 0 (the list then works it out from the bitrate).
     */
    private fun sizeOf(s: Stream): Long = runCatching { s.itagItem?.contentLength ?: -1L }.getOrDefault(-1L).takeIf { it > 0 }
        ?: clenOf(runCatching { s.content }.getOrNull())

    /** r62 item 5: the `clen=` (content length) query value of a googlevideo link, 0 when absent. Pure. */
    internal fun clenOf(url: String?): Long = url.orEmpty().substringAfter('?', "").split('&')
        .firstOrNull { it.startsWith("clen=") }?.removePrefix("clen=")?.toLongOrNull()?.takeIf { it > 0 } ?: 0

    /**
     * r44 N7: bits per second. NewPipe's averageBitrate is in kbps (160 for itag 251) and its DASH bitrate in bps, so the
     * old mix read 160 kbps as 160 bps ("1 kbps" in the popup) and ranked audio by mixed units.
     */
    internal fun audioBps(averageKbps: Int, bps: Int): Int = if (averageKbps > 0) averageKbps * 1000 else bps.coerceAtLeast(0)

    /**
     * r62 audit: the stream a queued itag means. YouTube lists one itag several times: per audio language (itag 140 for
     * the original and for each dub) and per delivery (progressive and OTF DASH). The first match could be a dub or a
     * DASH manifest URL that the ranged fetch can't read; now the progressive original-language one is taken first,
     * like the list the popup was built from ([options]). Pure.
     */
    internal fun <T> byItag(streams: List<T>, itag: Int, itagOf: (T) -> Int, progressive: (T) -> Boolean, original: (T) -> Boolean): T? =
        streams.filter { itagOf(it) == itag }.sortedWith(compareByDescending<T> { progressive(it) }.thenByDescending { original(it) }).firstOrNull()

    private fun isOriginal(a: org.schabi.newpipe.extractor.stream.AudioStream): Boolean =
        runCatching { a.audioTrackType }.getOrNull().let { it == null || it == AudioTrackType.ORIGINAL }

    /** r44 N7: the stream's codec, or the one its format implies (M4A = AAC, WebM Opus = Opus) when YouTube sent none. */
    internal fun audioCodecOf(codec: String?, format: org.schabi.newpipe.extractor.MediaFormat?): String =
        codec?.takeIf { it.isNotBlank() } ?: when (format) {
            org.schabi.newpipe.extractor.MediaFormat.M4A -> "mp4a"
            org.schabi.newpipe.extractor.MediaFormat.WEBMA_OPUS, org.schabi.newpipe.extractor.MediaFormat.OPUS -> "opus"
            else -> ""
        }

    fun options(info: StreamInfo): List<YtDownloadOptions.Choice> {
        val videos = (info.videoOnlyStreams + info.videoStreams).filter { it.isUrl && it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP }.mapNotNull { v ->
            val c = containerOf(v) ?: return@mapNotNull null
            YtDownloadOptions.Video(v.itag, v.height, v.fps, c, v.codec.orEmpty(), sizeOf(v), v.isVideoOnly(),
                runCatching { v.bitrate.takeIf { it > 0 } ?: v.itagItem?.bitrate ?: 0 }.getOrDefault(0).coerceAtLeast(0))
        }
        val audios = info.audioStreams.filter { it.isUrl && it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP }.mapNotNull { a ->
            val c = containerOf(a) ?: return@mapNotNull null
            val original = isOriginal(a)
            YtDownloadOptions.Audio(a.itag, audioBps(a.averageBitrate, a.bitrate), c, audioCodecOf(a.codec, a.format), sizeOf(a), original,
                runCatching { a.itagItem?.sampleRate ?: 0 }.getOrDefault(0).coerceAtLeast(0))
        }
        return YtDownloadOptions.build(videos, audios, Build.VERSION.SDK_INT, dev.asfakul.yumeiro.youtube.YtPrefs.downloadPref(), info.duration.coerceAtLeast(0))
    }

    suspend fun optionsFor(context: Context, id: String): Pair<StreamInfo, List<YtDownloadOptions.Choice>> = withContext(Dispatchers.IO) {
        // r44 N7 (owner: "the codec setting has no effect"): the prefs were read only once Settings → YouTube or a
        // YouTube video had been opened; a download straight from a list used Auto. Load them first.
        dev.asfakul.yumeiro.youtube.YtPrefs.init(context)
        val info = YouTube.info(context, id)
        info to options(info)
    }

    /** Runs a YouTube download into [out] (video + audio joined when needed). */
    internal suspend fun download(context: Context, client: OkHttpClient, item: OnlineDownloads.Item, out: File, progress: (Long, Long) -> Unit): Long {
        val id = item.ytId ?: throw IOException("Missing video id")
        // Links expire after a few hours: always extract fresh ones.
        val info = YouTube.info(context, id, force = true)
        val streams = (info.videoOnlyStreams + info.videoStreams).filter { it.isUrl }
        val video = if (item.videoItag > 0) byItag(streams, item.videoItag, { it.itag }, { it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP }, { true }) ?: throw IOException("This quality is no longer offered — pick another") else null
        // OL-12: playlist batches pick the best audio now, so long queues never hold a stale format.
        val audioItag = if (item.audioItag == YtDownloadOptions.AUTO_AUDIO)
            YtDownloadOptions.bestAudio(options(info), dev.asfakul.yumeiro.youtube.YtPrefs.downloadPref().audioFormat)?.audioItag ?: throw IOException("No audio offered for this song")
        else item.audioItag
        val audio = if (audioItag > 0) byItag(info.audioStreams.filter { it.isUrl }, audioItag, { it.itag }, { it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP }, ::isOriginal) ?: throw IOException("This audio quality is no longer offered — pick another") else null
        val parts = listOfNotNull(video, audio)
        if (parts.isEmpty()) throw IOException("Nothing to download")
        val sizes = parts.map { sizeOf(it) }
        val total = if (sizes.all { it > 0 }) sizes.sum() else -1L
        val dir = out.parentFile!!
        if (parts.size == 1) {
            return fetch(client, parts[0].content, YouTubeStreams.headersFor(parts[0].content), out, sizes[0]) { progress(it, total) }
        }
        val vFile = File(dir, out.name + ".v"); val aFile = File(dir, out.name + ".a")
        val vBytes = fetch(client, video!!.content, YouTubeStreams.headersFor(video.content), vFile, sizes[0]) { progress(it, total) }
        fetch(client, audio!!.content, YouTubeStreams.headersFor(audio.content), aFile, sizes[1]) { progress(vBytes + it, total) }
        MediaMux.merge(vFile, aFile, out, webm = item.container == "webm")
        vFile.delete(); aFile.delete()
        return out.length()
    }

    /** Range-chunked, resumable fetch of [url] into [file]. */
    internal suspend fun fetch(client: OkHttpClient, url: String, headers: Map<String, String>, file: File, knownLength: Long, progress: (Long) -> Unit): Long {
        var have = if (file.exists()) file.length() else 0L
        var total = knownLength
        if (total > 0 && have > total) throw IOException("Partial file exceeds expected size")
        if (total > 0 && have == total) return have
        var drops = 0
        FileOutputStream(file, true).use { fos ->
            val buf = ByteArray(64 * 1024)
            while (total <= 0 || have < total) {
                coroutineContext.ensureActive()
                val end = have + CHUNK - 1
                val b = Request.Builder().url(url).header("Range", "bytes=$have-$end")
                headers.forEach { (k, v) -> runCatching { b.header(k, v) } }
                var got = 0L
                try {
                    client.newCall(b.build()).execute().use { r ->
                        if (r.code == 416 && RangeResume.decide(have, 416, r.header("Content-Range"), total) == RangeResume.Action.COMPLETE) return have
                        if (!r.isSuccessful) throw HttpStatus(r.code)
                        val range = r.header("Content-Range")
                        val last = if (r.code == 206) RangeResume.endOfRange(range, have, total, r.body.contentLength())
                            ?.takeIf { it <= end } ?: throw IOException("Invalid YouTube range") else null
                        if (last != null) total = range!!.substringAfter('/').trim().toLong()
                        if (r.code == 200) {
                            val length = r.body.contentLength()
                            if (total > 0 && length >= 0 && length != total) throw IOException("Changed video size")
                            if (have > 0) { fos.channel.truncate(0); have = 0 }
                            if (length >= 0) total = length
                        }
                        r.body.byteStream().use { input ->
                            while (true) {
                                coroutineContext.ensureActive()
                                val n = input.read(buf); if (n < 0) break
                                if (last != null && n > last + 1 - have) throw IOException("Range overflow")
                                fos.write(buf, 0, n); have += n; got += n
                                progress(have)
                            }
                        }
                        if (last != null && have != last + 1) throw IOException("Incomplete YouTube range")
                        if (r.code == 200 && total <= 0) total = have
                    }
                    drops = 0
                } catch (e: HttpStatus) { throw e } catch (e: IOException) {
                    // G8 (R17): a dropped connection used to fail the whole download (the worker then
                    // waited for its backoff). The bytes stay; ask again from [have]. Only drops that
                    // bring nothing count towards the limit, like a download manager.
                    if (got > 0) drops = 0 else if (++drops >= MAX_DROPS) throw e
                    kotlinx.coroutines.delay(if (got > 0) 200L else 800L * drops)
                    continue
                }
                if (got == 0L) break
            }
        }
        if (total > 0 && have != total) throw IOException("Unexpected file size")
        return have
    }

    fun mimeOf(container: String, audioOnly: Boolean) = when {
        audioOnly && container == "m4a" -> "audio/mp4"
        audioOnly -> "audio/webm"
        container == "webm" -> "video/webm"
        else -> "video/mp4"
    }

    /** Copies a finished file into the phone's Music/Yumeiro or Movies/Yumeiro (Android 10+, no permission). */
    /**
     * "Save YouTube and link downloads to phone" (`yt_to_phone`): a finished YouTube download is copied to the
     * phone's Movies/Yumeiro or Music/Yumeiro and the app copy deleted. Off: the file stays in the app.
     * Returns the public Uri when published. Moved out of DownloadWorker unchanged (G9 effect test).
     */
    internal fun afterDownload(context: Context, item: OnlineDownloads.Item, out: File): Uri? {
        if (isPlayLink(item)) return afterLinkDownload(context, item, out)
        if (item.kind != OnlineDownloads.Kind.YT_VIDEO && item.kind != OnlineDownloads.Kind.YT_AUDIO) return null
        val audio = item.kind == OnlineDownloads.Kind.YT_AUDIO
        // r37 item 18: playlist songs always land in the phone's Music too (device music library).
        if (!DownloadSettings.saveYouTubeToPhone.value && !(audio && item.toMusic && !item.hidden)) return null
        val name = out.name.substringBeforeLast('-') + "." + out.extension
        return placeOnPhone(context, item, out, name, mimeOf(item.container ?: out.extension, audio), audio)?.also { uri ->
            // The phone's copy is the one that plays; drop the app copy so space isn't used twice.
            OnlineDownloads.resolved(item.id) { it.copy(publicUri = uri.toString()) }
            out.delete()
        }
    }

    /** BUG-7 7b: a link the user pasted (Live → Play link) or a website video saved from the player. */
    fun isPlayLink(item: OnlineDownloads.Item) = item.kind == OnlineDownloads.Kind.LINK && item.api == "Network"

    fun linkMime(ext: String) = when (ext.lowercase()) {
        "ts" -> "video/mp2t"
        "mkv" -> "video/x-matroska"
        "webm" -> "video/webm"
        "mov" -> "video/quicktime"
        "avi" -> "video/x-msvideo"
        else -> "video/mp4"
    }

    /**
     * BUG-7 7b (owner): Play link downloads stayed in the app's private folder, so the gallery never
     * saw them. With "Save downloads to phone" on (the YouTube switch, now for links too) the file is
     * copied to Movies/Yumeiro. The app copy is deleted only after the copy is complete, and the item
     * becomes Permanent so the auto-delete never removes a file the user now sees in the gallery.
     */
    private fun afterLinkDownload(context: Context, item: OnlineDownloads.Item, out: File): Uri? {
        if (!DownloadSettings.saveYouTubeToPhone.value) return null
        val name = out.name.substringBeforeLast('-') + "." + out.extension
        return placeOnPhone(context, item, out, name, linkMime(out.extension), false)?.also { uri ->
            OnlineDownloads.resolved(item.id) { it.copy(publicUri = uri.toString(), keep = true) }
            out.delete()
        }
    }

    /**
     * forkbycarl SAF-FIRST: YouTube and link downloads always went to Movies/Yumeiro, even with a custom folder chosen.
     * With a selected folder they are published there (downloads/streaming or downloads/music); only without one
     * do they use the phone's Movies / Music.
     */
    private fun placeOnPhone(context: Context, item: OnlineDownloads.Item, out: File, name: String, mime: String, music: Boolean): Uri? {
        if (dev.asfakul.yumeiro.storage.StorageRoot.rootUri(context) != null) {
            return dev.asfakul.yumeiro.storage.SafDownloads.publishVideo(context, item, out)
        }
        return publish(context, out, name, mime, music = music, profile = item.profile)
    }

    /** B19: another profile's phone copies go to their own folder (`Movies/Yumeiro/<profile name>`), not mixed with the main profile's. */
    internal fun profileFolder(context: Context, profile: String): String {
        if (profile == dev.asfakul.yumeiro.profiles.Profiles.DEFAULT) return ""
        val name = dev.asfakul.yumeiro.profiles.Profiles.find(context, profile)?.name.orEmpty()
        val clean = DownloadNaming.clean(name.ifBlank { "Profile $profile" }, 40).ifBlank { "Profile $profile" }
        return "/$clean"
    }

    fun publish(context: Context, file: File, displayName: String, mime: String, music: Boolean, profile: String = dev.asfakul.yumeiro.profiles.Profiles.DEFAULT, subFolder: String = ""): Uri? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        val resolver = context.contentResolver
        val collection = if (music) MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        else MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
            put(MediaStore.MediaColumns.MIME_TYPE, mime)
            put(MediaStore.MediaColumns.RELATIVE_PATH, (if (music) "Music" else "Movies") + "/Yumeiro" + profileFolder(context, profile) + subFolder)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = resolver.insert(collection, values) ?: return null
        return try {
            resolver.openOutputStream(uri)?.use { os -> file.inputStream().use { it.copyTo(os, 256 * 1024) } } ?: throw IOException("No output stream")
            if (resolver.openAssetFileDescriptor(uri, "r")?.use { it.length } != file.length())
                throw IOException("Incomplete MediaStore copy")
            if (resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null) != 1)
                throw IOException("Failed to publish MediaStore copy")
            uri
        } catch (t: Throwable) {
            runCatching { resolver.delete(uri, null, null) }
            null
        }
    }
}
