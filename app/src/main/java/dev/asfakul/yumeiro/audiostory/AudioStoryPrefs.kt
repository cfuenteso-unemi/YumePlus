/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.audiostory

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

/**
 * 22-Dec item 19: the Audio Stories settings, kept per profile (a new profile starts with adult stories off).
 * Adult stories need both the switch (default off) and a one-time age confirmation; turning the switch off
 * forgets the confirmation, so turning it on again asks again.
 */
object AudioStoryPrefs {
    private const val FILE = "audio_stories"

    data class State(
        val adultOn: Boolean = false,
        val ageConfirmed: Boolean = false,
        val disabled: Set<String> = emptySet(),
        val language: String? = null,
        val added: List<StoryProvider> = emptyList(),
    ) {
        val providers: List<StoryProvider> get() = AudioStoryCatalog.BUILT_IN + added
        fun enabled(p: StoryProvider) = p.id !in disabled
        /** The adult section opens only with the switch on and the age confirmed. */
        val adultOpen: Boolean get() = adultOn && ageConfirmed
    }

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()
    @Volatile private var loadedFor: String? = null

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(dev.asfakul.yumeiro.profiles.Profiles.prefsName(context, FILE), Context.MODE_PRIVATE)

    /** Reads the current profile's settings (again after a profile switch). */
    fun load(context: Context): State {
        val name = dev.asfakul.yumeiro.profiles.Profiles.prefsName(context, FILE)
        if (loadedFor == name) return _state.value
        val p = prefs(context)
        _state.value = State(
            adultOn = p.getBoolean("adult", false), ageConfirmed = p.getBoolean("age_ok", false),
            disabled = p.getStringSet("off", emptySet()).orEmpty().toSet(), language = p.getString("lang", null),
            added = StoryFeeds.decode(p.getString("added", null)),
        )
        loadedFor = name
        return _state.value
    }

    fun setAdult(context: Context, on: Boolean) = update(context) { it.copy(adultOn = on, ageConfirmed = on && it.ageConfirmed) }

    fun confirmAge(context: Context) = update(context) { it.copy(adultOn = true, ageConfirmed = true) }

    fun setEnabled(context: Context, id: String, on: Boolean) = update(context) { it.copy(disabled = if (on) it.disabled - id else it.disabled + id) }

    fun setLanguage(context: Context, lang: String?) = update(context) { it.copy(language = lang) }

    fun add(context: Context, p: StoryProvider) = update(context) { s -> s.copy(added = s.added.filter { it.id != p.id } + p.copy(builtIn = false)) }

    /** Only added providers can be removed; built-in ones are turned off instead. */
    fun remove(context: Context, id: String) = update(context) { s -> s.copy(added = s.added.filter { it.id != id }, disabled = s.disabled - id) }

    private fun update(context: Context, change: (State) -> State) {
        load(context)
        val s = change(_state.value)
        _state.value = s
        prefs(context).edit().putBoolean("adult", s.adultOn).putBoolean("age_ok", s.ageConfirmed).putStringSet("off", s.disabled)
            .putString("lang", s.language).putString("added", StoryFeeds.encode(s.added)).apply()
    }

    /** Tests: forget the in-memory copy (a fresh process). */
    internal fun forget() { loadedFor = null; _state.value = State() }
}

/** Feeds a person adds: built and stored as plain JSON (kept apart from the prefs object). */
object StoryFeeds {
    internal fun encode(list: List<StoryProvider>): String = JSONArray().apply {
        list.forEach { p ->
            put(
                JSONObject().put("id", p.id).put("name", p.name).put("lang", p.languages.joinToString(","))
                    .put("adult", p.adult).put("url", p.query).put("site", p.site),
            )
        }
    }.toString()

    internal fun decode(raw: String?): List<StoryProvider> {
        val arr = raw?.let { runCatching { JSONArray(it) }.getOrNull() } ?: return emptyList()
        return (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }.mapNotNull { o ->
            val url = o.optString("url").takeIf { it.startsWith("https://") || it.startsWith("http://") } ?: return@mapNotNull null
            feed(o.optString("id"), o.optString("name"), url, o.optString("lang").split(',').filter { it.isNotBlank() }, o.optBoolean("adult"))
        }
    }

    /** A provider for a podcast or RSS feed the person adds. */
    fun feed(id: String, name: String, url: String, languages: List<String>, adult: Boolean): StoryProvider = StoryProvider(
        id = id.ifBlank { "feed_" + Integer.toHexString(url.hashCode()) }, name = name.ifBlank { url.substringAfter("://").substringBefore('/') },
        languages = languages.ifEmpty { listOf("mul") }, audience = if (adult) Audience.ADULT else Audience.GENERAL,
        kind = SourceKind.FEED, engine = Engine.FEED, types = listOf(StoryType.PODCAST, StoryType.NARRATED_STORY),
        site = url.substringBefore("://") + "://" + url.substringAfter("://").substringBefore('/'), builtIn = false, query = url,
    )
}
