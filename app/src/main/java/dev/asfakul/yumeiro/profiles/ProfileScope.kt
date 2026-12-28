/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.profiles

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * F-19-EXT: which profiles have an installed extension or an added repository. The files stay shared
 * (one download, one update), but each profile only sees, loads and updates its own; removing one in a
 * profile keeps it for the others and deletes the file only when no profile has it any more.
 *
 * Rules (pure, see [Table]):
 * - First use of a store: everything installed then belongs to every profile that exists then (nothing
 *   disappears on update); profiles made later start empty.
 * - A key with no record (for example from a restored backup) belongs to the profile that sees it first.
 * - Removing a profile removes what only it had (like the rest of its data): such entries are dropped at
 *   the next load and their files deleted then.
 *
 * Stored in filesDir/profile_scope.json (app-wide, written atomically).
 *
 * r62 item 7 (owner: "Show videos from lists only 5 extensions on profiles 2, 3, 5, 6, 7 with 400+ installed"):
 * since r41 a profile made later started with no extension of its own, and the r41 migration gave everything
 * installed before to the main profile only, so every other profile saw just the built-in sources (about 5 rows).
 * r62 then made each new profile a clone of the main profile's sources (superseded by 22-Dec item 21 below).
 *
 * 22-Dec item 21 (owner: "every new profile must be a fresh instance, exactly like Yumeiro after a first install"):
 * this replaces the r62 clone. A new or reset profile starts with no extension, repository, add-on or plugin; it
 * sees only what it installs itself. A key with no record (installed by code that did not claim it) now belongs to
 * the profile that sees it first (the one it was installed in) instead of every profile, which leaked one
 * profile's extensions into the others. Clones recorded before this and not applied yet are dropped ([V4]);
 * what a profile already has stays its own.
 *
 * r41 item 57: on again. From r37 to r40 it was off (r37 item 9), so everything installed then has no record and
 * showed in every profile. The first load after the update ([Table.owned], once per store) gives such keys to the
 * main profile only; afterwards each profile keeps its own set. The file is still shared, so installing the same
 * extension in another profile does not download it again.
 */
object ProfileScope {
    const val EXTENSIONS = "cs_ext"
    const val REPOSITORIES = "cs_repo"
    // F-19-EXT-2: the other source ecosystems, same rules.
    const val STREMIO = "stremio"
    const val JS_REPOS = "js_repo"
    const val JS_SOURCES = "js_src"
    const val SCRIPT_REPOS = "eco_repo"
    const val SCRIPT_PLUGINS = "eco_ext"
    const val TACHI_REPOS = "tachi_repo"
    const val TACHI_EXTENSIONS = "tachi_ext"
    // NOVEL-1: LNReader novel plugins, same rules.
    const val NOVEL_REPOS = "novel_repo"
    const val NOVEL_PLUGINS = "novel_ext"
    // Item 33 (r54): websites added as sources, same rules.
    const val WEBSITES = "web_src"
    internal const val FILE = "profile_scope.json"

    /** Pure ownership table of one store. Owners per key; [init] = the first-use seed has run. */
    data class Table(
        val init: Boolean = false,
        val owners: Map<String, Set<String>> = emptyMap(),
        val v2: Boolean = false,
    ) {
        /**
         * r41 item 57, once per store: keys in [keys] with no record (installed while scoping was off) belong to
         * [main] only. Keys that already have owners keep them. A key with no record seen after this belongs to
         * everyone again (for example a restored backup), as before.
         */
        fun owned(keys: Collection<String>, main: String): Table =
            if (v2) this else Table(true, owners + keys.filter { it !in owners }.associateWith { setOf(main) }, true)

        /** First use: every key in [keys] belongs to every profile in [profiles]. */
        fun seeded(keys: Collection<String>, profiles: Collection<String>): Table =
            if (init) this else copy(init = true, owners = owners + keys.filter { it !in owners }.associateWith { profiles.toSet() })

        fun visible(key: String, profile: String): Boolean = owners[key]?.contains(profile) ?: true

        fun claim(key: String, profile: String): Table = copy(owners = owners + (key to (owners[key].orEmpty() + profile)))

        /** [profile] no longer has [key]; [allProfiles] materialises a key that had no record (= everyone). */
        fun release(key: String, profile: String, allProfiles: Collection<String>): Table {
            val now = (owners[key] ?: allProfiles.toSet()) - profile
            return copy(owners = owners + (key to now))
        }

        /** True when some profile other than [profile] still has [key] after [release]. */
        fun keptByOthers(key: String): Boolean = owners[key]?.isNotEmpty() ?: true

        fun forget(key: String): Table = copy(owners = owners - key)

        /** [profile] is gone; keys only it had are left with no owner ([orphan]). */
        fun dropProfile(profile: String): Table = copy(owners = owners.mapValues { (_, o) -> o - profile })

        /** Nobody has [key] any more (its profile was removed): drop the entry and its file. */
        fun orphan(key: String): Boolean = owners[key]?.isEmpty() == true

        fun toJson(): JSONObject = JSONObject().put("init", init).put("v2", v2).put("owners", JSONObject().apply {
            owners.forEach { (k, v) -> put(k, JSONArray(v.sorted())) }
        })

        companion object {
            fun fromJson(o: JSONObject?): Table {
                if (o == null) return Table()
                val owners = o.optJSONObject("owners")
                val map = HashMap<String, Set<String>>()
                owners?.keys()?.forEach { k -> owners.optJSONArray(k)?.let { a -> map[k] = (0 until a.length()).map { a.optString(it) }.filter { it.isNotBlank() }.toSet() } }
                return Table(o.optBoolean("init"), map, o.optBoolean("v2"))
            }
        }
    }

    private val tables = HashMap<String, Table>()
    @Volatile private var loaded = false

    /** 22-Dec item 21: the r62 clones were dropped (a new profile starts empty). Keys starting with "_" are not stores. */
    private const val CLONES = "_clones"
    private const val V4 = "_v4"

    /**
     * r41 item 57: each profile has its own extensions, add-ons, plugins and repositories (r37 item 9 had turned
     * this off, so one profile's sources showed in every other). "Show videos from" lists all of the profile's own.
     */
    fun enabled(): Boolean = true

    private fun file(context: Context) = File(context.applicationContext.filesDir, FILE)

    @Synchronized
    private fun load(context: Context) {
        if (loaded) return
        val o = runCatching { file(context).takeIf { it.isFile }?.readText()?.let(::JSONObject) }.getOrNull()
        tables.clear()
        o?.keys()?.forEach { k -> if (!k.startsWith("_")) tables[k] = Table.fromJson(o.optJSONObject(k)) }
        loaded = true
        // 22-Dec item 21: pending r62 clones are not applied any more; write once without them.
        if (o != null && (o.has(CLONES) || !o.optBoolean(V4))) save(context)
    }

    @Synchronized
    private fun save(context: Context) {
        val o = JSONObject(); tables.forEach { (k, t) -> o.put(k, t.toJson()) }
        o.put(V4, true)
        val f = file(context); val tmp = File(f.parentFile, "$FILE.tmp")
        tmp.writeText(o.toString())
        if (!tmp.renameTo(f)) { f.delete(); tmp.renameTo(f) }
    }

    @Synchronized
    private fun update(context: Context, store: String, change: (Table) -> Table): Table {
        load(context)
        val next = change(tables[store] ?: Table())
        if (next != tables[store]) { tables[store] = next; save(context) }
        return next
    }

    private fun profileIds(context: Context) = Profiles.all(context).map { it.id }

    /**
     * Splits [items] into the current profile's (first) and the other profiles' (second); items of a
     * removed profile are in neither (the caller drops them, so their files are cleaned up). Seeds the
     * store on first use.
     */
    fun <T> split(context: Context, store: String, items: List<T>, key: (T) -> String): Pair<List<T>, List<T>> {
        if (!enabled()) return items to emptyList()
        val me = Profiles.currentId(context)
        // r41 item 57: a store first seen now is seeded for the main profile only (see [Table.owned]).
        var t = update(context, store) { it.owned(items.map(key), Profiles.DEFAULT) }
        // 22-Dec item 21: a key with no record is the open profile's (where it was installed), not everyone's.
        val unrecorded = items.map(key).filter { it !in t.owners }
        if (unrecorded.isNotEmpty()) t = update(context, store) { tb -> unrecorded.fold(tb) { acc, k -> acc.claim(k, me) } }
        val gone = items.map(key).filter { t.orphan(it) }
        if (gone.isNotEmpty()) t = update(context, store) { tb -> gone.fold(tb) { acc, k -> acc.forget(k) } }
        return items.filter { key(it) !in gone }.partition { t.visible(key(it), me) }
    }

    /** [split] plus the items of a removed profile (third): the caller deletes them and their files. */
    fun <T> splitAll(context: Context, store: String, items: List<T>, key: (T) -> String): Triple<List<T>, List<T>, List<T>> {
        val (mine, others) = split(context, store, items, key)
        val kept = (mine + others).map(key).toHashSet()
        return Triple(mine, others, items.filter { key(it) !in kept })
    }

    fun claim(context: Context, store: String, key: String) {
        if (!enabled()) return
        val me = Profiles.currentId(context)
        update(context, store) { it.claim(key, me) }
    }

    /** The current profile drops [key]. Returns true when another profile still has it (keep the file). */
    fun release(context: Context, store: String, key: String): Boolean {
        if (!enabled()) return false
        val me = Profiles.currentId(context)
        val t = update(context, store) { it.release(key, me, profileIds(context)) }
        val kept = t.keptByOthers(key)
        if (!kept) update(context, store) { it.forget(key) }
        return kept
    }

    /** Called when a profile is deleted: what only it had is dropped at the next load. */
    @Synchronized
    fun dropProfile(context: Context, id: String) {
        load(context)
        tables.keys.toList().forEach { store -> tables[store] = tables.getValue(store).dropProfile(id) }
        save(context)
    }

    /**
     * [id] is reset. 22-Dec item 21: it loses every extension, repository, add-on and plugin of its own (a file
     * nobody else has goes at the next load) and starts empty, like a new install; other profiles keep theirs.
     */
    @Synchronized
    fun resetProfile(context: Context, id: String) {
        load(context)
        tables.keys.toList().forEach { store -> tables[store] = tables.getValue(store).clearProfile(id) }
        save(context)
    }

    /** Reset centre "Remove all extensions and sources" with more than one profile: [id] owns nothing any more. */
    @Synchronized
    fun removeAllOf(context: Context, id: String) = resetProfile(context, id)

    /** r62: the keys [profile] has in [store] (tests, the isolation audit). */
    @Synchronized
    fun keysOf(context: Context, store: String, profile: String): Set<String> {
        load(context)
        return (tables[store] ?: return emptySet()).keysOf(profile)
    }

    /** r44 N3: the keys of every store that [profile] has (for a backup made from it). */
    fun ownedBy(context: Context, profile: String): Map<String, List<String>> {
        load(context)
        return synchronized(this) { tables.mapValues { (_, t) -> t.owners.filterValues { profile in it }.keys.sorted() }.filterValues { it.isNotEmpty() } }
    }

    /** r44 N3: a restored profile backup's extensions become the open profile's (only, when new here). */
    fun adopt(context: Context, owned: Map<String, List<String>>) {
        val me = Profiles.currentId(context)
        owned.forEach { (store, keys) -> update(context, store) { t -> keys.fold(t) { acc, k -> acc.claim(k, me) } } }
    }

    /** Forget the in-memory copy only (a process restart). */
    internal fun resetMemoryForTests() { synchronized(this) { tables.clear(); loaded = false } }

    internal fun resetForTests(context: Context) { synchronized(this) { tables.clear(); loaded = false }; file(context).delete() }
}

// Operations of a store's table kept outside the class (it keeps its r41 shape).
/** r62: the keys [profile] has (a key with no record belongs to everyone, so it is not listed). */
internal fun ProfileScope.Table.keysOf(profile: String): Set<String> = owners.filterValues { profile in it }.keys

/** [profile] is reset: it has nothing here. */
internal fun ProfileScope.Table.clearProfile(profile: String): ProfileScope.Table = copy(owners = owners.mapValues { (_, o) -> o - profile })
