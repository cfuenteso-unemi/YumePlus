/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.fork

import dev.asfakul.yumeiro.cache.DataCache
import dev.asfakul.yumeiro.cache.OnlineCodec
import dev.asfakul.yumeiro.online.OnlineItem
import dev.asfakul.yumeiro.sources.manga.MangaItem
import dev.asfakul.yumeiro.sources.novel.NovelItem
import org.json.JSONArray
import org.json.JSONObject

internal sealed interface ExploreLatestItems {
    data class Video(val items: List<OnlineItem>) : ExploreLatestItems
    data class Manga(val items: List<MangaItem>) : ExploreLatestItems
    data class Novel(val items: List<NovelItem>) : ExploreLatestItems
}

internal object ExploreLatestFeedCache {
    private const val NAMESPACE = "explore_latest"
    private const val FRESH_MS = 15 * 60 * 1000L

    fun read(source: ExploreFeedSource): ExploreLatestItems? =
        DataCache.read(NAMESPACE, source.key, FRESH_MS)?.let { decode(source, it) }

    fun write(source: ExploreFeedSource, items: ExploreLatestItems) {
        DataCache.write(NAMESPACE, source.key, encode(source, items))
    }

    internal fun encode(source: ExploreFeedSource, items: ExploreLatestItems): String {
        val json = JSONObject().put("kind", source.sourceKind)
        when (items) {
            is ExploreLatestItems.Video -> json.put("items", JSONArray(OnlineCodec.items(items.items)))
            is ExploreLatestItems.Manga -> json.put(
                "items",
                JSONArray(items.items.map { JSONObject().put("id", it.providerId).put("url", it.url).put("title", it.title).put("cover", it.cover) }),
            )
            is ExploreLatestItems.Novel -> json.put(
                "items",
                JSONArray(items.items.map { JSONObject().put("id", it.pluginId).put("path", it.path).put("name", it.name).put("cover", it.cover) }),
            )
        }
        return json.toString()
    }

    internal fun decode(source: ExploreFeedSource, text: String): ExploreLatestItems? = runCatching {
        val json = JSONObject(text)
        if (json.optString("kind") != source.sourceKind) return null
        val items = json.getJSONArray("items")
        when (source.sourceKind) {
            "VIDEO", "STREAMING" -> ExploreLatestItems.Video(OnlineCodec.items(items.toString()) ?: return null)
            "MANGA" -> ExploreLatestItems.Manga((0 until items.length()).map { i ->
                val item = items.getJSONObject(i)
                MangaItem(item.getString("id"), item.getString("url"), item.getString("title"), item.optString("cover").ifBlank { null })
            })
            "NOVELS" -> ExploreLatestItems.Novel((0 until items.length()).map { i ->
                val item = items.getJSONObject(i)
                NovelItem(item.getString("id"), item.getString("name"), item.getString("path"), item.optString("cover").ifBlank { null })
            })
            else -> null
        }
    }.getOrNull()
}
