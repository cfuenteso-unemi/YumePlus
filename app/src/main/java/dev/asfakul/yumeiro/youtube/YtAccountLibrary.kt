/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.youtube

import android.content.Context
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.l10n.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import java.util.Locale

/** r54 item 19: one playlist of the signed-in YouTube account ("Liked videos", "Watch later", the user's own). */
data class YtAccountPlaylist(val id: String, val title: String, val thumbnail: String? = null, val count: String? = null)

/** r54 item 19: one page of an account playlist, the token for the next, and whether YouTube refused it signed out. */
data class YtAccountVideos(val items: List<YtItem>, val next: String? = null, val refused: Boolean = false)

/**
 * r54 item 19: the signed-in account's own YouTube library, read from the web client's browse API the way
 * youtube.com does: `FEplaylist_aggregation` (the account's playlists) and `VL<id>` (a playlist, `VLLL` = liked videos),
 * continuations for the next pages. Every request carries the account ([YtAccountHttp]); nothing is stored on the phone.
 */
object YtAccountLibrary {
    const val LIKED = "LL"
    private const val URL = "https://www.youtube.com/youtubei/v1/browse?prettyPrint=false"
    private const val CLIENT_VERSION = "2.20251101.01.00"
    private const val UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0 Safari/537.36"
    private val headers = mapOf(
        "User-Agent" to UA, "Origin" to "https://www.youtube.com", "Referer" to "https://www.youtube.com/",
        "X-YouTube-Client-Name" to "1", "X-YouTube-Client-Version" to CLIENT_VERSION,
    )

    private val _playlists = MutableStateFlow<List<YtAccountPlaylist>>(emptyList())
    /** The account's playlists, Liked videos first; empty when signed out or not loaded yet. */
    val playlists: StateFlow<List<YtAccountPlaylist>> = _playlists.asStateFlow()

    /** Loads the account's playlists (Liked videos always first). Signed out: empty, no request. Never throws. */
    suspend fun loadPlaylists(context: Context): List<YtAccountPlaylist> = withContext(Dispatchers.IO) {
        YtAccount.init(context)
        if (!YtAccount.state.value.signedIn) { _playlists.value = emptyList(); return@withContext emptyList() }
        // Expired sign-in or no network: Liked videos still shows; opening it says what went wrong.
        val found = runCatching { allPlaylists { token -> browse(context, if (token == null) "FEplaylist_aggregation" else null, token) } }.getOrDefault(emptyList())
        withLiked(found).also { _playlists.value = it }
    }

    /**
     * r55 item 19: every page of the account's playlists (YouTube lists about 30 at a time; the rest came only after
     * scrolling youtube.com, so an account with many playlists lost them). A failed later page keeps what was read.
     */
    internal fun allPlaylists(load: (String?) -> String): List<YtAccountPlaylist> {
        val first = YtWebLibraryParser.playlistsPage(load(null))
        val out = first.items.toMutableList()
        var token = first.next
        var pages = 1
        while (token != null && pages < MAX_PAGES) {
            val page = runCatching { YtWebLibraryParser.playlistsPage(load(token)) }.getOrNull() ?: break
            out += page.items
            token = page.next?.takeIf { it != token }
            pages++
        }
        return out.distinctBy { it.id }
    }

    private const val MAX_PAGES = 20

    /** One page of the account playlist [playlistId] ([token] null = the first page). */
    suspend fun videos(context: Context, playlistId: String, token: String? = null): YtAccountVideos = withContext(Dispatchers.IO) {
        YtWebLibraryParser.videos(browse(context, if (token == null) "VL$playlistId" else null, token))
    }

    /** Liked videos is always there for a signed-in account even when the playlist list leaves it out. */
    internal fun withLiked(found: List<YtAccountPlaylist>): List<YtAccountPlaylist> {
        val liked = found.firstOrNull { it.id == LIKED } ?: YtAccountPlaylist(LIKED, tr(R.string.liked, "Liked"))
        return listOf(liked) + found.filter { it.id != LIKED }
    }

    /** Account changed (sign in, sign out, profile reset): forget what was shown. */
    fun clear() { _playlists.value = emptyList() }

    private fun browse(context: Context, browseId: String?, token: String?): String {
        val body = buildJsonObject {
            putJsonObject("context") {
                putJsonObject("client") {
                    put("clientName", "WEB")
                    put("clientVersion", CLIENT_VERSION)
                    put("hl", Locale.getDefault().language.ifBlank { "en" })
                    put("gl", Locale.getDefault().country.takeIf { it.length == 2 } ?: "US")
                }
            }
            browseId?.let { put("browseId", it) }
            token?.let { put("continuation", it) }
        }
        return YtAccountHttp.post(context, URL, body.toString(), headers)
    }
}

/**
 * r54 item 19: reads youtube.com browse answers for the account library. Pure, unit-tested on recorded shapes.
 *
 * YouTube moved playlist rows from `playlistVideoRenderer` to `lockupViewModel` (contentType VIDEO) and the next-page
 * marker from `continuationItemRenderer` to `continuationItemViewModel`; both generations are read. The items are
 * found wherever they sit in the page (the wrappers change more often than the items), never fatal.
 */
object YtWebLibraryParser {
    private val playlistTypes = setOf("LOCKUP_CONTENT_TYPE_PLAYLIST", "LOCKUP_CONTENT_TYPE_PODCAST")

    /** One page of the account's playlists and the token of the next. */
    data class Playlists(val items: List<YtAccountPlaylist>, val next: String?)

    fun playlists(body: String): List<YtAccountPlaylist> = playlistsPage(body).items

    fun playlistsPage(body: String): Playlists {
        val out = ArrayList<YtAccountPlaylist>()
        var next: String? = null
        WebJson.walk(WebJson.parse(body)) { key, o ->
            when (key) {
                // The grid's own next-page item only: filter chips carry continuation commands too.
                "continuationItemRenderer", "continuationItemViewModel" ->
                    WebJson.walk(o) { k, c -> if (k == "continuationCommand") c["token"].str?.let { next = it } }
                "lockupViewModel" -> if (o["contentType"].str in playlistTypes) lockupPlaylist(o)?.let(out::add)
                "gridPlaylistRenderer", "playlistRenderer" -> o["playlistId"].str?.let { id ->
                    out += YtAccountPlaylist(id, WebJson.text(o["title"]).orEmpty(), WebJson.lastUrl(o["thumbnail"]) ?: WebJson.lastUrl(o["thumbnails"].arr?.firstOrNull()),
                        WebJson.text(o["videoCountShortText"]) ?: WebJson.text(o["videoCountText"]))
                }
                else -> Unit
            }
        }
        return Playlists(out.filter { it.title.isNotBlank() }.distinctBy { it.id }, next)
    }

    fun videos(body: String): YtAccountVideos {
        val root = WebJson.parse(body)
        val items = ArrayList<YtItem>()
        var next: String? = null
        WebJson.walk(root) { key, o ->
            when (key) {
                "lockupViewModel" -> if (o["contentType"].str == "LOCKUP_CONTENT_TYPE_VIDEO") lockupVideo(o)?.let(items::add)
                "playlistVideoRenderer" -> rendererVideo(o)?.let(items::add)
                "continuationCommand" -> o["token"].str?.let { next = it }
                else -> Unit
            }
        }
        val list = items.distinctBy { it.id }
        return YtAccountVideos(list, next, refused = list.isEmpty() && root?.containsKey("alerts") == true)
    }

    private fun lockupPlaylist(o: JsonObject): YtAccountPlaylist? {
        val id = o["contentId"].str ?: return null
        val image = o["contentImage"].obj
        val thumb = image?.get("collectionThumbnailViewModel").obj?.get("primaryThumbnail").obj?.get("thumbnailViewModel").obj
            ?: image?.get("thumbnailViewModel").obj
        return YtAccountPlaylist(id, title(o).orEmpty(), WebJson.lastUrl(thumb?.get("image")), badge(image))
    }

    private fun lockupVideo(o: JsonObject): YtItem? {
        val id = o["contentId"].str ?: return null
        val image = o["contentImage"].obj
        val byline = o["metadata"].obj?.get("lockupMetadataViewModel").obj?.get("metadata").obj?.get("contentMetadataViewModel").obj
            ?.get("metadataRows").arr?.firstOrNull().obj?.get("metadataParts").arr?.firstOrNull().obj?.get("text").obj
        val nav = byline?.get("commandRuns").arr?.firstOrNull().obj?.get("onTap").obj?.get("innertubeCommand").obj?.get("browseEndpoint").obj
        return YtItem(
            id = id, url = YouTube.watchUrl(id), title = title(o).orEmpty(), channel = byline?.get("content").str.orEmpty(),
            channelUrl = channelUrl(nav), thumbnail = WebJson.lastUrl(image?.get("thumbnailViewModel").obj?.get("image")),
            durationSec = badge(image)?.let { dev.asfakul.yumeiro.youtube.music.YmParser.seconds(it) } ?: 0,
        )
    }

    private fun rendererVideo(o: JsonObject): YtItem? {
        val id = o["videoId"].str ?: return null
        val by = o["shortBylineText"].obj?.get("runs").arr?.firstOrNull().obj
        return YtItem(
            id = id, url = YouTube.watchUrl(id), title = WebJson.text(o["title"]).orEmpty(), channel = by?.get("text").str.orEmpty(),
            channelUrl = channelUrl(by?.get("navigationEndpoint").obj?.get("browseEndpoint").obj),
            thumbnail = WebJson.lastUrl(o["thumbnail"]), durationSec = o["lengthSeconds"].str?.toLongOrNull() ?: 0,
        )
    }

    private fun title(o: JsonObject): String? = o["metadata"].obj?.get("lockupMetadataViewModel").obj?.get("title").obj?.get("content").str

    private fun channelUrl(nav: JsonObject?): String? =
        nav?.get("canonicalBaseUrl").str?.let { "https://www.youtube.com$it" } ?: nav?.get("browseId").str?.let { "https://www.youtube.com/channel/$it" }

    /** The first thumbnail badge under [image]: a video's length ("3:55") or a playlist's size ("12 videos"). */
    private fun badge(image: JsonObject?): String? {
        var found: String? = null
        WebJson.walk(image) { key, o -> if (found == null && key == "thumbnailBadgeViewModel") found = o["text"].str }
        return found
    }
}

/** r54 item 19: small readers for youtube.com JSON (shared by [YtWebLibraryParser]). */
private object WebJson {
    /** The last (largest) url of `{sources|thumbnails: [{url}]}`. */
    fun lastUrl(el: JsonElement?): String? {
        val o = el.obj
        val url = (o?.get("sources").arr ?: o?.get("thumbnails").arr)?.lastOrNull().obj?.get("url").str
        return url?.let { if (it.startsWith("//")) "https:$it" else it }
    }

    fun text(el: JsonElement?): String? = el.obj?.let { o ->
        o["simpleText"].str ?: o["content"].str ?: o["runs"].arr?.joinToString("") { it.obj?.get("text").str.orEmpty() }
    }?.takeIf { it.isNotBlank() }

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    fun parse(body: String): JsonObject? = runCatching { json.parseToJsonElement(body) }.getOrNull().obj

    /** Visits every object under [el] with the key it sits under, depth first, in document order. */
    fun walk(el: JsonElement?, visit: (String, JsonObject) -> Unit) {
        val stack = ArrayDeque<Pair<String, JsonElement>>()
        el?.let { stack.addLast("" to it) }
        while (stack.isNotEmpty()) {
            val (key, cur) = stack.removeLast()
            when (cur) {
                is JsonObject -> { visit(key, cur); cur.entries.reversed().forEach { (k, v) -> stack.addLast(k to v) } }
                is JsonArray -> cur.reversed().forEach { stack.addLast(key to it) }
                else -> Unit
            }
        }
    }
}

private val JsonElement?.obj: JsonObject? get() = this as? JsonObject
private val JsonElement?.arr: JsonArray? get() = this as? JsonArray
private val JsonElement?.str: String? get() = (this as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull
