/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.profiles

import android.content.Context

/**
 * r62 item 7: "Reset profile" (any profile, the default one too; the default one can not be deleted).
 *
 * The reset runs at the very start of the next launch, in the profile being reset, before anything reads a file,
 * a setting or an extension (the same safe path a restore takes, [dev.asfakul.yumeiro.backup.PendingRestore]): so
 * nothing in memory writes the old data back, the profile's downloads, web sign-ins and Telegram session are
 * reachable, and no other profile's data is open at all. The app then opens in the fresh profile.
 */
object ProfileReset {
    const val SCOPE_PREFIX = "profile:"

    /** True while a staged reset runs at start (no WebView, no TDLib, nothing loaded yet). */
    @Volatile var atStart: Boolean = false
        internal set

    fun scopeOf(id: String) = SCOPE_PREFIX + id

    /** The profile ids in a staged plan's scopes. Pure. */
    fun idsIn(scopes: Collection<String>): List<String> = scopes.filter { it.startsWith(SCOPE_PREFIX) }.map { it.removePrefix(SCOPE_PREFIX) }.filter { it.isNotBlank() }

    /**
     * Stages the reset of [id]; the caller restarts the app ([dev.asfakul.yumeiro.backup.Restart.now]). The app
     * opens in [id] (the caller already checked its PIN, so it passes the lock once).
     */
    fun stage(context: Context, id: String): Boolean {
        if (Profiles.find(context, id) == null) return false
        if (Profiles.currentId(context) != id) {
            Profiles.select(context, id)
            Profiles.passRestart(context, id)
        }
        dev.asfakul.yumeiro.backup.PendingRestore.writePlan(context, dev.asfakul.yumeiro.backup.PendingRestore.Plan(reset = setOf(scopeOf(id))))
        return true
    }

    /** At start, from the staged plan: resets [id] when it is the open profile (it always is, see [stage]). */
    internal fun applyAtStart(context: Context, id: String) {
        if (Profiles.find(context, id) == null) return
        if (Profiles.currentId(context) != id) Profiles.select(context, id)
        atStart = true
        try { Profiles.reset(context, id) } finally { atStart = false }
    }
}
