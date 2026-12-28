/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.shorts

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

/**
 * 22-Dec item 84 (and r76 Q3b): which providers feed Shorts, kept per profile.
 *
 * Shorts providers are their own list (owner: "Do NOT mix Shorts providers with regular video extensions"):
 * - [State.members] is the Shorts list, in the person's order (the order is the priority).
 * - A member in [State.only] is a Shorts-only provider: it is left out of every regular video list
 *   ([dev.asfakul.yumeiro.online.ExtensionManager.providers]). A member not in it is in both lists.
 * - [State.off] are members switched off in Shorts (kept in the list, not asked).
 * - [State.pick] is "Show Shorts from": null = all switched-on members, else that one provider.
 *
 * Ids are provider names (the same identity "Show videos from" uses) or "rest:<base>#<provider>" for a REST shorts
 * provider ([RestShortsProviders]). A change is live at once ([version]); no restart.
 */
@Suppress("TooManyFunctions") // store + its pure rules, kept together for testing
object ShortsProviders {
    data class State(
        val members: List<String> = emptyList(),
        val only: Set<String> = emptySet(),
        val off: Set<String> = emptySet(),
        val pick: String? = null,
        val version: Int = 0,
    )

    /** Where an added provider goes (owner F: "Ask: Add to Videos / Shorts / Both"). */
    enum class Placement { VIDEOS, SHORTS, BOTH }

    const val FILE = "shorts_providers"
    private const val KEY = "state"
    @Volatile private var prefs: SharedPreferences? = null
    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    @Synchronized fun init(context: Context) {
        if (prefs != null) return
        val p = context.applicationContext.getSharedPreferences(dev.asfakul.yumeiro.profiles.Profiles.prefsName(context, FILE), Context.MODE_PRIVATE).also { prefs = it }
        _state.value = decode(p.getString(KEY, null))
    }

    private fun save(next: State) {
        val s = next.copy(version = _state.value.version + 1)
        _state.value = s
        prefs?.edit()?.putString(KEY, encode(s))?.apply()
        // Lists built from providers() rebuild (Shorts-only ones leave or join the video lists).
        runCatching { dev.asfakul.yumeiro.online.ExtensionManager.bumpGeneration() }
    }

    /** Puts [id] in Videos, Shorts or both. Videos = out of the Shorts list. */
    fun place(context: Context, id: String, placement: Placement) { init(context); save(placed(_state.value, id, placement)) }

    fun setEnabled(context: Context, id: String, on: Boolean) { init(context); save(enabled(_state.value, id, on)) }

    fun setOrder(context: Context, ids: List<String>) { init(context); save(reordered(_state.value, ids)) }

    /** "Show Shorts from": null = all. */
    fun setPick(context: Context, id: String?) { init(context); save(_state.value.copy(pick = id?.takeIf { it in _state.value.members })) }

    /** Takes [id] out of Shorts (and out of Shorts-only, so it is a normal video source again). */
    private val pending = java.util.concurrent.ConcurrentHashMap<String, Placement>()

    /**
     * Item 84 F: put every provider of the extension [extensionKey] in [placement]. Providers that are loaded are
     * placed now; the rest when the extension finishes loading ([onExtensionLoaded]). Videos = nothing to do.
     */
    fun placeExtension(context: Context, extensionKey: String, placement: Placement, loadedNames: List<String>) {
        if (placement == Placement.VIDEOS) { pending.remove(extensionKey); return }
        pending[extensionKey] = placement
        if (loadedNames.isNotEmpty()) onExtensionLoaded(context, extensionKey, loadedNames)
    }

    /** Called by the extension loader with the provider names an extension registered. */
    fun onExtensionLoaded(context: Context, extensionKey: String, names: List<String>) {
        val placement = pending.remove(extensionKey) ?: return
        if (names.isEmpty()) { pending[extensionKey] = placement; return }
        init(context); save(names.fold(_state.value) { s, n -> placed(s, n, placement) })
    }

    fun remove(context: Context, id: String) { init(context); save(placed(_state.value, id, Placement.VIDEOS)) }

    fun placementOf(id: String, s: State = _state.value): Placement = when {
        id !in s.members -> Placement.VIDEOS
        id in s.only -> Placement.SHORTS
        else -> Placement.BOTH
    }

    /** True when [name] must not show in regular video lists. */
    fun isShortsOnly(name: String, s: State = _state.value): Boolean = name in s.only && name in s.members

    // region pure

    fun placed(s: State, id: String, placement: Placement): State = when (placement) {
        Placement.VIDEOS -> s.copy(members = s.members - id, only = s.only - id, off = s.off - id, pick = s.pick.takeIf { it != id })
        Placement.SHORTS -> s.copy(members = if (id in s.members) s.members else s.members + id, only = s.only + id)
        Placement.BOTH -> s.copy(members = if (id in s.members) s.members else s.members + id, only = s.only - id)
    }

    fun enabled(s: State, id: String, on: Boolean): State =
        if (id !in s.members) s else s.copy(off = if (on) s.off - id else s.off + id, pick = if (!on && s.pick == id) null else s.pick)

    /** [ids] first in that order; members not named keep their order after them; unknown ids are ignored. */
    fun reordered(s: State, ids: List<String>): State {
        val named = ids.filter { it in s.members }.distinct()
        return s.copy(members = named + s.members.filterNot { it in named })
    }

    /**
     * The providers Shorts asks now, in order: switched-on members that are [available] (installed and loaded),
     * or only the picked one. A picked provider that is gone falls back to all (never an empty Shorts by mistake).
     */
    fun active(s: State, available: Set<String>): List<String> {
        val on = s.members.filter { it in available && it !in s.off }
        val pick = s.pick
        return if (pick != null && pick in on) listOf(pick) else on
    }

    /** [names] without the Shorts-only ones (what regular video lists show). */
    fun <T> videosOnly(items: List<T>, s: State, name: (T) -> String): List<T> =
        if (s.only.isEmpty()) items else items.filterNot { isShortsOnly(name(it), s) }

    internal fun encode(s: State): String = JSONObject()
        .put("members", JSONArray(s.members))
        .put("only", JSONArray(s.only.toList()))
        .put("off", JSONArray(s.off.toList()))
        .apply { s.pick?.let { put("pick", it) } }
        .toString()

    internal fun decode(raw: String?): State = runCatching {
        val o = JSONObject(raw ?: return State())
        fun list(k: String) = o.optJSONArray(k)?.let { a -> (0 until a.length()).mapNotNull { a.optString(it).takeIf(String::isNotBlank) } }.orEmpty()
        val members = list("members").distinct()
        State(members, list("only").filter { it in members }.toSet(), list("off").filter { it in members }.toSet(), o.optString("pick").takeIf { it in members })
    }.getOrDefault(State())

    // endregion

    /** Item 84 G: what the provider list shows, from the shared source breaker (item 67 words). */
    enum class Health { HEALTHY, DEGRADED, DOWN }

    /** Pure: open = Down; trying again or failing lately = Degraded; else Healthy. */
    fun health(s: dev.asfakul.yumeiro.diagnostics.CircuitBreaker.Snapshot): Health = when {
        s.state == dev.asfakul.yumeiro.diagnostics.CircuitBreaker.State.OPEN -> Health.DOWN
        s.state == dev.asfakul.yumeiro.diagnostics.CircuitBreaker.State.HALF_OPEN || s.failsInARow > 0 -> Health.DEGRADED
        else -> Health.HEALTHY
    }

    /** Pure: [ids] whose shown name or repository contains [query] (blank = all). */
    fun matching(ids: List<String>, query: String, label: (String) -> String): List<String> {
        val q = query.trim()
        return if (q.isEmpty()) ids else ids.filter { label(it).contains(q, ignoreCase = true) }
    }

    /** Tests only. */
    internal fun resetForTest() { prefs = null; _state.value = State() }
    internal fun setForTest(s: State) { _state.value = s }
}
