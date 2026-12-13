/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.online

import android.content.Context
import android.content.SharedPreferences
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.l10n.tr
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Q2 (r52, owner: "choose a catalogue at the start", like Zangetsu): what Yumix opens on. LAST is the B18
 * behaviour (the source browsed last); ALL always opens the mix of the default sources; ASK opens the source list
 * once each time Yumeiro starts, so the user chooses where to begin. Saved per profile with [YumixDefaults].
 */
object YumixStart {
    enum class OpenMode(val key: String, val label: String, val detail: String) {
        LAST("last", tr(R.string.yumix_open_last, "Last used"), tr(R.string.yumix_open_last_detail, "Opens on the source you browsed last")),
        ALL("all", tr(R.string.yumix_open_all, "All sources"), tr(R.string.yumix_open_all_detail, "Always opens on the mix of your default sources")),
        ASK("ask", tr(R.string.yumix_open_ask, "Ask at start"), tr(R.string.yumix_open_ask_detail, "Shows the source list when Yumeiro starts, so you pick where to begin")),
        ;
        companion object { fun of(key: String?): OpenMode = entries.firstOrNull { it.key == key } ?: LAST }
    }

    private const val OPEN_KEY = "open_mode"
    private val _mode = MutableStateFlow(OpenMode.LAST)
    val mode: StateFlow<OpenMode> = _mode.asStateFlow()

    /** ASK asks once per app start (process), not on every return to the page. */
    @Volatile private var askedThisRun = false

    internal fun load(p: SharedPreferences) { _mode.value = OpenMode.of(p.getString(OPEN_KEY, null)) }

    fun set(context: Context, mode: OpenMode) {
        YumixDefaults.init(context)
        if (_mode.value == mode) return
        _mode.value = mode
        YumixDefaults.prefsOrNull?.edit()?.putString(OPEN_KEY, mode.key)?.apply()
    }

    /** The saved pick Yumix may open on: only LAST uses it (it stays saved for when LAST is chosen again). */
    fun startPick(saved: String?, mode: OpenMode = _mode.value): String? = saved.takeIf { mode == OpenMode.LAST }

    /** True once per app start when the mode is ASK, the extensions are ready and there is a choice to make. */
    @Synchronized fun shouldAsk(ready: Boolean, sources: Int, mode: OpenMode = _mode.value): Boolean {
        val ask = mode == OpenMode.ASK && ready && sources > 1
        if (!ask || askedThisRun) return false
        askedThisRun = true
        return true
    }

    internal fun resetForTest() { _mode.value = OpenMode.LAST; askedThisRun = false }
}
