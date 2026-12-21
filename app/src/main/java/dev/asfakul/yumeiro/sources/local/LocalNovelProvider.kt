/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.sources.local

import android.content.Context
import android.net.Uri
import androidx.core.net.toUri
import androidx.core.text.htmlEncode
import dev.asfakul.yumeiro.sources.novel.NovelBackend
import dev.asfakul.yumeiro.sources.novel.NovelChapter
import dev.asfakul.yumeiro.sources.novel.NovelDetails
import dev.asfakul.yumeiro.sources.novel.NovelItem
import dev.asfakul.yumeiro.sources.novel.NovelPlugin

internal class LocalNovelProvider(
    private val context: Context,
    private val tree: Uri,
    private val sourceRoot: Uri,
) : NovelBackend {
    override suspend fun popular(page: Int, latest: Boolean): List<NovelItem> = list("", page, latest)

    override suspend fun search(query: String, page: Int): List<NovelItem> = list(query, page, false)

    private fun list(query: String, page: Int, latest: Boolean): List<NovelItem> {
        val entries = LocalTree.children(context, tree, sourceRoot)
            .filter { isText(it) && title(it).contains(query.trim(), ignoreCase = true) }
        val sorted = if (latest) entries.sortedByDescending { it.modified }
        else entries.sortedWith { left, right -> LocalTree.compareNames(left.name, right.name) }
        return sorted.drop((page.coerceAtLeast(1) - 1) * PAGE_SIZE).take(PAGE_SIZE).map {
            NovelItem(ID, title(it), it.uri.toString(), null)
        }
    }

    override suspend fun details(path: String): NovelDetails {
        val entry = document(path)
        val name = title(entry)
        return NovelDetails(
            pluginId = ID,
            path = path,
            name = name,
            cover = null,
            author = null,
            status = null,
            summary = null,
            genres = emptyList(),
            chapters = listOf(NovelChapter(name, path, 1.0, null)),
        )
    }

    override suspend fun chapterHtml(path: String): String {
        val entry = document(path)
        val input = context.contentResolver.openInputStream(entry.uri)
            ?: error("No se pudo abrir la novela local.")
        return input.bufferedReader(Charsets.UTF_8).use { reader ->
            val text = StringBuilder()
            val buffer = CharArray(DEFAULT_BUFFER_SIZE)
            while (true) {
                val count = reader.read(buffer)
                if (count < 0) break
                check(text.length + count <= MAX_CHARS) { "El texto de la novela local supera el límite de lectura." }
                text.appendRange(buffer, 0, count)
            }
            text.removePrefix("\uFEFF").lineSequence().filter { it.isNotBlank() }
                .joinToString(separator = "", prefix = "<div>", postfix = "</div>") {
                    "<p>${it.htmlEncode()}</p>"
                }
        }
    }

    private fun document(path: String): LocalTree.Entry =
        LocalTree.find(context, tree, path.toUri()).also {
            require(isText(it)) { "La novela local debe ser un archivo TXT." }
        }

    private fun title(entry: LocalTree.Entry): String = LocalMediaRules.withoutExtension(entry.name)

    private fun isText(entry: LocalTree.Entry): Boolean =
        !entry.directory && !entry.name.startsWith('.') && LocalMediaRules.extension(entry.name) == "txt"

    companion object {
        private const val ID = "local:novel"
        private const val PAGE_SIZE = 30
        private const val MAX_CHARS = 4 * 1024 * 1024
        val plugin = NovelPlugin(
            id = ID, name = "Local", site = "", lang = "other",
            version = "", url = "", iconUrl = "", format = NovelPlugin.LOCAL,
        )
    }
}
