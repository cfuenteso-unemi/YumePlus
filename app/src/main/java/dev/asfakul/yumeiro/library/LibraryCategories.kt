/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.library

import android.content.Context
import dev.asfakul.yumeiro.online.OnlineBookmarks
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Video, manga and novel categories, kept apart and per profile. Six default categories (Favorites, Watching,
 * Completed, On Hold, Planning, Dropped) that can be renamed and reordered, plus the person's own ones. Legacy
 * shared Reading categories are split by title-key prefix the first time each new library is opened.
 *
 * Video defaults are the title's saved status and Favorite mark; manga and novel memberships are stored separately.
 * Pure rules in [Data]; per-profile files and legacy migration in [Store].
 */
object LibraryCategories {
    enum class Domain(val file: String) {
        VIDEO("library_categories_video.json"),
        MANGA("library_categories_manga.json"),
        NOVEL("library_categories_novel.json"),
    }

    private const val LEGACY_READING_FILE = "library_categories_reading.json"

    /** The six defaults, in their first order. [status]: the saved video status they stand for (Favorites: none). */
    enum class Builtin(val id: String, val status: OnlineBookmarks.Status?) {
        FAVORITES("fav", null),
        WATCHING("watching", OnlineBookmarks.Status.WATCHING),
        COMPLETED("completed", OnlineBookmarks.Status.COMPLETED),
        ON_HOLD("on_hold", OnlineBookmarks.Status.ON_HOLD),
        PLANNING("planning", OnlineBookmarks.Status.PLAN),
        DROPPED("dropped", OnlineBookmarks.Status.DROPPED);

        companion object {
            fun of(id: String): Builtin? = entries.firstOrNull { it.id == id }
            fun ofStatus(s: OnlineBookmarks.Status): Builtin? = entries.firstOrNull { it.status == s }
        }
    }

    /** [name] null: the default's own (translated) name. Custom ids start with "c". */
    data class Category(val id: String, val name: String?) {
        val builtin: Builtin? get() = Builtin.of(id)
    }

    /** The All tab's id in [Data.hidden]. */
    const val ALL = "all"

    const val MAX_NAME = 40
    const val MAX_CUSTOM = 50

    enum class Problem { BLANK, TOO_LONG, TAKEN, TOO_MANY }

    data class Data(
        val categories: List<Category> = Builtin.entries.map { Category(it.id, null) },
        /** Item key → categories it was assigned here (custom ones; all defaults on reading libraries). */
        val members: Map<String, Set<String>> = emptyMap(),
        val nextId: Int = 1,
        /** r44 #85: the defaults (and [ALL]) the person removed from the tabs; their titles stay in the library. */
        val hidden: Set<String> = emptySet(),
        val defaultId: String? = null,
    ) {
        private fun ids() = categories.map { it.id }.toSet()

        /** The categories shown as tabs and in Set categories. */
        val visible: List<Category> get() = categories.filter { it.id !in hidden }

        /** The All tab is shown. */
        val showAll: Boolean get() = ALL !in hidden

        /** Tabs left: at least one always stays. */
        private fun tabs() = visible.size + if (showAll) 1 else 0

        /** [id] can be removed now (it is shown and is not the last tab). */
        fun canRemove(id: String): Boolean = tabs() > 1 && (if (id == ALL) showAll else visible.any { it.id == id })

        /**
         * r44 #85: removes tab [id]. A custom category is deleted; a default or All is only taken off the tabs (its
         * titles keep their status / marks and come back with [restoreRemoved]).
         */
        fun removeTab(id: String): Data {
            if (!canRemove(id)) return this
            val c = categories.firstOrNull { it.id == id }
            return if (c != null && c.builtin == null) delete(id) else copy(hidden = hidden + id)
        }

        fun restoreRemoved(): Data = copy(hidden = emptySet())

        /** The tab to show for [id]: it when shown, else All, else the first shown category. */
        fun tabFor(id: String?): String? = when {
            id != null && visible.any { it.id == id } -> id
            showAll -> null
            else -> visible.firstOrNull()?.id
        }

        /** Every default is always there (an old or broken file gets the missing ones at the end). */
        fun repaired(): Data {
            val have = categories.distinctBy { it.id }
            val missing = Builtin.entries.filter { b -> have.none { it.id == b.id } }.map { Category(it.id, null) }
            val all = have + missing
            val known = all.map { it.id }.toSet()
            val shown = hidden.filterTo(LinkedHashSet()) { it == ALL || it in known }
            // never no tab at all: a broken file that hides everything shows All again
            val keep = if (shown.contains(ALL) && all.all { it.id in shown }) shown - ALL else shown
            return copy(defaultId = defaultId?.takeIf { it in known && it !in keep }, categories = all, members = members.mapValues { (_, v) -> v.filterTo(LinkedHashSet()) { it in known } }.filterValues { it.isNotEmpty() }, hidden = keep)
        }

        /** Why [name] can't be used for a category ([except]: the one being renamed), or null when it can. */
        fun problem(name: String, labels: (Category) -> String, except: String? = null): Problem? {
            val n = name.trim()
            if (n.isEmpty()) return Problem.BLANK
            if (n.length > MAX_NAME) return Problem.TOO_LONG
            if (categories.any { it.id != except && labels(it).trim().equals(n, ignoreCase = true) }) return Problem.TAKEN
            if (except == null && categories.count { it.builtin == null } >= MAX_CUSTOM) return Problem.TOO_MANY
            return null
        }

        fun create(name: String, labels: (Category) -> String): Pair<Data, Category?> {
            if (problem(name, labels) != null) return this to null
            val c = Category("c$nextId", name.trim())
            return copy(categories = categories + c, nextId = nextId + 1) to c
        }

        fun rename(id: String, name: String, labels: (Category) -> String): Data {
            if (id !in ids() || problem(name, labels, except = id) != null) return this
            return copy(categories = categories.map { if (it.id == id) it.copy(name = name.trim()) else it })
        }

        /** Moves category [id] by [by] places (−1 up, +1 down), clamped. */
        fun move(id: String, by: Int): Data {
            val i = categories.indexOfFirst { it.id == id }
            if (i < 0) return this
            // r44 #85: steps over removed categories (the arrows move among the shown ones)
            val shown = visible
            val v = shown.indexOfFirst { it.id == id }
            val j = if (v < 0) (i + by).coerceIn(0, categories.lastIndex)
                else categories.indexOfFirst { it.id == shown[(v + by).coerceIn(0, shown.lastIndex)].id }
            if (i == j) return this
            val list = categories.toMutableList()
            list.add(j, list.removeAt(i))
            return copy(categories = list)
        }

        /** Deletes custom category [id] (the defaults stay); its titles stay in the library. */
        fun delete(id: String): Data {
            val c = categories.firstOrNull { it.id == id } ?: return this
            if (c.builtin != null) return this
            return copy(defaultId = defaultId?.takeUnless { it == id }, categories = categories - c, members = members.mapValues { (_, v) -> v - id }.filterValues { it.isNotEmpty() })
        }

        fun of(item: String): Set<String> = members[item].orEmpty()

        /** Puts [item] in exactly [ids] (unknown ids ignored). */
        fun assign(item: String, ids: Set<String>): Data {
            val keep = ids.filterTo(LinkedHashSet()) { it in ids() }
            return copy(members = if (keep.isEmpty()) members - item else members + (item to keep))
        }

        fun add(item: String, id: String): Data = assign(item, of(item) + id)
        fun remove(item: String, id: String): Data = assign(item, of(item) - id)

        /** The titles gone from the library leave their categories too. */
        fun prune(alive: Set<String>): Data = copy(members = members.filterKeys { it in alive })
    }

    // region video: defaults are the bookmark's status / Favorite mark

    /** Category ids [b] is in on the Video side. */
    fun videoIds(d: Data, b: OnlineBookmarks.Bookmark): Set<String> = buildSet {
        if (b.favorite) add(Builtin.FAVORITES.id)
        Builtin.ofStatus(b.status)?.let { add(it.id) }
        addAll(d.of(b.key).filter { Builtin.of(it) == null })
    }

    /** Video titles in category [id] (null = All), in [list] order. */
    fun videoIn(d: Data, list: List<OnlineBookmarks.Bookmark>, id: String?): List<OnlineBookmarks.Bookmark> =
        if (id == null) list else list.filter { id in videoIds(d, it) }

    /**
     * What a Video "Set categories" pick changes. A title has one status, so the picked status default wins (the
     * first in [picked] order); none picked = no status (the title stays while it is a Favorite or in a list).
     */
    data class VideoPick(val status: OnlineBookmarks.Status, val favorite: Boolean, val custom: Set<String>)

    fun videoPick(picked: List<String>): VideoPick {
        val status = picked.firstNotNullOfOrNull { Builtin.of(it)?.status } ?: OnlineBookmarks.Status.NONE
        return VideoPick(status, Builtin.FAVORITES.id in picked, picked.filterTo(LinkedHashSet()) { Builtin.of(it) == null })
    }

    // endregion

    /** Reading titles in category [id] (null = All). */
    fun <T> readingIn(d: Data, list: List<T>, key: (T) -> String, id: String?): List<T> =
        if (id == null) list else list.filter { id in d.of(key(it)) }

    // region files

    fun encode(d: Data): String = JSONObject()
        .put("v", 1).put("next", d.nextId).put("default", d.defaultId)
        .put("cats", JSONArray().apply { d.categories.forEach { c -> put(JSONObject().put("id", c.id).apply { c.name?.let { put("name", it) } }) } })
        .put("members", JSONObject().apply { d.members.forEach { (k, v) -> put(k, JSONArray(v.toList())) } })
        .put("hidden", JSONArray(d.hidden.toList()))
        .toString()

    private fun decodeStrict(t: String): Data {
        val o = JSONObject(t)
        val cats = o.optJSONArray("cats")?.let { a ->
            (0 until a.length()).mapNotNull { i -> a.optJSONObject(i)?.let { c -> c.optString("id").takeIf { it.isNotBlank() }?.let { Category(it, c.optString("name").takeIf { n -> c.has("name") && n.isNotBlank() }) } } }
        } ?: emptyList()
        val m = o.optJSONObject("members")
        val members = HashMap<String, Set<String>>()
        m?.keys()?.forEach { k -> m.optJSONArray(k)?.let { a -> members[k] = (0 until a.length()).map { a.optString(it) }.filterTo(LinkedHashSet()) { it.isNotBlank() } } }
        val hidden = o.optJSONArray("hidden")?.let { a -> (0 until a.length()).map { a.optString(it) }.filterTo(LinkedHashSet()) { it.isNotBlank() } }.orEmpty()
        return Data(cats, members, o.optInt("next", 1).coerceAtLeast(1), hidden, o.optString("default").ifBlank { null }).repaired()
    }

    fun decode(t: String): Data = runCatching { decodeStrict(t) }.getOrDefault(Data())

    /** The open profile's categories per domain (read once per profile), written atomically with SafeJsonFile. */
    object Store {
        private val flows = Domain.entries.associateWith { MutableStateFlow(Data()) }
        private val loadedFor = HashMap<Domain, String>()

        fun state(domain: Domain): StateFlow<Data> = flows.getValue(domain).asStateFlow()

        private fun file(c: Context, domain: Domain): File = dev.asfakul.yumeiro.profiles.Profiles.file(c, domain.file)
        private fun bakFile(file: File): File = File(file.parentFile, file.name + ".bak")

        private fun persist(file: File, data: Data) {
            runCatching {
                val encoded = encode(data)
                dev.asfakul.yumeiro.data.SafeJsonFile.write(file, encoded)
                if (data.categories.any { it.builtin == null } || data.members.isNotEmpty()) {
                    dev.asfakul.yumeiro.data.SafeJsonFile.write(bakFile(file), encoded)
                }
            }.onFailure { android.util.Log.w("LibraryCategories", "save ${file.name}", it) }
        }

        /** Reads the open profile's file (disk: call off the main thread; cheap when already read). */
        @Synchronized
        fun ensureLoaded(c: Context, domain: Domain) {
            val id = dev.asfakul.yumeiro.profiles.Profiles.currentId(c)
            if (loadedFor[domain] == id) return
            val f = file(c, domain)
            val main = dev.asfakul.yumeiro.data.SafeJsonFile.read(f, ::decodeStrict)
            val fromBak = if (main.value == null) dev.asfakul.yumeiro.data.SafeJsonFile.read(bakFile(f), ::decodeStrict).value else null
            val resolved = main.value ?: fromBak
            flows.getValue(domain).value = if (resolved != null) {
                if (main.recoveredFrom != null || fromBak != null) persist(f, resolved)
                resolved
            } else if (domain == Domain.MANGA || domain == Domain.NOVEL) {
                val legacy = dev.asfakul.yumeiro.profiles.Profiles.file(c, LEGACY_READING_FILE)
                val migrated = if (legacy.isFile) runCatching {
                    val text = legacy.readText()
                    JSONObject(text)
                    val prefix = if (domain == Domain.MANGA) "m:" else "n:"
                    decode(text).let { data -> data.copy(members = data.members.filterKeys { it.startsWith(prefix) }) }
                }.getOrNull() else null
                if (migrated != null) { persist(f, migrated); migrated } else Data()
            } else Data()
            loadedFor[domain] = id
        }

        @Synchronized
        fun update(c: Context, domain: Domain, change: (Data) -> Data) {
            ensureLoaded(c, domain)
            val before = flows.getValue(domain).value
            val after = change(before)
            if (after == before) return
            flows.getValue(domain).value = after
            persist(file(c, domain), after)
        }

        /** Applies a Video pick to [b]: its status, Favorite mark and custom lists. */
        fun applyVideo(c: Context, b: OnlineBookmarks.Bookmark, picked: List<String>) {
            val p = videoPick(picked)
            // Status first, then the mark, without the poster toggles' "nothing left: remove" rule (the sheet never
            // saves an empty pick; Remove from library is its own action).
            if (p.status != b.status) OnlineBookmarks.setStatus(c, b.api, b.url, p.status)
            if (p.favorite != b.favorite) OnlineBookmarks.setFavorite(c, b.api, b.url, p.favorite)
            update(c, Domain.VIDEO) { it.assign(b.key, p.custom) }
        }

        @Synchronized
        internal fun resetForTests() { loadedFor.clear(); flows.values.forEach { it.value = Data() } }
    }

    // endregion
}
