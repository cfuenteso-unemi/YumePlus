/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.audiostory

import org.json.JSONArray
import org.json.JSONObject

/** 22-Dec item 19: LibriVox's JSON feed (https://librivox.org/api/feed/audiobooks?format=json&extended=1). Pure. */
internal object LibriVoxParse {
    fun books(json: String?, providerId: String): List<Story> {
        val arr = json?.let { runCatching { JSONObject(it).optJSONArray("books") }.getOrNull() } ?: return emptyList()
        return (0 until arr.length()).mapNotNull { i -> arr.optJSONObject(i)?.let { book(it, providerId) } }
    }

    private fun book(o: JSONObject, providerId: String): Story? {
        val id = o.optString("id").takeIf { it.isNotBlank() } ?: return null
        val archiveId = o.optString("url_iarchive").substringAfterLast("/details/", "").substringBefore('/').takeIf { it.isNotBlank() }
        return Story(
            id = id, providerId = providerId, title = o.optString("title").trim(), author = authors(o.optJSONArray("authors")),
            cover = archiveId?.let { ArchiveParse.cover(it) }, description = Html.text(o.optString("description")),
            language = AudioStoryCatalog.langCode(o.optString("language")), durationSec = o.optLong("totaltimesecs"),
            chapters = sections(o.optJSONArray("sections")),
        )
    }

    /** The genre names of a book (empty when the answer had none). */
    fun genres(json: String?): Map<String, List<String>> {
        val arr = json?.let { runCatching { JSONObject(it).optJSONArray("books") }.getOrNull() } ?: return emptyMap()
        return (0 until arr.length()).mapNotNull { i -> arr.optJSONObject(i) }.associate { b ->
            val g = b.optJSONArray("genres")
            b.optString("id") to (0 until (g?.length() ?: 0)).mapNotNull { g?.optJSONObject(it)?.optString("name") }
        }
    }

    private fun authors(a: JSONArray?): String = (0 until (a?.length() ?: 0)).mapNotNull { a?.optJSONObject(it) }
        .joinToString(", ") { "${it.optString("first_name").trim()} ${it.optString("last_name").trim()}".trim() }

    private fun sections(a: JSONArray?): List<Chapter> = (0 until (a?.length() ?: 0)).mapNotNull { a?.optJSONObject(it) }
        .mapNotNull { s ->
            val url = s.optString("listen_url").takeIf { it.startsWith("http") } ?: return@mapNotNull null
            Chapter(s.optString("title").trim().ifBlank { "Part ${s.optString("section_number")}" }, Html.https(url), s.optString("playtime").toLongOrNull() ?: 0)
        }
}

/** 22-Dec item 19: the Internet Archive's advancedsearch and metadata answers. Pure. */
internal object ArchiveParse {
    fun cover(identifier: String) = "https://archive.org/services/img/$identifier"

    fun docs(json: String?, providerId: String, adultSection: Boolean): List<Story> {
        val arr = json?.let { runCatching { JSONObject(it).optJSONObject("response")?.optJSONArray("docs") }.getOrNull() } ?: return emptyList()
        return (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }.mapNotNull { d ->
            val id = d.optString("identifier").takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val title = text(d, "title").ifBlank { id }
            val adult = AudioStoryCatalog.looksAdult(title, id.replace('-', ' ').replace('_', ' '), text(d, "subject"))
            if (adult && !adultSection) return@mapNotNull null
            Story(id, providerId, title, text(d, "creator"), cover(id), Html.text(text(d, "description")), AudioStoryCatalog.langCode(text(d, "language")))
        }
    }

    /** Playable audio files of an item, in track order; one format only (VBR MP3 first) so nothing plays twice. */
    fun chapters(json: String?, identifier: String): List<Chapter> {
        val files = json?.let { runCatching { JSONObject(it).optJSONArray("files") }.getOrNull() } ?: return emptyList()
        val audio = (0 until files.length()).mapNotNull { files.optJSONObject(it) }.filter { f ->
            val n = f.optString("name").lowercase()
            n.endsWith(".mp3") || n.endsWith(".ogg") || n.endsWith(".m4a")
        }
        val byFormat = audio.groupBy { it.optString("format") }
        val format = FORMATS.firstOrNull { it in byFormat } ?: byFormat.maxByOrNull { it.value.size }?.key
        return byFormat[format].orEmpty().sortedWith(compareBy({ it.optString("track").substringBefore('/').toIntOrNull() ?: Int.MAX_VALUE }, { it.optString("name") }))
            .map { f ->
                val name = f.optString("name")
                Chapter(text(f, "title").ifBlank { name.substringAfterLast('/').substringBeforeLast('.') }, fileUrl(identifier, name), seconds(f.optString("length")))
            }
    }

    private val FORMATS = listOf("VBR MP3", "128Kbps MP3", "64Kbps MP3", "Ogg Vorbis")

    fun fileUrl(identifier: String, name: String): String =
        "https://archive.org/download/$identifier/" + name.split('/').joinToString("/") { java.net.URLEncoder.encode(it, "UTF-8").replace("+", "%20") }

    /** "532.12", "08:52" or "1:02:03" to seconds. */
    fun seconds(s: String?): Long {
        val t = s?.trim().orEmpty()
        if (':' !in t) return t.toDoubleOrNull()?.toLong() ?: 0
        return t.split(':').fold(0L) { acc, part -> acc * 60 + (part.toDoubleOrNull()?.toLong() ?: 0) }
    }

    private fun text(o: JSONObject, k: String): String = when (val v = o.opt(k)) {
        is JSONArray -> (0 until v.length()).joinToString(", ") { v.optString(it) }
        null, JSONObject.NULL -> ""
        else -> v.toString()
    }.trim()
}

/** 22-Dec item 19: AudiobookBangla.com's story cards (each carries a YouTube video id in its thumbnail). Pure. */
internal object AudiobookBanglaParse {
    private val CARD = Regex("<a class=\"video-card\" href=\"(https://audiobookbangla\\.com/audiobook/[^\"]+)\"[\\s\\S]*?</a>")
    private val THUMB = Regex("i\\.ytimg\\.com/vi/([A-Za-z0-9_-]{11})/")
    private val TITLE = Regex("video-card__title\">([^<]*)<")
    private val BADGE = Regex("video-card__badge\">([0-9:]+)<")

    fun cards(html: String?, providerId: String): List<Story> = CARD.findAll(html.orEmpty()).mapNotNull { m ->
        val block = m.value
        val video = THUMB.find(block)?.groupValues?.get(1) ?: return@mapNotNull null
        val title = Html.text(TITLE.find(block)?.groupValues?.get(1).orEmpty()).ifBlank { return@mapNotNull null }
        val length = ArchiveParse.seconds(BADGE.find(block)?.groupValues?.get(1))
        Story(
            id = video, providerId = providerId, title = title, cover = "https://i.ytimg.com/vi/$video/hqdefault.jpg", language = "bn",
            durationSec = length, chapters = listOf(Chapter(title, "$YT_PREFIX$video", length)),
        )
    }.distinctBy { it.id }.toList()

    /** A chapter URL that plays through Yumeiro's YouTube audio path. */
    const val YT_PREFIX = "youtube:"
}

/** 22-Dec item 19: a podcast / RSS feed a person adds (each item with an audio enclosure is a story). Pure. */
internal object FeedParse {
    private val ITEM = Regex("<item[\\s>][\\s\\S]*?</item>", RegexOption.IGNORE_CASE)
    private val ENCLOSURE = Regex("<enclosure[^>]*url=\"([^\"]+)\"[^>]*>", RegexOption.IGNORE_CASE)
    private val ITEM_IMAGE = Regex("<itunes:image[^>]*href=\"([^\"]+)\"")
    private val CHANNEL_IMAGE = Regex("<itunes:image[^>]*href=\"([^\"]+)\"|<image>[\\s\\S]*?<url>([^<]+)</url>", RegexOption.IGNORE_CASE)

    fun title(xml: String?): String? = tag(xml.orEmpty().substringBefore("<item"), "title")?.takeIf { it.isNotBlank() }

    fun items(xml: String?, providerId: String): List<Story> {
        val x = xml.orEmpty()
        val art = CHANNEL_IMAGE.find(x.substringBefore("<item"))?.groupValues?.drop(1)?.firstOrNull { it.isNotBlank() }?.trim()
        val author = tag(x.substringBefore("<item"), "itunes:author").orEmpty()
        return ITEM.findAll(x).mapNotNull { m ->
            val item = m.value
            val url = ENCLOSURE.find(item)?.groupValues?.get(1)?.let { Html.unescape(it) } ?: return@mapNotNull null
            val title = tag(item, "title").orEmpty().ifBlank { url.substringAfterLast('/') }
            val length = ArchiveParse.seconds(tag(item, "itunes:duration"))
            Story(
                id = tag(item, "guid")?.takeIf { it.isNotBlank() } ?: url, providerId = providerId, title = title, author = author,
                cover = ITEM_IMAGE.find(item)?.groupValues?.get(1) ?: art,
                description = tag(item, "description").orEmpty(), durationSec = length, chapters = listOf(Chapter(title, url, length)),
            )
        }.toList()
    }

    private fun tag(x: String, name: String): String? {
        val m = dev.asfakul.yumeiro.text.RegexCache.get("<$name(?:\\s[^>]*)?>([\\s\\S]*?)</$name>", RegexOption.IGNORE_CASE).find(x) ?: return null
        return Html.text(m.groupValues[1].replace("<![CDATA[", "").replace("]]>", ""))
    }
}

/** Plain text from the small HTML these sources put in titles and descriptions. */
internal object Html {
    private val TAGS = Regex("<[^>]+>")
    private val SPACE = Regex("\\s+")

    fun text(s: String?): String = unescape(s.orEmpty().replace(TAGS, " ")).replace(SPACE, " ").trim()

    fun unescape(s: String): String = s.replace("&amp;", "&").replace("&quot;", "\"").replace("&#039;", "'").replace("&#39;", "'")
        .replace("&lt;", "<").replace("&gt;", ">").replace("&nbsp;", " ")

    fun https(url: String): String = if (url.startsWith("http://")) "https://" + url.removePrefix("http://") else url
}
