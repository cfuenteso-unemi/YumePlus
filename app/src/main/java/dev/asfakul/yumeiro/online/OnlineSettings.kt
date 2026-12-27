/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.online

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Preferences for online videos. */
object OnlineSettings {
    @Volatile private var prefs: SharedPreferences? = null
    /** Account tokens and API keys. Kept in their own file so backups can exclude them. */
    @Volatile private var secrets: SharedPreferences? = null
    /** FINAL-8: set last, so a caller that sees it also sees [prefs], [secrets] and the loaded values. */
    @Volatile private var ready = false
    /** Test hook: runs inside [init] right after [prefs] is set (where the FINAL-8 race was). */
    @androidx.annotation.VisibleForTesting @Volatile internal var initPauseForTests: (() -> Unit)? = null

    private val _adult = MutableStateFlow(false)
    /** Show 18+ extensions and titles (off by default; turning on needs an age confirmation). */
    val adult: StateFlow<Boolean> = _adult.asStateFlow()

    private val _adultPrivate = MutableStateFlow(true)
    /**
     * Keep 18+ activity private: watched 18+ titles are still saved (resume works, search finds
     * them) but never appear in feeds, suggestions, Continue watching or Home.
     */
    val adultPrivate: StateFlow<Boolean> = _adultPrivate.asStateFlow()

    /** r48 item 12: the player's quick-skip button length in seconds when no intro times are known (0 = no button). */
    private val _quickSkipSec = MutableStateFlow(QUICK_SKIP_DEFAULT)
    val quickSkipSec: StateFlow<Int> = _quickSkipSec.asStateFlow()
    const val QUICK_SKIP_DEFAULT = 85
    val QUICK_SKIP_CHOICES = listOf(0, 30, 42, 60, 85, 90, 120)
    fun setQuickSkip(context: Context, sec: Int) {
        init(context); val v = sec.coerceIn(0, 600); _quickSkipSec.value = v; prefs?.edit()?.putInt("quick_skip_sec", v)?.apply()
    }

    /**
     * r48 item 24: "Show videos from" layout. Modern (default, r44 N8) files extensions under provider
     * headings; Classic (as before r44) is one list with a chip per provider on top.
     */
    private val _showVideosClassic = MutableStateFlow(false)
    val showVideosClassic: StateFlow<Boolean> = _showVideosClassic.asStateFlow()
    fun setShowVideosClassic(context: Context, on: Boolean) {
        init(context); _showVideosClassic.value = on; prefs?.edit()?.putBoolean("show_videos_classic", on)?.apply()
    }

    private val _skipIntro = MutableStateFlow(true)
    /** Offer "Skip intro / outro" on anime (AniSkip). */
    val skipIntro: StateFlow<Boolean> = _skipIntro.asStateFlow()

    // R28 item 1: on by default. Before, "Skip intro & outro" (on) only offered a button and "Skip automatically"
    // was off, so the player's "Skip intros" read on in Settings while every intro still played.
    private val _autoSkip = MutableStateFlow(true)
    /** Skip intros/outros without asking. */
    val autoSkip: StateFlow<Boolean> = _autoSkip.asStateFlow()

    private val _subtitleLang = MutableStateFlow("en")
    /** Preferred language for online subtitle search (ISO 639-1). */
    val subtitleLang: StateFlow<String> = _subtitleLang.asStateFlow()

    private val _openSubtitlesKey = MutableStateFlow("")
    /** Optional OpenSubtitles.com API key (adds OpenSubtitles results to subtitle search). */
    val openSubtitlesKey: StateFlow<String> = _openSubtitlesKey.asStateFlow()

    private val _subdlKey = MutableStateFlow("")
    /** Optional free SubDL API key (adds SubDL results to subtitle search). Stored encrypted. */
    val subdlKey: StateFlow<String> = _subdlKey.asStateFlow()

    private val _subsourceKey = MutableStateFlow("")
    /** Optional free SubSource API key (adds SubSource results to subtitle search). Stored encrypted. */
    val subsourceKey: StateFlow<String> = _subsourceKey.asStateFlow()

    private val _tmdbKey = MutableStateFlow("")
    /** r75: optional TMDB key of the person's own ([dev.asfakul.yumeiro.network.TmdbKey]). Stored encrypted. */
    val tmdbKey: StateFlow<String> = _tmdbKey.asStateFlow()

    @Volatile private var adultPrefs: SharedPreferences? = null

    /**
     * FINAL-8: one init at a time. It used to return as soon as [prefs] was set; a second thread (the app's
     * start-up init racing an AniList / MAL sign-in link that cold-started the app) then wrote its token while
     * [secrets] was still null, and `writeSecret` dropped it silently (AnimeSignInMessageDeviceTest, tv-api24 P1,
     * device-check 44603655334). Callers now wait for the running init to finish.
     */
    fun init(context: Context) {
        if (ready) return
        synchronized(this) { if (!ready) initLocked(context) }
    }

    private fun initLocked(context: Context) {
        appCtx = context.applicationContext
        val p = context.applicationContext.getSharedPreferences("online_settings", Context.MODE_PRIVATE).also { prefs = it }
        initPauseForTests?.invoke()
        val s = context.applicationContext.getSharedPreferences(SECRETS_FILE, Context.MODE_PRIVATE).also { secrets = it }
        migrateSecrets(p, s)
        // PR-1: the adult switches belong to the profile (a new profile starts with adult content off).
        val a = context.applicationContext.getSharedPreferences(dev.asfakul.yumeiro.profiles.Profiles.prefsName(context, "online_settings"), Context.MODE_PRIVATE).also { adultPrefs = it }
        _adult.value = a.getBoolean("adult", false)
        _adultPrivate.value = a.getBoolean("adult_private", true)
        _skipIntro.value = p.getBoolean("skip_intro", true)
        _quickSkipSec.value = p.getInt("quick_skip_sec", QUICK_SKIP_DEFAULT).coerceIn(0, 600)
        _showVideosClassic.value = p.getBoolean("show_videos_classic", false)
        _autoSkip.value = p.getBoolean("auto_skip", true)
        _subtitleLang.value = p.getString("subtitle_lang", null) ?: java.util.Locale.getDefault().language.ifBlank { "en" }
        _openSubtitlesKey.value = readSecret("os_key").orEmpty()
        _subdlKey.value = readSecret("subdl_key").orEmpty()
        _subsourceKey.value = readSecret("subsource_key").orEmpty()
        _tmdbKey.value = readSecret("tmdb_key").orEmpty()
        ready = true
    }

    fun setAdult(context: Context, v: Boolean) { init(context); _adult.value = v; adultPrefs?.edit()?.putBoolean("adult", v)?.apply(); OnlineRepository.clearCaches() }
    fun setAdultPrivate(context: Context, v: Boolean) { init(context); _adultPrivate.value = v; adultPrefs?.edit()?.putBoolean("adult_private", v)?.apply() }
    fun setSkipIntro(context: Context, v: Boolean) { init(context); _skipIntro.value = v; prefs?.edit()?.putBoolean("skip_intro", v)?.apply() }
    /** R28 item 1: turning automatic skipping on also turns on loading the skip times (without them nothing is skipped). */
    fun setAutoSkip(context: Context, v: Boolean) {
        init(context); _autoSkip.value = v; prefs?.edit()?.putBoolean("auto_skip", v)?.apply()
        if (v && !_skipIntro.value) setSkipIntro(context, true)
    }
    fun setSubtitleLang(context: Context, v: String) { init(context); _subtitleLang.value = v; prefs?.edit()?.putString("subtitle_lang", v)?.apply() }
    fun setOpenSubtitlesKey(context: Context, v: String) { init(context); _openSubtitlesKey.value = v.trim(); writeSecret("os_key", v.trim()) }
    fun setSubdlKey(context: Context, v: String) { init(context); _subdlKey.value = v.trim(); writeSecret("subdl_key", v.trim()) }
    fun setSubsourceKey(context: Context, v: String) { init(context); _subsourceKey.value = v.trim(); writeSecret("subsource_key", v.trim()) }
    fun setTmdbKey(context: Context, v: String) { init(context); _tmdbKey.value = v.trim(); writeSecret("tmdb_key", v.trim()) }

    /** Small secrets store for sync accounts (tokens). */
    fun secret(key: String): String? = readSecret(secretName(key))
    /** Drops a stored secret (a rejected token). Needs [init] to have run, as reading the secret did. */
    fun clearSecret(key: String) = writeSecret(secretName(key), null)
    fun setSecret(context: Context, key: String, value: String?) {
        init(context)
        writeSecret(secretName(key), value)
    }

    /**
     * r63 item 7 (owner: "each profile has its own tracker state, no shared data between profiles, ever"): a tracker
     * sign-in (AniList, MAL, Trakt, Simkl, Kitsu, Last.fm, SubDL, Refract: token, refresh, expiry, user, avatar) is the
     * open profile's own. The main profile keeps the plain names (nothing moves on update); another profile stores
     * `secret:<key>@p<id>`, so it starts signed out and signs in on its own. App keys (client ids / secrets, API keys)
     * stay device-wide. A profile switch restarts the app, so the id read here is the profile of this process.
     */
    private fun secretName(key: String): String = secretNameFor(key, runCatching { appCtx?.let { dev.asfakul.yumeiro.profiles.Profiles.currentId(it) } }.getOrNull())

    /** Pure: the stored name of secret [key] for profile [profileId] (null or the main profile = the plain name). */
    internal fun secretNameFor(key: String, profileId: String?): String =
        if (profileId == null || profileId == dev.asfakul.yumeiro.profiles.Profiles.DEFAULT || !ACCOUNT_SECRET.matches(key)) "secret:$key"
        else "secret:$key@p$profileId"

    private val ACCOUNT_SECRET = Regex("^(anilist|mal|trakt|simkl|kitsu|lastfm|subdl|refract|mangabaka|discord)_(token|refresh|expires|user|uid|avatar|session|verifier|steps)$|^refract_key$|^debrid_(key|service)$")

    /** Drops every stored secret whose key starts with [keyPrefix] (a profile's own named keys, e.g. Shorts API keys). */
    fun forgetSecretsStartingWith(context: Context, keyPrefix: String) {
        init(context)
        val names = secrets?.all?.keys.orEmpty() + volatileSecrets.keys
        names.filter { it.startsWith("secret:$keyPrefix") }.forEach { writeSecret(it, null) }
    }

    /** r63 item 7: the profile [profileId] is deleted or reset: its tracker sign-ins go with it. */
    fun forgetProfileSecrets(context: Context, profileId: String) {
        init(context)
        val names = secrets?.all?.keys.orEmpty() + volatileSecrets.keys
        // The main profile (reset only) signs out of its plain-named trackers; another profile drops its "@p<id>" ones.
        val gone = if (profileId == dev.asfakul.yumeiro.profiles.Profiles.DEFAULT) names.filter { it.startsWith("secret:") && ACCOUNT_SECRET.matches(it.removePrefix("secret:")) }
        else names.filter { it.startsWith("secret:") && it.endsWith("@p$profileId") }
        gone.forEach { writeSecret(it, null) }
    }

    @Volatile private var appCtx: Context? = null

    /** Session-only copies, used when the Keystore can't encrypt. Secrets are never written in plaintext. */
    private val volatileSecrets = java.util.concurrent.ConcurrentHashMap<String, String>()

    /**
     * R35 item 3: opened secrets, keyed by name and checked against the sealed text on disk. Every read used
     * to go to the Android Keystore (several binder calls each); the Tracking screen reads about 20 per draw,
     * on the main thread, and froze on slower phones and TVs. A changed or removed value on disk misses.
     */
    private val opened = java.util.concurrent.ConcurrentHashMap<String, Pair<String, String>>()
    @Volatile var keystoreOpens = 0; private set
    /** R35b item 3: Keystore opens made on the main thread (each one stalls a frame; the Tracking screen must make none). */
    @Volatile var keystoreOpensOnMain = 0; private set

    private fun readSecret(name: String): String? {
        volatileSecrets[name]?.let { return it }
        val stored = secrets?.getString(name, null) ?: return null
        opened[name]?.let { (sealed, plain) -> if (sealed == stored) return plain }
        if (dev.asfakul.yumeiro.security.SecretBox.isSealed(stored)) {
            keystoreOpens++
            if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) keystoreOpensOnMain++
            return dev.asfakul.yumeiro.security.SecretBox.open(stored)?.also { opened[name] = stored to it }
        }
        // Legacy plaintext from older versions: encrypt it in place (or drop it from disk if the Keystore fails).
        writeSecret(name, stored)
        return stored
    }

    private fun writeSecret(name: String, value: String?) {
        val p = secrets ?: return
        opened.remove(name)
        if (value.isNullOrBlank()) { volatileSecrets.remove(name); p.edit().remove(name).apply(); return }
        val sealed = dev.asfakul.yumeiro.security.SecretBox.seal(value)
        // R35b item 3: the value just written is known; the next read must not go back to the Keystore for it.
        if (sealed != null) { volatileSecrets.remove(name); opened[name] = sealed to value; p.edit().putString(name, sealed).apply() }
        else { volatileSecrets[name] = value; p.edit().remove(name).apply() }
    }

    /** R35b item 3: true once every stored secret has been opened once ([warmSecrets]); reads are then memory only. */
    @Volatile var secretsWarm = false; private set

    /**
     * R35b item 3: opens every stored secret once, off the main thread (each Keystore open took ~150 ms on the CI
     * phone; the Tracking screen reads six trackers' tokens while it draws and stalled for about a second).
     */
    fun warmSecrets(context: Context) {
        init(context)
        (secrets?.all?.keys.orEmpty()).forEach { n -> runCatching { readSecret(n) } }
        secretsWarm = true
    }

    /**
     * B20 S7: every stored secret, opened, for a password-locked backup (never anything else). Values that can't be
     * opened on this device are left out.
     */
    internal fun allSecretsForBackup(context: Context): Map<String, String> {
        init(context)
        val names = (secrets?.all?.keys.orEmpty() + volatileSecrets.keys).toSortedSet()
        return names.mapNotNull { n -> readSecret(n)?.takeIf { it.isNotBlank() }?.let { n to it } }.toMap()
    }

    /** R35b: forgets the opened copies, as after a cold start (secrets on disk stay). */
    @androidx.annotation.VisibleForTesting
    fun forgetOpenedForTests() { opened.clear(); secretsWarm = false; keystoreOpensOnMain = 0 }

    @androidx.annotation.VisibleForTesting
    internal fun resetForTests() { ready = false; prefs = null; secrets = null; volatileSecrets.clear() }

    /** Same name as in res/xml/backup_rules.xml and data_extraction_rules.xml. */
    private const val SECRETS_FILE = "online_secrets"

    /**
     * One-time move of tokens/keys written by older versions into [SECRETS_FILE], encrypted.
     * Also encrypts any plaintext left in [SECRETS_FILE] by an interrupted migration.
     */
    private fun migrateSecrets(from: SharedPreferences, to: SharedPreferences) {
        val legacy = from.all.filter { (k, v) -> v is String && (k.startsWith("secret:") || k == "os_key") }
        legacy.forEach { (k, v) -> if (!to.contains(k)) writeSecret(k, v as String) }
        if (legacy.isNotEmpty()) from.edit().apply { legacy.keys.forEach(::remove) }.apply()
        to.all.forEach { (k, v) -> if (v is String && !dev.asfakul.yumeiro.security.SecretBox.isSealed(v)) writeSecret(k, v) }
    }
}
