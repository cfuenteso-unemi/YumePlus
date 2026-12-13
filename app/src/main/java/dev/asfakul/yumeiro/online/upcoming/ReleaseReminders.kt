/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.online.upcoming

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.l10n.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.util.concurrent.TimeUnit

/**
 * r48 item 28: per-title release reminders on the Upcoming page (anime, series, movies).
 *
 * The bell on an Upcoming title keeps it here (per profile, backed up with the Library). [ReleaseReminderWorker]
 * wakes once at the next air time (WorkManager, no exact alarm, no polling loop), posts one notification per
 * episode or release (the inbox id is the episode's, so a second run never repeats it), moves a series or anime to
 * its next listed episode from the calendars Upcoming already loads (Simkl, free), and schedules itself again.
 * Titles you follow (My List: Watching / Plan to watch / On hold, bell on) get a reminder on their own when they show
 * up in those calendars; turning one off keeps it off. A movie's reminder ends after its release notice. A title with no next date stays, shown as "Date not announced".
 * Respects Settings → Notifications → new episodes (the same switch and channel as tracker episode alerts).
 * Times: the calendar's air time when it has one, otherwise 09:00 on the day, both in the phone's current zone.
 */
object ReleaseReminders {
    data class Reminder(
        val key: String, val kind: Upcoming.Kind, val title: String, val poster: String?,
        /** Next air day, or null when no date is listed now. */
        val day: LocalDate?, val time: LocalTime?, val label: String?,
        /** The fire key of the last notice sent (dedupe). */
        val lastFired: String? = null,
        /** Added on its own: a title you follow (My List, bell on) showed up in the release calendars. */
        val auto: Boolean = false,
    )

    const val MAX = 200
    private const val TAG = "ReleaseReminders"
    private const val KEY = "list"
    private const val KEY_OFF = "off"
    private const val KEY_LAST_RUN = "last_run"
    private const val WORK = "release_reminders"
    val DEFAULT_TIME: LocalTime = LocalTime.of(9, 0)
    private const val MIN_WAKE_MS = 15L * 60 * 1000
    private const val MAX_WAKE_MS = 12L * 60 * 60 * 1000

    private val _all = MutableStateFlow<List<Reminder>>(emptyList())
    val all: StateFlow<List<Reminder>> = _all.asStateFlow()
    @Volatile private var loadedFor: String? = null

    private fun prefsName(c: Context) = dev.asfakul.yumeiro.profiles.Profiles.prefsName(c, "release_reminders")
    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences(prefsName(c), Context.MODE_PRIVATE)

    fun load(c: Context) {
        val n = prefsName(c)
        if (loadedFor == n) return
        _all.value = decode(prefs(c).getString(KEY, null))
        loadedFor = n
    }

    private fun save(c: Context, list: List<Reminder>) {
        _all.value = list
        prefs(c).edit().putString(KEY, encode(list)).apply()
    }

    // ---- pure ----

    /**
     * One title of one kind, by its folded title: Upcoming lists come from several sources (Simkl, TMDB, TVmaze,
     * Wikidata) whose ids don't match, and the worker reads the free Simkl calendars to find the next episode.
     */
    fun keyOf(e: Upcoming.Entry, kind: Upcoming.Kind): String = kind.name + ":" + UpcomingFilter.fold(e.title)

    fun fromEntry(e: Upcoming.Entry, kind: Upcoming.Kind) = Reminder(keyOf(e, kind), kind, e.title, e.posterUrl, e.day, e.time, e.episodeLabel)

    fun fireAt(r: Reminder, zone: ZoneId): Instant? = r.day?.atTime(r.time ?: DEFAULT_TIME)?.atZone(zone)?.toInstant()

    fun fireKey(r: Reminder): String? = r.day?.let { "${r.key}|$it|${r.label.orEmpty()}" }

    fun due(r: Reminder, now: Instant, zone: ZoneId): Boolean {
        val at = fireAt(r, zone) ?: return false
        return !at.isAfter(now) && fireKey(r) != r.lastFired
    }

    /** Pure: the next time any reminder needs a run, or null. */
    fun nextWake(list: List<Reminder>, now: Instant, zone: ZoneId): Instant? =
        list.filter { fireKey(it) != it.lastFired }.mapNotNull { fireAt(it, zone) }.filter { it.isAfter(now) }.minOrNull()

    /**
     * Pure: [r] moved to its next listed release in [entries] (the calendars of its kind). A series or anime that was
     * already announced keeps waiting for the soonest episode on or after today that wasn't notified; nothing listed
     * keeps the date it has (or none).
     */
    fun advance(r: Reminder, entries: List<Upcoming.Entry>, today: LocalDate): Reminder {
        val next = entries.asSequence().filter { keyOf(it, r.kind) == r.key && !it.day.isBefore(today) }
            .map { fromEntry(it, r.kind).copy(lastFired = r.lastFired, poster = it.posterUrl ?: r.poster) }
            .filter { fireKey(it) != r.lastFired }
            .minByOrNull { it.day!! }
        return next ?: r
    }

    /**
     * Q12 (r52, owner: "reminders for upcoming stream episodes, per provider or all providers"). Any extension that
     * lists a title's next episode (CloudStream `nextAiring`) gives the title page a bell. Its reminder has the same
     * key as the calendars' one for that title, so both bells are one reminder and the calendars keep moving it to the
     * next episode. Null when the source lists no next episode. Pure.
     */
    fun fromSource(title: String, anime: Boolean, poster: String?, next: dev.asfakul.yumeiro.online.OnlineNextAiring?, zone: ZoneId): Reminder? {
        val folded = UpcomingFilter.fold(title)
        val n = next?.takeIf { it.unixTime > 0 && folded.isNotBlank() } ?: return null
        val kind = if (anime) Upcoming.Kind.ANIME else Upcoming.Kind.SERIES
        val at = Instant.ofEpochSecond(n.unixTime).atZone(zone)
        val label = if (n.season != null) "S${n.season} E${n.episode}" else "E${n.episode}"
        return Reminder(kind.name + ":" + folded, kind, title, poster, at.toLocalDate(), at.toLocalTime().withSecond(0).withNano(0), label)
    }

    /**
     * Pure: [list] with the reminder of [r]'s title moved to [r]'s release when that release was not notified yet and
     * the kept one has no date, was already notified, or is later. Anything else stays as it is.
     */
    fun refreshFrom(list: List<Reminder>, r: Reminder): List<Reminder> = list.map { cur ->
        if (cur.key != r.key) return@map cur
        val fresh = r.copy(lastFired = cur.lastFired, auto = cur.auto, poster = r.poster ?: cur.poster)
        val take = fireKey(fresh) != cur.lastFired && (cur.day == null || fireKey(cur) == cur.lastFired || r.day?.isBefore(cur.day) == true)
        if (take) fresh else cur
    }

    /** "in 2 d 3 h", "in 3 h 20 min", "in 12 min", "Out now", "Date not announced". */
    fun countdown(r: Reminder, now: Instant, zone: ZoneId): String {
        val at = fireAt(r, zone) ?: return tr(R.string.rr_no_date, "Date not announced")
        val mins = (at.epochSecond - now.epochSecond) / 60
        if (mins <= 0) return tr(R.string.rr_out_now, "Out now")
        val d = mins / (24 * 60); val h = (mins / 60) % 24; val m = mins % 60
        return when {
            d > 0 -> tr(R.string.rr_in_dh, "in %1\$d d %2\$d h", d.toInt(), h.toInt())
            h > 0 -> tr(R.string.rr_in_hm, "in %1\$d h %2\$d min", h.toInt(), m.toInt())
            else -> tr(R.string.rr_in_m, "in %1\$d min", m.toInt().coerceAtLeast(1))
        }
    }

    /** A title you follow, by folded name, and the calendars it can show up in. */
    data class Followed(val folded: String, val kinds: Set<Upcoming.Kind>)

    /** What the worker follows on its own: series not finished or dropped with their bell on; movies planned with it on. */
    fun followed(all: List<dev.asfakul.yumeiro.online.OnlineBookmarks.Bookmark>): List<Followed> = all.mapNotNull { b ->
        if (!b.notify || !b.listed) return@mapNotNull null
        val st = b.status
        if (st == dev.asfakul.yumeiro.online.OnlineBookmarks.Status.COMPLETED || st == dev.asfakul.yumeiro.online.OnlineBookmarks.Status.DROPPED) return@mapNotNull null
        val movie = b.type?.contains("movie", true) == true
        if (movie && st != dev.asfakul.yumeiro.online.OnlineBookmarks.Status.PLAN) return@mapNotNull null
        val f = UpcomingFilter.fold(b.name).ifBlank { return@mapNotNull null }
        Followed(f, if (movie) setOf(Upcoming.Kind.MOVIES) else setOf(Upcoming.Kind.SERIES, Upcoming.Kind.ANIME))
    }

    /**
     * Pure: [list] plus a reminder for every followed title that is listed in [byKind] (soonest entry on or after
     * [today]) and that you did not turn off ([off]).
     */
    fun autoAdd(list: List<Reminder>, followed: List<Followed>, byKind: Map<Upcoming.Kind, List<Upcoming.Entry>>, today: LocalDate, off: Set<String>): List<Reminder> {
        if (followed.isEmpty()) return list
        val have = list.mapTo(HashSet()) { it.key }
        val add = ArrayList<Reminder>()
        for ((kind, entries) in byKind) {
            val names = followed.filter { kind in it.kinds }.mapTo(HashSet()) { it.folded }
            if (names.isEmpty()) continue
            entries.asSequence().filter { !it.day.isBefore(today) && UpcomingFilter.fold(it.title) in names }.sortedBy { it.day }.forEach { e ->
                val r = fromEntry(e, kind).copy(auto = true)
                if (r.key !in have && r.key !in off) { have += r.key; add += r }
            }
        }
        return if (add.isEmpty()) list else (list + add).take(MAX)
    }

    fun toggle(list: List<Reminder>, r: Reminder): List<Reminder> =
        if (list.any { it.key == r.key }) list.filterNot { it.key == r.key } else (listOf(r) + list).take(MAX)

    fun encode(list: List<Reminder>): String = JSONArray().also { a ->
        list.forEach { r ->
            a.put(JSONObject().put("k", r.key).put("kind", r.kind.name).put("t", r.title).put("p", r.poster ?: "")
                .put("d", r.day?.toString() ?: "").put("tm", r.time?.toString() ?: "").put("l", r.label ?: "").put("f", r.lastFired ?: "").put("a", r.auto))
        }
    }.toString()

    fun decode(s: String?): List<Reminder> = runCatching {
        val a = JSONArray(s ?: return emptyList())
        (0 until a.length()).mapNotNull { i ->
            val o = a.optJSONObject(i) ?: return@mapNotNull null
            val kind = Upcoming.Kind.entries.firstOrNull { it.name == o.optString("kind") } ?: return@mapNotNull null
            Reminder(
                o.optString("k").ifBlank { return@mapNotNull null }, kind, o.optString("t"), o.optString("p").ifBlank { null },
                o.optString("d").ifBlank { null }?.let { runCatching { LocalDate.parse(it) }.getOrNull() },
                o.optString("tm").ifBlank { null }?.let { runCatching { LocalTime.parse(it) }.getOrNull() },
                o.optString("l").ifBlank { null }, o.optString("f").ifBlank { null }, o.optBoolean("a", false),
            )
        }
    }.getOrDefault(emptyList())

    // ---- device ----

    fun isOn(key: String) = _all.value.any { it.key == key }

    /** The bell: adds or removes [e]; schedules the next wake. */
    fun toggle(c: Context, e: Upcoming.Entry, kind: Upcoming.Kind): Boolean {
        load(c)
        val r = fromEntry(e, kind)
        val next = toggle(_all.value, r)
        val on = next.any { it.key == r.key }
        setOff(c, r.key, !on)
        save(c, next)
        schedule(c)
        return on
    }

    /** Q12 (r52): the title page's bell (any extension that lists the next episode). */
    fun toggle(c: Context, r: Reminder): Boolean {
        load(c)
        val next = toggle(_all.value, r)
        val on = next.any { it.key == r.key }
        setOff(c, r.key, !on)
        save(c, next)
        schedule(c)
        return on
    }

    /** Q12 (r52): a title page or the episode check saw the source's next episode: an existing reminder follows it. */
    fun noteSource(c: Context, r: Reminder) {
        load(c)
        val next = refreshFrom(_all.value, r)
        if (next != _all.value) { save(c, next); schedule(c) }
    }

    fun remove(c: Context, key: String) { load(c); setOff(c, key, true); save(c, _all.value.filterNot { it.key == key }); schedule(c) }

    /** Titles you turned off: they are not added again on their own. */
    private fun off(c: Context): Set<String> = prefs(c).getStringSet(KEY_OFF, null)?.toSet().orEmpty()
    private fun setOff(c: Context, key: String, off: Boolean) {
        val cur = off(c)
        val next = if (off) (cur + key).toList().takeLast(500).toSet() else cur - key
        if (next != cur) prefs(c).edit().putStringSet(KEY_OFF, next).apply()
    }

    private fun followedNow(c: Context): List<Followed> = runCatching {
        dev.asfakul.yumeiro.online.OnlineBookmarks.ensureLoaded(c)
        followed(dev.asfakul.yumeiro.online.OnlineBookmarks.items.value)
    }.getOrDefault(emptyList())

    /** Upcoming page: adds followed titles found in the list it just showed. Disk: call on Dispatchers.IO. */
    fun autoFromShown(c: Context, kind: Upcoming.Kind, entries: List<Upcoming.Entry>, today: LocalDate) {
        load(c)
        val next = autoAdd(_all.value, followedNow(c), mapOf(kind to entries), today, off(c))
        if (next.size != _all.value.size) { save(c, next); schedule(c) }
    }

    /** One run: refresh the next dates, notify what is out, schedule the next wake. Returns how many were sent. */
    suspend fun run(c: Context, now: Instant = Instant.now(), zone: ZoneId = ZoneId.systemDefault()): Int = withContext(Dispatchers.IO) {
        load(c)
        prefs(c).edit().putLong(KEY_LAST_RUN, now.toEpochMilli()).apply()
        var list = _all.value
        val followed = followedNow(c)
        if (list.isEmpty() && followed.isEmpty()) { schedule(c, now, zone, fromWorker = true); return@withContext 0 }
        val today = now.atZone(zone).toLocalDate()
        val client = dev.asfakul.yumeiro.network.NetworkClient.get(c)
        val kinds = (list.map { it.kind } + followed.flatMap { it.kinds }).distinct()
        val byKind = kinds.associateWith { k ->
            (if (Upcoming.isFresh(c, k)) Upcoming.cached(c, k, today) else null)
                ?: runCatching { Upcoming.refresh(c, client, k, today, zone) }.getOrNull()
                ?: Upcoming.cached(c, k, today).orEmpty()
        }
        list = autoAdd(list, followed, byKind, today, off(c))
        list = list.map { advance(it, byKind[it.kind].orEmpty(), today) }
        var sent = 0
        list = list.mapNotNull { r ->
            if (!due(r, now, zone)) return@mapNotNull r
            val fk = fireKey(r)!!
            val title = when (r.kind) {
                Upcoming.Kind.MOVIES -> tr(R.string.rr_movie_out, "%1\$s is out", r.title)
                else -> r.label?.let { tr(R.string.rr_episode_out, "%1\$s: %2\$s is out", r.title, it) } ?: tr(R.string.rr_new_episode, "%1\$s has a new episode", r.title)
            }
            runCatching {
                val ok = dev.asfakul.yumeiro.notify.AppNotifier.post(c, dev.asfakul.yumeiro.notify.Inbox.Item(
                    id = "rel-$fk", kind = dev.asfakul.yumeiro.notify.Inbox.Kind.EPISODE, title = title,
                    body = tr(R.string.rr_body, "Your reminder from Upcoming. Tap to open Yumeiro."), at = now.toEpochMilli(),
                ), notificationId = 0x6800 + (r.key.hashCode() and 0x7ff))
                if (ok) sent += 1
                Unit
            }.onFailure { Log.w(TAG, "notify", it) }
            // A movie's reminder ends with its release notice; a series waits for its next episode.
            if (r.kind == Upcoming.Kind.MOVIES) null else r.copy(lastFired = fk)
        }
        save(c, list)
        schedule(c, now, zone, fromWorker = true)
        sent
    }

    /** The next wake, between 15 min and 12 h away (12 h also picks up newly listed episodes); none when empty. */
    fun wakeDelayMs(list: List<Reminder>, now: Instant, zone: ZoneId): Long? {
        if (list.isEmpty()) return null
        val at = nextWake(list, now, zone) ?: return MAX_WAKE_MS
        return (at.toEpochMilli() - now.toEpochMilli()).coerceIn(MIN_WAKE_MS, MAX_WAKE_MS)
    }

    /** [fromWorker]: the run itself schedules the next one after it (REPLACE would cancel the running run). */
    fun schedule(c: Context, now: Instant = Instant.now(), zone: ZoneId = ZoneId.systemDefault(), fromWorker: Boolean = false) {
        runCatching {
            load(c)
            val wm = WorkManager.getInstance(c.applicationContext)
            // Followed titles with no reminder yet: looked for in the calendars twice a day.
            val following = _all.value.isEmpty() && followedNow(c).isNotEmpty()
            val sinceRun = now.toEpochMilli() - prefs(c).getLong(KEY_LAST_RUN, 0L)
            val delay = (wakeDelayMs(_all.value, now, zone) ?: if (following) MAX_WAKE_MS else null)
                ?.coerceAtMost((MAX_WAKE_MS - sinceRun).coerceAtLeast(60_000L))
            if (delay == null) { wm.cancelUniqueWork(WORK); return }
            val req = OneTimeWorkRequestBuilder<ReleaseReminderWorker>().setInitialDelay(delay, TimeUnit.MILLISECONDS)
                .setConstraints(androidx.work.Constraints.Builder().setRequiredNetworkType(androidx.work.NetworkType.NOT_REQUIRED).build()).build()
            wm.enqueueUniqueWork(WORK, if (fromWorker) ExistingWorkPolicy.APPEND_OR_REPLACE else ExistingWorkPolicy.REPLACE, req)
        }.onFailure { Log.w(TAG, "schedule", it) }
    }
}

class ReleaseReminderWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        runCatching { ReleaseReminders.run(applicationContext) }.onFailure { ReleaseReminders.schedule(applicationContext, fromWorker = true) }
        return Result.success()
    }
}
