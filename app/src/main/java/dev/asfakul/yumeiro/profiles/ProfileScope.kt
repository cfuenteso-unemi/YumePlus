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
 * - A key with no record (for example from a restored backup) belongs to everyone.
 * - Removing a profile removes what only it had (like the rest of its data): such entries are dropped at
 *   the next load and their files deleted then.
 *
 * Stored in filesDir/profile_scope.json (app-wide, written atomically).
 *
 * r62 item 7 (owner: "Show videos from lists only 5 extensions on profiles 2, 3, 5, 6, 7 with 400+ installed"):
 * since r41 a profile made later started with no extension of its own, and the r41 migration gave everything
 * installed before to the main profile only, so every other profile saw just the built-in sources (about 5 rows).
 * Each profile is now a complete clone when it is made: it starts with every extension, repository, add-on and
 * plugin the main profile has at that moment, then lives on its own (installing, removing or updating in one
 * profile never touches another's list). [CLONES] records "profile <- source" and every store applies it the
 * first time it is loaded after that ([Table.cloned]), so a store that was not loaded yet still gets it.
 * Profiles that already exist and own nothing in a store get the same clone once ([V3], the repair for the bug).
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
        /** r62: profiles whose clone ([CLONES]) was applied to this store. */
        val cloned: Set<String> = emptySet(),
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
        }).apply { if (cloned.isNotEmpty()) put("cl", JSONArray(cloned.sorted())) }

        companion object {
            fun fromJson(o: JSONObject?): Table {
                if (o == null) return Table()
                val owners = o.optJSONObject("owners")
                val map = HashMap<String, Set<String>>()
                owners?.keys()?.forEach { k -> owners.optJSONArray(k)?.let { a -> map[k] = (0 until a.length()).map { a.optString(it) }.filter { it.isNotBlank() }.toSet() } }
                val cl = o.optJSONArray("cl")?.let { a -> (0 until a.length()).map { a.optString(it) }.filter { it.isNotBlank() }.toSet() }.orEmpty()
                return Table(o.optBoolean("init"), map, o.optBoolean("v2"), cl)
            }
        }
    }

    private val tables = HashMap<String, Table>()
    @Volatile private var loaded = false

    /** r62: one clone to apply: [to] starts with what [from] has; [onlyIfEmpty] = the repair for older profiles. */
    data class Clone(val from: String, val onlyIfEmpty: Boolean)

    /** r62: profile id -> its clone. Kept in the same file under [CLONES] (keys starting with "_" are not stores). */
    private val clones = HashMap<String, Clone>()
    private const val CLONES = "_clones"
    /** r62: the one-time repair for profiles made before r62 was registered. */
    private const val V3 = "_v3"
    private var v3 = false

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
        tables.clear(); clones.clear()
        o?.keys()?.forEach { k -> if (!k.startsWith("_")) tables[k] = Table.fromJson(o.optJSONObject(k)) }
        o?.optJSONObject(CLONES)?.let { c -> c.keys().forEach { id -> c.optJSONObject(id)?.let { j -> clones[id] = Clone(j.optString("from", Profiles.DEFAULT), j.optBoolean("ifEmpty")) } } }
        v3 = o?.optBoolean(V3) == true
        loaded = true
        // r62 item 7: profiles made before r62 that own nothing in a store get the main profile's sources once.
        if (!v3) {
            runCatching { Profiles.all(context) }.getOrDefault(emptyList()).forEach { p ->
                if (p.id != Profiles.DEFAULT && p.id !in clones) clones[p.id] = Clone(Profiles.DEFAULT, onlyIfEmpty = true)
            }
            v3 = true
            save(context)
        }
    }

    /** r62: [store]'s table with every pending clone applied (a clone of a profile that is gone is skipped). */
    private fun withClones(t: Table): Table {
        if (clones.isEmpty()) return t
        var out = t
        clones.forEach { (to, c) -> if (to !in out.cloned) out = out.cloneTo(c.from, to, c.onlyIfEmpty) }
        return out
    }

    @Synchronized
    private fun save(context: Context) {
        val o = JSONObject(); tables.forEach { (k, t) -> o.put(k, t.toJson()) }
        if (clones.isNotEmpty()) o.put(CLONES, JSONObject().apply { clones.forEach { (id, c) -> put(id, JSONObject().put("from", c.from).put("ifEmpty", c.onlyIfEmpty)) } })
        if (v3) o.put(V3, true)
        val f = file(context); val tmp = File(f.parentFile, "$FILE.tmp")
        tmp.writeText(o.toString())
        if (!tmp.renameTo(f)) { f.delete(); tmp.renameTo(f) }
    }

    @Synchronized
    private fun update(context: Context, store: String, change: (Table) -> Table): Table {
        load(context)
        // r62: the clone runs after the change, so the r41 one-time owner migration ([Table.owned]) of a store seen
        // for the first time lands first and the clone then copies what the main profile has.
        val next = withClones(change(tables[store] ?: Table()))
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
        clones.remove(id)
        tables.keys.toList().forEach { store -> tables[store] = tables.getValue(store).dropProfile(id).let { t -> t.copy(cloned = t.cloned - id) } }
        save(context)
    }

    /**
     * r62 item 7: a new profile [to] is a complete clone of [from]'s sources (the main profile by default). Applied to
     * every store now and to stores loaded later ([withClones]).
     */
    @Synchronized
    fun cloneNew(context: Context, to: String, from: String = Profiles.DEFAULT) {
        if (to == from) return
        load(context)
        clones[to] = Clone(from, onlyIfEmpty = false)
        tables.keys.toList().forEach { store -> tables[store] = withClones(tables.getValue(store)) }
        save(context)
    }

    /**
     * r62 item 7: [id] is reset. It loses every extension, repository, add-on and plugin of its own (a file nobody
     * else has goes at the next load). Another profile starts again as a clone of the main profile, as when it was
     * made; the main profile starts with nothing (like a new install).
     */
    @Synchronized
    fun resetProfile(context: Context, id: String) {
        load(context)
        // Pending clones of other profiles land first (they copy what the main profile has before it is reset).
        tables.keys.toList().forEach { store -> tables[store] = withClones(tables.getValue(store)) }
        if (id != Profiles.DEFAULT) clones[id] = Clone(Profiles.DEFAULT, onlyIfEmpty = false) else clones.remove(id)
        tables.keys.toList().forEach { store -> tables[store] = withClones(tables.getValue(store).clearProfile(id)) }
        save(context)
    }

    /**
     * r62 item 7: Reset centre "Remove all extensions and sources" with more than one profile: [id] owns nothing any
     * more and is not cloned again; other profiles keep theirs.
     */
    @Synchronized
    fun removeAllOf(context: Context, id: String) {
        load(context)
        tables.keys.toList().forEach { store -> tables[store] = withClones(tables.getValue(store)) }
        clones.remove(id)
        tables.keys.toList().forEach { store -> tables[store] = tables.getValue(store).let { t -> t.dropProfile(id).copy(cloned = t.cloned + id) } }
        save(context)
    }

    /** r62: the keys [profile] has in [store] (tests, the isolation audit). */
    @Synchronized
    fun keysOf(context: Context, store: String, profile: String): Set<String> {
        load(context)
        val t = withClones(tables[store] ?: return emptySet())
        return t.keysOf(profile)
    }

    /** r44 N3: the keys of every store that [profile] has (for a backup made from it). */
    fun ownedBy(context: Context, profile: String): Map<String, List<String>> {
        load(context)
        return synchronized(this) { tables.mapValues { (_, t) -> withClones(t).owners.filterValues { profile in it }.keys.sorted() }.filterValues { it.isNotEmpty() } }
    }

    /** r44 N3: a restored profile backup's extensions become the open profile's (only, when new here). */
    fun adopt(context: Context, owned: Map<String, List<String>>) {
        val me = Profiles.currentId(context)
        owned.forEach { (store, keys) -> update(context, store) { t -> keys.fold(t) { acc, k -> acc.claim(k, me) } } }
    }

    /** Forget the in-memory copy only (a process restart). */
    internal fun resetMemoryForTests() { synchronized(this) { tables.clear(); clones.clear(); v3 = false; loaded = false } }

    internal fun resetForTests(context: Context) { synchronized(this) { tables.clear(); clones.clear(); v3 = false; loaded = false }; file(context).delete() }
}

// r62 item 7: the clone operations of a store's table (outside the class, which keeps its r41 shape).
/** r62: the keys [profile] has (a key with no record belongs to everyone, so it is not listed). */
internal fun ProfileScope.Table.keysOf(profile: String): Set<String> = owners.filterValues { profile in it }.keys

/**
 * r62 item 7: [to] gets every key [from] has (a complete clone of its sources). With [onlyIfEmpty] (the repair
 * for profiles made before r62) nothing changes when [to] already has something of its own here. Runs once
 * per profile and store.
 */
internal fun ProfileScope.Table.cloneTo(from: String, to: String, onlyIfEmpty: Boolean = false): ProfileScope.Table {
    if (to in cloned) return this
    val skip = onlyIfEmpty && keysOf(to).isNotEmpty()
    val next = if (skip) owners else owners.mapValues { (_, o) -> if (from in o) o + to else o }
    return copy(owners = next, cloned = cloned + to)
}

/** r62: [profile] is reset: it has nothing here and its clone may run again. */
internal fun ProfileScope.Table.clearProfile(profile: String): ProfileScope.Table = copy(owners = owners.mapValues { (_, o) -> o - profile }, cloned = cloned - profile)
