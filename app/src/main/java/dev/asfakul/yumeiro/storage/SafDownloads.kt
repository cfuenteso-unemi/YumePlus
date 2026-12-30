package dev.asfakul.yumeiro.storage

import android.content.Context
import android.net.Uri
import android.util.Log
import android.webkit.MimeTypeMap
import dev.asfakul.yumeiro.cloud.CloudArchive
import dev.asfakul.yumeiro.online.download.DownloadTracks
import dev.asfakul.yumeiro.online.download.OnlineDownloads
import dev.asfakul.yumeiro.sources.novel.NovelText
import java.io.File
import java.io.OutputStream
import java.security.MessageDigest
import java.util.Locale
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.CancellationException

/** Final documents are streamed to SAF. Local staging remains usable by the existing offline readers. */
internal object SafDownloads {
    // Only compare content on a name collision. Equal lengths alone cannot identify an old file.
    private fun sameContent(context: Context, uri: Uri, original: () -> java.io.InputStream): Boolean {
        return try {
            original().use { source ->
                checkNotNull(context.contentResolver.openInputStream(uri)).use { saved ->
                    val a = ByteArray(65536)
                    val b = ByteArray(a.size)
                    while (true) {
                        val n = source.read(a)
                        if (n < 0) break
                        var offset = 0
                        while (offset < n) {
                            val count = saved.read(b, offset, n - offset)
                            if (count <= 0) return false
                            offset += count
                        }
                        if (n < a.size) {
                            a.fill(0, n)
                            b.fill(0, n)
                        }
                        if (!a.contentEquals(b)) return false
                    }
                    saved.read() == -1
                }
            }
        } catch (_: Exception) { false }
    }

    private fun verifiedSize(context: Context, uri: Uri, size: Long): Boolean = runCatching {
        val resolver = context.contentResolver
        val declared = resolver.openAssetFileDescriptor(uri, "r")?.use { it.length }
        if (declared != null && declared >= 0) declared == size
        else resolver.openInputStream(uri)?.use { input ->
            val buffer = ByteArray(65536)
            var read = 0L
            while (read <= size) {
                val n = input.read(buffer)
                if (n < 0) break
                read += n
            }
            read == size
        } == true
    }.getOrDefault(false)

    fun publishVideo(context: Context, item: OnlineDownloads.Item, file: File): Uri? {
        if (item.hidden || !file.isFile || file.length() <= 0) return null
        val tree = StorageRoot.rootUri(context) ?: return null
        val media = when {
            item.kind == OnlineDownloads.Kind.YT_AUDIO -> "music"
            dev.asfakul.yumeiro.sources.SourceHub.state.value.video["aniyomi"].orEmpty()
                .any { it.name.equals(item.api, ignoreCase = true) } -> "anime"
            else -> "streaming"
        }
        val folder = folder(media, item.profile, item.api, item.title, item.titleUrl.ifBlank { item.title })
        val label = item.episodeLabel ?: file.nameWithoutExtension
        val name = "${name(label, item.id)}.${file.extension}"
        val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(file.extension.lowercase(Locale.ROOT))
            ?: "application/octet-stream"
        val video = export(context) {
            StorageRoot.writeDownloadDocument(context, tree, folder, name, mime,
                alternateName = "${name.substringBeforeLast('.')} - ${file.length()}.${file.extension}",
                reuse = { sameContent(context, it) { file.inputStream() } },
                matches = { verifiedSize(context, it, file.length()) }) { file.copyInto(it) }
        }
        if (video != null) {
            val siblings = file.parentFile?.list().orEmpty().toList()
            for ((subtitle, language) in DownloadTracks.sidecarsOf(file.name, siblings)) {
                val sidecar = File(file.parentFile, subtitle)
                val subtitleName = "${name(label, item.id)}.${name(language, subtitle)}.${sidecar.extension}"
                export(context) {
                    StorageRoot.writeDownloadDocument(context, tree, "$folder/subtitles", subtitleName, DownloadTracks.subtitleMime(subtitle),
                        reuse = { sameContent(context, it) { sidecar.inputStream() } },
                        matches = { verifiedSize(context, it, sidecar.length()) }) {
                        sidecar.copyInto(it)
                    }
                }
            }
        }
        return video
    }

    /**
     * forkbycarl SAF-FIX: a download that was copied to the phone's Movies / Music (MediaStore) before a folder was
     * chosen is moved into the chosen folder (streamed, no second local copy). Returns the new document, or null when
     * the old copy can't be read or the folder can't be written (then nothing is touched).
     */
    fun moveFromMediaStore(context: Context, item: OnlineDownloads.Item, old: Uri): Uri? {
        if (item.hidden || old.scheme != "content" || old.authority != android.provider.MediaStore.AUTHORITY) return null
        val tree = StorageRoot.rootUri(context) ?: return null
        val resolver = context.contentResolver
        val ext = item.fileName.substringAfterLast('.', "").ifBlank { "mp4" }
        val media = when {
            item.kind == OnlineDownloads.Kind.YT_AUDIO -> "music"
            dev.asfakul.yumeiro.sources.SourceHub.state.value.video["aniyomi"].orEmpty()
                .any { it.name.equals(item.api, ignoreCase = true) } -> "anime"
            else -> "streaming"
        }
        val folder = folder(media, item.profile, item.api, item.title, item.titleUrl.ifBlank { item.title })
        val label = item.episodeLabel ?: item.fileName.substringBeforeLast('.').ifBlank { item.title }
        val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext.lowercase(Locale.ROOT)) ?: "application/octet-stream"
        val size = runCatching { resolver.openAssetFileDescriptor(old, "r")?.use { it.length } }.getOrNull() ?: return null
        val moved = export(context) {
            if (size <= 0) error("No se pudo verificar el tamaño original")
            StorageRoot.writeDownloadDocument(context, tree, folder, "${name(label, item.id)}.$ext", mime,
                reuse = { sameContent(context, it) { checkNotNull(resolver.openInputStream(old)) } },
                matches = { verifiedSize(context, it, size) }) { out ->
                (resolver.openInputStream(old) ?: error("old copy unreadable")).use { it.copyTo(out, 1 shl 16) }
            }
        } ?: return null
        val written = runCatching { resolver.openAssetFileDescriptor(moved, "r")?.use { it.length } }.getOrNull()
        if (written != size) {
            AppLog.storage(context, "tamaño incorrecto", "$old → $moved esperado=$size real=$written")
            return null
        }
        // PhoneCopy retires the original only after saving the new URI.
        return moved
    }

    fun manga(context: Context, profile: String, source: String, title: String, titleUrl: String, chapter: String, chapterUrl: String, pages: List<File>, sourceName: String? = null, sourceLanguage: String? = null): Uri? {
        val provider = dev.asfakul.yumeiro.sources.SourceHub.manga(source)
        return readingDocument(context, "manga", profile, sourceName ?: provider?.name ?: source,
            sourceLanguage ?: provider?.lang, title, chapter, "cbz", "application/vnd.comicbook+zip", "$source|$titleUrl|$chapterUrl") { output, identity ->
                ZipOutputStream(output.buffered()).use { zip ->
                    zip.setLevel(java.util.zip.Deflater.NO_COMPRESSION)
                    pages.forEachIndexed { index, page ->
                        zip.putNextEntry(ZipEntry(String.format(Locale.ROOT, "%04d.%s", index + 1, CloudArchive.imageExt(page))).apply {
                            if (index == 0) extra = identity
                        })
                        page.copyInto(zip)
                        zip.closeEntry()
                    }
                }
        }
    }

    fun novel(context: Context, profile: String, source: String, title: String, titleUrl: String, chapter: String, chapterUrl: String, html: File): Uri? {
        val plugin = dev.asfakul.yumeiro.sources.novel.NovelSources.plugin(source)
        val identity = "$source|$titleUrl|$chapterUrl"
        return readingDocument(context, "novels", profile, plugin?.name ?: source, plugin?.languageCode,
            title, chapter, "epub", "application/epub+zip", identity) { output, marker ->
            writeEpub(output, "$title - $chapter", identity, html, marker)
        }
    }

    private fun readingDocument(
        context: Context, media: String, profile: String, source: String, language: String?, title: String,
        chapter: String, extension: String, mime: String, identity: String, write: (OutputStream, ByteArray) -> Unit,
    ): Uri? {
        val tree = StorageRoot.rootUri(context) ?: return null
        val lang = language?.takeIf { it.isNotBlank() }?.uppercase(Locale.ROOT) ?: "UND"
        val folder = listOfNotNull("downloads", media, profile.takeUnless { it == dev.asfakul.yumeiro.profiles.Profiles.DEFAULT },
            validFilename("$source ($lang)"), validFilename(title)).joinToString("/")
        val file = validFilename(chapter)
        val id = digest(identity)
        val marker = byteArrayOf(0x55, 0x59, 16, 0) + id.toByteArray(Charsets.US_ASCII)
        return try {
            StorageRoot.writeDownloadDocument(context, tree, folder, "$file.$extension", mime,
                alternateName = "$file - $id.$extension", matches = { uri ->
                    runCatching {
                        context.contentResolver.openInputStream(uri)?.use { input ->
                            java.util.zip.ZipInputStream(input.buffered()).use { archive ->
                                if (extension == "epub") archive.nextEntry
                                archive.nextEntry?.extra?.contentEquals(marker) == true
                            }
                        } == true
                    }.getOrDefault(false)
                }) { output -> write(output, marker) }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            AppLog.storage(context, "lectura guardada solo localmente", "$media/$title/$chapter: $error")
            throw ReadingPublicationException(error)
        }
    }

    internal class ReadingPublicationException(cause: Exception) : java.io.IOException(
        "El capítulo se guardó en el dispositivo, pero no se pudo publicar en la carpeta seleccionada. Reintenta para publicar la copia local.",
        cause,
    )

    private fun validFilename(label: String): String {
        val safe = label.map { if (it < ' ' || it in "\\/:*?\"<>|") '_' else it }.joinToString("").trim(' ', '.')
        val limit = 180
        var end = 0
        var bytes = 0
        while (end < safe.length) {
            val point = safe.codePointAt(end)
            bytes += String(Character.toChars(point)).toByteArray(Charsets.UTF_8).size
            if (bytes > limit) break
            end += Character.charCount(point)
        }
        return safe.substring(0, end).trimEnd(' ', '.').ifBlank { "_" }
    }

    private fun writeEpub(output: OutputStream, title: String, identity: String, html: File, marker: ByteArray) {
        val heading = xml(title)
        val identifier = "urn:yumeplus:${digest(identity)}"
        val modified = java.time.Instant.ofEpochMilli(html.lastModified()).toString().substringBefore('.').removeSuffix("Z") + "Z"
        ZipOutputStream(output.buffered()).use { zip ->
            val mime = "application/epub+zip".toByteArray(Charsets.US_ASCII)
            zip.putNextEntry(ZipEntry("mimetype").apply {
                method = ZipEntry.STORED
                size = mime.size.toLong()
                compressedSize = size
                crc = CRC32().apply { update(mime) }.value
            })
            zip.write(mime)
            zip.closeEntry()
            zip.text("META-INF/container.xml", """<?xml version="1.0" encoding="UTF-8"?>
                <container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
                <rootfiles><rootfile full-path="EPUB/book.opf" media-type="application/oebps-package+xml"/></rootfiles></container>""".trimIndent(), marker)
            zip.text("EPUB/book.opf", """<?xml version="1.0" encoding="UTF-8"?>
                <package xmlns="http://www.idpf.org/2007/opf" version="3.0" unique-identifier="id">
                <metadata xmlns:dc="http://purl.org/dc/elements/1.1/"><dc:identifier id="id">$identifier</dc:identifier>
                <dc:title>$heading</dc:title><dc:language>und</dc:language><meta property="dcterms:modified">$modified</meta></metadata>
                <manifest><item id="nav" href="nav.xhtml" media-type="application/xhtml+xml" properties="nav"/>
                <item id="chapter" href="chapter.xhtml" media-type="application/xhtml+xml"/></manifest>
                <spine><itemref idref="chapter"/></spine></package>""".trimIndent())
            zip.text("EPUB/nav.xhtml", """<?xml version="1.0" encoding="UTF-8"?>
                <html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops">
                <head><title>$heading</title></head><body><nav epub:type="toc"><ol><li><a href="chapter.xhtml">$heading</a></li></ol></nav></body></html>""".trimIndent())
            zip.putNextEntry(ZipEntry("EPUB/chapter.xhtml"))
            zip.write("""<?xml version="1.0" encoding="UTF-8"?>
                <html xmlns="http://www.w3.org/1999/xhtml"><head><title>$heading</title></head><body><h1>$heading</h1>""".trimIndent().toByteArray())
            for (paragraph in NovelText.paragraphs(html.readText())) {
                val tag = if (paragraph.heading) "h2" else "p"
                zip.write("<$tag>${xml(paragraph.text)}</$tag>".toByteArray())
            }
            zip.write("</body></html>".toByteArray())
            zip.closeEntry()
        }
    }

    private fun ZipOutputStream.text(path: String, content: String, marker: ByteArray? = null) {
        putNextEntry(ZipEntry(path).apply { if (marker != null) extra = marker })
        write(content.toByteArray())
        closeEntry()
    }

    private fun File.copyInto(output: OutputStream) = inputStream().use { input -> input.copyTo(output) }

    private fun folder(media: String, profile: String, source: String, title: String, url: String) =
        "downloads/$media/${name(profile, profile)}/${name(source, source)}/${name(title, url)}"

    private fun name(label: String, identity: String): String {
        val safe = label.map { if (it < ' ' || it in "\\/:*?\"<>|") ' ' else it }
            .joinToString("").trim(' ', '.').take(48).trimEnd(' ', '.').ifBlank { "Download" }
        return "$safe - ${digest(identity)}"
    }

    private fun digest(value: String): String = MessageDigest.getInstance("SHA-256")
        .digest(value.toByteArray()).take(8).joinToString("") { "%02x".format(it) }

    private fun xml(value: String): String = value.filter { it >= ' ' || it == '\n' || it == '\r' || it == '\t' }
        .replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

    private inline fun <T> export(context: Context, write: () -> T): T? = try {
        write()
    } catch (error: CancellationException) {
        throw error
    } catch (error: Exception) {
        AppLog.storage(context, "fallo de publicación", error.toString())
        Log.w("SafDownloads", "Could not publish the download in the selected folder", error)
        null
    }
}
