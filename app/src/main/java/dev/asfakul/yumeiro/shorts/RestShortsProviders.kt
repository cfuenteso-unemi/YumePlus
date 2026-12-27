/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.shorts

import android.content.Context
import dev.asfakul.yumeiro.online.OnlineSettings
import dev.asfakul.yumeiro.profiles.Profiles
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * Item 84 C: the REST Shorts providers a profile added (a service address plus the providers picked from its list).
 * The address and picks are in the profile's own prefs ([FILE]); the key is a Keystore-sealed secret per profile and
 * address ([OnlineSettings.setSecret]), never logged, never shown again in full and not part of a backup.
 */
@Suppress("TooManyFunctions") // store + key + discovery for one kind of provider
object RestShortsProviders {
    data class Entry(val base: String, val slug: String, val name: String) { val id: String get() = RestShortsSource.idOf(base, slug) }

    const val FILE = "shorts_rest"
    private val _entries = MutableStateFlow<List<Entry>>(emptyList())
    val entries: StateFlow<List<Entry>> = _entries.asStateFlow()
    @Volatile private var loaded = false

    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences(Profiles.prefsName(c, FILE), Context.MODE_PRIVATE)

    /** Startup (yu-startup thread) reads it first, so the Shorts page never reads prefs on main. */
    @Synchronized fun init(c: Context) {
        if (loaded) return
        loaded = true
        _entries.value = decode(prefs(c).getString("entries", null))
    }

    /** Pure: a usable https address (no path tricks), or null. */
    fun cleanBase(raw: String): String? {
        val u = runCatching { java.net.URI(raw.trim()) }.getOrNull()
        val ok = u != null && u.scheme.equals("https", true) && !u.host.isNullOrBlank() && u.userInfo == null
        return if (ok) "https://${u!!.host.lowercase()}${if (u.port > 0) ":${u.port}" else ""}" else null
    }

    /** The providers the service lists at /api/status (no key needed there). */
    suspend fun discover(c: Context, base: String): List<Pair<String, String>> = withContext(Dispatchers.IO) {
        val req = okhttp3.Request.Builder().url("$base/api/status").header("Accept", "application/json").build()
        dev.asfakul.yumeiro.network.NetworkClient.get(c).newCall(req).execute().use { r ->
            check(r.isSuccessful) { "Server error ${r.code}" }
            RestShortsSource.parseProviders(JSONObject(r.body?.string().orEmpty()))
        }
    }

    /** Adds [picked] providers of [base] (and stores [key] when given); they join Shorts as Shorts-only. */
    fun add(c: Context, base: String, key: String?, picked: List<Pair<String, String>>) {
        init(c)
        key?.trim()?.takeIf { it.isNotEmpty() }?.let { OnlineSettings.setSecret(c, keyName(c, base), it) }
        val added = picked.map { Entry(base, it.first, it.second) }
        val next = (_entries.value + added).distinctBy { it.id }
        save(c, next)
        added.forEach { ShortsProviders.place(c, it.id, ShortsProviders.Placement.SHORTS) }
    }

    fun removeEntry(c: Context, id: String) {
        init(c)
        val next = _entries.value.filterNot { it.id == id }
        val gone = _entries.value.map { it.base }.toSet() - next.map { it.base }.toSet()
        save(c, next)
        ShortsProviders.remove(c, id)
        // The key goes when no provider of that address is left.
        gone.forEach { OnlineSettings.setSecret(c, keyName(c, it), null) }
    }

    fun setKey(c: Context, base: String, key: String?) = OnlineSettings.setSecret(c, keyName(c, base), key?.trim()?.ifBlank { null })

    /** The person's key for [base], or null. Never logged. */
    fun key(c: Context, base: String): String? { OnlineSettings.init(c); return OnlineSettings.secret(keyName(c, base))?.takeIf { it.isNotBlank() } }

    /** Last four characters, for "Key ending …abcd". */
    fun keyHint(c: Context, base: String): String? = key(c, base)?.takeIf { it.length >= 8 }?.takeLast(4)

    private fun keyName(c: Context, base: String) = keyPrefix(Profiles.currentId(c)) + base

    /** Pure: every Shorts API key of profile [profileId] starts with this (each profile has its own keys). */
    internal fun keyPrefix(profileId: String) = "shorts_rest_key:$profileId:"

    /** The profile [profileId] is deleted or reset: its Shorts API keys go with it (its list goes with its prefs). */
    fun forgetProfile(c: Context, profileId: String) {
        OnlineSettings.forgetSecretsStartingWith(c, keyPrefix(profileId))
        if (Profiles.currentId(c) == profileId) { loaded = false; _entries.value = emptyList() }
    }

    fun sources(c: Context): List<ShortsSource> { init(c); return _entries.value.map { RestShortsSource(c, it.base, it.slug, it.name) } }

    private fun save(c: Context, list: List<Entry>) {
        _entries.value = list
        prefs(c).edit().putString("entries", encode(list)).apply()
    }

    internal fun encode(list: List<Entry>): String = JSONArray().apply {
        list.forEach { put(JSONObject().put("base", it.base).put("slug", it.slug).put("name", it.name)) }
    }.toString()

    internal fun decode(raw: String?): List<Entry> = runCatching {
        val a = JSONArray(raw ?: return emptyList())
        (0 until a.length()).mapNotNull { a.optJSONObject(it) }.mapNotNull { o ->
            val base = cleanBase(o.optString("base")) ?: return@mapNotNull null
            val slug = o.optString("slug").takeIf { it.matches(SLUG) } ?: return@mapNotNull null
            Entry(base, slug, o.optString("name").ifBlank { slug })
        }.distinctBy { it.id }
    }.getOrDefault(emptyList())

    /** A provider slug is a plain path segment (it goes into the request path). */
    val SLUG = Regex("[A-Za-z0-9_-]{1,40}")

    internal fun resetForTest() { loaded = false; _entries.value = emptyList() }
}
