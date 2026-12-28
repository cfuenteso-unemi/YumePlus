/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.online

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 22-Dec item 38: the person's own order of the extensions in "Show videos from" (dragged on a phone, moved with the
 * remote on TV). It is the source priority too: Yumix's feed, Home's mixed shelves and the play sweep ask extensions in
 * this order (pins still lead the sheet, as before). Empty = no custom order (installed order, then learned ranking).
 * Kept per profile, by extension name; an extension added later joins after the ordered ones.
 */
object ExtensionOrder {
    private const val KEY = "order"
    private var prefs: SharedPreferences? = null
    private val _order = MutableStateFlow<List<String>>(emptyList())
    val order: StateFlow<List<String>> = _order.asStateFlow()

    fun init(context: Context) {
        if (prefs != null) return
        val p = context.applicationContext.getSharedPreferences(dev.asfakul.yumeiro.profiles.Profiles.prefsName(context, "extension_order"), Context.MODE_PRIVATE).also { prefs = it }
        _order.value = decode(p.getString(KEY, null))
    }

    /** Saves [names] as the order (empty = back to the default order). */
    fun set(context: Context, names: List<String>) {
        init(context)
        val clean = names.filter { it.isNotBlank() }.distinct()
        _order.value = clean
        prefs?.edit()?.apply { if (clean.isEmpty()) remove(KEY) else putString(KEY, encode(clean)) }?.apply()
    }

    /** Pure: [items] with the ones named in [order] first, in that order; the rest keep their own order after them. */
    fun <T> sorted(items: List<T>, order: List<String>, name: (T) -> String): List<T> {
        if (order.isEmpty() || items.size < 2) return items
        val at = order.withIndex().associate { it.value to it.index }
        return items.withIndex().sortedWith(compareBy({ at[name(it.value)] ?: Int.MAX_VALUE }, { it.index })).map { it.value }
    }

    /** [items] in the saved order. */
    fun <T> sorted(items: List<T>, name: (T) -> String): List<T> = sorted(items, _order.value, name)

    /** Pure: [list] with the entry at [from] moved to [to] (both clamped); the same list when nothing moves. */
    fun <T> moved(list: List<T>, from: Int, to: Int): List<T> {
        val dest = to.coerceIn(0, (list.size - 1).coerceAtLeast(0))
        return if (from !in list.indices || dest == from) list else list.toMutableList().apply { add(dest, removeAt(from)) }
    }

    /** Pure: a drag of [dy] px on the row at [at] of [size] moves it one row (±1) once it is past half a row ([rowPx]). */
    fun dragStep(dy: Float, rowPx: Float, at: Int, size: Int): Int = when {
        dy > rowPx / 2 && at < size - 1 -> 1
        dy < -rowPx / 2 && at > 0 -> -1
        else -> 0
    }

    internal fun encode(names: List<String>) = names.joinToString("\n")
    internal fun decode(s: String?): List<String> = s.orEmpty().split('\n').filter { it.isNotBlank() }.distinct()

    /** Tests only. */
    internal fun resetForTest() { prefs = null; _order.value = emptyList() }

    /** Tests only: an order without saving. */
    internal fun setForTest(names: List<String>) { _order.value = names }
}
