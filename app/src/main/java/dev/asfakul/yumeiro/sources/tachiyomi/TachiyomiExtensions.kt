/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.sources.tachiyomi

import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.storage.AppLog
import dev.asfakul.yumeiro.addons.AddonManager
import dev.asfakul.yumeiro.OsCompat
import dev.asfakul.yumeiro.R
import android.app.PendingIntent
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageInstaller
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import android.util.Log
import androidx.core.content.edit
import dalvik.system.PathClassLoader
import dev.asfakul.yumeiro.network.NetworkClient
import dev.asfakul.yumeiro.online.OnlineSettings
import dev.asfakul.yumeiro.sources.SourceHub
import eu.kanade.tachiyomi.animesource.AnimeCatalogueSource
import eu.kanade.tachiyomi.animesource.AnimeSource
import eu.kanade.tachiyomi.animesource.AnimeSourceFactory
import eu.kanade.tachiyomi.source.CatalogueSource
import eu.kanade.tachiyomi.source.Source as MangaSource
import eu.kanade.tachiyomi.source.SourceFactory
import eu.kanade.tachiyomi.util.ChildFirstPathClassLoader
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import okhttp3.Request
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

// Precompiled once (never during composition, scrolling or per call): see docs/STABILITY-R15.md.
private val RX_TACHIYOMIEXTENSIONS_1 = Regex("""[?&]url=([^&]+)""")
private val RX_TACHIYOMIEXTENSIONS_2 = Regex("""^https?://github\.com/([^/]+)/([^/]+)/(?:raw|blob)/(.+)$""")
private val RX_TACHIYOMIEXTENSIONS_3 = Regex("""^https?://github\.com/([^/]+)/([^/]+)(?:/tree/([^/]+))?/?$""")

/**
 * Loads compatible Aniyomi (anime) and Mihon / Tachiyomi (manga) extension APKs from either
 * Yumeiro's private storage or Android's installed-package directory.
 *
 * Repos are `index.min.json` files or TachiyomiX v2 stores (`repo.json` → `index.pb` /
 * `index.json`, see [TachiyomiIndex]); Yumeiro ships none and adds none by itself. The
 * Discover list ([dev.asfakul.yumeiro.sources.SourceMarket]) only suggests ones found on GitHub.
 */
object TachiyomiExtensions {
    private const val TAG = "TachiyomiExt"

    /** r73 item 48: [NOVEL] is Mihon-format novel extensions (Tsundoku / NovelSourcery); see [TsundokuNovels]. */
    enum class Kind(val label: String) { ANIME("Aniyomi"), MANGA("Mihon"), NOVEL("Tsundoku") }
    enum class InstallMode(val label: String) {
        PRIVATE("Inside Yumeiro"),
        ANDROID("Install APK with Android"),
    }

    @Serializable
    /** [fingerprint]: the signing-certificate SHA-256 the store says its extensions use (v2 / repo.json). */
    data class Repo(val url: String, val kind: Kind, val name: String = "", val fingerprint: String? = null)

    /**
     * One extension of a repo index. v1 (`index.min.json`) fills the first fields; v2 stores also
     * give absolute [apkUrl] / [iconUrl] (APKs often live on GitHub releases) and the [lib] version.
     */
    @Serializable
    data class IndexEntry(
        val name: String,
        val pkg: String,
        val apk: String,
        val lang: String = "",
        val code: Long = 0,
        val version: String = "",
        val nsfw: Int = 0,
        val apkUrl: String? = null,
        val iconUrl: String? = null,
        val lib: String? = null,
    )

    @Serializable
    data class Available(val repo: Repo, val entry: IndexEntry) {
        val apkUrl get() = entry.apkUrl ?: (repo.base() + "/apk/" + entry.apk)
        val iconUrl get() = entry.iconUrl ?: (repo.base() + "/icon/" + entry.pkg + ".png")
        val displayName get() = entry.name.substringAfter("Aniyomi: ").substringAfter("Tachiyomi: ")
    }

    data class Installed(
        val pkg: String,
        val name: String,
        val kind: Kind,
        val versionName: String,
        val versionCode: Long,
        val lib: Double?,
        val nsfw: Boolean,
        val signature: String?,
        val trusted: Boolean,
        val sources: Int,
        val error: String? = null,
        val iconUrl: String? = null,
        /** R28 item 44: ids of the sources this extension made (their settings are `source_<id>`, for Clear data). */
        val sourceIds: List<Long> = emptyList(),
        val installedInAndroid: Boolean = false,
        val languages: List<String> = emptyList(),
        val repoUrl: String? = null,
        /** r73 item 50: the distinct web addresses of its sources ("Open site in the app"). */
        val sites: List<String> = emptyList(),
    )

    data class State(
        val repos: List<Repo> = emptyList(),
        val installed: List<Installed> = emptyList(),
        val ready: Boolean = false,
        val offers: Map<Kind, List<Available>> = emptyMap(),
        val pending: Map<String, Available> = emptyMap(),
        val lastCheckedAt: Map<String, Long> = emptyMap(),
        val adultEnabled: Boolean = false,
        val origins: Map<String, Available> = emptyMap(),
    )

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()
    private val repoRequests = Semaphore(4)
    private val indexReads = Semaphore(4)
    private val packageOperations = ConcurrentHashMap<Int, CompletableDeferred<Result<Unit>>>()
    private val packageDialogs = ConcurrentHashMap<Int, CompletableDeferred<Unit>>()
    private val packageOperationIds = AtomicInteger((System.currentTimeMillis() and 0x3fffffff).toInt())
    private val systemInstaller = Mutex()
    private data class PackageChange(val version: Long, val received: CompletableDeferred<Unit>)

    private val packageChanges = ConcurrentHashMap<String, PackageChange>()
    private val queueLock = Any()
    private val pendingInstalls = mutableMapOf<String, QueuedInstall>()
    private val apkPreparation = Semaphore(3)
    private val preparedSlots = Semaphore(4)
    private val installTurn = Mutex()
    private val preparedApkPaths = mutableMapOf<String, File>()
    private var installedInBatch = false
    private val _installQueue = MutableStateFlow<Map<String, InstallProgress>>(emptyMap())
    val installQueue = _installQueue.asStateFlow()

    data class InstallProgress(val active: Boolean, val percent: Int? = null)

    private class QueuedInstall(
        val context: Context,
        val item: Available,
        val mode: InstallMode?,
        val onProgress: (Int?) -> Unit,
        val profile: String,
        val queuedAt: Long = SystemClock.elapsedRealtime(),
        val result: CompletableDeferred<Result<Unit>> = CompletableDeferred(),
    ) {
        lateinit var job: kotlinx.coroutines.Job
        var installing = false
    }
    @Volatile private var started = false

    internal val SUPPORTED_ANIME_LIB = listOf(12.0, 13.0, 14.0, 15.0, 16.0, 17.0)
    internal const val MIN_MANGA_LIB = 1.2
    internal const val MAX_MANGA_LIB = 1.6
    /** r73 item 48: said when a novel repository is added on the Aniyomi or Mihon page. */
    const val NOVEL_REPO_HERE = "This is a novel extension repository: add it in Novels → Novel sources"

    private fun root(context: Context) = File(context.filesDir, "tachiyomi").apply { mkdirs() }
    private fun extDir(context: Context, kind: Kind) = File(root(context), kind.name.lowercase()).apply { mkdirs() }
    private fun reposFile(context: Context) = File(root(context), "repos.json")
    private fun prefs(context: Context) = context.getSharedPreferences("tachiyomi_bridge", Context.MODE_PRIVATE)

    fun installMode(context: Context): InstallMode =
        prefs(context).getString("install_mode", null)?.let { runCatching { InstallMode.valueOf(it) }.getOrNull() }
            ?: InstallMode.ANDROID

    fun setInstallMode(context: Context, mode: InstallMode) {
        prefs(context).edit { putString("install_mode", mode.name) }
    }

    class InstallPermissionRequiredException : Exception("Allow Yumeiro to install apps in Android settings, then retry.")

    /**
     * Trusted `package:signature` pairs, sealed with the Keystore (security/SecretBox) so another
     * process or a backup can't quietly add a trusted signer. Older plain sets are migrated once.
     */
    private fun trustedSet(context: Context): Set<String> {
        val p = prefs(context)
        p.getString("trusted_v2", null)?.let { sealed ->
            return dev.asfakul.yumeiro.security.SecretBox.open(sealed)?.split('\n')?.filter { it.isNotBlank() }?.toSet().orEmpty()
        }
        val legacy = p.getStringSet("trusted", null) ?: return emptySet()
        saveTrusted(context, legacy)
        return legacy
    }

    private fun saveTrusted(context: Context, set: Set<String>): Boolean {
        val sealed = dev.asfakul.yumeiro.security.SecretBox.seal(set.sorted().joinToString("\n")) ?: return false
        prefs(context).edit().putString("trusted_v2", sealed).remove("trusted").apply()
        return true
    }

    fun start(context: Context) {
        if (started) return
        started = true
        val app = context.applicationContext
        scope.launch {
            runCatching { reload(app) }.onFailure { Log.e(TAG, "start", it) }
            // G9-2: retried with back-off and on reconnect instead of once per process.
            dev.asfakul.yumeiro.backup.RepairRetry.launch(scope, "tachiyomi") { reinstallAfterRestore(app) }
            launch {
                runCatching { announceAvailableUpdates(app) }
                    .onFailure { AppLog.extension(app, "error de comprobación inicial", it.toString()) }
            }
        }
    }

    private suspend fun announceAvailableUpdates(context: Context) {
        val installed = _state.value.installed
        if (installed.isEmpty()) return
        refresh(context, installed.mapTo(mutableSetOf()) { it.kind }, force = false)
        val current = state.value
        val updates = updatesFrom(current.installed, current.pending).sortedBy { it.first.pkg }
        if (updates.isEmpty()) return
        val revision = updates.joinToString("|") { (extension, offer) -> "${extension.pkg}:${offer.entry.code}" }
        val preferences = prefs(context)
        if (preferences.getString("last_update_notice", null) == revision) return
        val item = dev.asfakul.yumeiro.notify.Inbox.Item(
            id = "apk-extension-updates",
            kind = dev.asfakul.yumeiro.notify.Inbox.Kind.EXTENSION,
            title = context.getString(dev.asfakul.yumeiro.R.string.extensions),
            body = updates.joinToString(", ") { (extension, offer) -> "${extension.name} (${offer.entry.version})" },
            at = System.currentTimeMillis(),
            link = "extensions",
        )
        if (dev.asfakul.yumeiro.notify.AppNotifier.post(context, item)) {
            preferences.edit().putString("last_update_notice", revision).apply()
        }
    }

    /** Round 12: a restore without extension files lists the packages; download them from the repos again. */
    /** True when nothing listed by the restore is still missing. */
    private suspend fun reinstallAfterRestore(context: Context): Boolean {
        val raw = dev.asfakul.yumeiro.backup.BackupMeta.pendingTachiyomi(context)
        val wanted = runCatching { org.json.JSONArray(raw) }.getOrNull()?.let { a ->
            (0 until a.length()).mapNotNull { i -> a.optJSONObject(i)?.let { o -> o.optString("pkg") to o.optString("kind") } }
        }.orEmpty().filter { it.first.isNotBlank() }
        if (wanted.isEmpty()) { dev.asfakul.yumeiro.backup.BackupMeta.clearPendingTachiyomi(context); return true }
        if (!dev.asfakul.yumeiro.network.Connectivity.isOnline(context)) return false
        val have = _state.value.installed.map { it.pkg }.toSet()
        var failed = false
        Kind.entries.forEach { kind ->
            val need = wanted.filter { it.second.equals(kind.name, true) && it.first !in have }.map { it.first }.toSet()
            if (need.isEmpty()) return@forEach
            val found = runCatching { available(context, kind) }.getOrElse { failed = true; emptyList() }.filter { it.entry.pkg in need }
            found.forEach { item -> if (install(context, item).isFailure) failed = true }
        }
        if (!failed) dev.asfakul.yumeiro.backup.BackupMeta.clearPendingTachiyomi(context)
        return !failed
    }

    // region repos

    /**
     * Normalises a pasted repo link to its base folder (the one that holds `repo.json` /
     * `index.min.json` / `index.pb`). Accepts the index or repo.json link itself, `github.com`
     * repo, tree and raw links, and the `tachiyomi://` / `mihon://` / `aniyomi://` add-repo links.
     */
    fun normalizeRepo(raw: String): String {
        var u = raw.trim().removeSuffix("/")
        if (u.startsWith("tachiyomi://") || u.startsWith("aniyomi://") || u.startsWith("mihon://")) {
            u = RX_TACHIYOMIEXTENSIONS_1.find(u)?.groupValues?.get(1)
                ?.let { java.net.URLDecoder.decode(it, "UTF-8") } ?: u
            u = u.trim().removeSuffix("/")
        }
        u = u.substringBefore('#').substringBefore('?')
        for (file in listOf("/index.min.json", "/index.json", "/index.pb", "/index.pb.gz", "/index.json.gz", "/repo.json")) {
            u = u.removeSuffix(file)
        }
        // github.com/<owner>/<repo>/(raw|blob)/<branch>[/path] -> raw.githubusercontent.com/<owner>/<repo>/<branch>[/path]
        RX_TACHIYOMIEXTENSIONS_2.find(u)?.let { m ->
            val (owner, repo, rest) = m.destructured
            u = "https://raw.githubusercontent.com/$owner/$repo/$rest"
        }
        // github.com/<owner>/<repo>[/tree/<branch>] -> raw.githubusercontent.com/<owner>/<repo>/<branch>
        RX_TACHIYOMIEXTENSIONS_3.find(u)?.let { m ->
            val (owner, repo, branch) = m.destructured
            u = "https://raw.githubusercontent.com/$owner/$repo/${branch.ifBlank { "repo" }}"
        }
        if (!u.startsWith("http")) u = "https://$u"
        return u
    }

    suspend fun addRepo(context: Context, raw: String, kind: Kind): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val base = normalizeRepo(raw)
            val host = base.substringAfter("://").substringBefore("/")
            val index = fetchRepoIndex(context, Repo(base, kind, host), force = true)
            val count = index.entries.size
            require(count > 0) { "That link has no extensions" }
            // r73 item 48: a novel repository (NovelSourcery) belongs to Novels, not to the Mihon page.
            val novel = index.entries.count { TsundokuNovels.isNovelPackage(it.pkg) }
            if (kind == Kind.NOVEL) require(novel > 0) { "That repository has no novel extensions" }
            else if (novel == count) error(NOVEL_REPO_HERE)
            val repo = Repo(base, kind, index.meta.name.ifBlank { host }, index.meta.fingerprint)
            mutex.withLock {
                // N5-1: build on the saved file, not on memory that start-up may not have filled yet.
                val repos = (readRepos(context).filterNot { it.url == base } + repo)
                saveRepos(context, repos)
                SCOPE.claim(context, SCOPE.TACHI_REPOS, base)
                publish(context, _state.value.copy(repos = myRepos(context, repos)))
            }
            count
        }
    }

    suspend fun removeRepo(context: Context, url: String) = mutex.withLock {
        // F-19-EXT-2: another profile still has it: keep it in the file for that profile.
        val kept = SCOPE.release(context, SCOPE.TACHI_REPOS, url)
        val repos = if (kept) readRepos(context) else readRepos(context).filterNot { it.url == url }
        if (!kept) saveRepos(context, repos)
        withContext(Dispatchers.IO) {
            publish(context, _state.value.copy(repos = myRepos(context, repos).filterNot { r -> r.url == url }))
        }
    }

    private val SCOPE = dev.asfakul.yumeiro.profiles.ProfileScope

    /** F-19-EXT-2: the repos this profile sees; a removed profile's are dropped from the file. */
    private fun myRepos(context: Context, repos: List<Repo>): List<Repo> {
        val (mine, _, gone) = SCOPE.splitAll(context, SCOPE.TACHI_REPOS, repos) { it.url }
        if (gone.isNotEmpty()) saveRepos(context, repos - gone.toSet())
        return mine
    }

    suspend fun fetchIndex(context: Context, repo: Repo): List<IndexEntry> = fetchRepoIndex(context, repo).entries

    /**
     * Reads a repo in whichever format it publishes. One small `repo.json` request decides: a v2
     * store points at its `index_v2`; otherwise `index.min.json` is read, and if that only holds
     * "update your app" stubs the v2 files next to it are tried.
     */
    suspend fun fetchRepoIndex(context: Context, repo: Repo, force: Boolean = false): TachiyomiIndex.Parsed =
        withContext(Dispatchers.IO) {
            TachiyomiRuntime.init(context)
            ExtensionIndexCache.get(context, repo, force) { old ->
                repoRequests.withPermit { downloadIndex(context, repo, old) }
            }
        }

    private class IndexResponse(val document: ExtensionIndexCache.Document, val body: ByteArray?)

    private suspend fun downloadIndex(
        context: Context, repo: Repo, old: ExtensionIndexCache.Snapshot?,
    ): ExtensionIndexCache.Snapshot {
        val base = repo.base()
        val http = NetworkClient.get(context)
        fun request(url: String, previous: ExtensionIndexCache.Document? = null): IndexResponse {
            val builder = Request.Builder().url(url)
                .header("Cache-Control", "no-cache")
                // Keep HTTP transport decoding from bypassing the download byte limit.
                .header("Accept-Encoding", "identity")
            previous?.etag?.let { builder.header("If-None-Match", it) }
            previous?.lastModified?.let { builder.header("If-Modified-Since", it) }
            val started = SystemClock.elapsedRealtime()
            val call = http.newCall(builder.build())
            call.timeout().timeout(25, java.util.concurrent.TimeUnit.SECONDS)
            return call.execute().use { response ->
                AppLog.extension(context, "índice HTTP", "$url code=${response.code} ms=${SystemClock.elapsedRealtime() - started}")
                when {
                    response.code == 304 && previous != null -> IndexResponse(previous, null)
                    response.code == 404 -> IndexResponse(ExtensionIndexCache.Document("404"), null)
                    response.isSuccessful -> {
                        val body = TachiyomiIndex.readDownload(response.body.byteStream(), response.body.contentLength())
                        val digest = java.security.MessageDigest.getInstance("SHA-256").digest(body)
                            .joinToString("") { "%02x".format(it) }
                        IndexResponse(ExtensionIndexCache.Document(digest, response.header("ETag"),
                            response.header("Last-Modified")), body)
                    }
                    else -> error("Repo answered HTTP ${response.code}")
                }
            }
        }

        val responses = if (old == null) mutableMapOf() else coroutineScope {
            old.documents.map { (url, document) ->
                async {
                    try {
                        url to request(url, document)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        if (e is TachiyomiIndex.ReadFailure) throw e
                        AppLog.extension(context, "fallo GET", "$url $e")
                        null
                    }
                }
            }.awaitAll().filterNotNull().toMap().toMutableMap()
        }
        if (old != null && old.documents.isNotEmpty() && old.documents.all { (url, document) ->
                responses[url]?.document?.digest == document.digest
            }) {
            return old.copy(documents = responses.mapValues { it.value.document })
        }

        val documents = mutableMapOf<String, ExtensionIndexCache.Document>()
        var reusable = true
        fun bytes(url: String): ByteArray {
            val initial = try {
                responses.getOrPut(url) { request(url) }
            } catch (e: Exception) {
                reusable = false
                throw e
            }
            val response = if (initial.body == null && initial.document.digest != "404") {
                request(url).also { responses[url] = it }
            } else initial
            documents[url] = response.document
            return response.body ?: error("Repo answered HTTP 404")
        }
        fun snapshot(index: TachiyomiIndex.Parsed) =
            ExtensionIndexCache.Snapshot(0, index, if (reusable) documents else emptyMap())

        fun v2(url: String, meta: TachiyomiIndex.Meta): TachiyomiIndex.Parsed {
            val raw = bytes(url)
            val list = TachiyomiIndex.extensionListUrl(raw)
            val parsed = if (list != null) {
                TachiyomiIndex.parseV2(bytes(TachiyomiIndex.resolve(url, list)), TachiyomiIndex.resolve(url, list), bareList = true)
                    .let { it.copy(meta = TachiyomiIndex.parseV2(raw, url).meta) }
            } else TachiyomiIndex.parseV2(raw, url)
            return parsed.copy(
                entries = parsed.entries.filterNot(TachiyomiIndex::isPlaceholder),
                meta = parsed.meta.copy(
                    name = parsed.meta.name.ifBlank { meta.name },
                    fingerprint = meta.fingerprint ?: parsed.meta.fingerprint,
                ),
            )
        }

        fun <T> tryFormat(label: String, parse: () -> T): Result<T> = runCatching(parse).onFailure { error ->
            if (error is TachiyomiIndex.ReadFailure || error is CancellationException) throw error
            AppLog.extension(context, label, "$base $error")
        }

        val meta = tryFormat("repo.json") { TachiyomiIndex.parseRepoJson(bytes("$base/repo.json").decodeToString()) }
            .getOrDefault(TachiyomiIndex.Meta())
        meta.indexV2?.let { url ->
            tryFormat("índice v2") { v2(url, meta) }.getOrNull()
                ?.takeIf { it.entries.isNotEmpty() }?.let { return snapshot(it) }
        }

        val v1 = tryFormat("index.min.json") { TachiyomiIndex.parseV1(bytes("$base/index.min.json").decodeToString()) }
        val v1List = v1.getOrNull()
        if (v1List != null && v1List.isNotEmpty() && !TachiyomiIndex.isPlaceholderOnly(v1List)) {
            return snapshot(TachiyomiIndex.Parsed(v1List, meta))
        }
        for (file in listOf("index.pb", "index.json")) {
            tryFormat("índice v2") { v2("$base/$file", meta) }.getOrNull()
                ?.takeIf { it.entries.isNotEmpty() }?.let { return snapshot(it) }
        }
        if (v1List != null) {
            // Only update stubs and no readable v2 index next to them.
            error(if (v1List.isEmpty()) "That repo is empty" else "This repo moved to a newer index Yumeiro couldn't find")
        }
        throw v1.exceptionOrNull() ?: IllegalStateException("No extension index found at that link")
    }

    /** Called under mutex on IO. Only installed, profile-visible packages may create pending actions. */
    private fun publish(context: Context, base: State) {
        val adult = OnlineSettings.adult.value
        val snapshots = base.repos.associateWith { ExtensionIndexCache.local(context, it) }
        val allOffers = base.repos.flatMap { repo ->
            val idx = snapshots[repo]?.index ?: return@flatMap emptyList()
            val source = repo.copy(name = idx.meta.name.ifBlank { repo.name }, fingerprint = repo.fingerprint ?: idx.meta.fingerprint)
            idx.entries.map { Available(source, it) }
        }
        val catalogs = Kind.entries.associateWith { kind ->
            allOffers.filter { offer ->
                val lib = libVersion(offer.entry.lib ?: offer.entry.version.substringBeforeLast('.', ""))
                offer.repo.kind == kind && (lib == null || supportsLibrary(kind, lib)) && (adult || offer.entry.nsfw == 0)
            }.distinctBy { Triple(it.repo.url, it.entry.pkg, it.entry.code) }.sortedBy { it.displayName.lowercase() }
        }
        val key = "pending:" + dev.asfakul.yumeiro.profiles.Profiles.currentId(context)
        val serializer = ListSerializer(Available.serializer())
        val previous = prefs(context).getString(key, null)
        val saved = if (snapshots.containsValue(null)) previous?.let {
            runCatching { TachiyomiRuntime.json.decodeFromString(serializer, it) }.getOrNull()
        }.orEmpty() else emptyList()
        val byPackage = catalogs.values.flatten().groupBy { it.entry.pkg }
        val originCandidates = allOffers.groupBy { it.entry.pkg }
        val origins = base.installed.mapNotNull { installed ->
            val candidates = originCandidates[installed.pkg].orEmpty().filter { it.repo.kind == installed.kind }
            val fromRepo = if (installed.repoUrl != null) candidates.filter { it.repo.url == installed.repoUrl }
                else candidates.filter { sameSigner(installed, it) }.ifEmpty {
                    // Legacy indexes may only publish package names. Never infer from a conflicting pin.
                    candidates.filter { it.repo.fingerprint.isNullOrBlank() }
                }
            fromRepo.maxWithOrNull(compareBy<Available> { it.entry.code == installed.versionCode }.thenBy { it.entry.code })
                ?.let { installed.pkg to it }
        }.toMap()
        val pending = base.installed.mapNotNull { installed ->
            val candidates = byPackage[installed.pkg].orEmpty() + saved.filter { offer ->
                offer.entry.pkg == installed.pkg && (adult || offer.entry.nsfw == 0) &&
                    base.repos.any { it.kind == offer.repo.kind && it.url == offer.repo.url &&
                        snapshots[it] == null && (it.fingerprint == null || it.fingerprint == offer.repo.fingerprint) }
            }
            candidates.filter { isUpdate(installed, it) }.maxByOrNull { it.entry.code }
                ?.let { installed.pkg to it }
        }.toMap()
        val encoded = TachiyomiRuntime.json.encodeToString(serializer, pending.values.toList())
        if (encoded != previous) prefs(context).edit().putString(key, encoded).apply()
        val next = base.copy(offers = catalogs, pending = pending, adultEnabled = adult, origins = origins,
            lastCheckedAt = snapshots.entries.associate { (repo, snapshot) -> repo.url to (snapshot?.lastCheckedAt ?: 0L) })
        _state.value = next
        AddonManager.syncApks(next)
        AppLog.extension(context, "pendientes", "total=${pending.size} ${pending.keys}")
    }

    suspend fun refresh(context: Context, kind: Kind, force: Boolean = false) = refresh(context, setOf(kind), force)

    private suspend fun refresh(context: Context, kinds: Set<Kind>, force: Boolean) = withContext(Dispatchers.IO) {
        val started = SystemClock.elapsedRealtime()
        ensureLoaded(context)
        val repos = state.value.repos.filter { it.kind in kinds }
        coroutineScope {
            repos.map { repo ->
                async {
                    try {
                        fetchRepoIndex(context, repo, force)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        AppLog.extension(context, "consulta fallida", "${repo.url} $e")
                    }
                }
            }.awaitAll()
        }
        mutex.withLock {
            val current = state.value
            if (current.adultEnabled != OnlineSettings.adult.value ||
                current.repos.any { current.lastCheckedAt[it.url] != ExtensionIndexCache.checkedAt(context, it) }) {
                publish(context, current)
            }
        }
        AppLog.extension(context, "comprobación APK", "repos=${repos.size} force=$force ms=${SystemClock.elapsedRealtime() - started}")
    }

    suspend fun available(context: Context, kind: Kind, perRepository: Boolean = false): List<Available> = withContext(Dispatchers.IO) {
        refresh(context, kind)
        val state = _state.value
        val installed = state.installed.associateBy { it.pkg }
        val offers = state.offers[kind].orEmpty()
        if (perRepository) return@withContext offers
        offers.groupBy { it.entry.pkg }.mapNotNull { (pkg, offers) ->
            val current = installed[pkg]
            val candidates = if (current == null) offers else offers.filter { sameSigner(current, it) }
            candidates.maxByOrNull { it.entry.code }
        }
            .sortedBy { it.displayName.lowercase() }
    }

    // N5-1: atomic write; a damaged file is kept as .bad and a leftover .tmp is recovered,
    // instead of being read as an empty list and overwritten by the next save.
    private fun saveRepos(context: Context, repos: List<Repo>) {
        dev.asfakul.yumeiro.data.SafeJsonFile.write(reposFile(context), TachiyomiRuntime.json.encodeToString(ListSerializer(Repo.serializer()), repos))
    }

    private fun readRepos(context: Context): List<Repo> = dev.asfakul.yumeiro.data.SafeJsonFile.read(reposFile(context)) {
        TachiyomiRuntime.json.decodeFromString(ListSerializer(Repo.serializer()), it)
    }.value.orEmpty()

    // endregion

    // region install

    private const val APK_CACHE_MAX_BYTES = 128L * 1024 * 1024
    private const val APK_CACHE_MAX_AGE_MS = 24L * 60 * 60 * 1_000

    private fun cachedApk(context: Context, item: Available): File {
        val identity = listOf(item.repo.kind.name, item.repo.url, item.repo.fingerprint.orEmpty(),
            item.entry.pkg, item.entry.code.toString(), item.apkUrl).joinToString("\n")
        val key = java.security.MessageDigest.getInstance("SHA-256")
            .digest(identity.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
        return File(File(context.cacheDir, "extension-apks"), "$key.apk")
    }

    private fun pruneApkCache(directory: File) {
        var remaining = APK_CACHE_MAX_BYTES
        val now = System.currentTimeMillis()
        directory.listFiles { file -> file.isFile && file.extension == "apk" && file.nameWithoutExtension.length == 64 }.orEmpty()
            .sortedByDescending { it.lastModified() }.forEach { file ->
                val age = now - file.lastModified()
                val size = file.length()
                synchronized(queueLock) {
                    if (file in preparedApkPaths.values) remaining -= size
                    else if (age !in 0 until APK_CACHE_MAX_AGE_MS || size > remaining) file.delete()
                    else remaining -= size
                }
            }
    }

    private class PreparedApk(val file: File, val info: PackageInfo, val temporary: Boolean = false)

    private fun inspectOffer(context: Context, file: File, item: Available): PackageInfo? {
        val started = SystemClock.elapsedRealtime()
        val info = context.packageManager.getPackageArchiveInfo(file.absolutePath, FLAGS) ?: return null
        val signer = signatures(info).lastOrNull()?.let(TachiyomiIndex::cleanFingerprint)
        val expected = item.repo.fingerprint?.let(TachiyomiIndex::cleanFingerprint)
        val version = OsCompat.versionCode(info)
        val valid = info.packageName == item.entry.pkg && version == item.entry.code && version > 0 &&
            kindOf(info) == item.repo.kind && !signer.isNullOrEmpty() && (expected == null || expected == signer)
        AppLog.extension(context, "verificación APK", "$file pkg=${info.packageName} code=$version firma=$signer esperado=$expected válido=$valid ms=${SystemClock.elapsedRealtime() - started}")
        return info.takeIf { valid }
    }

    private suspend fun prepareApk(
        context: Context, item: Available, onProgress: (Int?) -> Unit,
    ): PreparedApk {
        val cached = cachedApk(context, item)
        val directory = checkNotNull(cached.parentFile).apply { mkdirs() }
        pruneApkCache(directory)
        if (cached.isFile) {
            val info = runCatching { inspectOffer(context, cached, item) }.getOrNull()
            if (info != null) {
                cached.setLastModified(System.currentTimeMillis())
                AppLog.extension(context, "APK hit", "${item.entry.pkg} bytes=${cached.length()}")
                onProgress(99)
                return PreparedApk(cached, info)
            }
            cached.delete()
        }

        val temporary = File.createTempFile("download-", ".apk", directory)
        var keepTemporary = false
        try {
            AppLog.extension(context, "APK miss", "${item.entry.pkg} url=${item.apkUrl}")
            downloadApk(context, item, temporary, onProgress)
            val info = requireNotNull(inspectOffer(context, temporary, item)) {
                "${item.entry.pkg}: paquete, versión, tipo o certificado incorrecto"
            }
            if (temporary.length() <= APK_CACHE_MAX_BYTES && temporary.renameTo(cached)) {
                return PreparedApk(cached, info)
            }
            keepTemporary = true
            return PreparedApk(temporary, info, temporary = true)
        } finally {
            if (!keepTemporary) temporary.delete()
        }
    }

    internal fun enqueueInstall(
        context: Context,
        item: Available,
        modeOverride: InstallMode? = null,
        onDownloadProgress: (Int?) -> Unit = {},
    ): Deferred<Result<Unit>> {
        val request = QueuedInstall(context.applicationContext, item, modeOverride, onDownloadProgress,
            dev.asfakul.yumeiro.profiles.Profiles.currentId(context))
        val pkg = item.entry.pkg
        synchronized(queueLock) {
            if (pkg in pendingInstalls) {
                return CompletableDeferred(Result.failure(IllegalStateException("Instalación en curso: $pkg")))
            }
            pendingInstalls[pkg] = request
            _installQueue.update { it + (pkg to InstallProgress(active = false)) }
            request.job = scope.launch(start = kotlinx.coroutines.CoroutineStart.LAZY) { runInstall(request) }
            request.job.invokeOnCompletion { failure ->
                synchronized(queueLock) {
                    pendingInstalls.remove(pkg)
                    preparedApkPaths.remove(pkg)
                    _installQueue.update { it - pkg }
                    if (pendingInstalls.isEmpty() && installedInBatch) {
                        installedInBatch = false
                        dev.asfakul.yumeiro.online.OnlineRepository.refreshAfterExtensionChange()
                    }
                }
                if (failure != null && !request.result.isCompleted) request.result.cancel()
            }
            request.job.start()
        }
        return request.result
    }

    internal fun cancelQueuedInstall(pkg: String) = cancelQueuedInstall(pkg, result = null)

    private fun cancelQueuedInstall(pkg: String, result: Deferred<Result<Unit>>?) {
        synchronized(queueLock) {
            val pending = pendingInstalls[pkg] ?: return
            if (pending.installing || (result != null && pending.result !== result)) return
            pending.job.cancel()
        }
    }

    private suspend fun runInstall(request: QueuedInstall) {
        val pkg = request.item.entry.pkg
        var apk: PreparedApk? = null
        var holdsSlot = false
        fun checkProfile() {
            check(request.profile == dev.asfakul.yumeiro.profiles.Profiles.currentId(request.context)) {
                "Cambió el perfil mientras $pkg estaba en cola"
            }
        }
        try {
            preparedSlots.acquire()
            holdsSlot = true
            val path = cachedApk(request.context, request.item)
            synchronized(queueLock) { preparedApkPaths[pkg] = path }
            val prepared = apkPreparation.withPermit {
                checkProfile()
                prepareApk(request.context, request.item) { progress ->
                    _installQueue.update { it + (pkg to InstallProgress(active = true, percent = progress)) }
                    runCatching { request.onProgress(progress) }.onFailure { Log.w(TAG, "Install progress", it) }
                }.also {
                    apk = it
                    _installQueue.update { queue -> queue + (pkg to InstallProgress(active = true, percent = 99)) }
                }
            }
            request.result.complete(installTurn.withLock {
                synchronized(queueLock) {
                    request.job.ensureActive()
                    request.installing = true
                }
                checkProfile()
                _installQueue.update { it + (pkg to InstallProgress(active = true, percent = 100)) }
                AppLog.extension(request.context, "turno de instalación", "$pkg esperaMs=${SystemClock.elapsedRealtime() - request.queuedAt}")
                installQueued(request.context, request.item, request.mode, prepared).onSuccess {
                    synchronized(queueLock) { installedInBatch = true }
                }
            })
        } catch (e: CancellationException) {
            request.result.cancel(e)
            throw e
        } catch (e: Exception) {
            request.result.complete(Result.failure(e))
        } finally {
            synchronized(queueLock) { preparedApkPaths.remove(pkg) }
            if (holdsSlot) preparedSlots.release()
            apk?.let { prepared ->
                runCatching {
                    if (prepared.temporary) prepared.file.delete()
                    prepared.file.parentFile?.let(::pruneApkCache)
                }.onFailure { Log.w(TAG, "No se pudo limpiar la caché APK", it) }
            }
        }
    }

    suspend fun install(
        context: Context,
        item: Available,
        modeOverride: InstallMode? = null,
        onDownloadProgress: (Int?) -> Unit = {},
    ): Result<Unit> {
        val result = enqueueInstall(context, item, modeOverride, onDownloadProgress)
        return try {
            result.await()
        } catch (e: CancellationException) {
            cancelQueuedInstall(item.entry.pkg, result)
            throw e
        }
    }

    private suspend fun installQueued(
        context: Context, item: Available, modeOverride: InstallMode?, apk: PreparedApk,
    ): Result<Unit> {
        val pkg = item.entry.pkg
        val started = SystemClock.elapsedRealtime()
        try {
            val installed = state.value.installed.firstOrNull { it.pkg == pkg }
            if (installed != null && installed.versionCode >= item.entry.code && modeOverride == null) {
                error("$pkg ya tiene versionCode=${installed.versionCode}")
            }
            val mode = modeOverride
                ?: installed?.let { if (it.installedInAndroid) InstallMode.ANDROID else InstallMode.PRIVATE }
                ?: installMode(context)
            if (mode == InstallMode.ANDROID && !dev.asfakul.yumeiro.update.ApkInstaller.canInstallPackages(context)) {
                throw InstallPermissionRequiredException()
            }
            AppLog.extension(context, "instalar", "$pkg versionCode=${item.entry.code} mode=$mode")
            if (mode == InstallMode.ANDROID) {
                installAndroid(context, apk.file, apk.info, item.repo.kind, item.iconUrl, item.repo.fingerprint, item.repo.url) {}
            } else {
                installPrivate(context, apk.file, apk.info, item.repo.kind, item.iconUrl, item.repo.fingerprint, item.repo.url) {}
            }
            val current = state.value.installed.firstOrNull { it.pkg == pkg }
            check(current?.versionCode == item.entry.code && current.installedInAndroid == (mode == InstallMode.ANDROID)) {
                "$pkg: no se pudo verificar versionCode=${item.entry.code} en $mode"
            }
            AppLog.extension(context, "instalación verificada", "$pkg v${item.entry.code} $mode ms=${SystemClock.elapsedRealtime() - started}")
            return Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.extension(context, "fallo de instalación", "$pkg ms=${SystemClock.elapsedRealtime() - started} $e")
            return Result.failure(e)
        }
    }

    private suspend fun downloadApk(context: Context, item: Available, tmp: File, onDownloadProgress: (Int?) -> Unit) {
        val started = SystemClock.elapsedRealtime()
        val call = NetworkClient.get(context).newCall(Request.Builder().url(item.apkUrl).build())
        call.timeout().timeout(90, java.util.concurrent.TimeUnit.SECONDS)
        onDownloadProgress(null)
        Log.d("YuExtensionInstall", "download_started package=${item.entry.pkg}")
        kotlinx.coroutines.coroutineScope {
            // Cancel the blocking OkHttp read even when the network stops sending bytes.
            val watcher = launch(Dispatchers.IO, start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) {
                try {
                    kotlinx.coroutines.awaitCancellation()
                } finally {
                    call.cancel()
                }
            }
            try {
                call.execute().use { response ->
                    AppLog.extension(context, "descarga HTTP ${response.code}", item.entry.pkg)
                    if (!response.isSuccessful) error("Download failed (HTTP ${response.code})")
                    val total = response.body.contentLength()
                    var written = 0L
                    var last = -1
                    tmp.outputStream().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        val input = response.body.byteStream()
                        while (true) {
                            kotlinx.coroutines.currentCoroutineContext().ensureActive()
                            val count = input.read(buffer)
                            if (count < 0) break
                            output.write(buffer, 0, count)
                            written += count
                            if (total > 0) {
                                val percent = ((written * 100) / total).toInt().coerceIn(0, 99)
                                if (percent >= last + 5) {
                                    last = percent
                                    onDownloadProgress(percent)
                                }
                            }
                        }
                    }
                    AppLog.extension(context, "descarga completa", "${item.entry.pkg} bytes=$written ms=${SystemClock.elapsedRealtime() - started}")
                }
            } finally {
                watcher.cancel()
            }
        }
    }

    /**
     * Installs a local APK file (from a repo download or the file picker). When the repo the APK
     * came from declares a signing fingerprint and the APK is signed with exactly that certificate,
     * it's trusted right away (the user trusted the store by adding it) — like Mihon does.
     */
    @SuppressLint("PackageManagerGetSignatures")
    suspend fun installFile(
        context: Context, apk: File, kind: Kind, iconUrl: String? = null, repoFingerprint: String? = null,
        mode: InstallMode = InstallMode.PRIVATE,
        repoUrl: String? = null,
        onInstallReady: () -> Unit = {},
    ) = installArchive(context, apk, kind, iconUrl, repoFingerprint, mode, repoUrl, onInstallReady)

    private suspend fun installArchive(
        context: Context, apk: File, kind: Kind, iconUrl: String? = null, repoFingerprint: String? = null,
        mode: InstallMode, repoUrl: String? = null, onInstallReady: () -> Unit = {},
        rollbackPackage: String? = null,
    ) = withContext(Dispatchers.IO) {
        installTurn.withLock {
            val info = context.packageManager.getPackageArchiveInfo(apk.absolutePath, FLAGS) ?: error(notReadable(apk))
            require(rollbackPackage == null || info.packageName == rollbackPackage) {
                "El APK de respaldo no corresponde a $rollbackPackage"
            }
            val detected = kindOf(info) ?: error("This APK isn't an Aniyomi, Mihon or Tsundoku extension")
            require(detected == kind) { "This is a ${detected.label} extension, not ${kind.label}" }
            if (mode == InstallMode.ANDROID) {
                installAndroid(context, apk, info, kind, iconUrl, repoFingerprint, repoUrl, onInstallReady)
            } else {
                installPrivate(context, apk, info, kind, iconUrl, repoFingerprint, repoUrl,
                    allowDowngrade = rollbackPackage != null, onInstallReady = onInstallReady)
            }
        }
    }

    @SuppressLint("PackageManagerGetSignatures")
    private suspend fun installPrivate(
        context: Context, apk: File, info: PackageInfo, kind: Kind, iconUrl: String?, repoFingerprint: String?,
        repoUrl: String?, allowDowngrade: Boolean = false, onInstallReady: () -> Unit,
    ) = mutex.withLock {
        val pm = context.packageManager
        val target = File(extDir(context, kind), info.packageName + ".ext")
        val old = if (target.isFile) pm.getPackageArchiveInfo(target.absolutePath, FLAGS) else null
        if (old != null) {
            val installedCode = OsCompat.versionCode(old)
            val incomingCode = OsCompat.versionCode(info)
            require(allowDowngrade || incomingCode >= installedCode) {
                "No se puede instalar la versión $incomingCode sobre la versión $installedCode. Usa Restaurar versión anterior para volver al respaldo."
            }
            val newSig = signatures(info)
            val oldSig = signatures(old)
            require(oldSig.isNotEmpty() && newSig.containsAll(oldSig)) { "Signature doesn't match the installed version" }
        }
        // R28 item 44: the version being replaced is kept so the user can roll back to it.
        if (old != null && target.isFile) runCatching {
            dev.asfakul.yumeiro.addons.AddonBackups.save(context, BACKUP_CAT, info.packageName, old.versionName.orEmpty(), kind.name, target)
        }
        onInstallReady()
        val staged = File.createTempFile("private-", ".tmp", target.parentFile)
        try {
            apk.copyTo(staged, overwrite = true)
            check(staged.setReadOnly()) { "No se pudo proteger $staged" }
            check(staged.renameTo(target)) { "No se pudo sustituir $target" }
        } finally {
            staged.delete()
        }
        val sig = signatures(info).lastOrNull()
        if (sig != null && repoFingerprint != null && sig.equals(TachiyomiIndex.cleanFingerprint(repoFingerprint), true)) {
            saveTrusted(context, trustedSet(context) + "${info.packageName}:$sig")
        }
        iconUrl?.let { prefs(context).edit().putString("icon:" + info.packageName, it).apply() }
        repoUrl?.let { prefs(context).edit().putString("repo:" + info.packageName, it).apply() }
        SCOPE.claim(context, SCOPE.TACHI_EXTENSIONS, info.packageName)
        reloadLocked(context)
    }

    private suspend fun installAndroid(
        context: Context,
        apk: File,
        archive: PackageInfo,
        kind: Kind,
        iconUrl: String?,
        repoFingerprint: String?,
        repoUrl: String?,
        onInstallReady: () -> Unit,
    ) = systemInstaller.withLock {
        if (!dev.asfakul.yumeiro.update.ApkInstaller.canInstallPackages(context)) throw InstallPermissionRequiredException()
        val oldInstalled = runCatching { context.packageManager.getPackageInfo(archive.packageName, FLAGS) }.getOrNull()
        val oldPrivateFile = File(extDir(context, kind), archive.packageName + ".ext").takeIf { it.isFile }
        val oldPrivate = oldPrivateFile?.let { context.packageManager.getPackageArchiveInfo(it.absolutePath, FLAGS) }
        val old = oldInstalled ?: oldPrivate
        if (old != null) {
            val newSig = signatures(archive)
            val oldSig = signatures(old)
            require(oldSig.isNotEmpty() && newSig.containsAll(oldSig)) { "Signature doesn't match the installed version" }
            val oldApk = oldInstalled?.applicationInfo?.sourceDir?.let { File(it) }?.takeIf { it.isFile } ?: oldPrivateFile
            oldApk?.let {
                dev.asfakul.yumeiro.addons.AddonBackups.save(context, BACKUP_CAT, archive.packageName, old.versionName.orEmpty(), kind.name, it)
            }
        }
        installSystemPackage(context, apk, archive.packageName, dev.asfakul.yumeiro.OsCompat.versionCode(archive), onInstallReady)
        val sig = signatures(archive).lastOrNull()
        if (sig != null && repoFingerprint != null && sig.equals(TachiyomiIndex.cleanFingerprint(repoFingerprint), true)) {
            saveTrusted(context, trustedSet(context) + "${archive.packageName}:$sig")
        }
        iconUrl?.let { prefs(context).edit().putString("icon:" + archive.packageName, it).apply() }
        repoUrl?.let { prefs(context).edit().putString("repo:" + archive.packageName, it).apply() }
        mutex.withLock {
            SCOPE.claim(context, SCOPE.TACHI_EXTENSIONS, archive.packageName)
            reloadLocked(context)
        }
    }

    internal class PackageFailure(val status: Int, message: String) : IllegalStateException(message)

    private suspend fun waitForVersion(confirmed: () -> Boolean): Boolean {
        if (confirmed()) return true
        repeat(5) {
            delay(50)
            if (confirmed()) return true
        }
        return false
    }

    private suspend fun installClassic(
        app: Context, apk: File, id: Int, changed: Deferred<Unit>,
        alreadyInstalled: Boolean, confirmed: () -> Boolean,
    ) {
        val started = SystemClock.elapsedRealtime()
        val intent = dev.asfakul.yumeiro.update.ApkInstaller.legacyInstallIntent(app, apk)
            .putExtra(Intent.EXTRA_RETURN_RESULT, true)
        val opened = CompletableDeferred<Unit>()
        val returned = CompletableDeferred<Int>()
        var launcher: androidx.activity.result.ActivityResultLauncher<Intent>? = null
        try {
            withContext(Dispatchers.Main.immediate) {
                dev.asfakul.yumeiro.update.AppVisibility.whenResumed(id) { activity ->
                    runCatching {
                        val host = activity as androidx.activity.ComponentActivity
                        val contract = androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()
                        val registration = host.activityResultRegistry.register("extension-$id", contract) {
                            returned.complete(it.resultCode)
                        }
                        launcher = registration
                        registration.launch(intent)
                        opened.complete(Unit)
                    }.onFailure { opened.completeExceptionally(it) }
                }
            }
            check(withTimeoutOrNull(20_000) { opened.await() } != null) { "Timeout al abrir el instalador clásico" }
            val signalled = withTimeoutOrNull(90_000) {
                select<Int> {
                    returned.onAwait { it }
                    changed.onAwait { android.app.Activity.RESULT_OK }
                }
            }
            AppLog.extension(app, "resultado clásico", "request=$id code=$signalled ms=${SystemClock.elapsedRealtime() - started}")
            when (signalled) {
                android.app.Activity.RESULT_CANCELED -> {
                    if ((!alreadyInstalled && confirmed()) || (changed.isCompleted && waitForVersion(confirmed))) return
                    throw PackageFailure(PackageInstaller.STATUS_FAILURE_ABORTED, "Instalación cancelada")
                }
                null -> check(!alreadyInstalled && confirmed()) { "Timeout del instalador clásico" }
                else -> check(waitForVersion(confirmed)) { "Instalador clásico ($signalled): versión sin confirmar" }
            }
        } finally {
            withContext(NonCancellable + Dispatchers.Main.immediate) {
                launcher?.unregister()
                dev.asfakul.yumeiro.update.AppVisibility.removeResumeAction(id)
            }
        }
    }

    private suspend fun installSystemPackage(
        context: Context,
        apk: File,
        pkg: String,
        expectedVersion: Long,
        onCommitted: () -> Unit,
    ) = withContext(Dispatchers.IO) {
        val started = SystemClock.elapsedRealtime()
        val app = context.applicationContext
        val requestId = packageOperationIds.incrementAndGet()
        val result = CompletableDeferred<Result<Unit>>()
        val dialog = CompletableDeferred<Unit>()
        val changed = CompletableDeferred<Unit>()
        val receiver = TachiyomiPackageChangedReceiver()
        var registered = false
        var sessionId: Int? = null
        fun confirmed(): Boolean = installedVersion(app, pkg) == expectedVersion
        val alreadyInstalled = confirmed()
        packageOperations[requestId] = result
        packageDialogs[requestId] = dialog
        val change = PackageChange(expectedVersion, changed)
        packageChanges[pkg] = change
        try {
            // Android may restrict the manifest receiver for these implicit broadcasts.
            val filter = IntentFilter(Intent.ACTION_PACKAGE_ADDED).apply {
                addAction(Intent.ACTION_PACKAGE_REPLACED)
                addDataScheme("package")
                addDataSchemeSpecificPart(pkg, android.os.PatternMatcher.PATTERN_LITERAL)
            }
            androidx.core.content.ContextCompat.registerReceiver(app, receiver, filter,
                androidx.core.content.ContextCompat.RECEIVER_EXPORTED)
            registered = true

            val failure = try {
                val writing = SystemClock.elapsedRealtime()
                sessionId = dev.asfakul.yumeiro.update.ApkInstaller.commitPackage(app, apk, pkg) {
                    Intent(app, TachiyomiInstallResultReceiver::class.java)
                        .setAction(ACTION_PACKAGE_OPERATION)
                        .setPackage(app.packageName)
                        .putExtra(EXTRA_PACKAGE_OPERATION_ID, requestId)
                }
                AppLog.extension(app, "sesión enviada", "$pkg request=$requestId session=$sessionId ms=${SystemClock.elapsedRealtime() - writing}")
                onCommitted()

                check(withTimeoutOrNull(20_000) {
                    select<Unit> {
                        result.onAwait { }
                        changed.onAwait { }
                        dialog.onAwait { }
                    }
                } != null) { "Timeout de sesión $sessionId" }
                val response = withTimeoutOrNull(90_000) {
                    select<Result<Unit>> {
                        result.onAwait { it }
                        changed.onAwait { Result.success(Unit) }
                    }
                } ?: error("Timeout de confirmación $pkg")
                response.getOrThrow()
                check(waitForVersion(::confirmed)) { "Android no confirmó $pkg v$expectedVersion" }
                null
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                e
            }

            if (failure != null) {
                if (failure is PackageFailure && failure.status != PackageInstaller.STATUS_FAILURE &&
                    failure.status != PackageInstaller.STATUS_FAILURE_TIMEOUT) throw failure
                if (alreadyInstalled || !confirmed()) {
                    packageOperations.remove(requestId, result)
                    sessionId?.let { runCatching { app.packageManager.packageInstaller.abandonSession(it) } }
                    sessionId = null
                    AppLog.extension(app, "respaldo clásico", "$pkg request=$requestId motivo=$failure")
                    onCommitted()
                    installClassic(app, apk, requestId, changed, alreadyInstalled, ::confirmed)
                }
            }
            AppLog.extension(app, "Android confirmado", "$pkg versionCode=$expectedVersion ms=${SystemClock.elapsedRealtime() - started}")
        } catch (error: Exception) {
            sessionId?.let { runCatching { app.packageManager.packageInstaller.abandonSession(it) } }
            throw error
        } finally {
            packageOperations.remove(requestId, result)
            packageDialogs.remove(requestId, dialog)
            if (registered) app.unregisterReceiver(receiver)
            packageChanges.remove(pkg, change)
            withContext(NonCancellable + Dispatchers.Main.immediate) {
                dev.asfakul.yumeiro.update.AppVisibility.removeResumeAction(requestId)
            }
        }
    }

    private fun installedVersion(context: Context, pkg: String): Long? = try {
        OsCompat.versionCode(context.packageManager.getPackageInfo(pkg, 0))
    } catch (_: PackageManager.NameNotFoundException) {
        null
    }

    internal fun packageInstalled(context: Context, pkg: String): Boolean {
        val change = packageChanges[pkg] ?: return false
        if (!change.received.isCompleted) {
            val app = context.applicationContext
            scope.launch {
                if (waitForVersion { installedVersion(app, pkg) == change.version }) change.received.complete(Unit)
            }
        }
        return true
    }

    private suspend fun uninstallSystemPackage(context: Context, pkg: String) = withContext(Dispatchers.IO) {
        val requestId = packageOperationIds.incrementAndGet()
        val result = CompletableDeferred<Result<Unit>>()
        packageOperations[requestId] = result
        try {
            val status = Intent(context, TachiyomiInstallResultReceiver::class.java)
                .setAction(ACTION_PACKAGE_OPERATION)
                .setPackage(context.packageName)
                .putExtra(EXTRA_PACKAGE_OPERATION_ID, requestId)
            val callback = PendingIntent.getBroadcast(
                context,
                requestId,
                status,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
            )
            context.packageManager.packageInstaller.uninstall(pkg, callback.intentSender)
            (kotlinx.coroutines.withTimeoutOrNull(90_000) { result.await() }
                ?: error("Timeout al desinstalar $pkg")).getOrThrow()
        } finally {
            packageOperations.remove(requestId, result)
        }
    }

    internal fun hasPackageOperation(requestId: Int): Boolean = packageOperations.containsKey(requestId)

    internal fun packageDialogOpened(requestId: Int): Boolean = packageDialogs[requestId]?.complete(Unit) ?: true

    fun completePackageOperation(requestId: Int, result: Result<Unit>) {
        packageOperations.remove(requestId)?.complete(result)
    }

    const val ACTION_PACKAGE_OPERATION = "dev.asfakul.yumeiro.tachiyomi.PACKAGE_OPERATION"
    const val EXTRA_PACKAGE_OPERATION_ID = "package_operation_id"

    suspend fun uninstall(context: Context, pkg: String) = mutex.withLock {
        val external = _state.value.installed.firstOrNull { it.pkg == pkg }?.installedInAndroid == true
        val shared = SCOPE.release(context, SCOPE.TACHI_EXTENSIONS, pkg)
        if (!shared) {
            try {
                if (external) uninstallSystemPackage(context, pkg)
            } catch (e: Exception) {
                SCOPE.claim(context, SCOPE.TACHI_EXTENSIONS, pkg)
                throw e
            }
            Kind.entries.forEach { k -> File(extDir(context, k), "$pkg.ext").let { it.setWritable(true); it.delete() } }
        }
        reloadLocked(context)
    }

    /** R28 item 44: installed extensions with a newer version in their repositories (both kinds). */
    suspend fun updates(context: Context, force: Boolean = false): List<Pair<Installed, Available>> = withContext(Dispatchers.IO) {
        refresh(context, Kind.entries.toSet(), force)
        val current = state.value
        updatesFrom(current.installed, current.pending)
    }

    /** Pure: which installed extensions have a newer version code on offer. Unit-tested. */
    fun updatesFrom(installed: List<Installed>, offered: Map<String, Available>): List<Pair<Installed, Available>> =
        installed.mapNotNull { current ->
            offered[current.pkg]?.takeIf { isUpdate(current, it) }?.let { current to it }
        }

    fun isUpdate(installed: Installed, offer: Available): Boolean =
        installed.pkg == offer.entry.pkg && installed.kind == offer.repo.kind &&
            (installed.repoUrl == null || installed.repoUrl == offer.repo.url) &&
            installed.versionCode > 0 && offer.entry.code > installed.versionCode && sameSigner(installed, offer)

    private fun sameSigner(installed: Installed, offer: Available): Boolean {
        val signer = installed.signature?.let(TachiyomiIndex::cleanFingerprint) ?: return false
        val fingerprint = offer.repo.fingerprint?.let(TachiyomiIndex::cleanFingerprint) ?: return false
        return signer.isNotEmpty() && signer == fingerprint
    }

    /** R28 item 44: the version kept from before the last update, if any. */
    fun previous(context: Context, pkg: String): dev.asfakul.yumeiro.addons.AddonBackups.Saved? =
        dev.asfakul.yumeiro.addons.AddonBackups.read(context, BACKUP_CAT, pkg)

    /** R28 item 44: puts the previous version back (the current one becomes the kept copy, so it can be undone). */
    suspend fun rollback(context: Context, pkg: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val saved = previous(context, pkg) ?: error("No earlier version is kept for this extension")
            val kind = Kind.entries.firstOrNull { it.name == saved.meta } ?: error("The kept copy is damaged")
            val tmp = File(context.cacheDir, "tachiyomi-rollback-$pkg.apk")
            try {
                dev.asfakul.yumeiro.addons.AddonBackups.payload(context, BACKUP_CAT, pkg).copyTo(tmp, overwrite = true)
                val mode = if (_state.value.installed.firstOrNull { it.pkg == pkg }?.installedInAndroid == true) {
                    InstallMode.ANDROID
                } else InstallMode.PRIVATE
                installArchive(context, tmp, kind, mode = mode, rollbackPackage = pkg)
            } finally { tmp.delete() }
        }
    }

    /** R28 item 44: forgets the extension's own settings and saved pages (its source preferences and memo files). */
    fun clearData(context: Context, pkg: String): Int {
        val ext = _state.value.installed.firstOrNull { it.pkg == pkg } ?: return 0
        var n = 0
        for (id in ext.sourceIds) {
            val name = "source_$id"
            context.getSharedPreferences(name, Context.MODE_PRIVATE).edit().clear().commit()
            runCatching { context.deleteSharedPreferences(name) }
            if (File(context.filesDir, "tachiyomi/memo/$id.json").delete()) n++
            n++
        }
        return n
    }

    /** R28 item 44: bytes on disk for the extension file. */
    fun sizeOf(context: Context, pkg: String): Long = Kind.entries.sumOf { k -> File(extDir(context, k), "$pkg.ext").takeIf { it.isFile }?.length() ?: 0L }

    const val BACKUP_CAT = "tachiyomi"

    /** A confirmation covers only the installed packages and signers that were shown. */
    internal fun pendingTrust(installed: List<Installed>, kind: Kind, adult: Boolean): List<Installed> =
        installed.filter { it.kind == kind && !it.trusted && !it.signature.isNullOrBlank() &&
            it.error == null && (adult || !it.nsfw) }

    suspend fun trustBatch(context: Context, reviewed: List<Installed>): Int = withContext(Dispatchers.IO) {
        var loaded = 0
        for (item in reviewed) {
            val signature = item.signature ?: continue
            try {
                mutex.withLock {
                    val current = _state.value.installed.firstOrNull { it.pkg == item.pkg }
                    if (current != item || item.trusted || item.error != null ||
                        (item.nsfw && !OnlineSettings.adult.value)) return@withLock
                    trustLocked(context, item.pkg, signature)
                    if (_state.value.installed.any { it.pkg == item.pkg && it.trusted && it.error == null }) loaded++
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.w("TachiyomiExtensions", "Could not load ${item.pkg}", e)
            }
        }
        loaded
    }

    suspend fun trust(context: Context, pkg: String, signature: String) = withContext(Dispatchers.IO) {
        mutex.withLock { trustLocked(context, pkg, signature) }
    }

    private suspend fun trustLocked(context: Context, pkg: String, signature: String) {
        if (!_state.value.ready) reloadLocked(context.applicationContext)
        val existing = _state.value.installed.firstOrNull { it.pkg == pkg } ?: error("Extension is no longer installed")
        require(signature.isNotBlank() && signature == existing.signature) { "Extension signer changed" }
        if (existing.trusted) return
        val file = if (existing.installedInAndroid) {
            val info = context.packageManager.getPackageInfo(pkg, FLAGS)
            File(info.applicationInfo?.sourceDir ?: error("Android didn't provide the extension APK path"))
        } else File(extDir(context, existing.kind), "$pkg.ext")
        require(file.isFile) { "Extension APK is missing" }
        val archive = context.packageManager.getPackageArchiveInfo(file.absolutePath, FLAGS)
        require(archive != null && archive.packageName == pkg && signatures(archive).lastOrNull() == signature &&
            dev.asfakul.yumeiro.OsCompat.versionCode(archive) == existing.versionCode) { "Extension changed since review" }
        check(saveTrusted(context, trustedSet(context) + "$pkg:$signature")) {
            "Couldn't securely save the trusted extension signature"
        }

        val result = try {
            withContext(Dispatchers.IO) { load(context, file, existing.kind, existing.installedInAndroid) }
        } catch (e: Throwable) {
            if (e is CancellationException || e is OutOfMemoryError) throw e
            _state.update { state ->
                state.copy(installed = state.installed.map { item ->
                    if (item.pkg == pkg) item.copy(trusted = true, error = dev.asfakul.yumeiro.online.OnlineErrors.friendly(e, "No se pudo cargar la extensión")) else item
                })
            }
            throw e
        }
        val anime = result.anime.filterIsInstance<AnimeCatalogueSource>()
        val video = SourceHub.state.value.video["aniyomi"].orEmpty()
        val takenVideo = video.mapTo(HashSet()) { it.name }
        SourceHub.publishVideo(
            "aniyomi", SourceHub.Ecosystem.ANIYOMI,
            video + anime.map { source -> AniyomiProvider(source, SourceHub.uniqueName(source.name, source.lang, takenVideo).also(takenVideo::add)) },
        )
        val manga = result.manga.filterIsInstance<CatalogueSource>()
        val mangaProviders = SourceHub.state.value.manga["mihon"].orEmpty()
        val takenManga = mangaProviders.mapTo(HashSet()) { it.name }
        SourceHub.publishManga(
            "mihon",
            mangaProviders + manga.map { source ->
                val name = SourceHub.uniqueName(source.name, source.lang, takenManga).also(takenManga::add)
                MihonMangaProvider(source, MemoStore(File(context.filesDir, "tachiyomi/memo/${source.id}.json")), name)
            },
        )
        val languages = (result.anime.map { it.lang } + result.manga.map { it.lang })
            .filter { it.isNotBlank() }.distinct()
        val loaded = result.info.copy(
            iconUrl = prefs(context).getString("icon:$pkg", null),
            repoUrl = prefs(context).getString("repo:$pkg", null),
            languages = languages,
        )
        _state.update { state -> state.copy(installed = state.installed.map { if (it.pkg == pkg) loaded else it }) }
    }

    // endregion

    // region load

    suspend fun reload(context: Context) = mutex.withLock { reloadLocked(context) }

    suspend fun ensureLoaded(context: Context) = mutex.withLock {
        if (!_state.value.ready) reloadLocked(context.applicationContext)
    }

    private suspend fun reloadLocked(context: Context) = withContext(Dispatchers.IO) {
        TachiyomiRuntime.init(context)
        val started = SystemClock.elapsedRealtime()
        val repos = myRepos(context, readRepos(context))
        val cachedIndexes = repos.map { repo ->
            async { indexReads.withPermit { ExtensionIndexCache.local(context, repo) } }
        }
        val anime = mutableListOf<AnimeCatalogueSource>()
        val manga = mutableListOf<CatalogueSource>()
        val novels = mutableListOf<Pair<Installed, List<CatalogueSource>>>()
        val installed = mutableListOf<Installed>()
        // F-19-EXT-2: only this profile's extensions load (both kinds split at once, so the first-use
        // seed sees all of them); a removed profile's files are deleted.
        val systemApks = try {
            context.packageManager.getInstalledPackages(FLAGS).mapNotNull { info ->
                val kind = kindOf(info) ?: return@mapNotNull null
                val path = info.applicationInfo?.sourceDir ?: return@mapNotNull null
                ApkFile(info.packageName, kind, File(path), installedInAndroid = true)
            }
        } catch (e: Exception) {
            AppLog.extension(context, "error al leer paquetes instalados", e.toString())
            if (state.value.ready) throw e
            emptyList()
        }
        val systemByPkg = systemApks.associateBy { it.pkg }
        val privateApks = Kind.entries.flatMap { kind ->
            extDir(context, kind).listFiles { f -> f.name.endsWith(".ext") }.orEmpty().mapNotNull { file ->
                val pkg = file.nameWithoutExtension
                if (pkg in systemByPkg) null else ApkFile(pkg, kind, file, installedInAndroid = false)
            }
        }
        val all = privateApks + systemApks
        val (mineFiles, _, goneFiles) = SCOPE.splitAll(context, SCOPE.TACHI_EXTENSIONS, all) { it.pkg }
        goneFiles.filterNot { it.installedInAndroid }.forEach { it.file.setWritable(true); it.file.delete() }
        for (kind in Kind.entries) {
            for (apk in mineFiles.filter { it.kind == kind }) {
                val result = runCatching { load(context, apk.file, kind, apk.installedInAndroid) }.getOrElse { e ->
                    AppLog.extension(context, "error de carga", "${apk.pkg} $e")
                    val info = runCatching {
                        if (apk.installedInAndroid) context.packageManager.getPackageInfo(apk.pkg, FLAGS)
                        else context.packageManager.getPackageArchiveInfo(apk.file.path, FLAGS)
                    }.getOrNull()
                    LoadResult(Installed(apk.pkg, apk.pkg, kind, info?.versionName ?: "?",
                        info?.let { OsCompat.versionCode(it) } ?: 0L, null, false, info?.let { signatures(it).lastOrNull() },
                        false, 0, dev.asfakul.yumeiro.online.OnlineErrors.friendly(e, "No se pudo cargar la extensión"), installedInAndroid = apk.installedInAndroid))
                }
                val languages = (result.anime.map { it.lang } + result.manga.map { it.lang })
                    .filter { it.isNotBlank() }.distinct()
                val info = result.info.copy(
                    iconUrl = prefs(context).getString("icon:" + result.info.pkg, null),
                    repoUrl = prefs(context).getString("repo:" + result.info.pkg, null),
                    languages = languages,
                )
                installed += info
                if (kind == Kind.NOVEL) { novels += info to result.manga.filterIsInstance<CatalogueSource>(); continue }
                result.anime.filterIsInstance<AnimeCatalogueSource>().let(anime::addAll)
                result.manga.filterIsInstance<CatalogueSource>().let(manga::addAll)
            }
        }
        val taken = HashSet<String>()
        val animeApis = anime.map { src ->
            AniyomiProvider(src, SourceHub.uniqueName(src.name, src.lang, taken).also(taken::add))
        }
        SourceHub.publishVideo("aniyomi", SourceHub.Ecosystem.ANIYOMI, animeApis)
        val takenMangaNames = HashSet<String>()
        SourceHub.publishManga("mihon", manga.map { source ->
            val name = SourceHub.uniqueName(source.name, source.lang, takenMangaNames).also(takenMangaNames::add)
            MihonMangaProvider(source, MemoStore(File(context.filesDir, "tachiyomi/memo/${source.id}.json")), name)
        })
        runCatching { TsundokuNovels.publish(context, novels) }.onFailure { Log.w(TAG, "novels", it) }
        cachedIndexes.awaitAll()
        publish(context, State(repos, installed.sortedBy { it.name.lowercase() }, ready = true))
        AppLog.extension(context, "recarga APK", "instaladas=${installed.size} ms=${SystemClock.elapsedRealtime() - started}")
    }

    private data class ApkFile(val pkg: String, val kind: Kind, val file: File, val installedInAndroid: Boolean)

    private class LoadResult(val info: Installed, val anime: List<AnimeSource> = emptyList(), val manga: List<MangaSource> = emptyList())

    @SuppressLint("PackageManagerGetSignatures")
    private fun load(context: Context, file: File, kind: Kind, installedInAndroid: Boolean = false): LoadResult {
        val pm = context.packageManager
        val pkg = pm.getPackageArchiveInfo(file.absolutePath, FLAGS) ?: error("Unreadable APK")
        val app = pkg.applicationInfo ?: error("Unreadable APK")
        app.sourceDir = file.absolutePath
        app.publicSourceDir = file.absolutePath
        val meta = app.metaData ?: error("Missing extension metadata")
        val versionName = pkg.versionName.orEmpty()
        val prefix = when (kind) { Kind.ANIME -> "tachiyomi.animeextension"; Kind.MANGA -> "tachiyomi.extension"; Kind.NOVEL -> "tachiyomi.novelextension" }
        val x = if (kind == Kind.ANIME) "aniyomix" else "tachiyomix"
        val name = (meta.getString("$x.name") ?: meta.getString("aniyomix.name"))
            ?: pm.getApplicationLabel(app).toString().substringAfter("Aniyomi: ").substringAfter("Tachiyomi: ")
        // tachiyomix 1.6 writes "1.6" (aapt stores it as a float); aniyomix writes an int like 16.
        val lib = libVersion(meta.get("$x.extensionLib")) ?: versionName.substringBeforeLast('.').toDoubleOrNull()
        // tachiyomix.contentWarning: 0 safe, 1 mixed, 2 NSFW. Only NSFW waits for the adult switch, like
        // the store listing; without it, fall back to the old nsfw flag.
        val warning = (meta.get("$x.contentWarning") as? Number)?.toInt()
        val nsfw = if (warning != null && kind != Kind.ANIME) warning >= 2
        else meta.getInt("$prefix.nsfw") == 1 || (warning ?: 0) > 0
        val sig = signatures(pkg).lastOrNull()
        val trusted = sig != null && "${pkg.packageName}:$sig" in trustedSet(context)
        val base = Installed(
            pkg.packageName, name, kind, versionName, dev.asfakul.yumeiro.OsCompat.versionCode(pkg),
            lib, nsfw, sig, trusted, 0, installedInAndroid = installedInAndroid,
        )

        if (lib == null || !supportsLibrary(kind, lib)) return LoadResult(base.copy(error = tr(R.string.extension_library_isnt_supported_yet, "Extension library %1\$s isn't supported yet", lib)))
        if (sig == null) return LoadResult(base.copy(error = tr(R.string.this_extension_isnt_signed, "This extension isn't signed")))
        if (!trusted) return LoadResult(base) // Shown as "Trust this extension?" in the UI.
        if (nsfw && !OnlineSettings.adult.value) return LoadResult(base.copy(error = "18+ — turn on adult content to load it"))

        val classes = meta.getString("$prefix.class").orEmpty().split(";").map { it.trim() }.filter { it.isNotEmpty() }
            .map { if (it.startsWith(".")) pkg.packageName + it else it }
        require(classes.isNotEmpty()) { "Extension declares no source classes" }

        fun instantiate(loader: ClassLoader): List<Any> = classes.flatMap { cls ->
            when (val obj = Class.forName(cls, false, loader).getDeclaredConstructor().newInstance()) {
                is AnimeSourceFactory -> obj.createSources()
                is SourceFactory -> obj.createSources()
                is AnimeSource, is MangaSource -> listOf(obj)
                else -> error("Unknown source class ${obj.javaClass.name}")
            }
        }
        val objs = try {
            instantiate(ChildFirstPathClassLoader(file.absolutePath, null, context.classLoader))
        } catch (e: LinkageError) {
            instantiate(PathClassLoader(file.absolutePath, null, context.classLoader))
        }
        val anime = objs.filterIsInstance<AnimeSource>()
        val manga = objs.filterIsInstance<MangaSource>()
        anime.forEach { dev.asfakul.yumeiro.backup.PendingRestore.applySource(context, it.id) }
        manga.forEach { dev.asfakul.yumeiro.backup.PendingRestore.applySource(context, it.id) }
        val sites = (anime.map { a -> runCatching { (a as? eu.kanade.tachiyomi.animesource.online.AnimeHttpSource)?.baseUrl }.getOrNull() } +
            manga.map { m -> runCatching { (m as? eu.kanade.tachiyomi.source.online.HttpSource)?.baseUrl }.getOrNull() })
            .mapNotNull { dev.asfakul.yumeiro.online.web.OpenSite.urlOf(it) }.distinct()
        return LoadResult(base.copy(sources = anime.size + manga.size, sourceIds = anime.map { it.id } + manga.map { it.id }, sites = sites), anime, manga)
    }

    /** Reads an extension-lib meta-data value: int 16 (aniyomix), float/string 1.6 (tachiyomix). */
    internal fun libVersion(value: Any?): Double? = when (value) {
        null -> null
        is Int -> value.takeIf { it != 0 }?.toDouble()
        is Float -> value.toString().toDoubleOrNull()
        is Number -> value.toDouble().takeIf { it != 0.0 }
        else -> value.toString().trim().toDoubleOrNull()
    }

    /** Aniyomi or Mihon, read from the APK's manifest (features and meta-data), or null for any other APK. */
    fun apkKind(context: Context, apk: File): Kind? =
        context.packageManager.getPackageArchiveInfo(apk.absolutePath, FLAGS)?.let(::kindOf)

    fun isExtensionPackage(context: Context, pkg: String): Boolean =
        runCatching { context.packageManager.getPackageInfo(pkg, FLAGS) }.getOrNull()?.let { kindOf(it) != null } == true

    private fun supportsLibrary(kind: Kind, lib: Double): Boolean = when (kind) {
        Kind.ANIME -> lib in SUPPORTED_ANIME_LIB
        Kind.MANGA, Kind.NOVEL -> lib in MIN_MANGA_LIB..MAX_MANGA_LIB
    }

    private fun kindOf(info: PackageInfo): Kind? {
        val features = info.reqFeatures.orEmpty().mapNotNull { it.name }
        return when {
            "tachiyomi.animeextension" in features -> Kind.ANIME
            // r73 item 48: Tsundoku / NovelSourcery novel extensions (before the manga checks: both are tachiyomix).
            "tachiyomi.novelextension" in features -> Kind.NOVEL
            "tachiyomi.extension" in features -> Kind.MANGA
            info.applicationInfo?.metaData?.containsKey("tachiyomi.animeextension.class") == true -> Kind.ANIME
            info.applicationInfo?.metaData?.containsKey("tachiyomi.novelextension.class") == true -> Kind.NOVEL
            info.applicationInfo?.metaData?.containsKey("tachiyomi.extension.class") == true -> Kind.MANGA
            else -> null
        }
    }

    /** SHA-256 fingerprints of the APK's signing certificates. */
    private fun signatures(info: PackageInfo): List<String> = dev.asfakul.yumeiro.OsCompat.signerDigests(info)

    /**
     * r73: why the system could not read [apk]. Android refuses an APK whose minSdk is above the device's (Android TV 7,
     * run 51608593636: NovelSourcery extensions need Android 8), and the person saw only "Not a valid APK".
     */
    private fun notReadable(apk: File): String = unsupportedMessage(apkMinSdk(apk), android.os.Build.VERSION.SDK_INT) ?: "Not a valid APK"

    /** Pure: the message when an APK needs a newer Android than [device]; null when that is not the reason. */
    internal fun unsupportedMessage(minSdk: Int?, device: Int): String? =
        if (minSdk == null || minSdk <= device) null
        else "This extension needs Android ${androidName(minSdk)} or newer; this device has Android ${androidName(device)}"

    /** Pure: the Android version people know for an API level. */
    internal fun androidName(api: Int): String = when (api) {
        21 -> "5.0"; 22 -> "5.1"; 23 -> "6"; 24 -> "7.0"; 25 -> "7.1"; 26 -> "8.0"; 27 -> "8.1"; 28 -> "9"; 29 -> "10"
        30 -> "11"; 31 -> "12"; 32 -> "12L"; 33 -> "13"; 34 -> "14"; 35 -> "15"; 36 -> "16"
        else -> "(API $api)"
    }

    /** The minSdkVersion in [apk]'s manifest, read without the package parser (which refuses it); null if unreadable. */
    @Suppress("DiscouragedPrivateApi")
    private fun apkMinSdk(apk: File): Int? = runCatching {
        val am = android.content.res.AssetManager::class.java.getDeclaredConstructor().newInstance()
        try {
            val cookie = android.content.res.AssetManager::class.java.getMethod("addAssetPath", String::class.java).invoke(am, apk.absolutePath) as Int
            if (cookie == 0) return@runCatching null
            am.openXmlResourceParser(cookie, "AndroidManifest.xml").use { p ->
                var found: Int? = null
                while (found == null && p.next() != org.xmlpull.v1.XmlPullParser.END_DOCUMENT) {
                    if (p.eventType == org.xmlpull.v1.XmlPullParser.START_TAG && p.name == "uses-sdk")
                        found = p.getAttributeIntValue("http://schemas.android.com/apk/res/android", "minSdkVersion", 1)
                }
                found
            }
        } finally { runCatching { am.close() } }
    }.getOrNull()

    @Suppress("DEPRECATION")
    private val FLAGS = PackageManager.GET_CONFIGURATIONS or PackageManager.GET_META_DATA or
        dev.asfakul.yumeiro.OsCompat.SIGNING_FLAGS

    // endregion
}

private fun TachiyomiExtensions.Repo.base() = url.removeSuffix("/")
