/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.online.telegram.td

import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.R
import android.content.Context
import android.os.Build
import dev.asfakul.yumeiro.BuildConfig
import dev.asfakul.yumeiro.FeatureFlags
import dev.asfakul.yumeiro.network.NetworkClient
import dev.asfakul.yumeiro.profiles.Profiles
import dev.asfakul.yumeiro.security.SecretBox
import dev.asfakul.yumeiro.stream.local.LocalStreamServer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.File
import java.security.SecureRandom

/**
 * F-02 / ADR-052: the Telegram account of the open Yumeiro profile. Each profile has its own TDLib database
 * (`noBackupFilesDir/tg/<profile>/db`, never in backups) and media cache (`cacheDir/tg/<profile>`), and its own
 * random database key sealed by the Android Keystore. Switching profile closes the other profile's TDLib.
 */
object TgAccounts {
    private val hub by lazy { TdHub(JsonTdTransport) }
    private val lock = Mutex()
    private var session: TgSession? = null
    private var sessionProfile: String? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    /** Device tests sign in on Telegram's test servers (no real account, no SMS). */
    @Volatile internal var useTestDc = false
    val server: LocalStreamServer get() = LocalStreamServer.shared

    /**
     * Shown at all: flag on and an engine published for this ABI. OWN-3: keys are no longer needed to show it; without
     * the build's keys the screen asks for the user's own (TgKeys).
     */
    fun enabled(context: Context): Boolean =
        FeatureFlags.on(context, FeatureFlags.Flag.TELEGRAM_LOGIN) && TdEngine.available()

    /** TG-PAGE-1: why sign-in can't be offered on this phone, or null when it can. */
    fun unavailableReason(context: Context): String? = when {
        !FeatureFlags.on(context, FeatureFlags.Flag.TELEGRAM_LOGIN) -> tr(R.string.telegram_sign_in_is_turned_off, "Telegram sign-in is turned off in this build.")
        !TdEngine.available() -> tr(R.string.telegram_sign_in_needs_telegrams_own, "Telegram sign-in needs Telegram's own library (TDLib), and there is no copy for this phone's processor (") +
            Build.SUPPORTED_ABIS.firstOrNull().orEmpty() + tr(R.string.public_channels_still_work, "). Public channels still work.")
        else -> null
    }

    private const val HINT_PREFS = "telegram_account_hint"
    /** TG-PAGE-1: last state TDLib reported for [Profiles.currentId]: signed in or not. A hint for the page only. */
    fun signedInHint(context: Context): Boolean =
        context.applicationContext.getSharedPreferences(HINT_PREFS, Context.MODE_PRIVATE).getBoolean(safe(TgAccountSlots.currentKey(context)), false)
    private fun setSignedInHint(context: Context, profile: String, on: Boolean) {
        context.getSharedPreferences(HINT_PREFS, Context.MODE_PRIVATE).edit().putBoolean(safe(profile), on).apply()
        if (!on) context.getSharedPreferences(ME_PREFS, Context.MODE_PRIVATE).edit().remove(safe(profile) + ".name").remove(safe(profile) + ".photo").apply()
    }

    /** TG-ME-1: the signed-in user's name and local photo for the open profile, as last read from TDLib. */
    data class MeHint(val name: String, val photoPath: String?)
    private const val ME_PREFS = "telegram_me_hint"
    /** Read off the main thread (SharedPreferences). Null until the account page has read the user once. */
    fun meHint(context: Context): MeHint? {
        val app = context.applicationContext
        val key = safe(TgAccountSlots.currentKey(app))
        val prefs = app.getSharedPreferences(ME_PREFS, Context.MODE_PRIVATE)
        val name = prefs.getString("$key.name", null)?.takeIf { it.isNotBlank() } ?: return null
        return MeHint(name, prefs.getString("$key.photo", null)?.takeIf { File(it).isFile })
    }
    fun rememberMe(context: Context, name: String, photoPath: String?) {
        val app = context.applicationContext
        val key = safe(TgAccountSlots.currentKey(app))
        app.getSharedPreferences(ME_PREFS, Context.MODE_PRIVATE).edit().putString("$key.name", name).putString("$key.photo", photoPath).apply()
    }

    /** OWN-3: sign-in needs keys first (no build keys and none typed). */
    fun needsKeys(context: Context): Boolean = TgKeys.effective(context) == null

    /** OWN-3: new keys: close TDLib and drop every profile's local Telegram data (it belongs to the old keys). */
    suspend fun keysChanged(context: Context) = withContext(Dispatchers.IO) {
        closeAll()
        val app = context.applicationContext
        File(app.noBackupFilesDir, "tg").deleteRecursively()
        File(app.cacheDir, "tg").deleteRecursively()
    }

    /**
     * r36 R3 (#52 / #47, data per profile): a deleted Yumeiro profile takes its Telegram account with it: its TDLib
     * database and media cache (normal and test DC) and its signed-in hints. Its sealed key file goes with
     * Profiles.SCOPED_PREFS ("telegram_account"). A session open for it is closed first.
     */
    suspend fun forgetProfile(context: Context, profile: String) = withContext(Dispatchers.IO) {
        lock.withLock { if (sessionProfile == profile) { session?.closeAndWait(); session = null; sessionProfile = null } }
        val app = context.applicationContext
        val name = safe(profile)
        // r53: every account slot of the profile ("name", "name__a…", and their "-test" twins).
        listOf(app.noBackupFilesDir, app.cacheDir).forEach { root ->
            File(root, "tg").listFiles()?.filter { it.name == name || it.name.startsWith(name + "__") || it.name == "$name-test" }?.forEach { it.deleteRecursively() }
        }
        // r62: every account slot's hints ("name" and "name__a…"), not only the primary's.
        dropProfileKeys(app.getSharedPreferences(HINT_PREFS, Context.MODE_PRIVATE), name)
        dropProfileKeys(app.getSharedPreferences(ME_PREFS, Context.MODE_PRIVATE), name)
    }

    /** The open profile's session, starting TDLib (and downloading it the first time). Null when it can't start. */
    suspend fun session(context: Context): TgSession? = withContext(Dispatchers.IO) {
        val app = context.applicationContext
        appContext = app
        if (!TdEngine.ensure(app, NetworkClient.forTransfer(app))) return@withContext null
        lock.withLock {
            // r53: the default account of the open profile (the primary keeps the profile's own key).
            val profile = TgAccountSlots.currentKey(app)
            session?.let { if (sessionProfile == profile && !it.client.closed) return@withLock it }
            session?.closeAndWait()
            session = null
            val keys = TgKeys.effective(app) ?: return@withLock null
            val key = databaseKey(app, profile) ?: return@withLock null
            val root = File(app.noBackupFilesDir, "tg/" + safe(profile) + if (useTestDc) "-test" else "")
            val params = TgParams(
                apiId = keys.apiId, apiHash = keys.apiHash,
                databaseDir = File(root, "db").absolutePath,
                filesDir = filesDirFor(app).absolutePath,
                encryptionKey = key, useTestDc = useTestDc,
                language = java.util.Locale.getDefault().language,
                deviceModel = (Build.MANUFACTURER + " " + Build.MODEL).trim(),
                systemVersion = "Android " + Build.VERSION.RELEASE,
                appVersion = "Yumeiro " + BuildConfig.VERSION_NAME,
            )
            // Errors only in TDLib's own log (logcat); never message text or numbers.
            runCatching { hub.execute(buildJsonObject { put("@type", "setLogVerbosityLevel"); put("new_verbosity_level", 1) }) }
            TgSession(hub.newClient(), params, scope).also { s ->
                session = s; sessionProfile = profile
                // TG-PAGE-1: remember whether this profile is signed in, so the Telegram page can say so without
                // starting TDLib (it downloads and loads a native library). Only TDLib's own state sets it.
                scope.launch {
                    var swept = false
                    s.state.collect { st ->
                        when (st) {
                            TgAuthState.Ready -> {
                                setSignedInHint(app, profile, true)
                                // r31 §11: once per Telegram start, clean what the last run left behind.
                                if (!swept) { swept = true; scope.launch { TgCache.sweep(app, s.client, downloadIds(s.client.id)) } }
                            }
                            TgAuthState.WaitPhone, TgAuthState.LoggingOut -> setSignedInHint(app, profile, false)
                            else -> Unit
                        }
                    }
                }
            }
        }
    }

    /** r53: makes [slot] the default account (Telegram tab and YTG Cloud); the old one stays signed in on disk. */
    suspend fun switchTo(context: Context, slot: String) {
        closeAll()
        TgAccountSlots.setActive(context, slot)
    }

    /** r53: a new, empty account slot made the default; the Telegram sign-in page then signs it in by phone number. */
    suspend fun addAccount(context: Context): String {
        val slot = TgAccountSlots.newSlot(context)
        switchTo(context, slot)
        return slot
    }

    /**
     * r53: after a sign-out, an extra account's slot is removed with its local data, and the next signed-in account
     * (if any) becomes the default. The primary slot stays (signed out), as before multi-account.
     */
    suspend fun afterSignOut(context: Context) = withContext(Dispatchers.IO) {
        val app = context.applicationContext
        val slot = TgAccountSlots.active(app)
        val profile = Profiles.currentId(app)
        if (slot != TgAccountSlots.PRIMARY) {
            closeAll()
            val key = safe(TgAccountSlots.key(profile, slot))
            listOf(key, "$key-test").forEach { d -> File(app.noBackupFilesDir, "tg/$d").deleteRecursively(); File(app.cacheDir, "tg/$d").deleteRecursively() }
            app.getSharedPreferences(Profiles.prefsName(app, "telegram_account"), Context.MODE_PRIVATE).edit().remove("db_key_$slot").remove("db_key_test_$slot").apply()
            app.getSharedPreferences(HINT_PREFS, Context.MODE_PRIVATE).edit().remove(key).apply()
            TgAccountSlots.drop(app, slot)
        }
        val next = TgAccountSlots.ids(app).firstOrNull { it != slot && hintFor(app, TgAccountSlots.key(profile, it)) }
        if (next != null) switchTo(app, next) else TgAccountSlots.setActive(app, TgAccountSlots.PRIMARY)
    }

    /** r53: "Add another account" left without signing in: the empty slot goes and the last account is default again. */
    suspend fun dropUnusedDefault(context: Context) {
        if (TgAccountSlots.active(context) != TgAccountSlots.PRIMARY && !withContext(Dispatchers.IO) { signedInHint(context) }) afterSignOut(context)
    }

    /** r53: the accounts of the open profile for the pickers (Telegram user sheet, YTG Cloud settings). */
    data class Account(val slot: String, val name: String?, val signedIn: Boolean, val isDefault: Boolean)

    fun accounts(context: Context): List<Account> {
        val app = context.applicationContext
        val profile = Profiles.currentId(app)
        val active = TgAccountSlots.active(app)
        val me = app.getSharedPreferences(ME_PREFS, Context.MODE_PRIVATE)
        return TgAccountSlots.ids(app).map { slot ->
            val key = safe(TgAccountSlots.key(profile, slot))
            Account(slot, me.getString("$key.name", null)?.takeIf { it.isNotBlank() }, hintFor(app, key), slot == active)
        }.filter { it.signedIn || it.isDefault }
    }

    private fun hintFor(app: Context, key: String) = app.getSharedPreferences(HINT_PREFS, Context.MODE_PRIVATE).getBoolean(safe(key), false)

    /** Closes TDLib for the open session (profile switch, low memory); the account stays signed in on disk. */
    suspend fun closeAll() = lock.withLock { session?.close(); session = null; sessionProfile = null }

    /**
     * 32 random bytes per profile, stored sealed. If the sealed key can't be opened (restored to a new phone, Keystore
     * reset), the old database can't be read either: it is deleted and the user signs in again.
     */
    private fun databaseKey(context: Context, profile: String): ByteArray? {
        val prefs = context.getSharedPreferences(Profiles.prefsName(context, "telegram_account"), Context.MODE_PRIVATE)
        val name = keyName(profile)
        prefs.getString(name, null)?.let { sealed ->
            SecretBox.open(sealed)?.let { b64 -> return java.util.Base64.getDecoder().decode(b64) }
            File(context.noBackupFilesDir, "tg/" + safe(profile) + if (useTestDc) "-test" else "").deleteRecursively()
        }
        val key = ByteArray(32).also { SecureRandom().nextBytes(it) }
        val sealed = SecretBox.seal(java.util.Base64.getEncoder().encodeToString(key)) ?: return null
        prefs.edit().putString(name, sealed).commit()
        return key
    }

    private fun keyName(profile: String) = (if (useTestDc) "db_key_test" else "db_key") + TgAccountSlots.slotOf(profile).let { if (it.isEmpty()) "" else "_$it" }

    /**
     * r54 device tests (YTG Cloud on a real account): puts a signed-in TDLib database ([binlog] + its [key]) in place
     * for the open account, sealed like one made here. Nothing is logged.
     */
    @androidx.annotation.VisibleForTesting
    internal suspend fun installDatabase(context: Context, binlog: ByteArray, key: ByteArray): Boolean = withContext(Dispatchers.IO) {
        closeAll()
        val app = context.applicationContext
        val profile = TgAccountSlots.currentKey(app)
        val sealed = SecretBox.seal(java.util.Base64.getEncoder().encodeToString(key)) ?: return@withContext false
        app.getSharedPreferences(Profiles.prefsName(app, "telegram_account"), Context.MODE_PRIVATE).edit().putString(keyName(profile), sealed).commit()
        val db = databaseDir(app, profile).apply { deleteRecursively(); mkdirs() }
        File(db, "td.binlog").writeBytes(binlog)
        true
    }

    /** The open account's database key (r54 device tests export it, sealed, with the td.binlog). */
    @androidx.annotation.VisibleForTesting
    internal fun currentDatabaseKey(context: Context): ByteArray? = databaseKey(context.applicationContext, TgAccountSlots.currentKey(context))

    /** The open account's TDLib database folder (r54 device tests read its td.binlog after a sign-in). */
    internal fun databaseDir(context: Context, profile: String = TgAccountSlots.currentKey(context)): File =
        File(context.applicationContext.noBackupFilesDir, "tg/" + safe(profile) + (if (useTestDc) "-test" else "") + "/db")

    /** TDLib's files folder for the open profile: streamed videos, pictures, thumbnails (r31 §11 TgCache). */
    fun filesDirFor(context: Context): File =
        File(context.applicationContext.cacheDir, "tg/" + safe(TgAccountSlots.currentKey(context)) + if (useTestDc) "-test" else "")

    /** The open TDLib client, if Telegram runs now (null: not started this run, or closed). */
    fun openClient(): TdClient? = session?.client?.takeIf { !it.closed }

    /** File ids Yumeiro's downloader is saving for [clientId] (never deleted by the cache while it runs). */
    fun downloadIds(clientId: Int): Set<Int> =
        downloads.keys.mapNotNull { k -> k.split(':').takeIf { it.size == 2 && it[0] == clientId.toString() }?.get(1)?.toIntOrNull() }.toSet()

    /** Files in use now: the download links, plus the video playing (its link is the newest published one). */
    fun inUse(): Set<Int> {
        val c = openClient() ?: return emptySet()
        return downloadIds(c.id) + synchronized(published) { published.filter { it.src.alive && it.key.client == c.id }.map { it.key.fileId } }
    }

    @Volatile private var appContext: Context? = null

    private fun safe(id: String) = id.filter { it.isLetterOrDigit() || it == '_' || it == '-' }.ifEmpty { "default" }

    /** Plays [video] through the local server; returns the URL to hand to the player. */
    fun streamUrl(session: TgSession, video: TgVideo): String = synchronized(published) {
        // R28-05: the same video asked again (Play after the page prepared it, a retry, the player's own reopen)
        // reuses its link. Before, each call made a new source and dropping the 4th-oldest one sent
        // cancelDownloadFile for a file the player was still reading: the stream stopped for good.
        val key = PlayKey(session.client.id, video.fileId)
        published.firstOrNull { it.key == key && it.src.alive }?.let { e -> published.remove(e); published.addLast(e); return e.url }
        val src = TdFileSource(session.client, video.fileId, video.size, video.mimeType, refresh = refreshOf(session, video), window = TdFileSource.PLAY_WINDOW)
        val url = server.publish(src)
        published.addLast(Published(key, url, src))
        scope.launch(Dispatchers.IO) { src.warm() }
        // r31 §11: streaming keeps one video. Only the user's Play publishes a link (nothing preloads), so every older
        // link stops and its file is deleted by TgCache (a download of the same file is kept).
        appContext?.let { ctx -> scope.launch { TgCache.claim(ctx, session.client, video.fileId, downloadIds(session.client.id)) } }
        while (published.size > 1) {
            val old = published.removeFirst()
            server.unpublish(old.url)
            // A download link for the same file keeps TDLib fetching it; only cancel when nothing else uses it.
            if (downloads.keys.none { it == "${old.key.client}:${old.key.fileId}" }) old.src.close() else old.src.closeQuietly()
        }
        url
    }

    /**
     * r34 item 4: the player closed (or moved on from) [url]. After [quietMs] without reads (a reopen, a rotate or
     * the floating player keeps reading) the link stops and TDLib's copy is deleted, so nothing streamed stays on the
     * phone. A download of the same file keeps its copy until it finishes (the sweep cleans it).
     */
    fun released(url: String?, quietMs: Long = 8_000) {
        if (url.isNullOrBlank()) return
        scope.launch {
            // r44 N9: the player that closed can still read for a moment (its buffer, the pooled player's release),
            // and one late read used to cancel the delete for good, so the video stayed on the phone. Now it waits
            // until the link has been quiet for [quietMs]; only a new Play of the same video keeps it.
            var gone: Published? = null
            for (round in 0 until 40) {
                kotlinx.coroutines.delay(quietMs)
                val now = System.nanoTime() / 1_000_000
                val e = synchronized(published) { published.firstOrNull { it.url == url || url.startsWith(it.url) } } ?: return@launch
                if (!TgCache.Rules.quiet(e.src.lastReadAt, now, quietMs)) continue
                synchronized(published) { if (!published.remove(e)) return@launch }
                server.unpublish(e.url)
                gone = e
                break
            }
            val g = gone ?: return@launch
            val downloading = downloads.keys.any { it == "${g.key.client}:${g.key.fileId}" }
            if (downloading) { g.src.closeQuietly(); return@launch }
            g.src.close()
            appContext?.let { ctx -> session?.client?.takeIf { it.id == g.key.client }?.let { c -> TgCache.forget(ctx, c, g.key.fileId) } }
        }
    }

    /**
     * r44 N9 (owner: "auto delete after close the video/app", like Hikari): what streaming left in TDLib's files
     * folders is deleted when the app starts, before Telegram runs, for every profile (a killed app never got to
     * clean). Pictures and thumbnails stay (TgCache trims those). Nothing runs while TDLib is open.
     */
    fun purgeLeftovers(context: Context) {
        val app = context.applicationContext
        scope.launch(Dispatchers.IO) {
            lock.withLock {
                if (session != null) return@withLock
                val freed = TgCache.purgeVideos(File(app.cacheDir, "tg"))
                if (freed > 0) android.util.Log.i("YuTgCache", "start: freed ${freed / 1024} KB of streamed video")
            }
        }
    }

    /** r44 N9: the app is closing: every streamed video not being saved goes now (TDLib keeps its database right). */
    fun appClosing(context: Context) {
        val app = context.applicationContext
        val c = openClient() ?: return
        scope.launch { runCatching { TgCache.dropStreamed(app, c, downloadIds(c.id)) } }
    }

    /** R28 item 50: how a source mends a stale file reference — read its post again (none for unknown posts). */
    private fun refreshOf(session: TgSession, video: TgVideo): (suspend () -> kotlinx.serialization.json.JsonObject?)? =
        if (video.chatId == 0L || video.messageId == 0L) null else ({ TgLibrary(session.client).freshFile(video.chatId, video.messageId) })

    private data class PlayKey(val client: Int, val fileId: Int)
    private class Published(val key: PlayKey, val url: String, val src: TdFileSource)
    private val published = ArrayDeque<Published>()
    private val downloads = java.util.concurrent.ConcurrentHashMap<String, String>()

    /**
     * A link for Yumeiro's downloader (owner add 2026-11-21: Telegram downloads). It stays published for the app's
     * life, apart from the play links, so playing other videos never cuts a download. After an app restart the old
     * link is gone and the download asks to be started again from the chat.
     */
    fun downloadUrl(session: TgSession, video: TgVideo): String {
        val key = "${session.client.id}:${video.fileId}"
        // r31 §11: the downloader keeps its own copy, so TDLib's copy is cleaned at the next sweep (kept while saving).
        appContext?.let { ctx -> scope.launch { TgCache.track(ctx, video.fileId) } }
        return downloads.getOrPut(key) { server.publish(TdFileSource(session.client, video.fileId, video.size, video.mimeType, refresh = refreshOf(session, video))) } +
            "/" + fileName(video)
    }

    /** "name.ext" for a download link, safe in a URL path; the extension decides the saved file's type. */
    internal fun fileName(video: TgVideo): String {
        val ext = video.name.substringAfterLast('.', "").lowercase().takeIf { it.length in 2..4 && it.all(Char::isLetterOrDigit) }
            ?: extFor(video.mimeType)
        val base = video.name.substringBeforeLast('.').filter { it.isLetterOrDigit() || it == '-' || it == '_' }.take(60).ifEmpty { "telegram" }
        return "$base.$ext"
    }

    internal fun extFor(mime: String): String = when (mime.lowercase()) {
        "video/x-matroska" -> "mkv"
        "video/webm" -> "webm"
        "video/quicktime" -> "mov"
        "audio/mpeg" -> "mp3"
        "audio/mp4", "audio/x-m4a", "audio/aac" -> "m4a"
        "audio/flac", "audio/x-flac" -> "flac"
        "audio/ogg", "audio/opus" -> "ogg"
        "audio/wav", "audio/x-wav" -> "wav"
        else -> "mp4"
    }
}

/**
 * r62 crash: closes TDLib and waits (up to [ms]) until it says it is closed. A new TDLib on the same database folder
 * (account switch back and forth, a profile reset) or deleting that folder while the old one still had it open could
 * stop TDLib natively, which closes the app without a report.
 */
internal suspend fun TgSession.closeAndWait(ms: Long = 5_000) {
    close()
    kotlinx.coroutines.withTimeoutOrNull(ms) { client.auth.first { client.closed || it?.type() == "authorizationStateClosed" } }
}

/** r62: removes a profile's keys ([name], its slots "name__…" and "name.…") from [prefs]. */
private fun dropProfileKeys(prefs: android.content.SharedPreferences, name: String) {
    val mine = prefs.all.keys.filter { k -> k == name || k.startsWith(name + "__") || k.startsWith("$name.") }
    if (mine.isNotEmpty()) prefs.edit().apply { mine.forEach { remove(it) } }.apply()
}
