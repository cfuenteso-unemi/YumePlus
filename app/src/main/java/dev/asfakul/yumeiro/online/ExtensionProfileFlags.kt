/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.online

import org.json.JSONObject

/**
 * r63 item 7 (owner: "no shared data between profiles, ever"): an extension's on/off and auto-update switches are the
 * profile's own. `extensions/state.json` keeps one list of installed extensions (the files are shared, ownership is
 * [dev.asfakul.yumeiro.profiles.ProfileScope]'s); the main profile's switches stay in that list (nothing moves on
 * update) and every other profile's switches are kept under `flagsBy.<profile id>.<key>`. A profile without its own
 * entry for an extension sees the main profile's switches (the clone it was made from).
 */
internal object ExtensionProfileFlags {
    /** Switches of one extension: on/off, auto-update. */
    data class Flags(val enabled: Boolean, val autoUpdate: Boolean)

    fun parse(o: JSONObject?): MutableMap<String, Map<String, Flags>> {
        val out = mutableMapOf<String, Map<String, Flags>>()
        o ?: return out
        o.keys().forEach { id ->
            val p = o.optJSONObject(id) ?: return@forEach
            out[id] = p.keys().asSequence().mapNotNull { k -> p.optJSONObject(k)?.let { k to Flags(it.optBoolean("e", true), it.optBoolean("a", true)) } }.toMap()
        }
        return out
    }

    fun toJson(all: Map<String, Map<String, Flags>>): JSONObject = JSONObject().apply {
        all.forEach { (id, m) -> put(id, JSONObject().apply { m.forEach { (k, f) -> put(k, JSONObject().put("e", f.enabled).put("a", f.autoUpdate)) } }) }
    }

    /** The profile's view of [list]: its own switches where it has them. */
    fun applyTo(list: List<InstalledExtension>, mine: Map<String, Flags>?): List<InstalledExtension> =
        if (mine.isNullOrEmpty()) list else list.map { e -> mine[e.key]?.let { e.copy(enabled = it.enabled, autoUpdate = it.autoUpdate) } ?: e }

    /** The profile's switches as they are now. */
    fun of(list: List<InstalledExtension>): Map<String, Flags> = list.associate { it.key to Flags(it.enabled, it.autoUpdate) }

    /** [list] as written to the shared list: the main profile's switches ([base]) where known. */
    fun withBase(list: List<InstalledExtension>, base: Map<String, Flags>): List<InstalledExtension> =
        list.map { e -> base[e.key]?.let { e.copy(enabled = it.enabled, autoUpdate = it.autoUpdate) } ?: e }
}
