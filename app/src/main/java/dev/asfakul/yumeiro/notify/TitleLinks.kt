/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.notify

import android.content.Context
import dev.asfakul.yumeiro.online.OnlineBookmarks
import dev.asfakul.yumeiro.online.OnlineItem
import dev.asfakul.yumeiro.sources.manga.MangaLibrary
import dev.asfakul.yumeiro.sources.novel.NovelLibrary
import dev.asfakul.yumeiro.ui.navigation.Screen

/**
 * r53 item 23: "A new chapter is out. Tap to read." (and "Tap to watch") opened only the inbox: the notification had
 * no target. A notification now carries `open:<kind>:<library key>`; the key is looked up in this profile's own
 * library when tapped (never a raw URL from outside), so an old or foreign link can at worst open the inbox.
 */
object TitleLinks {
    private const val PREFIX = "open:"

    fun manga(key: String) = "${PREFIX}m:$key"
    fun novel(key: String) = "${PREFIX}n:$key"
    fun online(key: String) = "${PREFIX}o:$key"

    fun isTitleLink(link: String?): Boolean = link != null && link.length < 2000 && link.startsWith(PREFIX) && link.getOrNull(PREFIX.length + 1) == ':'

    /** Where a tapped title link goes: a page route (manga, novel) or an online title. */
    sealed interface Target {
        data class Route(val route: String) : Target
        data class Online(val item: OnlineItem) : Target
    }

    /** Null when the title is no longer in the library (the caller opens the inbox). */
    fun resolve(c: Context, link: String): Target? {
        if (!isTitleLink(link)) return null
        val kind = link[PREFIX.length]
        val key = link.substring(PREFIX.length + 2)
        return when (kind) {
            'm' -> {
                MangaLibrary.load(c)
                MangaLibrary.entries.value.firstOrNull { it.key == key }
                    ?.let { Target.Route(Screen.MangaTitle.route(it.providerId, it.url, it.title, it.cover)) }
                    ?: dev.asfakul.yumeiro.sources.manga.MangaOffline.queuedTitle(c, key)
                        ?.let { Target.Route(Screen.MangaTitle.route(it.providerId, it.url, it.title, it.cover)) }
                    ?: dev.asfakul.yumeiro.sources.manga.MangaOffline.list(c)
                        .firstOrNull { "${it.providerId}|${it.mangaUrl}" == key }
                        ?.let { Target.Route(Screen.MangaTitle.route(it.providerId, it.mangaUrl, it.mangaTitle, null)) }
            }
            'n' -> {
                NovelLibrary.ensureLoaded(c)
                NovelLibrary.entries.value[key]?.let { Target.Route(Screen.NovelTitle.route(it.pluginId, it.path, it.name, it.cover)) }
            }
            'o' -> {
                OnlineBookmarks.ensureLoaded(c)
                OnlineBookmarks.items.value.firstOrNull { it.key == key }?.let { Target.Online(it.toItem()) }
            }
            else -> null
        }
    }
}
