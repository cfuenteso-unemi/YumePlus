/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.online.telegram.td

import android.content.Context
import dev.asfakul.yumeiro.profiles.Profiles
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * r53 (owner, 17 Dec 02:33): several Telegram accounts in one Yumeiro profile, each signed in with its phone number like
 * the first. One is the default: the Telegram tab and YTG Cloud both use it, so a sign-in shows in both at once.
 * The first account keeps its old place on disk (slot ""), so nobody who is signed in today has to sign in again.
 */
object TgAccountSlots {
    const val PRIMARY = ""
    private const val PREFS = "telegram_accounts"
    private const val SEP = "__"

    private val _changes = MutableStateFlow(0)
    /** Bumped on every switch, add or removal (pages that hold a session reopen it). */
    val changes: StateFlow<Int> = _changes.asStateFlow()

    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences(Profiles.prefsName(c.applicationContext, PREFS), Context.MODE_PRIVATE)

    /** Every slot of the open profile, the primary first. */
    fun ids(c: Context): List<String> = listOf(PRIMARY) + prefs(c).getString("ids", "").orEmpty().split(',').filter { it.isNotBlank() }

    fun active(c: Context): String = prefs(c).getString("active", PRIMARY).orEmpty().takeIf { it in ids(c) } ?: PRIMARY

    /** The storage key of [slot] in [profile]: the profile itself for the primary (unchanged since r31). Pure. */
    fun key(profile: String, slot: String): String = if (slot.isEmpty()) profile else profile + SEP + slot

    /** The slot inside a storage key ("" for the primary). Pure. */
    fun slotOf(key: String): String = key.substringAfter(SEP, PRIMARY)

    fun currentKey(c: Context): String = key(Profiles.currentId(c.applicationContext), active(c))

    internal fun setActive(c: Context, slot: String) { prefs(c).edit().putString("active", slot).commit(); _changes.value++ }

    internal fun newSlot(c: Context): String {
        val id = "a" + System.currentTimeMillis().toString(36)
        prefs(c).edit().putString("ids", (ids(c).drop(1) + id).joinToString(",")).commit()
        return id
    }

    internal fun drop(c: Context, slot: String) {
        if (slot == PRIMARY) return
        prefs(c).edit().putString("ids", ids(c).drop(1).filter { it != slot }.joinToString(",")).commit()
        _changes.value++
    }
}
