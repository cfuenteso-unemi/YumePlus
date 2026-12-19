/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.library

import android.content.Context
import dev.asfakul.yumeiro.data.model.VideoItem
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Issue #91: the local library. Your own videos (device folders, files downloaded in the Yumeiro browser) grouped into
 * titles with their own poster, description and episodes.
 *
 * - A title is either a device folder ("Make this folder a title", or any folder under `…/Yumeiro/Library/<Title>/`,
 *   which shows up by itself) and/or files linked to it one by one ("Add to a title…"). Linking never moves or
 *   deletes a file (owner decision D36: link by default).
 * - Episodes are numbered from their file names ([episodeNumber]); a title with one file is a movie.
 * - A folder may carry the same optional files as Aniyomi's local source, so an existing library works unchanged:
 *   `details.json` (title, description, genre[], status, author, artist) and `cover.jpg|jpeg|png|webp`. They are read
 *   when the app can read them; details the user picked ("Find details") or typed win.
 * - Stored per profile in the `local_library` preferences (Profiles.SCOPED_PREFS).
 */
object LocalLibrary {
    const val PREFS = "local_library"
    private const val KEY = "titles"
    const val AUTO_ROOT = "/Yumeiro/Library/"

    data class Linked(val id: String, val uri: String, val name: String)

    data class Title(
        val id: String,
        val name: String,
        val folder: String? = null,
        val files: List<Linked> = emptyList(),
        val cover: String? = null,
        val banner: String? = null,
        val description: String? = null,
        val genres: List<String> = emptyList(),
        val year: Int? = null,
        val status: String? = null,
        val anilistId: Int? = null,
        val malId: Int? = null,
        /** Episode number → its name, from "Find details" (AniList streaming episodes). */
        val episodeNames: Map<Int, String> = emptyMap(),
        val addedAt: Long = 0L,
        /** True for a `Yumeiro/Library/<Title>` folder nobody has edited yet (not stored). */
        val auto: Boolean = false,
        /** r53 item 28: marked as a favourite (My titles → Favourites). */
        val favorite: Boolean = false,
        /** r62 item 28: episodes (by uri) the person hid in this title; shown again from its Hidden view. */
        val hidden: Set<String> = emptySet(),
    )

    data class Episode(val video: VideoItem, val number: Float?, val label: String)

    private val _titles = MutableStateFlow<List<Title>>(emptyList())
    /** The stored titles (auto folders are added by [withAuto]). */
    val titles: StateFlow<List<Title>> = _titles.asStateFlow()
    @Volatile private var loadedFor: String? = null
    /** Every device video (hidden folders too), kept up to date by the app so any screen can list the titles. */
    val deviceVideos = MutableStateFlow<List<VideoItem>>(emptyList())

    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences(
        dev.asfakul.yumeiro.profiles.Profiles.prefsName(c.applicationContext, PREFS), Context.MODE_PRIVATE)

    fun init(c: Context) {
        val name = dev.asfakul.yumeiro.profiles.Profiles.prefsName(c.applicationContext, PREFS)
        if (loadedFor == name) return
        synchronized(this) {
            if (loadedFor == name) return
            _titles.value = decode(prefs(c).getString(KEY, null))
            loadedFor = name
        }
    }

    private fun save(c: Context, list: List<Title>) {
        _titles.value = list
        prefs(c).edit().putString(KEY, encode(list)).apply()
    }

    fun get(c: Context, id: String, videos: List<VideoItem>): Title? { init(c); return withAuto(_titles.value, videos).firstOrNull { it.id == id } }

    /** Creates a title (or reuses the one already made for [folder]) and returns its id. */
    fun create(c: Context, name: String, folder: String? = null, files: List<Linked> = emptyList(), now: Long = System.currentTimeMillis()): String {
        init(c)
        val list = _titles.value
        folder?.let { f -> list.firstOrNull { it.folder == f }?.let { t -> link(c, t.id, files); return t.id } }
        val id = "lt_" + java.lang.Long.toString(now, 36) + "_" + (0..9999).random()
        save(c, list + Title(id = id, name = name.trim().ifBlank { "Untitled" }, folder = folder, files = files.distinctBy { it.uri }, addedAt = now))
        return id
    }

    /** Adds [files] to title [id] (an auto folder title is stored first). Already-linked files are skipped. */
    fun link(c: Context, id: String, files: List<Linked>, videos: List<VideoItem> = emptyList()) = update(c, id, videos) { t ->
        t.copy(files = (t.files + files).distinctBy { it.uri })
    }

    fun unlink(c: Context, id: String, uri: String) = update(c, id, emptyList()) { t -> t.copy(files = t.files.filterNot { it.uri == uri }) }

    fun remove(c: Context, id: String) { init(c); save(c, _titles.value.filterNot { it.id == id }) }

    /** Changes title [id]; an auto folder title becomes a stored one. */
    fun update(c: Context, id: String, videos: List<VideoItem>, change: (Title) -> Title) {
        init(c)
        val list = _titles.value
        val i = list.indexOfFirst { it.id == id }
        if (i >= 0) { save(c, list.toMutableList().also { it[i] = change(it[i]) }); return }
        val auto = withAuto(list, videos).firstOrNull { it.id == id && it.auto } ?: return
        save(c, list + change(auto.copy(id = "lt_" + java.lang.Long.toString(System.currentTimeMillis(), 36), auto = false, addedAt = System.currentTimeMillis())))
    }

    // ---------------------------------------------------------------- pure parts (unit tested)

    /** The stored titles plus one auto title per `…/Yumeiro/Library/<Title>/` folder that has no stored title. Pure. */
    fun withAuto(stored: List<Title>, videos: List<VideoItem>): List<Title> {
        val taken = stored.mapNotNull { it.folder }.toSet()
        val auto = videos.asSequence().map { it.folderPath }.filter { isAutoFolder(it) && it !in taken }.distinct()
            .map { f -> Title(id = "auto:$f", name = f.trimEnd('/').substringAfterLast('/'), folder = f, auto = true) }.toList()
        return stored + auto
    }

    fun isAutoFolder(path: String): Boolean {
        val p = path.replace('\\', '/').trimEnd('/') + "/"
        val i = p.indexOf(AUTO_ROOT, ignoreCase = true)
        // Exactly one level below the root: …/Yumeiro/Library/<Title>/
        return i >= 0 && p.substring(i + AUTO_ROOT.length).trimEnd('/').let { it.isNotEmpty() && '/' !in it }
    }

    /** r62 item 28: hides ([hide] true) or shows again the episode at [uri] in title [id]; the file is not touched. */
    fun setHidden(c: Context, id: String, uri: String, hide: Boolean, videos: List<VideoItem>) = update(c, id, videos) { t ->
        t.copy(hidden = if (hide) t.hidden + uri else t.hidden - uri)
    }

    /** r62 item 28: the episodes of [t] the person hid, in episode order. Pure. */
    fun hiddenEpisodes(t: Title, videos: List<VideoItem>): List<Episode> =
        if (t.hidden.isEmpty()) emptyList() else episodes(t, videos, withHidden = true).filter { it.video.uri in t.hidden }

    /**
     * Title [t]'s episodes, in episode order: its folder's videos plus its linked files. r62 item 28: the hidden ones
     * are left out unless [withHidden] (numbering and labels are the same either way). Pure.
     */
    fun episodes(t: Title, videos: List<VideoItem>, withHidden: Boolean = false): List<Episode> {
        if (!withHidden && t.hidden.isNotEmpty()) return episodes(t, videos, withHidden = true).filterNot { it.video.uri in t.hidden }
        val byUri = videos.associateBy { it.uri }
        val fromFolder = t.folder?.let { f -> videos.filter { it.folderPath == f } }.orEmpty()
        val linked = t.files.map { l ->
            byUri[l.uri] ?: VideoItem(id = l.id, title = l.name, durationMs = 0L, uri = l.uri, folderName = t.name)
        }
        val all = (fromFolder + linked).distinctBy { it.uri }
        val numbered = all.map { v -> v to episodeNumber(v.title.ifBlank { v.uri.substringAfterLast('/') }) }
        val movie = numbered.size == 1
        return numbered
            .sortedWith(compareBy<Pair<VideoItem, Float?>>({ it.second == null }, { it.second ?: 0f }).thenBy(NaturalOrder) { it.first.title })
            .map { (v, n) ->
                val name = n?.takeIf { it % 1f == 0f }?.let { t.episodeNames[it.toInt()] }
                val label = when {
                    movie -> v.title
                    n != null -> "Episode ${fmt(n)}" + (name?.let { " · $it" } ?: "")
                    else -> v.title
                }
                Episode(v.copy(folderName = t.name), n, label)
            }
    }

    private fun fmt(n: Float) = if (n % 1f == 0f) n.toInt().toString() else n.toString()

    /**
     * The episode number in a file name, or null. Looks for, in order: S01E02 / 1x02, "Episode 2" / "Ep 2" / "E02" /
     * "第2話", " - 02 " (fansub style), then the last number that isn't a year, resolution, codec or CRC. Pure.
     */
    fun episodeNumber(fileName: String): Float? {
        val base = fileName.substringAfterLast('/').let { if ('.' in it && it.substringAfterLast('.').length in 2..4) it.substringBeforeLast('.') else it }
        // Brackets hold group names, CRCs and quality tags: drop them.
        val s = base.replace(BRACKETS, " ").replace('_', ' ')
        SEASON_EP.find(s)?.let { return it.groupValues[2].toFloatOrNull() }
        CROSS_EP.find(s)?.let { return it.groupValues[2].toFloatOrNull() }
        WORD_EP.find(s)?.let { return it.groupValues[1].toFloatOrNull() }
        CJK_EP.find(s)?.let { return it.groupValues[1].toFloatOrNull() }
        DASH_EP.find(s)?.let { return it.groupValues[1].toFloatOrNull() }
        val nums = NUMBER.findAll(s).map { it.value }
            .filterNot { v -> v.length == 4 && v.toIntOrNull()?.let { it in 1900..2099 } == true }
            .filterNot { v -> v.toFloatOrNull()?.let { it == 480f || it == 720f || it == 1080f || it == 2160f || it == 264f || it == 265f } == true }
            .toList()
        return nums.lastOrNull()?.toFloatOrNull()
    }

    // Every closing bracket escaped: Android's ICU engine rejects a bare "]" or "}" that the JVM accepts (device run 48878634940).
    private val BRACKETS = Regex("""\[[^\]]*\]|\([^)]*\)|\{[^}]*\}""")
    private val SEASON_EP = Regex("""(?i)\bS(\d{1,2})\s*E(\d{1,4}(?:\.\d)?)\b""")
    private val CROSS_EP = Regex("""\b(\d{1,2})x(\d{1,4})\b""")
    private val WORD_EP = Regex("""(?i)\b(?:episode|episodio|épisode|folge|ep|e)\.?\s*(\d{1,4}(?:\.\d)?)\b""")
    private val CJK_EP = Regex("""第\s*(\d{1,4})\s*[話话集]""")
    private val DASH_EP = Regex("""\s[-–]\s(\d{1,4}(?:\.\d)?)(?:v\d)?(?:\s|$)""")
    private val NUMBER = Regex("""(?<![\dA-Za-z])\d{1,4}(?:\.\d)?(?![\dA-Za-z])""")

    /** Natural order ("Ep 2" before "Ep 10") for names without a number. */
    private object NaturalOrder : Comparator<String> {
        private val chunk = Regex("""\d+|\D+""")
        override fun compare(a: String, b: String): Int {
            val x = chunk.findAll(a.lowercase()).map { it.value }.toList(); val y = chunk.findAll(b.lowercase()).map { it.value }.toList()
            for (i in 0 until minOf(x.size, y.size)) {
                val p = x[i]; val q = y[i]
                val c = if (p[0].isDigit() && q[0].isDigit()) (p.toBigInteger().compareTo(q.toBigInteger())) else p.compareTo(q)
                if (c != 0) return c
            }
            return x.size - y.size
        }
    }

    /** Aniyomi-style `details.json` → the parts of a title it fills in. Pure. */
    fun parseDetails(json: String): Title? = runCatching {
        val o = JSONObject(json)
        val genres = when (val g = o.opt("genre")) {
            is JSONArray -> (0 until g.length()).map { g.optString(it) }
            is String -> g.split(',')
            else -> emptyList()
        }.map { it.trim() }.filter { it.isNotEmpty() }
        val status = when (o.optString("status")) { "1" -> "Ongoing"; "2" -> "Completed"; "3" -> "Licensed"; "4" -> "Publishing finished"; "5" -> "Cancelled"; "6" -> "On hiatus"; else -> null }
        Title(id = "", name = o.optString("title"), description = o.optString("description").ifBlank { null }, genres = genres, status = status)
    }.getOrNull()

    /** The folder's own `details.json` and cover, when readable. Call off the main thread. */
    fun folderExtras(folder: String?): Pair<Title?, String?> {
        if (folder.isNullOrBlank() || !folder.startsWith("/")) return null to null
        val dir = File(folder)
        val details = runCatching { File(dir, "details.json").takeIf { it.canRead() }?.readText()?.let(::parseDetails) }.getOrNull()
        val cover = listOf("cover.jpg", "cover.jpeg", "cover.png", "cover.webp").map { File(dir, it) }
            .firstOrNull { runCatching { it.canRead() }.getOrDefault(false) }?.let { android.net.Uri.fromFile(it).toString() }
        return details to cover
    }

    /** [t] with the folder's details filling only what the user hasn't set. Pure. */
    fun merged(t: Title, details: Title?, folderCover: String?): Title = t.copy(
        name = if (t.auto && !details?.name.isNullOrBlank()) details!!.name else t.name,
        description = t.description ?: details?.description,
        genres = t.genres.ifEmpty { details?.genres.orEmpty() },
        status = t.status ?: details?.status,
        cover = t.cover ?: folderCover,
    )

    // ---------------------------------------------------------------- JSON

    internal fun encode(list: List<Title>): String = JSONArray().also { a ->
        list.filterNot { it.auto }.forEach { t ->
            a.put(JSONObject().apply {
                put("id", t.id); put("name", t.name); t.folder?.let { put("folder", it) }
                put("files", JSONArray().also { f -> t.files.forEach { l -> f.put(JSONObject().put("id", l.id).put("uri", l.uri).put("name", l.name)) } })
                t.cover?.let { put("cover", it) }; t.banner?.let { put("banner", it) }; t.description?.let { put("description", it) }
                put("genres", JSONArray(t.genres)); t.year?.let { put("year", it) }; t.status?.let { put("status", it) }
                t.anilistId?.let { put("anilist", it) }; t.malId?.let { put("mal", it) }
                if (t.episodeNames.isNotEmpty()) put("epNames", JSONObject().also { o -> t.episodeNames.forEach { (k, v) -> o.put(k.toString(), v) } })
                put("added", t.addedAt); if (t.favorite) put("fav", true)
                if (t.hidden.isNotEmpty()) put("hidden", JSONArray(t.hidden.toList()))
            })
        }
    }.toString()

    internal fun decode(s: String?): List<Title> {
        if (s.isNullOrBlank()) return emptyList()
        val a = runCatching { JSONArray(s) }.getOrNull() ?: return emptyList()
        return (0 until a.length()).mapNotNull { i ->
            val o = a.optJSONObject(i) ?: return@mapNotNull null
            val id = o.optString("id").ifBlank { return@mapNotNull null }
            val files = o.optJSONArray("files")?.let { f -> (0 until f.length()).mapNotNull { j -> f.optJSONObject(j)?.let { Linked(it.optString("id"), it.optString("uri"), it.optString("name")) }?.takeIf { it.uri.isNotBlank() } } }.orEmpty()
            val genres = o.optJSONArray("genres")?.let { g -> (0 until g.length()).map { g.optString(it) } }.orEmpty()
            val hidden = o.optJSONArray("hidden")?.let { h -> (0 until h.length()).map { h.optString(it) }.filterTo(LinkedHashSet()) { it.isNotBlank() } }.orEmpty()
            val names = o.optJSONObject("epNames")?.let { n -> n.keys().asSequence().mapNotNull { k -> k.toIntOrNull()?.let { it to n.optString(k) } }.toMap() }.orEmpty()
            Title(
                id = id, name = o.optString("name"), folder = o.optString("folder").ifBlank { null }, files = files,
                cover = o.optString("cover").ifBlank { null }, banner = o.optString("banner").ifBlank { null },
                description = o.optString("description").ifBlank { null }, genres = genres,
                year = o.optInt("year").takeIf { it > 0 }, status = o.optString("status").ifBlank { null },
                anilistId = o.optInt("anilist").takeIf { it > 0 }, malId = o.optInt("mal").takeIf { it > 0 },
                episodeNames = names, addedAt = o.optLong("added"), favorite = o.optBoolean("fav"), hidden = hidden,
            )
        }
    }
}
