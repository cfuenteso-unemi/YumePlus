/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.discord

import org.json.JSONArray
import org.json.JSONObject

/**
 * r76 DRP: what Discord shows, as pure functions (unit-tested). Watching (anime, movies, series, live TV, sports),
 * Reading (manga, novels), Listening (music, audio stories) and Browsing (websites, Reddit: the site name only). Paused or stopped = no activity. Artwork is not
 * offered: Discord only shows images through an application id, which the owner ruled out.
 */
object PresenceRules {
    enum class Kind(val type: Int) { WATCHING(3), READING(0), LISTENING(2), BROWSING(0) }

    /** One thing in progress. [title] may carry the episode after " · " (the app's own title format). */
    data class Now(
        val kind: Kind,
        val title: String,
        val line: String? = null,
        val playing: Boolean = true,
        val startMs: Long? = null,
        val endMs: Long? = null,
    )

    data class Options(
        val watching: Boolean = true,
        val reading: Boolean = true,
        val listening: Boolean = true,
        val browsing: Boolean = true,
        val progress: Boolean = true,
        val numbers: Boolean = true,
    )

    const val NAME = "Yumeiro"
    private const val MAX = 128
    private val STATUSES = setOf("online", "idle", "dnd", "invisible")

    fun allowed(now: Now, o: Options): Boolean = when (now.kind) {
        Kind.WATCHING -> o.watching
        Kind.READING -> o.reading
        Kind.LISTENING -> o.listening
        Kind.BROWSING -> o.browsing
    }

    /** "Solo Leveling · S1 · E3" → ("Solo Leveling", "S1 · E3"). */
    fun split(title: String): Pair<String, String?> {
        val parts = title.split(" · ", limit = 2)
        return parts[0].trim() to parts.getOrNull(1)?.trim()?.takeIf { it.isNotEmpty() }
    }

    /** The activity for [now], or null when it must not show (kind off, paused, nothing to name). */
    @Suppress("ReturnCount", "CyclomaticComplexMethod")
    fun activity(now: Now?, o: Options): JSONObject? {
        if (now == null || !now.playing || !allowed(now, o)) return null
        val (name, episode) = split(now.title)
        if (name.isBlank()) return null
        val details: String
        val state: String?
        when (now.kind) {
            Kind.WATCHING -> { details = "Watching — $name"; state = if (o.numbers) episode ?: now.line else null }
            Kind.READING -> { details = "Reading — $name"; state = if (o.numbers) now.line ?: episode else null }
            Kind.BROWSING -> { details = "Browsing — $name"; state = null }
            Kind.LISTENING -> { details = "Listening to — " + listOfNotNull(name, now.line?.takeIf { it.isNotBlank() }).joinToString(" · "); state = null }
        }
        val a = JSONObject().put("name", NAME).put("type", now.kind.type).put("details", cut(details))
        state?.takeIf { it.length >= 2 }?.let { a.put("state", cut(it)) }
        if (o.progress && now.startMs != null) {
            val ts = JSONObject().put("start", now.startMs)
            now.endMs?.takeIf { it > now.startMs }?.let { ts.put("end", it) }
            a.put("timestamps", ts)
        }
        return a
    }

    /** The `d` of opcode 3. [status] is the person's own; it is never changed by Yumeiro. */
    fun presence(activity: JSONObject?, status: String): JSONObject = JSONObject()
        .put("since", 0)
        .put("activities", JSONArray().apply { activity?.let { put(it) } })
        .put("status", status.takeIf { it in STATUSES } ?: "online")
        .put("afk", false)

    /** The status this account already has (READY `sessions`), so a presence update never flips invisible to online. */
    fun ownStatus(ready: JSONObject?): String = ready?.optJSONArray("sessions")?.let { a ->
        (0 until a.length()).map { a.optJSONObject(it)?.optString("status").orEmpty() }.firstOrNull { it in STATUSES }
    } ?: "online"

    /** "https://m.reddit.com/r/x?y" → "reddit.com": only the site, never the page or its address. */
    fun siteName(url: String?): String? {
        val host = url?.substringAfter("://", "")?.substringBefore('/')?.substringBefore('?')?.substringBefore('#')
            ?.substringAfterLast('@')?.substringBefore(':')?.lowercase().orEmpty()
        val bare = host.removePrefix("www.").removePrefix("m.").removePrefix("old.").removePrefix("mobile.")
        return bare.takeIf { it.contains('.') && url.orEmpty().startsWith("http", true) }
    }

    private fun cut(s: String) = if (s.length <= MAX) s else s.take(MAX - 1) + "…"
}
