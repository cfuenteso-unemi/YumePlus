/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.stream.torrent

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull
import java.net.URLDecoder
import java.security.MessageDigest

/**
 * r75 bundle parity: what Aniyomi's `TorrentUtils.getTorrentInfo` answers (title, v1 info-hash, files, trackers),
 * read from the three places Yumeiro can get it: a .torrent file's own bytes (no engine needed, as in Aniyomi), the
 * built-in engine's metadata, or TorrServer's "add" answer. File ids are TorrServer's (1-based), which is what
 * Aniyomi extensions put in `&index=`; [TorrentPlan.selectOnly] reads them back. Pure code, unit-tested.
 */
object TorrentInfoReader {
    data class File(val path: String, val id: Int, val size: Long)
    data class Info(val title: String, val hash: String, val size: Long, val files: List<File>, val trackers: List<String>)

    /** Most bencode nesting accepted (real files use 4-5 levels). */
    private const val MAX_DEPTH = 64

    /** Reads a .torrent file. Throws [IllegalArgumentException] when it isn't one. */
    fun fromTorrentFile(bytes: ByteArray): Info {
        val p = Parser(bytes)
        val root = requireNotNull(p.value(0) as? Map<*, *>) { "Not a torrent file" }
        val info = requireNotNull(root["info"] as? Map<*, *>) { "No info dictionary" }
        val span = requireNotNull(p.infoSpan) { "No info dictionary" }
        val hash = MessageDigest.getInstance("SHA-1").digest(bytes.copyOfRange(span.first, span.last + 1)).joinToString("") { "%02x".format(it) }
        val name = text(info["name.utf-8"] ?: info["name"]).ifBlank { hash }
        val list = info["files"] as? List<*>
        val all = if (list == null) {
            listOf(Triple(name, (info["length"] as? Long) ?: 0L, false))
        } else {
            list.mapNotNull { it as? Map<*, *> }.map { f ->
                val parts = ((f["path.utf-8"] ?: f["path"]) as? List<*>).orEmpty().map(::text)
                val pad = text(f["attr"]).contains('p') || parts.firstOrNull() == ".pad"
                Triple((listOf(name) + parts).joinToString("/"), (f["length"] as? Long) ?: 0L, pad)
            }
        }
        val files = all.mapIndexedNotNull { i, (path, size, pad) -> if (pad) null else File(path, i + 1, size) }
        val trackers = (listOf(text(root["announce"])) + ((root["announce-list"] as? List<*>).orEmpty().flatMap { (it as? List<*>).orEmpty().map(::text) }))
            .filter { it.isNotBlank() }.distinct()
        return Info(name, hash, all.sumOf { it.second }, files, trackers)
    }

    /** From the built-in engine's metadata; pad files are left out, ids are the engine index + 1. */
    fun fromMeta(meta: TorrentMeta, trackers: List<String>): Info = Info(
        meta.name, meta.hash, meta.files.sumOf { it.size },
        meta.files.filter { !it.pad }.map { File(it.path, it.index + 1, it.size) }, trackers,
    )

    /** From TorrServer's `POST /torrents {"action":"add"}` answer (its `file_stats` ids are already 1-based). */
    fun fromTorrServer(o: JsonObject, trackers: List<String>): Info {
        fun JsonObject.s(k: String) = (this[k] as? JsonPrimitive)?.contentOrNull
        fun JsonObject.l(k: String) = (this[k] as? JsonPrimitive)?.longOrNull
        val hash = o.s("hash")?.lowercase()?.takeIf { it.isNotBlank() } ?: throw IllegalArgumentException("TorrServer gave no hash")
        val files = (o["file_stats"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }.mapNotNull { f ->
            val path = f.s("path") ?: return@mapNotNull null
            File(path, f.l("id")?.toInt() ?: return@mapNotNull null, f.l("length") ?: 0L)
        }
        return Info(o.s("title").orEmpty().ifBlank { o.s("name").orEmpty() }, hash, o.l("torrent_size") ?: files.sumOf { it.size }, files, trackers)
    }

    /** The `tr=` trackers a magnet lists, decoded. */
    fun magnetTrackers(link: String): List<String> =
        link.substringAfter('?', "").split('&').filter { it.substringBefore('=').equals("tr", true) || it.startsWith("tr.", true) }
            .mapNotNull { runCatching { URLDecoder.decode(it.substringAfter('=', ""), "UTF-8") }.getOrNull() }
            .filter { it.isNotBlank() }.distinct()

    private fun text(v: Any?): String = when (v) {
        is ByteArray -> String(v, Charsets.UTF_8)
        null -> ""
        else -> v.toString()
    }

    /** Bencode: dictionaries are Maps with String keys, strings ByteArrays, integers Longs, lists Lists. */
    private class Parser(private val b: ByteArray) {
        var i = 0
        /** Byte range of the top-level "info" value, which the info-hash is taken over. */
        var infoSpan: IntRange? = null

        fun value(depth: Int): Any {
            require(depth < MAX_DEPTH) { "Too deeply nested" }
            require(i < b.size) { "Truncated" }
            return when (b[i].toInt().toChar()) {
                'i' -> { i++; val end = indexOf('e'); val n = String(b, i, end - i).toLong(); i = end + 1; n }
                'l' -> { i++; val out = ArrayList<Any>(); while (peek() != 'e') out += value(depth + 1); i++; out }
                'd' -> {
                    i++
                    val out = LinkedHashMap<String, Any>()
                    while (peek() != 'e') {
                        val key = String(bytes(), Charsets.UTF_8)
                        val start = i
                        out[key] = value(depth + 1)
                        if (depth == 0 && key == "info") infoSpan = start until i
                    }
                    i++
                    out
                }
                in '0'..'9' -> bytes()
                else -> throw IllegalArgumentException("Not bencode")
            }
        }

        private fun peek(): Char { require(i < b.size) { "Truncated" }; return b[i].toInt().toChar() }

        private fun indexOf(c: Char): Int {
            var j = i
            while (j < b.size && b[j].toInt().toChar() != c) j++
            require(j < b.size) { "Truncated" }
            return j
        }

        private fun bytes(): ByteArray {
            val colon = indexOf(':')
            val len = String(b, i, colon - i).toInt()
            require(len >= 0 && colon + 1 + len <= b.size) { "Truncated" }
            i = colon + 1 + len
            return b.copyOfRange(colon + 1, i)
        }
    }
}
