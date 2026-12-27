/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.online

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONArray
import org.json.JSONObject

/**
 * 22-Dec item 65 B: the Popup Manager's memory. Every extension that has opened a window is listed (name, how many,
 * when last); "Never show again" for one extension drops its windows from then on, except a window that asks for
 * typing (a login), which still shows so the extension keeps working. Show again lifts it; Remove forgets the row.
 */
object ExtensionPopupRules {
    data class Seen(val key: String, val name: String, val count: Int, val last: Long, val never: Boolean)

    private const val PREFS = "yu_ext_popup_rules"
    private var ctx: Context? = null
    private val _seen = MutableStateFlow<Map<String, Seen>>(emptyMap())
    val seen: StateFlow<Map<String, Seen>> = _seen.asStateFlow()

    fun init(context: Context) {
        ctx = context.applicationContext
        val raw = runCatching { ctx?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)?.getString("seen", null) }.getOrNull()
        // r74: the app loads this on a background thread at start; a choice made meanwhile (in memory) wins over the
        // file, so a late load never wipes a "never show again" (CI 51761399534 popupListSurvivesRestart).
        val stored = PopupRuleCodec.decode(raw)
        _seen.update { stored + it }
    }

    /** A window from [key] reached the app. Returns true when the user asked never to see this extension's windows. */
    fun record(key: String, name: String, now: Long = System.currentTimeMillis()): Boolean {
        val cur = _seen.value[key]
        _seen.update { m -> val c0 = m[key]; m + (key to Seen(key, name, (c0?.count ?: 0) + 1, now, c0?.never == true)) }
        save()
        return cur?.never == true
    }

    /** The window watch's question: DROP when the user said never for [key] and the window does not ask for typing. */
    fun dropOrNull(key: String, name: String, hasInput: Boolean): ExtensionPopups.Action? =
        ExtensionPopups.Action.DROP.takeIf { record(key, name) && !hasInput }

    fun isNever(key: String): Boolean = _seen.value[key]?.never == true

    fun setNever(key: String, never: Boolean) {
        val cur = _seen.value[key] ?: return
        _seen.update { m -> m[key]?.let { m + (key to it.copy(never = never)) } ?: m }; save()
    }

    /** Bulk: every listed extension on Never ([never] true) or all shown again. */
    fun setAll(never: Boolean) { _seen.update { m -> m.mapValues { it.value.copy(never = never) } }; save() }

    fun remove(key: String) { _seen.update { it - key }; save() }

    private fun save() {
        val c = ctx ?: return
        runCatching { c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("seen", PopupRuleCodec.encode(_seen.value.values)).apply() }
    }

    internal fun resetForTests() { _seen.value = emptyMap(); ctx = null }
}

/** Item 65 B (pure): the saved form of the Popup Manager list. */
object PopupRuleCodec {
    fun encode(all: Collection<ExtensionPopupRules.Seen>): String = JSONArray().apply {
        all.forEach { put(JSONObject().put("k", it.key).put("n", it.name).put("c", it.count).put("t", it.last).put("x", it.never)) }
    }.toString()

    fun decode(raw: String?): Map<String, ExtensionPopupRules.Seen> = runCatching {
        val a = JSONArray(raw ?: return emptyMap())
        (0 until a.length()).mapNotNull { i ->
            a.optJSONObject(i)?.let { o -> ExtensionPopupRules.Seen(o.getString("k"), o.optString("n"), o.optInt("c"), o.optLong("t"), o.optBoolean("x")) }
        }.associateBy { it.key }
    }.getOrDefault(emptyMap())
}

/**
 * 22-Dec item 65 A: the user's own rules for sites that ask "are you human". Auto-verify (on by default) lets
 * Yumeiro pass a site again in the background when its pass ran out; a blocked site is never asked again; an allowed
 * site is always asked even after it was paused for asking too often. Also the user's repository order (item 65 C).
 */
object SiteRules {
    enum class Rule { NONE, ALLOW, BLOCK }

    private const val PREFS = "yu_site_rules"
    private var ctx: Context? = null
    private val _autoVerify = MutableStateFlow(true)
    val autoVerify: StateFlow<Boolean> = _autoVerify.asStateFlow()
    private val _rules = MutableStateFlow<Map<String, Rule>>(emptyMap())
    val rules: StateFlow<Map<String, Rule>> = _rules.asStateFlow()
    private val _repoOrder = MutableStateFlow<List<String>>(emptyList())
    val repoOrder: StateFlow<List<String>> = _repoOrder.asStateFlow()

    fun init(context: Context) {
        ctx = context.applicationContext
        val p = ctx?.getSharedPreferences(PREFS, Context.MODE_PRIVATE) ?: return
        _autoVerify.value = p.getBoolean("auto", true)
        // r74: merged, so a rule set while the background start-up load ran is kept.
        val stored = (p.getStringSet("block", emptySet()).orEmpty().associateWith { Rule.BLOCK }) + (p.getStringSet("allow", emptySet()).orEmpty().associateWith { Rule.ALLOW })
        _rules.update { stored + it }
        val order = p.getString("order", null)?.split('\n')?.filter { it.isNotBlank() }.orEmpty()
        _repoOrder.update { it.ifEmpty { order } }
    }

    fun setAutoVerify(on: Boolean) { _autoVerify.value = on; ctx?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)?.edit()?.putBoolean("auto", on)?.apply() }

    fun ruleOf(host: String): Rule = _rules.value[norm(host)] ?: Rule.NONE

    fun setRule(host: String, rule: Rule) {
        val h = norm(host)
        _rules.value = if (rule == Rule.NONE) _rules.value - h else _rules.value + (h to rule)
        ctx?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)?.edit()
            ?.putStringSet("block", _rules.value.filterValues { it == Rule.BLOCK }.keys)
            ?.putStringSet("allow", _rules.value.filterValues { it == Rule.ALLOW }.keys)?.apply()
    }

    /** Item 65 C: move [url] one place up ([by] -1) or down (+1) in the user's order of [all]. */
    fun move(all: List<String>, url: String, by: Int) {
        val next = RepoOrderRules.moved(RepoOrderRules.ordered(all, _repoOrder.value), url, by)
        _repoOrder.value = next
        ctx?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)?.edit()?.putString("order", next.joinToString("\n"))?.apply()
    }

    private fun norm(host: String) = host.trim().lowercase().removePrefix("www.").trimEnd('.')

    internal fun resetForTests() { _autoVerify.value = true; _rules.value = emptyMap(); _repoOrder.value = emptyList(); ctx = null }
}

/** Item 65 C (pure): the user's repository order. New repositories go to the end; removed ones drop out. */
object RepoOrderRules {
    fun ordered(all: List<String>, saved: List<String>): List<String> = saved.filter { it in all } + all.filter { it !in saved }

    fun moved(list: List<String>, url: String, by: Int): List<String> {
        val i = list.indexOf(url)
        val j = i + by
        if (i < 0 || j !in list.indices) return list
        return list.toMutableList().also { it[i] = list[j]; it[j] = url }
    }
}
