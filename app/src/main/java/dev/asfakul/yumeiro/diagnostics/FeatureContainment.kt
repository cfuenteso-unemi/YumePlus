/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.diagnostics

import android.content.Context
import dev.asfakul.yumeiro.FeatureFlags.Flag
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 22-Dec item 72: the app's major features, each with
 * - a health state from its own recent errors (Healthy / Degraded / Failing), shown in Settings > Diagnostics,
 * - a kill switch (Settings > Diagnostics > Disable feature) that turns its feature flags off, so the feature hides
 *   the way it already does when its flag is off (every flag's off path is the tested older behaviour),
 * - Safe Mode: after [StartupGuard.SAFE_AFTER] starts in a row that never got to a stable screen, every switchable
 *   feature is off until the person turns Safe Mode off (like Chrome's safe mode or VS Code --disable-extensions).
 * Only features with a whole-feature flag can be switched off; the rest (Player, Library, Settings…) still get health.
 */
object FeatureContainment {
    enum class Feature(val label: String, val packages: List<String>, val flags: List<Flag> = emptyList()) {
        PLAYER("Player", listOf(".player.", ".ui.screens.video.", ".stream.")),
        EXTENSIONS("Extensions", listOf(".online.Extension", ".sources.ecosystem.", ".sources.scripts.", "com.lagradost.")),
        SCRIPT_ECOSYSTEMS("Vega, Nuvio, SkyStream and other script extensions", listOf(".sources.scripts.", ".sources.js."),
            listOf(Flag.SCRIPTS_VEGA, Flag.SCRIPTS_NUVIO, Flag.SCRIPTS_SKYSTREAM, Flag.SCRIPTS_ZANGETSU, Flag.SCRIPTS_HIKARI, Flag.SCRIPTS_SORA, Flag.SCRIPTS_MIRUTIME, Flag.SCRIPTS_SEANIME)),
        STREMIO("Stremio add-ons", listOf(".sources.stremio.", ".addons."), listOf(Flag.STREAM_ADDONS, Flag.F05_STREMIO_STREAMS, Flag.STREMIO_LOCAL_INDEX)),
        WEBSITE_SOURCE("Website sources", listOf(".sources.websites.", ".online.web.", ".ui.screens.sites."), listOf(Flag.WEBSITE_TAB, Flag.WEB_DOWNLOAD_LISTENER)),
        DOWNLOADS("Downloads", listOf(".online.download.")),
        LIBRARY("Library, reading and music", listOf(".library.", ".music.", ".youtube.music.", ".lyrics.")),
        TELEGRAM("Telegram", listOf(".online.telegram."), listOf(Flag.TELEGRAM_PUBLIC, Flag.TELEGRAM_LOGIN)),
        REDDIT("Reddit", listOf(".online.reddit.")),
        LIVE_TV("Live TV", listOf(".online.live", ".ui.screens.live")),
        SPORTS("Sports", listOf(".sports.")),
        UPCOMING("Upcoming", listOf(".online.upcoming."), listOf(Flag.UPCOMING, Flag.UPCOMING_SECTIONS)),
        TORRENT("Built-in torrent", listOf(".torrent"), listOf(Flag.BUILTIN_TORRENT)),
        MANGA_TRANSLATE("Manga translation", listOf("MangaTranslate"), listOf(Flag.MANGA_TRANSLATE)),
        TRACKERS("Trackers", listOf(".tracking.", ".scrobble.")),
        YTG_CLOUD("YTG Cloud", listOf(".cloud.")),
        NOTIFICATIONS("Notifications", listOf(".notify.")),
        BACKUP("Backup and restore", listOf(".backup.")),
        SETTINGS("Settings", listOf(".ui.screens.settings.")),
        ;

        val switchable: Boolean get() = flags.isNotEmpty()
    }

    enum class Health { HEALTHY, DEGRADED, FAILING }

    /** Errors in [WINDOW_MS]: none = Healthy, 1-2 = Degraded, [FAILING_AT] or more = Failing. */
    const val WINDOW_MS = 10 * 60_000L
    const val FAILING_AT = 3

    /**
     * Pure: which feature an error belongs to, from where it was caught and its stack (the first app frame that names a
     * feature package wins; specific features before Extensions). Null when it names none.
     */
    fun classify(where: String, error: Throwable?): Feature? {
        val frames = buildList {
            add(where)
            generateSequence(error) { it.cause }.take(4).forEach { t -> t.stackTrace.take(40).forEach { add(it.className + "." + it.methodName) } }
        }
        val order = Feature.entries.sortedBy { if (it == Feature.EXTENSIONS) 1 else 0 }
        val hit = frames.firstNotNullOfOrNull { f -> order.firstOrNull { feature -> feature.packages.any { p -> f.contains(p) } } }
        return hit ?: Feature.EXTENSIONS.takeIf { where.contains("extension", true) || where.contains("plugin", true) }
    }

    /** Pure: the health for error times [at] (ms) at [now]. */
    fun healthOf(at: List<Long>, now: Long): Health =
        when (dev.asfakul.yumeiro.metrics.HealthWindow.level(at, now, WINDOW_MS, FAILING_AT)) {
            dev.asfakul.yumeiro.metrics.HealthWindow.Level.HEALTHY -> Health.HEALTHY
            dev.asfakul.yumeiro.metrics.HealthWindow.Level.DEGRADED -> Health.DEGRADED
            dev.asfakul.yumeiro.metrics.HealthWindow.Level.FAILING -> Health.FAILING
        }

    private val errors = HashMap<Feature, ArrayDeque<Long>>()
    private val _tick = MutableStateFlow(0)
    /** Bumps on every new error or reset, so the Diagnostics card refreshes. */
    val tick: StateFlow<Int> = _tick.asStateFlow()

    /** Called by DiagLog.error for every caught error. Never throws. */
    fun noteError(where: String, error: Throwable?, now: Long = System.currentTimeMillis()) {
        val f = runCatching { classify(where, error) }.getOrNull() ?: return
        synchronized(errors) {
            val q = errors.getOrPut(f) { ArrayDeque() }
            q.addLast(now); while (q.size > 50) q.removeFirst()
        }
        _tick.value = _tick.value + 1
    }

    fun health(f: Feature, now: Long = System.currentTimeMillis()): Health = synchronized(errors) { healthOf(errors[f]?.toList().orEmpty(), now) }
    fun recentErrors(f: Feature, now: Long = System.currentTimeMillis()): Int = synchronized(errors) { dev.asfakul.yumeiro.metrics.HealthWindow.count(errors[f]?.toList().orEmpty(), now, WINDOW_MS) }

    /** Manual reset (Settings > Diagnostics): forgets the feature's errors; null = every feature. */
    fun reset(f: Feature? = null) {
        synchronized(errors) { if (f == null) errors.clear() else errors.remove(f) }
        _tick.value = _tick.value + 1
    }

    // ---- Kill switches + Safe Mode ----

    private const val PREFS = "feature_switches"
    private const val KEY_OFF = "off"
    private val _off = MutableStateFlow<Set<Feature>>(emptySet())
    val off: StateFlow<Set<Feature>> = _off.asStateFlow()

    /** Pure: flag keys that must read false: those of every feature switched off, or of every switchable one in Safe Mode. */
    fun blockedFlagKeys(off: Set<Feature>, safeMode: Boolean): Set<String> =
        (if (safeMode) Feature.entries.filter { it.switchable } else off.toList()).flatMap { f -> f.flags.map { it.key } }.toSet()

    /** Read by FeatureFlags when it loads its file (same moment, same thread). */
    fun blockedFlagKeys(context: Context): Set<String> = runCatching {
        val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val off = decodeFeatures(p.getString(KEY_OFF, null))
        _off.value = off
        blockedFlagKeys(off, StartupGuard.safeMode(context))
    }.getOrDefault(emptySet())

    fun setOff(context: Context, f: Feature, disabled: Boolean) {
        if (!f.switchable) return
        val next = if (disabled) _off.value + f else _off.value - f
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_OFF, next.joinToString(",") { it.name }).apply()
        _off.value = next
        dev.asfakul.yumeiro.FeatureFlags.reload()
        DiagLog.log(DiagLog.Cat.FEATURE, "Diagnostics", "${f.label} ${if (disabled) "disabled" else "enabled"} by the user")
    }

    internal fun resetForTest() { synchronized(errors) { errors.clear() }; _off.value = emptySet() }
}

/**
 * 22-Dec item 72 C: counts starts that crashed before the main screen was stable (up [STABLE_MS], or left normally).
 * Only a real crash counts (the crash handler calls [crashed]); a force-stop or a swipe-away never does.
 * [SAFE_AFTER] such starts in a row turn Safe Mode on; it stays on until the person turns it off.
 */
object StartupGuard {
    const val SAFE_AFTER = 3
    const val STABLE_MS = 8_000L
    private const val PREFS = "yu_startup_guard"
    private const val KEY_CRASHED = "crashed_starts"
    private const val KEY_SAFE = "safe_mode"
    @Volatile private var started = false
    @Volatile private var confirmed = false
    private val _safe = MutableStateFlow(false)
    val safe: StateFlow<Boolean> = _safe.asStateFlow()

    /** Pure: the next count after a crash while starting, and whether Safe Mode turns on. */
    fun next(crashedStarts: Int): Pair<Int, Boolean> = dev.asfakul.yumeiro.metrics.CrashStreak.next(crashedStarts, SAFE_AFTER)

    /** The main screen was created (not a background wake-up). */
    fun begin(context: Context) {
        started = true; confirmed = false
        safeMode(context)
    }

    /** The crash handler: counts it when this start had not become stable yet. Commits, the process is ending. */
    fun crashed(context: Context) {
        if (!started || confirmed) return
        val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val (n, safe) = next(p.getInt(KEY_CRASHED, 0))
        p.edit().putInt(KEY_CRASHED, n).apply { if (safe) putBoolean(KEY_SAFE, true) }.commit()
        if (safe) DiagLog.log(DiagLog.Cat.FEATURE, "Startup", "Safe Mode on: $n starts in a row crashed before the app was ready")
    }

    fun confirm(context: Context) {
        if (confirmed || !started) return
        confirmed = true
        runCatching {
            val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            if (p.getInt(KEY_CRASHED, 0) != 0) p.edit().putInt(KEY_CRASHED, 0).apply()
        }
    }

    fun safeMode(context: Context): Boolean = runCatching {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_SAFE, false)
    }.getOrDefault(false).also { _safe.value = it }

    fun leaveSafeMode(context: Context) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_SAFE, false).putInt(KEY_CRASHED, 0).commit()
        _safe.value = false
        dev.asfakul.yumeiro.FeatureFlags.reload()
        DiagLog.log(DiagLog.Cat.FEATURE, "Startup", "Safe Mode turned off by the user")
    }

    internal fun resetForTest() { started = false; confirmed = false; _safe.value = false }
}

/** The switched-off features as saved ("PLAYER,TELEGRAM"); unknown names are skipped. */
internal fun decodeFeatures(s: String?): Set<FeatureContainment.Feature> =
    s.orEmpty().split(',').mapNotNull { n -> FeatureContainment.Feature.entries.firstOrNull { it.name == n.trim() } }.toSet()
