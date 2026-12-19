/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.tracking.mal

import android.content.Context
import android.util.Log
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dev.asfakul.yumeiro.data.SafeJsonFile
import dev.asfakul.yumeiro.network.NetworkClient
import dev.asfakul.yumeiro.online.anime.MyAnimeList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * r39 item 32: MyAnimeList tracking per series (anime, manga, novels). One-way: Yumeiro → MAL, never back.
 *
 *  - A series is linked to one MAL id ([Link]): picked by hand from a search, typed as `id:<MAL_ID>`, or saved from
 *    the automatic match the first time progress is sent. The link lives in `mal_links.json` (backed up with the
 *    app data), so it survives restarts and wins over any later guess.
 *  - Status, score (1–10, 0 = none) and rewatch / reread count are set in the series' Tracking sheet and pushed
 *    to MAL; episode / chapter progress keeps coming from watching / reading ([MyAnimeList.watched], TrackV2).
 *  - Every change is marked `dirty` first and sent after; with no connection it waits on disk and a WorkManager job
 *    sends it when the phone is online again. Each link shows synced / pending / failed.
 *  - A refused token refresh signs MAL out ([MyAnimeList.validToken]); the link then reads "Sign in again".
 */
object MalTrack {
    private val OVERRIDE_ID = Regex("^(?:id|mal)\\s*:\\s*(\\d{1,9})$", RegexOption.IGNORE_CASE)
    private val OVERRIDE_LINK = Regex("myanimelist\\.net/(?:anime|manga)/(\\d{1,9})", RegexOption.IGNORE_CASE)

    private const val TAG = "MalTrack"
    private const val WORK = "mal_track_flush"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Mutex()

    enum class Status(val api: String, val apiManga: String) {
        WATCHING("watching", "reading"), COMPLETED("completed", "completed"), ON_HOLD("on_hold", "on_hold"),
        DROPPED("dropped", "dropped"), PLANNING("plan_to_watch", "plan_to_read");
        fun of(manga: Boolean) = if (manga) apiManga else api
        companion object { fun parse(s: String?) = entries.firstOrNull { it.api == s || it.apiManga == s || it.name == s } }
    }

    enum class Sync { SYNCED, PENDING, FAILED }

    data class Link(
        val key: String, val malId: Int, val manga: Boolean, val title: String,
        val status: Status? = null, val score: Int = 0, val rewatches: Int = 0,
        /** Status / score / rewatches changed here and not yet on MAL. */
        val dirty: Boolean = false,
        val sync: Sync = Sync.SYNCED, val error: String? = null, val at: Long = 0L,
        /** Set by hand (search pick or id:) — never replaced by an automatic match. */
        val manual: Boolean = false,
        /** r44 N11: the highest episode / chapter sent for this title (for the Anime-Planet export). */
        val progress: Int = 0,
    )

    data class Hit(val id: Int, val title: String, val picture: String?, val total: Int?, val type: String?)

    private val _links = MutableStateFlow<Map<String, Link>>(emptyMap())
    val links: StateFlow<Map<String, Link>> = _links.asStateFlow()
    @Volatile private var loaded = false

    // ---- keys (one per series, the same everywhere) ----
    fun videoKey(api: String, url: String) = "v:$api|$url"
    fun mangaKey(provider: String, url: String) = "m:$provider|$url"
    fun novelKey(plugin: String, path: String) = "n:$plugin|$path"

    /** `id:12345` (also `ID: 12345`, `mal:12345` or a myanimelist.net link) → 12345; anything else → null. */
    fun parseOverride(query: String): Int? {
        val q = query.trim()
        OVERRIDE_ID.find(q)?.let { return it.groupValues[1].toIntOrNull()?.takeIf { n -> n > 0 } }
        OVERRIDE_LINK.find(q)?.let { return it.groupValues[1].toIntOrNull() }
        return null
    }

    // ---- storage ----
    // r63 item 7: the profile's own (main profile: the plain path, so nothing moves on update).
    private fun file(app: Context) = dev.asfakul.yumeiro.profiles.Profiles.file(app, "mal_links.json")

    fun ensureLoaded(context: Context) {
        if (loaded) return
        synchronized(this) {
            if (loaded) return
            _links.value = SafeJsonFile.read(file(context.applicationContext)) { decode(it) }.value.orEmpty()
            loaded = true
        }
    }

    private fun save(app: Context, m: Map<String, Link>) {
        _links.value = m
        runCatching { SafeJsonFile.write(file(app), encode(m.values)) }.onFailure { Log.w(TAG, "save", it) }
    }

    internal fun encode(links: Collection<Link>): String = JSONArray().also { a ->
        links.forEach { l ->
            a.put(JSONObject().put("k", l.key).put("id", l.malId).put("m", l.manga).put("t", l.title)
                .put("st", l.status?.name ?: "").put("sc", l.score).put("rw", l.rewatches).put("d", l.dirty)
                .put("sy", l.sync.name).put("e", l.error ?: "").put("at", l.at).put("man", l.manual).put("p", l.progress))
        }
    }.toString()

    internal fun decode(text: String): Map<String, Link> {
        val a = JSONArray(text)
        return (0 until a.length()).mapNotNull { i ->
            val o = a.optJSONObject(i) ?: return@mapNotNull null
            val id = o.optInt("id").takeIf { it > 0 } ?: return@mapNotNull null
            Link(o.getString("k"), id, o.optBoolean("m"), o.optString("t"), Status.parse(o.optString("st").ifBlank { null }),
                o.optInt("sc").coerceIn(0, 10), o.optInt("rw").coerceAtLeast(0), o.optBoolean("d"),
                runCatching { Sync.valueOf(o.optString("sy")) }.getOrDefault(Sync.SYNCED), o.optString("e").ifBlank { null },
                o.optLong("at"), o.optBoolean("man"), o.optInt("p").coerceAtLeast(0))
        }.associateBy { it.key }
    }

    fun get(context: Context, key: String): Link? { ensureLoaded(context); return _links.value[key] }

    /** The MAL id to use for [key]: the stored link first (the person's choice wins over any match). */
    fun idFor(context: Context, key: String): Int? = get(context, key)?.malId

    // ---- edits from the sheet (each one is sent right away, or queued) ----

    fun link(context: Context, key: String, malId: Int, manga: Boolean, title: String, manual: Boolean = true) {
        val app = context.applicationContext
        scope.launch {
            lock.withLock {
                ensureLoaded(app)
                val old = _links.value[key]
                if (old != null && old.manual && !manual) return@withLock // never replace a hand-made link with a guess
                val l = (old?.takeIf { it.malId == malId } ?: Link(key, malId, manga, title)).copy(title = title, manual = manual || old?.manual == true, at = System.currentTimeMillis())
                save(app, _links.value + (key to l))
            }
        }
    }

    fun unlink(context: Context, key: String) {
        val app = context.applicationContext
        scope.launch { lock.withLock { ensureLoaded(app); save(app, _links.value - key) } }
    }

    fun edit(context: Context, key: String, status: Status?, score: Int, rewatches: Int) {
        val app = context.applicationContext
        scope.launch {
            lock.withLock {
                ensureLoaded(app)
                val l = _links.value[key] ?: return@withLock
                save(app, _links.value + (key to l.copy(status = status, score = score.coerceIn(0, 10), rewatches = rewatches.coerceIn(0, 999),
                    dirty = true, sync = Sync.PENDING, error = null, at = System.currentTimeMillis())))
            }
            flush(app)
        }
    }

    /** Progress went to MAL for [key] (from TrackV2 / AnimeSync): records the state shown on the series page. */
    fun progressResult(context: Context, key: String, malId: Int?, manga: Boolean, title: String, ok: Boolean, error: String?, unit: Int = 0) {
        val app = context.applicationContext
        scope.launch {
            lock.withLock {
                ensureLoaded(app)
                val old = _links.value[key]
                val id = old?.malId ?: malId ?: return@withLock
                val base = old ?: Link(key, id, manga, title)
                save(app, _links.value + (key to base.copy(progress = maxOf(base.progress, unit),
                    sync = if (ok) (if (base.dirty) Sync.PENDING else Sync.SYNCED) else Sync.FAILED, error = if (ok) null else error, at = System.currentTimeMillis())))
            }
        }
    }

    /** "Sync now" (Settings → Tracking and the sheet): sends every waiting change and the Tracking V2 queue. */
    fun syncNow(context: Context) {
        val app = context.applicationContext
        scope.launch { flush(app, force = true) }
        dev.asfakul.yumeiro.tracking.v2.TrackV2.syncNow(app)
    }

    fun waiting(): Int = _links.value.values.count { it.dirty || it.sync == Sync.FAILED }

    /** Sends every dirty link. Returns true when nothing is left. */
    suspend fun flush(app: Context, force: Boolean = false): Boolean = withContext(Dispatchers.IO) {
        lock.withLock {
            ensureLoaded(app)
            val due = _links.value.values.filter { it.dirty && (force || it.sync != Sync.FAILED || System.currentTimeMillis() - it.at > 60_000L) }
            if (due.isEmpty()) return@withLock
            if (!MyAnimeList.signedIn) {
                var m = _links.value
                due.forEach { l -> m = m + (l.key to l.copy(sync = Sync.FAILED, error = ERR_SIGNED_OUT)) }
                save(app, m); return@withLock
            }
            val client = NetworkClient.get(app)
            var m = _links.value
            for (l in due) {
                val r = runCatching { pushStatus(app, client, l) }
                m = m + (l.key to (m[l.key] ?: l).let { cur ->
                    r.fold(
                        onSuccess = { cur.copy(dirty = false, sync = Sync.SYNCED, error = null, at = System.currentTimeMillis()) },
                        onFailure = { e -> cur.copy(sync = Sync.FAILED, error = friendly(e), at = System.currentTimeMillis()) },
                    )
                })
            }
            save(app, m)
        }
        val left = _links.value.values.any { it.dirty }
        if (left && MyAnimeList.signedIn) schedule(app)
        !left
    }

    const val ERR_SIGNED_OUT = "signed_out"
    const val ERR_NOT_FOUND = "not_found"
    const val ERR_NETWORK = "network"

    internal fun friendly(e: Throwable): String = when {
        e is MalHttp && e.code == 401 -> ERR_SIGNED_OUT
        e is MalHttp && e.code == 404 -> ERR_NOT_FOUND
        e is java.io.IOException -> ERR_NETWORK
        else -> e.message?.take(120) ?: e.javaClass.simpleName
    }

    class MalHttp(val code: Int) : java.io.IOException("MyAnimeList HTTP $code")

    /** The form sent to MAL for a link (pure; unit tested). Progress is not part of it (watching sends that). */
    internal fun statusForm(l: Link): Map<String, String> = buildMap {
        l.status?.let { put("status", it.of(l.manga)) }
        put("score", l.score.coerceIn(0, 10).toString())
        if (l.manga) put("num_times_reread", l.rewatches.toString()) else put("num_times_rewatched", l.rewatches.toString())
    }

    private fun pushStatus(app: Context, client: OkHttpClient, l: Link) {
        val token = MyAnimeList.validToken(app, client) ?: throw MalHttp(401)
        val url = "https://api.myanimelist.net/v2/${if (l.manga) "manga" else "anime"}/${l.malId}/my_list_status"
        fun call(t: String): Int {
            val body = FormBody.Builder().also { b -> statusForm(l).forEach { (k, v) -> b.add(k, v) } }.build()
            return client.newCall(Request.Builder().url(url).patch(body).header("Authorization", "Bearer $t").build()).execute().use { it.code }
        }
        var code = call(token)
        if (code == 401) { val fresh = MyAnimeList.validToken(app, client, force = true) ?: throw MalHttp(401); code = call(fresh) }
        if (code !in 200..299) throw MalHttp(code)
    }

    /** Title search on MAL (anime or manga; novels are MAL "light_novel" manga). `id:` answers that one title. */
    suspend fun search(context: Context, query: String, manga: Boolean, novel: Boolean = false): List<Hit> = withContext(Dispatchers.IO) {
        val app = context.applicationContext
        val client = NetworkClient.get(app)
        val token = MyAnimeList.validToken(app, client)
        fun req(url: String) = Request.Builder().url(url).also { b ->
            if (token != null) b.header("Authorization", "Bearer $token") else b.header("X-MAL-CLIENT-ID", MyAnimeList.clientId())
        }.build()
        val kind = if (manga) "manga" else "anime"
        val fields = if (manga) "num_chapters,media_type" else "num_episodes,media_type"
        parseOverride(query)?.let { id ->
            val o = client.newCall(req("https://api.myanimelist.net/v2/$kind/$id?fields=$fields")).execute().use { r ->
                if (r.code == 404) return@withContext emptyList(); if (!r.isSuccessful) throw MalHttp(r.code); JSONObject(r.body.string()) }
            return@withContext listOfNotNull(hit(o, manga))
        }
        val q = query.trim().take(64).takeIf { it.length >= 2 } ?: return@withContext emptyList()
        val url = "https://api.myanimelist.net/v2/$kind".toHttpUrl().newBuilder().addQueryParameter("q", q).addQueryParameter("limit", "15")
            .addQueryParameter("fields", fields).addQueryParameter("nsfw", "true").build().toString()
        val o = client.newCall(req(url)).execute().use { r -> if (!r.isSuccessful) throw MalHttp(r.code); JSONObject(r.body.string()) }
        parseSearch(o, manga, novel)
    }

    internal fun parseSearch(o: JSONObject, manga: Boolean, novel: Boolean): List<Hit> {
        val data = o.optJSONArray("data") ?: return emptyList()
        val all = (0 until data.length()).mapNotNull { i -> data.optJSONObject(i)?.optJSONObject("node")?.let { hit(it, manga) } }
        if (!manga) return all
        // Manga titles first for manga, light novels first for novels (MAL lists both as "manga").
        val isNovel = { h: Hit -> h.type?.contains("novel", true) == true }
        return all.sortedBy { if (novel) !isNovel(it) else isNovel(it) }
    }

    private fun hit(n: JSONObject, manga: Boolean): Hit? {
        val id = n.optInt("id").takeIf { it > 0 } ?: return null
        val pic = n.optJSONObject("main_picture")?.let { it.optString("medium").ifBlank { it.optString("large") } }?.ifBlank { null }
        val total = (if (manga) n.optInt("num_chapters") else n.optInt("num_episodes")).takeIf { it > 0 }
        return Hit(id, n.optString("title"), pic, total, n.optString("media_type").ifBlank { null })
    }

    /** Reads the person's MAL name and picture after sign-in (shown in Settings → Tracking). */
    suspend fun refreshProfile(context: Context) = withContext(Dispatchers.IO) {
        val app = context.applicationContext
        val client = NetworkClient.get(app)
        val t = MyAnimeList.validToken(app, client) ?: return@withContext
        runCatching {
            client.newCall(Request.Builder().url("https://api.myanimelist.net/v2/users/@me?fields=picture").header("Authorization", "Bearer $t").build())
                .execute().use { r -> if (r.isSuccessful) JSONObject(r.body.string()) else null }
        }.getOrNull()?.let { o ->
            o.optString("name").ifBlank { null }?.let { dev.asfakul.yumeiro.online.OnlineSettings.setSecret(app, "mal_user", it) }
            dev.asfakul.yumeiro.online.OnlineSettings.setSecret(app, "mal_avatar", o.optString("picture").ifBlank { null })
        }
    }

    fun avatar(): String? = dev.asfakul.yumeiro.online.OnlineSettings.secret("mal_avatar")

    fun schedule(context: Context) {
        val wm = runCatching { WorkManager.getInstance(context.applicationContext) }.getOrNull() ?: return
        val req = OneTimeWorkRequestBuilder<MalTrackWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setInitialDelay(15, TimeUnit.SECONDS).build()
        runCatching { wm.enqueueUniqueWork(WORK, ExistingWorkPolicy.REPLACE, req) }
    }

    internal fun resetForTests() { _links.value = emptyMap(); loaded = false }
}

/** Sends waiting MyAnimeList changes when the phone is online (survives the app being closed). */
class MalTrackWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result { MalTrack.flush(applicationContext); return Result.success() }
}
