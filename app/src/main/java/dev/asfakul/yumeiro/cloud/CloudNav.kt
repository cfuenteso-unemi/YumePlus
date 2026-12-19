/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.cloud

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** r53 item 27: opens the YTG Cloud page from anywhere (the download popup, Library, Downloads). */
object CloudNav {
    enum class Tab { FILES, SETTINGS }

    private val _requests = MutableStateFlow<Tab?>(null)
    val requests: StateFlow<Tab?> = _requests.asStateFlow()
    /** The tab the page opens on (read once by the page). */
    @Volatile var startTab: Tab = Tab.FILES

    /** Files of one title only ("api|titleUrl"), from the Library's "Play from cloud"; read once by the page. */
    @Volatile var titleFilter: Pair<String, String>? = null

    fun open(tab: Tab = Tab.FILES) { startTab = tab; _requests.value = tab }
    fun openTitle(key: String, name: String) { titleFilter = key to name; open(Tab.FILES) }
    fun openSettings() = open(Tab.SETTINGS)
    fun consumed() { _requests.value = null }
}
