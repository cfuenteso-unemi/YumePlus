/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.sources.servers

import android.content.Context
import com.lagradost.cloudstream3.MainPageData
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.l10n.tr
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/**
 * r72 item 47: the Home rows of one Jellyfin or Emby server. The row list must be known before any row loads, so
 * the server's video libraries and whether it has Live TV channels are kept per server and refreshed each time the
 * Libraries row loads (Jellyfin 12 gives the Live TV and Playlists views new ids once, so nothing is kept forever).
 */
object JellyfinLayout {
    @Serializable
    data class Library(val id: String, val name: String)

    @Serializable
    data class Layout(val libraries: List<Library> = emptyList(), val liveTv: Boolean = false)

    private const val PREFS = "yu_jf_layout"
    private val json = Json { ignoreUnknownKeys = true }

    /** Library kinds that hold videos; music, books, photos, playlists and the Live TV view get no row of their own. */
    private val VIDEO_LIBRARIES = setOf("movies", "tvshows", "homevideos", "musicvideos", "mixed", "folders", "")

    /** Video libraries from a `/Users/{id}/Views` answer, in the server's order. */
    fun librariesFrom(views: List<JsonObject>): List<Library> = views.mapNotNull { v ->
        val type = (v["CollectionType"] as? JsonPrimitive)?.contentOrNull.orEmpty().lowercase()
        val id = (v["Id"] as? JsonPrimitive)?.contentOrNull ?: return@mapNotNull null
        val name = (v["Name"] as? JsonPrimitive)?.contentOrNull ?: return@mapNotNull null
        if (type in VIDEO_LIBRARIES) Library(id, name) else null
    }

    /** Continue watching, Recently added, one row per library, Collections, Playlists, Live TV, then Libraries. */
    fun rows(layout: Layout): List<MainPageData> = buildList {
        add(MainPageData(tr(R.string.continue_watching, "Continue watching"), "resume"))
        add(MainPageData(tr(R.string.recently_added, "Recently added"), "latest"))
        layout.libraries.forEach { add(MainPageData(it.name, "view:" + it.id)) }
        add(MainPageData(tr(R.string.r72_jf_collections, "Collections"), "collections"))
        add(MainPageData(tr(R.string.playlists, "Playlists"), "playlists"))
        if (layout.liveTv) add(MainPageData(tr(R.string.live_tv, "Live TV"), "livetv"))
        add(MainPageData("Libraries", "views"))
    }

    fun load(context: Context, serverId: String): Layout =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(serverId, null)
            ?.let { runCatching { json.decodeFromString(Layout.serializer(), it) }.getOrNull() } ?: Layout()

    fun save(context: Context, serverId: String, layout: Layout) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(serverId, json.encodeToString(Layout.serializer(), layout)).apply()
    }

    fun forget(context: Context, serverId: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(serverId).apply()
    }
}
