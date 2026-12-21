/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.addons

import android.content.Context
import android.os.Build
import android.util.Log
import dev.asfakul.yumeiro.network.NetworkClient
import dev.asfakul.yumeiro.online.ExtensionManager
import dev.asfakul.yumeiro.online.ExtensionReview
import dev.asfakul.yumeiro.online.ExtensionSources
import dev.asfakul.yumeiro.online.RemoteExtension
import dev.asfakul.yumeiro.online.telegram.td.TdEngine
import dev.asfakul.yumeiro.sources.ecosystem.EcosystemRegistry
import dev.asfakul.yumeiro.sources.ecosystem.PluginEntry
import dev.asfakul.yumeiro.sources.js.JsSources
import dev.asfakul.yumeiro.sources.novel.NovelPlugin
import dev.asfakul.yumeiro.sources.novel.NovelSources
import dev.asfakul.yumeiro.sources.stremio.StremioAddons
import dev.asfakul.yumeiro.sources.tachiyomi.TachiyomiExtensions
import dev.asfakul.yumeiro.stream.PlaylistStore
import dev.asfakul.yumeiro.stream.torrent.TorrentEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest

/**
 * R28 items 43 and 44 (owner: "yumeiro is multi supported so there are lots of plugin and lib supports but it
 * doesn't have any management system"). One place over every kind of add-on and runtime library the app uses:
 *
 *  - Plugins from repositories: CloudStream, Aniyomi, Mihon, script sources (Vega, Nuvio, SkyStream, Zangetsu,
 *    Hikari, Sora), Mangayomi JavaScript, Novels (LNReader). Update, Update all, automatic updates (all and per
 *    item), Roll back to the version kept from before the last update, Delete, Clear data.
 *  - Stremio add-ons (hosted manifests: Refresh, Remove) and stream playlists (their own auto-update switch).
 *  - Downloaded engines: the torrent engine (libtorrent4j) and Telegram (TDLib): Verify, Download, Delete.
 *  - Libraries built into the app: listed with their versions (they update with the app).
 *
 * The managers keep their own install code (signature, hash and safety checks stay where they were); this object
 * only finds updates, applies them and routes each action. Automatic updates run when the app comes to the
 * front ([autoUpdate], from BackgroundUpdates), at most every [CHECK_MS].
 */
object AddonManager {
    private const val TAG = "YuAddons"
    const val CHECK_MS = 6 * 60 * 60 * 1000L
    private const val PREFS = "yu_addons"
    private const val AUTO_ALL = "auto_all"
    private const val AUTO_OFF = "auto_off"
    private const val LAST_AUTO = "last_auto"

    enum class Kind(val label: String, val plugin: Boolean) {
        CLOUDSTREAM("CloudStream", true), ANIYOMI("Aniyomi", true), MIHON("Mihon", true), SCRIPT("Script sources", true),
        MANGAYOMI("Mangayomi", true), NOVEL("Novels (LNReader)", true), STREMIO("Stremio add-ons", false),
        PLAYLIST("Stream playlists", false), ENGINE("Downloaded engines", false), FILTER("Ad filter lists", false),
        BUNDLED("Built into the app", false),
    }

    data class Item(
        val kind: Kind,
        val key: String,
        val name: String,
        val version: String,
        val detail: String = "",
        val sizeBytes: Long = 0,
        /** Version kept from before the last update (null = nothing to roll back to). */
        val previous: String? = null,
        /** Automatic updates for this item; null = not something that updates on its own. */
        val auto: Boolean? = null,
        val canDelete: Boolean = true,
        val canClearData: Boolean = false,
        /** Stremio add-ons and playlists refresh rather than update to a version. */
        val canRefresh: Boolean = false,
        /** Engines only. */
        val canVerify: Boolean = false,
        val error: String? = null,
    ) {
        val id: String get() = "${kind.name}:$key"
    }

    /** An update found by [checkUpdates], ready to apply. */
    class Pending(val id: String, val name: String, val from: String, val to: String, internal val apply: suspend (Context) -> Unit)

    private val _pending = MutableStateFlow<Map<String, Pending>>(emptyMap())
    val pending: StateFlow<Map<String, Pending>> = _pending.asStateFlow()
    private val _checking = MutableStateFlow(false)
    val checking: StateFlow<Boolean> = _checking.asStateFlow()
    private val running = Mutex()

    private fun isApk(id: String) = id.startsWith("ANIYOMI:") || id.startsWith("MIHON:")

    internal fun syncApks(state: TachiyomiExtensions.State) {
        val apks = TachiyomiExtensions.updatesFrom(state.installed, state.pending).associate { (i, a) ->
            val kind = if (i.kind == TachiyomiExtensions.Kind.ANIME) Kind.ANIYOMI else Kind.MIHON
            val id = "${kind.name}:${i.pkg}"
            id to Pending(id, i.name, i.versionName, a.entry.version.ifBlank { a.entry.code.toString() }) { ctx ->
                check(TachiyomiExtensions.state.value.pending[i.pkg] == a) { "Oferta desactualizada: ${i.pkg}" }
                TachiyomiExtensions.install(ctx, a).getOrThrow()
            }
        }
        _pending.update { old -> old.filterKeys { !isApk(it) } + apks }
    }

    // region settings

    private fun prefs(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** The page's "Update add-ons automatically" switch (on by default, like every store). */
    fun autoAll(c: Context): Boolean = prefs(c).getBoolean(AUTO_ALL, true)
    fun setAutoAll(c: Context, on: Boolean) { prefs(c).edit().putBoolean(AUTO_ALL, on).apply() }

    private fun autoOff(c: Context): Set<String> = prefs(c).getStringSet(AUTO_OFF, emptySet()).orEmpty()

    /** Per-item automatic updates (CloudStream keeps its own flag on the installed extension). */
    fun autoFor(c: Context, id: String): Boolean = id !in autoOff(c)

    suspend fun setAuto(c: Context, item: Item, on: Boolean) {
        if (item.kind == Kind.CLOUDSTREAM) { ExtensionManager.setAutoUpdate(c, item.key, on); return }
        if (item.kind == Kind.PLAYLIST) { PlaylistStore.setAutoUpdate(c, item.key, on); return }
        // Filter lists: the switch turns the list on or off (it downloads the first time it is turned on).
        if (item.kind == Kind.FILTER) { AdFilterLists.setEnabled(c, item.key, on); if (on) AdFilterLists.refresh(c, item.key); return }
        val now = autoOff(c)
        prefs(c).edit().putStringSet(AUTO_OFF, if (on) now - item.id else now + item.id).apply()
    }

    // endregion

    // region list

    /** Everything installed, by kind. Reads the managers' current state; no network. */
    fun list(c: Context): List<Item> {
        val out = ArrayList<Item>()
        runCatching {
            ExtensionManager.state.value.installed.forEach { e ->
                out += Item(Kind.CLOUDSTREAM, e.key, e.name, e.version.toString(), e.repoName, ExtensionManager.sizeOf(c, e),
                    ExtensionManager.previous(c, e.key)?.version, auto = if (e.manual) null else e.autoUpdate)
            }
        }
        runCatching {
            TachiyomiExtensions.state.value.installed.forEach { e ->
                val kind = if (e.kind == TachiyomiExtensions.Kind.ANIME) Kind.ANIYOMI else Kind.MIHON
                val id = "${kind.name}:${e.pkg}"
                out += Item(kind, e.pkg, e.name, e.versionName, e.pkg, TachiyomiExtensions.sizeOf(c, e.pkg),
                    TachiyomiExtensions.previous(c, e.pkg)?.version, auto = autoFor(c, id), canClearData = e.sourceIds.isNotEmpty(), error = e.error)
            }
        }
        runCatching {
            val problems = EcosystemRegistry.problems.value
            EcosystemRegistry.state.value.installed.forEach { p ->
                val id = "${Kind.SCRIPT.name}:${p.key}"
                out += Item(Kind.SCRIPT, p.key, p.name, p.version, p.ecosystem.label, EcosystemRegistry.sizeOf(c, p),
                    EcosystemRegistry.previous(c, p.key)?.version, auto = autoFor(c, id), canClearData = true, error = problems[p.key])
            }
        }
        runCatching {
            JsSources.state.value.installed.forEach { e ->
                val id = "${Kind.MANGAYOMI.name}:${e.id}"
                out += Item(Kind.MANGAYOMI, e.id, e.name, e.version, e.kindLabel, JsSources.sizeOf(c, e.id),
                    JsSources.previous(c, e.id)?.version, auto = autoFor(c, id), canClearData = true)
            }
        }
        runCatching {
            NovelSources.state.value.installed.filter { it.owner == null }.forEach { p ->
                val id = "${Kind.NOVEL.name}:${p.id}"
                out += Item(Kind.NOVEL, p.id, p.name, p.version, p.formatLabel, NovelSources.sizeOf(c, p.id),
                    NovelSources.previous(c, p.id)?.version, auto = if (p.format == dev.asfakul.yumeiro.sources.novel.NovelBackends.LEGADO) null else autoFor(c, id))
            }
        }
        runCatching {
            StremioAddons.addons.value.forEach { a ->
                out += Item(Kind.STREMIO, a.manifestUrl, a.name, a.version, a.base.substringAfter("://").substringBefore('/'), canRefresh = true)
            }
        }
        runCatching {
            PlaylistStore.playlists.value.filter { !it.isLocal }.forEach { p ->
                out += Item(Kind.PLAYLIST, p.id, p.name, if (p.lastUpdated > 0) java.text.DateFormat.getDateInstance().format(java.util.Date(p.lastUpdated)) else "",
                    "${p.channelCount} channels", auto = p.autoUpdate, canRefresh = true, error = p.lastError)
            }
        }
        out += engines(c)
        out += AdFilterLists.items(c)
        out += bundled()
        return out
    }

    /** The two engines downloaded on first use. Pinned to the build (checked by hash), so they're verified, not updated. */
    fun engines(c: Context): List<Item> {
        val abis = Build.SUPPORTED_ABIS.toList()
        val torrentRoot = File(c.noBackupFilesDir, "torrent-engine")
        val tdRoot = File(c.noBackupFilesDir, "tdlib")
        val torrentVer = runCatching { TorrentEngine.PINS.firstOrNull()?.version }.getOrNull().orEmpty()
        return listOf(
            Item(Kind.ENGINE, ENGINE_TORRENT, "Torrent engine (libtorrent4j)", torrentVer, abis.firstOrNull().orEmpty(), size(torrentRoot),
                canDelete = size(torrentRoot) > 0, canVerify = true,
                error = (TorrentEngine.state.value as? TorrentEngine.State.Failed)?.message),
            Item(Kind.ENGINE, ENGINE_TDLIB, "Telegram (TDLib)", "1.8.70 · ${TdEngine.TD_COMMIT.take(8)}", abis.firstOrNull().orEmpty(), size(tdRoot),
                canDelete = size(tdRoot) > 0, canVerify = true,
                error = (TdEngine.state.value as? TdEngine.State.Failed)?.message),
        )
    }

    const val ENGINE_TORRENT = "torrent"
    const val ENGINE_TDLIB = "tdlib"

    /** Libraries compiled into the app (versions from gradle/libs.versions.toml; BundledLibrariesTest keeps them in step). */
    val BUNDLED: List<Triple<String, String, String>> = listOf(
        Triple("Media3 (ExoPlayer)", "1.11.1", "Video and music playback"),
        Triple("NextLib FFmpeg decoders", "1.11.1-0.18.0", "Audio and video formats the phone can't decode"),
        Triple("CloudStream library", "4.8.0", "Runs CloudStream extensions"),
        Triple("Aniyomi extensions-lib", "12–17", "Runs Aniyomi extensions"),
        Triple("Mihon extensions-lib", "1.2–1.6", "Runs Mihon extensions"),
        Triple("NewPipe Extractor", "v0.26.5", "YouTube"),
        Triple("QuickJS (quickjs-kt)", "1.0.18", "Runs script sources and Mangayomi / LNReader plugins"),
        Triple("libtorrent4j (Java part)", "2.1.0-39", "Torrent streaming"),
        Triple("OkHttp", "5.5.1", "Network"),
        Triple("NiceHttp", "0.4.18", "CloudStream extension network helper"),
        Triple("Jackson", "2.18.11", "CloudStream extension JSON"),
        Triple("Coil", "2.7.0", "Images"),
        Triple("NanoHTTPD", "2.3.1", "Local server for casting and torrents"),
        Triple("SMBJ", "0.15.0", "Network shares (SMB)"),
        Triple("UnifiedPush connector", "3.3.5", "Push alerts without Google"),
        Triple("Kotlin", "2.4.21", "App language and coroutines"),
    )

    fun bundled(): List<Item> = BUNDLED.map { (n, v, d) -> Item(Kind.BUNDLED, n, n, v, d, canDelete = false) }

    private fun size(f: File): Long = if (!f.exists()) 0 else f.walkTopDown().filter { it.isFile }.sumOf { it.length() }

    // endregion

    // region updates

    /** r44 N17: the default profile keeps the old key, so nothing re-checks on update. */
    internal fun lastAutoKey(c: Context): String =
        runCatching { dev.asfakul.yumeiro.profiles.Profiles.currentId(c) }.getOrDefault(dev.asfakul.yumeiro.profiles.Profiles.DEFAULT)
            .let { if (it == dev.asfakul.yumeiro.profiles.Profiles.DEFAULT) LAST_AUTO else "$LAST_AUTO@$it" }

    /** Looks for updates in every repository (network). Never throws; returns the pending updates. */
    suspend fun checkUpdates(c: Context, force: Boolean = true): Map<String, Pending> = withContext(Dispatchers.IO) {
        running.withLock {
            _checking.value = true
            try {
                val apkCheck = launch {
                    try {
                        TachiyomiExtensions.updates(c, force)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.w(TAG, "tachiyomi: ${e.message}")
                    }
                }
                val found = LinkedHashMap<String, Pending>()
                runCatching {
                    val available = ExtensionSources.all(c, true)
                    ExtensionManager.updatesFrom(available.items).forEach { (ext, remote) ->
                        found["${Kind.CLOUDSTREAM.name}:${ext.key}"] = Pending("${Kind.CLOUDSTREAM.name}:${ext.key}", ext.name, ext.version.toString(), remote.version.toString()) { ctx -> cloudstream(ctx, remote) }
                    }
                }.onFailure { Log.w(TAG, "cloudstream: ${it.message}") }
                runCatching {
                    EcosystemRegistry.updates(c).forEach { (p, offer) ->
                        val id = "${Kind.SCRIPT.name}:${p.key}"
                        found[id] = Pending(id, p.name, p.version, offer.second.version) { ctx -> script(ctx, offer.first, offer.second) }
                    }
                }.onFailure { Log.w(TAG, "script: ${it.message}") }
                runCatching {
                    JsSources.updates(c).forEach { (i, e) ->
                        val id = "${Kind.MANGAYOMI.name}:${i.id}"
                        found[id] = Pending(id, i.name, i.version, e.version) { ctx -> JsSources.install(ctx, e).getOrThrow() }
                    }
                }.onFailure { Log.w(TAG, "mangayomi: ${it.message}") }
                runCatching {
                    NovelSources.updates(c).forEach { (i, p) ->
                        val id = "${Kind.NOVEL.name}:${i.id}"
                        found[id] = Pending(id, i.name, i.version, p.version) { ctx -> novel(ctx, p) }
                    }
                }.onFailure { Log.w(TAG, "novel: ${it.message}") }
                apkCheck.join()
                _pending.update { current -> found + current.filterKeys(::isApk) }
                _pending.value
            } finally { _checking.value = false }
        }
    }

    private suspend fun cloudstream(c: Context, remote: RemoteExtension) { ExtensionManager.install(c, remote, ExtensionReview.Mode.AUTO); dev.asfakul.yumeiro.online.OnlineRepository.refreshAfterExtensionChange() }
    private suspend fun script(c: Context, repo: EcosystemRegistry.Repo, entry: PluginEntry) { EcosystemRegistry.install(c, repo, entry).getOrThrow() }
    private suspend fun novel(c: Context, p: NovelPlugin) { NovelSources.install(c, p).getOrThrow() }

    /** Applies one pending update. Returns null on success or a message. */
    suspend fun update(c: Context, id: String): String? = withContext(Dispatchers.IO) {
        val p = _pending.value[id] ?: return@withContext "Check for updates first"
        runCatching { p.apply(c) }.fold(
            onSuccess = {
                if (!isApk(id)) _pending.update { current -> if (current[id] === p) current - id else current }
                null
            },
            onFailure = {
                if (it is kotlinx.coroutines.CancellationException) throw it
                if (!isApk(id)) dev.asfakul.yumeiro.storage.AppLog.general(c, "error de complemento", "$id $it")
                it.message ?: it.javaClass.simpleName
            },
        )
    }

    /** Applies every pending update (or those of [kind]). Returns (updated names, failed "name: why"). */
    suspend fun updateAll(c: Context, kind: Kind? = null, onlyAuto: Boolean = false): Pair<List<String>, List<String>> = withContext(Dispatchers.IO) {
        val ok = ArrayList<String>(); val bad = ArrayList<String>()
        val off = autoOff(c)
        for (p in _pending.value.values.toList()) {
            if (kind != null && !p.id.startsWith(kind.name + ":")) continue
            // CloudStream has its own flag (read again here, the user may have just changed it).
            if (onlyAuto) {
                if (p.id in off) continue
                if (p.id.startsWith(Kind.CLOUDSTREAM.name + ":")) {
                    val key = p.id.substringAfter(':')
                    if (ExtensionManager.state.value.installed.firstOrNull { it.key == key }?.autoUpdate != true) continue
                }
            }
            val err = update(c, p.id)
            if (err == null) ok += p.name else bad += "${p.name}: $err"
        }
        ok to bad
    }

    /**
     * R28 item 43: automatic updates for every ecosystem, when the app comes to the front. At most every
     * [CHECK_MS]; skipped when the page's switch is off. Returns the names updated (and the failures).
     */
    suspend fun autoUpdate(c: Context, now: Long = System.currentTimeMillis(), force: Boolean = false): Pair<List<String>, List<String>> {
        // r44 N17: each profile keeps its own last check (one profile's check held back the next one's updates).
        val key = lastAutoKey(c)
        val last = prefs(c).getLong(key, 0L)
        if (!force && last > 0 && now - last in 0 until CHECK_MS) return emptyList<String>() to emptyList()
        prefs(c).edit().putLong(key, now).apply()
        // Filter lists keep themselves fresh whether or not add-ons update automatically.
        runCatching { AdFilterLists.refreshDue(c) }
        if (!autoAll(c)) return emptyList<String>() to emptyList()
        checkUpdates(c, force)
        val r = updateAll(c, onlyAuto = true)
        if (dev.asfakul.yumeiro.BuildConfig.DEBUG) Log.i(TAG, "auto-update updated=${r.first} failed=${r.second}")
        return r
    }

    // endregion

    // region actions

    /** Rolls back to the kept version and turns automatic updates off for it (so the next check doesn't undo it). */
    suspend fun rollback(c: Context, item: Item): String? = withContext(Dispatchers.IO) {
        runCatching {
            when (item.kind) {
                Kind.CLOUDSTREAM -> { ExtensionManager.rollback(c, item.key); dev.asfakul.yumeiro.online.OnlineRepository.refreshAfterExtensionChange() }
                Kind.ANIYOMI, Kind.MIHON -> TachiyomiExtensions.rollback(c, item.key).getOrThrow()
                Kind.SCRIPT -> EcosystemRegistry.rollback(c, item.key).getOrThrow()
                Kind.MANGAYOMI -> JsSources.rollback(c, item.key).getOrThrow()
                Kind.NOVEL -> NovelSources.rollback(c, item.key).getOrThrow()
                else -> error("This can't be rolled back")
            }
            if (item.kind != Kind.CLOUDSTREAM) setAuto(c, item, false)
            if (!isApk(item.id)) _pending.update { it - item.id }
        }.exceptionOrNull()?.let { it.message ?: it.javaClass.simpleName }
    }

    suspend fun delete(c: Context, item: Item): String? = withContext(Dispatchers.IO) {
        runCatching {
            when (item.kind) {
                Kind.CLOUDSTREAM -> { ExtensionManager.uninstall(c, item.key); dev.asfakul.yumeiro.online.OnlineRepository.refreshAfterExtensionChange() }
                Kind.ANIYOMI, Kind.MIHON -> TachiyomiExtensions.uninstall(c, item.key)
                Kind.SCRIPT -> EcosystemRegistry.uninstall(c, item.key)
                Kind.MANGAYOMI -> JsSources.uninstall(c, item.key)
                Kind.NOVEL -> NovelSources.uninstall(c, item.key)
                Kind.STREMIO -> StremioAddons.remove(c, item.key)
                Kind.PLAYLIST -> PlaylistStore.delete(c, item.key)
                Kind.ENGINE -> File(c.noBackupFilesDir, if (item.key == ENGINE_TORRENT) "torrent-engine" else "tdlib").deleteRecursively()
                Kind.FILTER -> AdFilterLists.delete(c, item.key)
                Kind.BUNDLED -> error("Built into the app")
            }
            if (item.kind.plugin) AddonBackups.drop(c, backupCat(item.kind), item.key)
            if (!isApk(item.id)) _pending.update { it - item.id }
        }.exceptionOrNull()?.let { it.message ?: it.javaClass.simpleName }
    }

    fun clearData(c: Context, item: Item): String? = runCatching {
        when (item.kind) {
            Kind.ANIYOMI, Kind.MIHON -> TachiyomiExtensions.clearData(c, item.key)
            Kind.SCRIPT -> EcosystemRegistry.clearData(c, item.key)
            Kind.MANGAYOMI -> JsSources.clearData(c, item.key)
            else -> error("This add-on keeps no data of its own")
        }
        Unit
    }.exceptionOrNull()?.let { it.message ?: it.javaClass.simpleName }

    /** Stremio add-ons re-read their manifest; playlists download again; filter lists download again. */
    suspend fun refresh(c: Context, item: Item): String? = withContext(Dispatchers.IO) {
        runCatching {
            when (item.kind) {
                Kind.STREMIO -> StremioAddons.add(c, item.key).getOrThrow()
                Kind.PLAYLIST -> PlaylistStore.refresh(c, item.key)
                Kind.FILTER -> AdFilterLists.refresh(c, item.key, force = true).getOrThrow()
                else -> error("Nothing to refresh")
            }
            Unit
        }.exceptionOrNull()?.let { it.message ?: it.javaClass.simpleName }
    }

    /** Checks the downloaded engine file against the hash this build pins. Returns a short result line. */
    fun verify(c: Context, key: String): String {
        val abis = Build.SUPPORTED_ABIS.toList()
        return if (key == ENGINE_TORRENT) {
            val pin = TorrentEngine.PINS.firstOrNull { p -> p.abi in abis && File(c.noBackupFilesDir, "torrent-engine/${p.version}/${p.abi}/libtorrent4j.so").isFile }
                ?: return "Not downloaded yet. It downloads the first time you play a torrent."
            val f = File(c.noBackupFilesDir, "torrent-engine/${pin.version}/${pin.abi}/libtorrent4j.so")
            if (sha256(f) == pin.soSha256) "Verified: matches the pinned build (${pin.version}, ${pin.abi})" else { f.setWritable(true); f.delete(); "The file was damaged and was deleted. It downloads again when needed." }
        } else {
            val pin = TdEngine.pick(abis) ?: return "Not available for this device"
            val f = File(c.noBackupFilesDir, "tdlib/${TdEngine.TD_COMMIT.take(8)}/${pin.abi}/libtdjsonjava.so")
            if (!f.isFile) return "Not downloaded yet. It downloads when you sign in to Telegram."
            if (sha256(f) == pin.soSha256) "Verified: matches the pinned build (${pin.abi})" else { f.setWritable(true); f.delete(); "The file was damaged and was deleted. It downloads again when needed." }
        }
    }

    /** Downloads (if missing) and loads the engine now. */
    suspend fun downloadEngine(c: Context, key: String): Boolean = withContext(Dispatchers.IO) {
        val http = NetworkClient.get(c)
        if (key == ENGINE_TORRENT) TorrentEngine.ensure(c, http) else TdEngine.ensure(c, http)
    }

    /** Clears the source caches (network responses, pages, images, WebView). Returns the bytes freed. */
    suspend fun clearCaches(c: Context): Long = withContext(Dispatchers.IO) {
        runCatching { dev.asfakul.yumeiro.online.OnlineRepository.clearCaches() }
        runCatching { android.os.Handler(android.os.Looper.getMainLooper()).post { runCatching {
            val w = android.webkit.WebView(c.applicationContext)
            w.settings.allowFileAccess = false
            w.settings.allowContentAccess = false
            w.clearCache(true)
            w.destroy()
        } } }
        dev.asfakul.yumeiro.backup.ResetCenter.clearCache(c)
    }

    fun backupCat(kind: Kind): String = when (kind) {
        Kind.CLOUDSTREAM -> ExtensionManager.BACKUP_CAT
        Kind.ANIYOMI, Kind.MIHON -> TachiyomiExtensions.BACKUP_CAT
        Kind.SCRIPT -> EcosystemRegistry.BACKUP_CAT
        Kind.MANGAYOMI -> JsSources.BACKUP_CAT
        Kind.NOVEL -> NovelSources.BACKUP_CAT
        else -> "other"
    }

    private fun sha256(f: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        f.inputStream().use { s -> val buf = ByteArray(64 * 1024); while (true) { val n = s.read(buf); if (n < 0) break; md.update(buf, 0, n) } }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    // endregion
}
