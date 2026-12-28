/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.splash

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * r73 item 53 (StreamLah #41): Settings › Look & feel › Opening animation. On (default) the opening plays as
 * before; off, the app opens straight on Home (the window is the theme's page colour from the first pixel, no logo,
 * no hold). One setting for the device (the opening plays before a profile is picked), read before the first frame.
 */
object StartupAnimation {
    private const val PREFS = "yu_startup"
    private const val KEY = "opening_on"
    private val _on = MutableStateFlow(true)
    val on: StateFlow<Boolean> = _on.asStateFlow()
    @Volatile private var loaded = false

    fun init(context: Context) {
        if (loaded) return
        _on.value = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY, true)
        loaded = true
    }

    fun set(context: Context, value: Boolean) {
        _on.value = value; loaded = true
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY, value).apply()
    }

    /** For JVM tests: the value without saving it. */
    internal fun setForTest(value: Boolean) { _on.value = value; loaded = true }

    /** For tests: read the saved value again. */
    fun reloadForTest(context: Context) { loaded = false; init(context) }
}
