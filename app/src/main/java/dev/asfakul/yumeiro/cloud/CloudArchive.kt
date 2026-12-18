package dev.asfakul.yumeiro.cloud

import android.content.Context
import dev.asfakul.yumeiro.sources.manga.MangaOffline
import dev.asfakul.yumeiro.sources.novel.NovelOffline
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.time.LocalDate
import java.util.Locale
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * r55 item 27 (GAP-1): saved manga and novels go to YTG Cloud as one archive per title, a `.cbz` (manga pages,
 * one folder per chapter) or a `.zip` (one HTML file per novel chapter). The archive is packed in the cache
 * (manga pages are already compressed: stored with level 0) and deleted after the upload; the saved chapters
 * stay on the phone. These uploads are not in the download queue: a failed one removes what reached Telegram
 * and the button can be pressed again.
 */
object CloudArchive {
    /** What to pack: a manga ([manga] = true, [source] = provider id) or a novel ([source] = plugin id). */
    data class Title(val manga: Boolean, val source: String, val url: String, val title: String)

    class NothingSaved : java.io.IOException("No saved chapters")

    /** Packs [t] and uploads it; [passphrase] for an "ask every time" encrypted upload. */
    suspend fun upload(context: Context, t: Title, passphrase: String?, onProgress: (Long, Long) -> Unit): CloudEntry {
        val app = context.applicationContext
        CloudSettings.init(app); CloudIndex.init(app)
        val s = CloudSettings.state.value
        val encrypt = XChaCha.available() && ((s.encrypt == CloudSettings.Encrypt.STANDARD && s.hasPassphrase) || (s.encrypt == CloudSettings.Encrypt.ASK && passphrase != null))
        val ext = if (t.manga) "cbz" else "zip"
        val id = "rd_" + hash(t.source + "|" + t.url) + "_" + System.currentTimeMillis()
        val file = withContext(Dispatchers.IO) { pack(app, t, File(app.cacheDir, "$id.$ext")) }
        try {
            if (encrypt && s.encrypt == CloudSettings.Encrypt.ASK) CloudJobs.putPassphrase(id, passphrase.orEmpty())
            val name = CloudNaming.render(s.template, CloudNaming.Fields(title = t.title.ifBlank { t.url }, source = t.source, ext = ext, date = LocalDate.now(), custom = s.custom))
            val folder = s.folder.takeIf { it in CloudIndex.data.value.folders }.orEmpty()
            val meta = CloudUpload.Meta(id, name, folder, t.source + "|" + t.url, if (t.manga) "application/vnd.comicbook+zip" else "application/zip", t.source, encrypt)
            val sent = runCatching { CloudUpload.uploadFile(app, file, meta, onProgress) }
            if (sent.isFailure) runCatching { CloudUpload.discard(app, id) }
            return sent.getOrThrow()
        } finally { file.delete() }
    }

    internal fun pack(context: Context, t: Title, out: File): File {
        val entries = if (t.manga) mangaEntries(context, t) else novelEntries(context, t)
        if (entries.isEmpty()) throw NothingSaved()
        ZipOutputStream(FileOutputStream(out).buffered()).use { zip ->
            zip.setLevel(if (t.manga) Deflater.NO_COMPRESSION else Deflater.DEFAULT_COMPRESSION)
            entries.forEach { (path, f) -> zip.putNextEntry(ZipEntry(path)); f.inputStream().use { it.copyTo(zip) }; zip.closeEntry() }
        }
        return out
    }

    private fun mangaEntries(context: Context, t: Title): List<Pair<String, File>> =
        MangaOffline.list(context).filter { it.providerId == t.source && it.mangaUrl == t.url }
            .sortedWith(compareBy({ if (it.number < 0) Float.MAX_VALUE else it.number }, { it.savedAt }))
            .flatMapIndexed { i, ch ->
                val dir = entryName(i, ch.chapterName)
                MangaOffline.pageFiles(context, ch.providerId, ch.chapterUrl).mapIndexed { p, f -> "$dir/" + String.format(Locale.ROOT, "%04d.%s", p + 1, imageExt(f)) to f }
            }

    private fun novelEntries(context: Context, t: Title): List<Pair<String, File>> {
        val book = NovelOffline.books(context).firstOrNull { it.pluginId == t.source && it.path == t.url } ?: return emptyList()
        return book.chapters.filter { it.path in book.saved }.mapIndexedNotNull { i, ch ->
            NovelOffline.savedFile(context, t.source, t.url, ch.path)?.let { entryName(i, ch.name) + ".html" to it }
        }
    }

    /** "0001 - Chapter name", safe in every unzip tool. */
    internal fun entryName(i: Int, name: String): String =
        String.format(Locale.ROOT, "%04d", i + 1) + name.replace(ILLEGAL, " ").replace(SPACES, " ").trim().take(80).let { if (it.isEmpty()) "" else " - $it" }

    private val ILLEGAL = Regex("""[\\/:*?"<>|\p{Cntrl}]""")
    private val SPACES = Regex("""\s+""")

    /** The picture type from its first bytes (pages are saved as `.img`). */
    internal fun imageExt(f: File): String {
        val b = ByteArray(12)
        val n = runCatching { f.inputStream().use { it.read(b) } }.getOrDefault(0)
        return when {
            n >= 3 && b[0] == 0xFF.toByte() && b[1] == 0xD8.toByte() -> "jpg"
            n >= 4 && b[0] == 0x89.toByte() && b[1] == 'P'.code.toByte() -> "png"
            n >= 12 && String(b, 0, 4, Charsets.US_ASCII) == "RIFF" && String(b, 8, 4, Charsets.US_ASCII) == "WEBP" -> "webp"
            n >= 3 && String(b, 0, 3, Charsets.US_ASCII) == "GIF" -> "gif"
            else -> "jpg"
        }
    }

    private fun hash(s: String) = MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).take(8).joinToString("") { "%02x".format(it) }
}
