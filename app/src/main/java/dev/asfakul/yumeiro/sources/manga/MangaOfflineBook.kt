/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.sources.manga

import android.content.Context
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

/**
 * r39 item 38: the whole title page of a manga with saved chapters (details and the full chapter list), kept with
 * the downloads. With no connection, or with the source removed, the title page shows every chapter as online;
 * the saved ones open, the others say to connect. Refreshed every time the page loads online.
 */
object MangaOfflineBook {
    private const val TAG = "MangaOfflineBook"
    private const val DIR = "manga_offline_books"

    data class Book(val details: MangaDetails, val chapters: List<MangaChapter>)

    private fun file(c: Context, providerId: String, url: String) = File(dev.asfakul.yumeiro.profiles.Profiles.file(c.applicationContext, DIR),
        "t_" + MessageDigest.getInstance("SHA-256").digest("$providerId|$url".toByteArray()).take(12).joinToString("") { "%02x".format(it) } + ".json")

    /** Keeps [details] + [chapters]. Call off the main thread; never throws. */
    fun save(c: Context, details: MangaDetails, chapters: List<MangaChapter>) {
        if (chapters.isEmpty()) return
        runCatching {
            val f = file(c, details.providerId, details.url); f.parentFile?.mkdirs()
            val tmp = File(f.path + ".part"); tmp.writeText(encode(Book(details, chapters)))
            if (!tmp.renameTo(f)) { f.delete(); tmp.renameTo(f) }
            with(details) {
                val summaryJson = JSONObject().put("title", title).put("synopsis", description)
                    .put("genres", JSONArray(genres)).put("author", author).put("status", status)
                    .put("chapters", chapters.size)
                dev.asfakul.yumeiro.storage.StorageRoot.mirrorTitle(c, "metadata", "manga|$providerId|$url",
                    "application/json", summaryJson.toString().toByteArray())
            }
        }.onFailure { Log.w(TAG, "save", it) }
    }

    fun get(c: Context, providerId: String, url: String): Book? =
        file(c, providerId, url).takeIf { it.isFile }?.let { f -> runCatching { decode(f.readText()) }.getOrNull() }

    fun delete(c: Context, providerId: String, url: String) { file(c, providerId, url).delete() }

    /**
     * Issue #79: what the source answered, its blanks filled from the kept page. An extension that swallows its
     * network error answers an empty page; the kept description, genres and status stay then.
     */
    internal fun merge(online: MangaDetails, kept: MangaDetails?): MangaDetails = if (kept == null) online else online.copy(
        title = online.title.ifBlank { kept.title },
        cover = online.cover?.takeIf { it.isNotBlank() } ?: kept.cover,
        author = online.author?.takeIf { it.isNotBlank() } ?: kept.author,
        description = online.description?.takeIf { it.isNotBlank() } ?: kept.description,
        genres = online.genres.ifEmpty { kept.genres },
        status = online.status?.takeIf { it.isNotBlank() } ?: kept.status,
    )

    /** Issue #79: a kept page that already has what the offline page shows (description and the chapter list). */
    internal fun complete(b: Book?): Boolean = b != null && b.chapters.isNotEmpty() && !b.details.description.isNullOrBlank()

    /**
     * Issue #79: titles whose chapters were saved before the page was kept (an older version, or saved from another
     * screen) get it now, while online: details and the full chapter list from the source. At most [max] titles.
     */
    suspend fun backfill(c: Context, max: Int = 20): Int {
        var n = 0
        val titles = MangaOffline.list(c).map { it.providerId to it.mangaUrl }.distinct()
        for ((p, u) in titles) {
            if (n >= max) break
            val kept = get(c, p, u)
            if (complete(kept)) continue
            val provider = dev.asfakul.yumeiro.sources.SourceHub.manga(p) ?: continue
            val d = try { provider.details(u) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { Log.w(TAG, "backfill $p", e); continue }
            val ch = try { provider.chapters(u).distinctBy { it.url } } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { emptyList() }
            val chapters = ch.ifEmpty { kept?.chapters.orEmpty() }
            if (chapters.isEmpty()) continue
            save(c, merge(d, kept?.details), chapters); n++
        }
        if (n > 0) Log.i(TAG, "backfill: kept $n title pages")
        return n
    }

    internal fun encode(b: Book): String {
        val d = b.details
        return JSONObject().put("p", d.providerId).put("u", d.url).put("t", d.title).put("c", d.cover.orEmpty()).put("a", d.author.orEmpty())
            .put("d", d.description.orEmpty()).put("g", JSONArray(d.genres)).put("s", d.status.orEmpty())
            .put("ch", JSONArray().also { a -> b.chapters.forEach { ch ->
                a.put(JSONObject().put("u", ch.url).put("n", ch.name).put("no", ch.number.toDouble()).put("at", ch.dateUpload).put("sc", ch.scanlator.orEmpty()))
            } }).toString()
    }

    internal fun decode(s: String): Book? = runCatching {
        val o = JSONObject(s)
        fun str(k: String) = o.optString(k).ifBlank { null }
        val g = o.optJSONArray("g")
        val d = MangaDetails(o.getString("p"), o.getString("u"), o.optString("t"), str("c"), str("a"), str("d"),
            g?.let { a -> List(a.length()) { a.getString(it) } }.orEmpty(), str("s"))
        val arr = o.optJSONArray("ch") ?: JSONArray()
        val chapters = (0 until arr.length()).map { i -> arr.getJSONObject(i).let { c ->
            MangaChapter(c.getString("u"), c.optString("n"), c.optDouble("no", -1.0).toFloat(), c.optLong("at"), c.optString("sc").ifBlank { null })
        } }
        // r48 (manga chapter-list crash re-hunt): the title page keys its list by chapter URL; a kept page with a
        // URL twice (older saves, or a source that repeats one) must not reach it twice.
        Book(d, chapters.distinctBy { it.url })
    }.getOrNull()
}
