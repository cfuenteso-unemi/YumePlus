/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.sources.local

import android.content.Context
import android.net.Uri
import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserException
import java.io.IOException
import dev.asfakul.yumeiro.sources.manga.MangaChapter
import dev.asfakul.yumeiro.sources.manga.MangaDetails
import dev.asfakul.yumeiro.sources.manga.MangaImage
import dev.asfakul.yumeiro.sources.manga.MangaItem
import dev.asfakul.yumeiro.sources.manga.MangaListPage
import dev.asfakul.yumeiro.sources.manga.MangaPageRef
import dev.asfakul.yumeiro.sources.manga.MangaProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.zip.ZipInputStream

internal class LocalMangaProvider(
    private val context: Context,
    private val tree: Uri,
    private val sourceRoot: Uri = tree,
) : MangaProvider {
    override val id = ID
    override val name = "Local"
    override val lang = "other"
    override val ecosystem = "Local"
    override val nsfw = false
    override val supportsLatest = true
    override val baseUrl: String? = null

    override suspend fun popular(page: Int): MangaListPage = list(page, latest = false)
    override suspend fun latest(page: Int): MangaListPage = list(page, latest = true)

    override suspend fun search(query: String, page: Int): MangaListPage = withContext(Dispatchers.IO) {
        val titles = titleDirectories()
            .filter { it.name.contains(query.trim(), ignoreCase = true) }
            .sortedWith { a, b -> LocalTree.compareNames(a.name, b.name) }
        titles.page(page)
    }

    override suspend fun details(url: String): MangaDetails = withContext(Dispatchers.IO) {
        val title = LocalTree.find(context, tree, Uri.parse(url))
        val metadata = seriesComicInfo(title.uri)
        MangaDetails(
            providerId = id,
            url = url,
            title = metadata["Series"] ?: title.name,
            cover = cover(title.uri),
            author = listOfNotNull(metadata["Writer"], metadata["Penciller"]).distinct()
                .joinToString(", ").ifEmpty { null },
            description = metadata["Summary"],
            genres = metadata["Genre"].orEmpty().split(',').map(String::trim).filter(String::isNotEmpty),
            status = metadata["PublishingStatusTachiyomi"],
        )
    }

    override suspend fun chapters(url: String): List<MangaChapter> = withContext(Dispatchers.IO) {
        val titleUri = Uri.parse(url)
        val entries = LocalTree.children(context, tree, titleUri)
            .filter { !it.name.startsWith('.') }
        val chapterEntries = entries.filter { it.directory || LocalMediaRules.isArchive(it.name) }
        val directImages = chapterEntries.isEmpty() && entries.any { !it.directory && LocalMediaRules.isImage(it.name, it.mime) }
        val chapters = buildList {
            if (directImages) add(MangaChapter(url, "Chapter 1", 1f))
            chapterEntries.forEachIndexed { index, entry ->
                val name = LocalMediaRules.withoutExtension(entry.name).ifBlank { "Chapter ${index + 1}" }
                val metadata = comicInfo(entry)
                add(MangaChapter(
                    entry.uri.toString(),
                    metadata["Title"] ?: name,
                    metadata["Number"]?.toFloatOrNull()?.takeIf { it.isFinite() }
                        ?: dev.asfakul.yumeiro.sources.manga.MangaChapterOrder.number(name),
                    scanlator = metadata["Translator"],
                ))
            }
        }
        dev.asfakul.yumeiro.sources.manga.MangaChapterOrder.newestFirst(chapters)
    }

    override suspend fun pages(chapterUrl: String): List<MangaPageRef> = withContext(Dispatchers.IO) {
        val chapter = Uri.parse(chapterUrl)
        val name = runCatching { LocalTree.find(context, tree, chapter).name }.getOrDefault("")
        if (LocalMediaRules.isArchive(name)) {
            archiveImages(chapter).mapIndexed { index, entry ->
                MangaPageRef(index, chapterUrl, "zip:$entry")
            }
        } else {
            LocalTree.images(context, tree, chapter).mapIndexed { index, entry ->
                MangaPageRef(index, chapterUrl, entry.uri.toString())
            }
        }
    }

    override suspend fun image(page: MangaPageRef): MangaImage = withContext(Dispatchers.IO) {
        val imageUrl = page.imageUrl ?: error("No se encontró la imagen de esta página.")
        if (imageUrl.startsWith("zip:")) {
            val wanted = imageUrl.removePrefix("zip:")
            val stream = context.contentResolver.openInputStream(Uri.parse(page.url))
                ?: error("No se pudo abrir el archivo local.")
            ZipInputStream(stream).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    if (!entry.isDirectory && entry.name == wanted) {
                        return@withContext MangaImage(zip.readLimited(), mimeFor(entry.name))
                    }
                    zip.closeEntry()
                }
            }
            error("La imagen ya no está en el archivo local.")
        }
        val input = context.contentResolver.openInputStream(Uri.parse(imageUrl))
            ?: error("No se pudo abrir la imagen local.")
        MangaImage(input.use { it.readLimited() }, mimeFor(imageUrl))
    }

    private suspend fun list(page: Int, latest: Boolean): MangaListPage = withContext(Dispatchers.IO) {
        val titles = titleDirectories().let { entries ->
            if (latest) entries.sortedByDescending { it.modified }
            else entries.sortedWith { a, b -> LocalTree.compareNames(a.name, b.name) }
        }
        titles.page(page)
    }

    private fun titleDirectories(): List<LocalTree.Entry> =
        LocalTree.children(context, tree, sourceRoot)
            .filter { it.directory && !it.name.startsWith('.') }
            .filter { entry ->
                LocalTree.children(context, tree, entry.uri).any { child ->
                    if (child.directory) {
                        LocalTree.children(context, tree, child.uri).any { page ->
                            LocalMediaRules.isImage(page.name, page.mime) || LocalMediaRules.isArchive(page.name)
                        }
                    } else {
                        LocalMediaRules.isImage(child.name, child.mime) || LocalMediaRules.isArchive(child.name)
                    }
                }
            }

    private fun List<LocalTree.Entry>.page(page: Int): MangaListPage {
        val start = (page.coerceAtLeast(1) - 1) * PAGE_SIZE
        val selected = drop(start).take(PAGE_SIZE)
        return MangaListPage(
            items = selected.map { entry -> MangaItem(id, entry.uri.toString(), entry.name, cover(entry.uri)) },
            hasNext = start + selected.size < size,
        )
    }

    private fun cover(title: Uri): String? {
        val direct = LocalTree.images(context, tree, title).firstOrNull()
        if (direct != null) return direct.uri.toString()
        val firstChapter = LocalTree.children(context, tree, title)
            .firstOrNull { it.directory }
            ?: return null
        return LocalTree.images(context, tree, firstChapter.uri).firstOrNull()?.uri?.toString()
    }

    private fun seriesComicInfo(title: Uri): Map<String, String> {
        val entries = LocalTree.children(context, tree, title)
        val candidates = entries.filter { !it.directory && it.name.equals("ComicInfo.xml", ignoreCase = true) } +
            entries.filter { !it.directory && LocalMediaRules.isArchive(it.name) }
        for (entry in candidates) {
            val metadata = comicInfo(entry)
            if (metadata.keys.any { it in SERIES_FIELDS }) return metadata
        }
        return emptyMap()
    }

    private fun comicInfo(entry: LocalTree.Entry): Map<String, String> = try {
        when {
            entry.directory -> LocalTree.children(context, tree, entry.uri)
                .firstOrNull { !it.directory && it.name.equals("ComicInfo.xml", ignoreCase = true) }
                ?.let(::comicInfo).orEmpty()
            entry.name.equals("ComicInfo.xml", ignoreCase = true) ->
                context.contentResolver.openInputStream(entry.uri)?.use(::parseComicInfo).orEmpty()
            LocalMediaRules.isArchive(entry.name) ->
                context.contentResolver.openInputStream(entry.uri)?.let { input ->
                    ZipInputStream(input).use { zip ->
                        var metadata = emptyMap<String, String>()
                        while (true) {
                            val member = zip.nextEntry ?: break
                            if (!member.isDirectory && member.name.substringAfterLast('/').equals("ComicInfo.xml", ignoreCase = true)) {
                                metadata = parseComicInfo(zip)
                                break
                            }
                            zip.closeEntry()
                        }
                        metadata
                    }
                }.orEmpty()
            else -> emptyMap()
        }
    } catch (_: IOException) {
        emptyMap()
    } catch (_: XmlPullParserException) {
        emptyMap()
    } catch (_: SecurityException) {
        emptyMap()
    }

    private fun parseComicInfo(input: InputStream): Map<String, String> {
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL, false)
        val bytes = ByteArrayOutputStream()
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            if (bytes.size() + count > MAX_COMIC_INFO_BYTES) return emptyMap()
            bytes.write(buffer, 0, count)
        }
        parser.setInput(bytes.toByteArray().inputStream(), null)
        if (parser.nextTag() != XmlPullParser.START_TAG || parser.name != "ComicInfo") return emptyMap()
        val fields = mutableMapOf<String, String>()
        while (parser.next() != XmlPullParser.END_DOCUMENT) {
            if (parser.eventType != XmlPullParser.START_TAG || parser.depth != 2) continue
            val field = parser.name
            if (field in SERIES_FIELDS || field in CHAPTER_FIELDS) {
                parser.nextText().trim().takeIf { it.isNotEmpty() }?.let { fields[field] = it }
            }
        }
        return fields
    }

    private fun archiveImages(archive: Uri): List<String> {
        val input = context.contentResolver.openInputStream(archive)
            ?: error("No se pudo abrir el archivo local.")
        val names = ArrayList<String>()
        ZipInputStream(input).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                if (!entry.isDirectory && LocalMediaRules.isImage(entry.name)) names += entry.name
                zip.closeEntry()
            }
        }
        return names.sortedWith(LocalTree::compareNames)
    }

    private fun mimeFor(name: String): String? = when (LocalMediaRules.extension(name)) {
        "avif" -> "image/avif"
        "bmp" -> "image/bmp"
        "gif" -> "image/gif"
        "jpeg", "jpg" -> "image/jpeg"
        "png" -> "image/png"
        "webp" -> "image/webp"
        else -> null
    }

    private fun InputStream.readLimited(): ByteArray {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        var total = 0
        while (true) {
            val read = read(buffer)
            if (read < 0) break
            total += read
            require(total <= MAX_IMAGE_BYTES) { "La imagen local supera el límite de 64 MB." }
            output.write(buffer, 0, read)
        }
        return output.toByteArray()
    }

    companion object {
        const val ID = "local:manga"
        private const val PAGE_SIZE = 30
        private const val MAX_COMIC_INFO_BYTES = 1024 * 1024
        private val SERIES_FIELDS = setOf("Series", "Writer", "Penciller", "Summary", "Genre", "PublishingStatusTachiyomi")
        private val CHAPTER_FIELDS = setOf("Title", "Number", "Translator")
        private const val MAX_IMAGE_BYTES = 64 * 1024 * 1024
    }
}
