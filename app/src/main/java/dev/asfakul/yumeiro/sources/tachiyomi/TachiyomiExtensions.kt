/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.sources.tachiyomi

import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.R
import android.app.PendingIntent
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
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
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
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

    enum class Kind(val label: String) { ANIME("Aniyomi"), MANGA("Mihon") }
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
    )

    data class State(
        val repos: List<Repo> = emptyList(),
        val installed: List<Installed> = emptyList(),
        val ready: Boolean = false,
    )

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()
    private val packageOperations = ConcurrentHashMap<Int, CompletableDeferred<Result<Unit>>>()
    private val packageDialogs = ConcurrentHashMap<Int, CompletableDeferred<Unit>>()
    private val packageOperationIds = AtomicInteger(System.currentTimeMillis().toInt())
    @Volatile private var started = false

    internal val SUPPORTED_ANIME_LIB = listOf(12.0, 13.0, 14.0, 15.0, 16.0, 17.0)
    internal const val MIN_MANGA_LIB = 1.2
    internal const val MAX_MANGA_LIB = 1.6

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
            launch { announceAvailableUpdates(app) }
        }
    }

    private suspend fun announceAvailableUpdates(context: Context) {
        val installed = _state.value.installed
        if (installed.isEmpty()) return
        val offers = Kind.entries.filter { kind -> installed.any { it.kind == kind } }
            .flatMap { available(context, it) }.associateBy { it.entry.pkg }
        val updates = updatesFrom(_state.value.installed, offers).sortedBy { it.first.pkg }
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
            val index = fetchRepoIndex(context, Repo(base, kind, host))
            val count = index.entries.size
            require(count > 0) { "That link has no extensions" }
            val repo = Repo(base, kind, index.meta.name.ifBlank { host }, index.meta.fingerprint)
            mutex.withLock {
                // N5-1: build on the saved file, not on memory that start-up may not have filled yet.
                val repos = (readRepos(context).filterNot { it.url == base } + repo)
                saveRepos(context, repos)
                SCOPE.claim(context, SCOPE.TACHI_REPOS, base)
                _state.update { it.copy(repos = myRepos(context, repos)) }
            }
            count
        }
    }

    suspend fun removeRepo(context: Context, url: String) = mutex.withLock {
        // F-19-EXT-2: another profile still has it: keep it in the file for that profile.
        val kept = SCOPE.release(context, SCOPE.TACHI_REPOS, url)
        val repos = if (kept) readRepos(context) else readRepos(context).filterNot { it.url == url }
        if (!kept) saveRepos(context, repos)
        _state.update { it.copy(repos = myRepos(context, repos).filterNot { r -> r.url == url }) }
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
    suspend fun fetchRepoIndex(context: Context, repo: Repo): TachiyomiIndex.Parsed = withContext(Dispatchers.IO) {
        TachiyomiRuntime.init(context)
        val base = repo.base()
        val http = NetworkClient.get(context)
        fun bytes(url: String): ByteArray = http.newCall(Request.Builder().url(url).build()).execute().use { r ->
            if (!r.isSuccessful) error("Repo answered HTTP ${r.code}")
            r.body.bytes()
        }
        fun v2(url: String, meta: TachiyomiIndex.Meta): TachiyomiIndex.Parsed {
            val raw = bytes(url)
            val list = TachiyomiIndex.extensionListUrl(raw)
            val parsed = if (list != null) {
                TachiyomiIndex.parseV2(bytes(TachiyomiIndex.resolve(url, list)), TachiyomiIndex.resolve(url, list))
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

        val meta = runCatching { TachiyomiIndex.parseRepoJson(bytes("$base/repo.json").decodeToString()) }
            .getOrDefault(TachiyomiIndex.Meta())
        meta.indexV2?.let { url -> runCatching { v2(url, meta) }.getOrNull()?.takeIf { it.entries.isNotEmpty() }?.let { return@withContext it } }

        val v1 = runCatching { TachiyomiIndex.parseV1(bytes("$base/index.min.json").decodeToString()) }
        val v1List = v1.getOrNull()
        if (v1List != null && v1List.isNotEmpty() && !TachiyomiIndex.isPlaceholderOnly(v1List)) {
            return@withContext TachiyomiIndex.Parsed(v1List, meta)
        }
        for (file in listOf("index.pb", "index.json")) {
            runCatching { v2("$base/$file", meta) }.getOrNull()?.takeIf { it.entries.isNotEmpty() }?.let { return@withContext it }
        }
        if (v1List != null) {
            // Only update stubs and no readable v2 index next to them.
            error(if (v1List.isEmpty()) "That repo is empty" else "This repo moved to a newer index Yumeiro couldn't find")
        }
        throw v1.exceptionOrNull() ?: IllegalStateException("No extension index found at that link")
    }

    /** Every extension offered by the saved repos of [kind], newest version per package. */
    suspend fun available(context: Context, kind: Kind, perRepository: Boolean = false): List<Available> = withContext(Dispatchers.IO) {
        val state = _state.value
        val installed = state.installed.filter { it.kind == kind }.associateBy { it.pkg }
        val offers = state.repos.filter { it.kind == kind }.flatMap { repo ->
            val idx = runCatching { fetchRepoIndex(context, repo) }.getOrNull() ?: return@flatMap emptyList()
            val r = repo.copy(fingerprint = idx.meta.fingerprint ?: repo.fingerprint)
            idx.entries.map { Available(r, it) }
        }.filter { offer ->
            val lib = libVersion(offer.entry.lib ?: offer.entry.version.substringBeforeLast('.', ""))
            (lib == null || supportsLibrary(kind, lib)) && (OnlineSettings.adult.value || offer.entry.nsfw == 0)
        }
        if (perRepository) return@withContext offers.distinctBy { Triple(it.repo.url, it.entry.pkg, it.entry.code) }
            .sortedBy { it.displayName.lowercase() }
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
    private val apkCacheLock = Any()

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
        directory.listFiles { file -> file.isFile && file.extension == "apk" }.orEmpty()
            .sortedByDescending { it.lastModified() }.forEach { file ->
                val age = now - file.lastModified()
                val size = file.length()
                if (age !in 0 until APK_CACHE_MAX_AGE_MS || size > remaining) file.delete()
                else remaining -= size
            }
    }

    private fun matchesOffer(context: Context, file: File, item: Available): Boolean {
        val info = context.packageManager.getPackageArchiveInfo(file.absolutePath, FLAGS) ?: return false
        return info.packageName == item.entry.pkg && dev.asfakul.yumeiro.OsCompat.versionCode(info) == item.entry.code &&
            kindOf(info) == item.repo.kind
    }

    private fun restoreCachedApk(context: Context, cached: File, staged: File, item: Available): Boolean =
        synchronized(apkCacheLock) {
            pruneApkCache(checkNotNull(cached.parentFile))
            if (!cached.isFile) return@synchronized false
            val restored = runCatching {
                cached.copyTo(staged, overwrite = true)
                matchesOffer(context, staged, item)
            }.getOrDefault(false)
            if (!restored) cached.delete()
            restored
        }

    private fun cacheDownloadedApk(cached: File, staged: File) = synchronized(apkCacheLock) {
        if (staged.length() > APK_CACHE_MAX_BYTES) return@synchronized
        val directory = checkNotNull(cached.parentFile)
        runCatching {
            directory.mkdirs()
            val temporary = File.createTempFile("apk-", ".part", directory)
            try {
                staged.copyTo(temporary, overwrite = true)
                if (!cached.exists()) temporary.renameTo(cached)
            } finally {
                temporary.delete()
            }
            pruneApkCache(directory)
        }.onFailure { Log.w(TAG, "Could not cache extension APK", it) }
    }


    suspend fun install(
        context: Context,
        item: Available,
        modeOverride: InstallMode? = null,
        onDownloadProgress: (Int?) -> Unit = {},
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val installed = _state.value.installed.firstOrNull { it.pkg == item.entry.pkg }
            val mode = modeOverride
                ?: installed?.let { if (it.installedInAndroid) InstallMode.ANDROID else InstallMode.PRIVATE }
                ?: installMode(context)
            if (mode == InstallMode.ANDROID && !dev.asfakul.yumeiro.update.ApkInstaller.canInstallPackages(context)) {
                throw InstallPermissionRequiredException()
            }
            Log.d("YuExtensionInstall", "start package=${item.entry.pkg} version=${item.entry.code} mode=$mode")
            val cache = File(context.cacheDir, "extension-apks").apply { mkdirs() }
            val tmp = File.createTempFile("tachiyomi-", ".apk", cache)
            try {
                val cached = cachedApk(context, item)
                if (!restoreCachedApk(context, cached, tmp, item)) {
                    downloadApk(context, item, tmp, onDownloadProgress)
                    require(matchesOffer(context, tmp, item)) { "The downloaded APK does not match the repository entry" }
                    cacheDownloadedApk(cached, tmp)
                } else {
                    Log.d("YuExtensionInstall", "cache_hit package=${item.entry.pkg} bytes=${tmp.length()}")
                    onDownloadProgress(99)
                }
                installFile(context, tmp, item.repo.kind, item.iconUrl, item.repo.fingerprint, mode, item.repo.url) {
                    onDownloadProgress(100)
                }
            } finally {
                tmp.delete()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("YuExtensionInstall", "install_failed package=${item.entry.pkg}", e)
            Result.failure(e)
        }
    }

    private suspend fun downloadApk(context: Context, item: Available, tmp: File, onDownloadProgress: (Int?) -> Unit) {
        val call = NetworkClient.get(context).newCall(Request.Builder().url(item.apkUrl).build())
        call.timeout().timeout(90, java.util.concurrent.TimeUnit.SECONDS)
        onDownloadProgress(null)
        Log.d("YuExtensionInstall", "download_started package=${item.entry.pkg}")
        call.execute().use { response ->
            Log.d("YuExtensionInstall", "download_response package=${item.entry.pkg} http=${response.code}")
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
            Log.d("YuExtensionInstall", "download_finished package=${item.entry.pkg} bytes=$written")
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
    ) {
        val info = context.packageManager.getPackageArchiveInfo(apk.absolutePath, FLAGS) ?: error("Not a valid APK")
        val detected = kindOf(info) ?: error("This APK isn't an Aniyomi or Mihon extension")
        require(detected == kind) { "This is a ${detected.label} extension, not ${kind.label}" }
        // forkbycarl INSTALL-LOCK: the Android installer window can stay open for minutes. It used to run while the
        // list's lock was held, so every other call (reload, uninstall, another install) waited behind it and the
        // screen stayed on "Instalando…" forever. Now only the quick file work is locked.
        if (mode == InstallMode.ANDROID) installAndroid(context, apk, info, kind, iconUrl, repoFingerprint, repoUrl, onInstallReady)
        else installPrivate(context, apk, info, kind, iconUrl, repoFingerprint, repoUrl, onInstallReady)
    }

    @SuppressLint("PackageManagerGetSignatures")
    private suspend fun installPrivate(
        context: Context, apk: File, info: PackageInfo, kind: Kind, iconUrl: String?, repoFingerprint: String?,
        repoUrl: String?, onInstallReady: () -> Unit,
    ) = mutex.withLock {
        val pm = context.packageManager
        val target = File(extDir(context, kind), info.packageName + ".ext")
        val old = if (target.isFile) pm.getPackageArchiveInfo(target.absolutePath, FLAGS) else null
        if (old != null) {
            val newSig = signatures(info)
            val oldSig = signatures(old)
            require(newSig.isNotEmpty() && newSig.containsAll(oldSig)) { "Signature doesn't match the installed version" }
        }
        // R28 item 44: the version being replaced is kept so the user can roll back to it.
        if (old != null && target.isFile) runCatching {
            dev.asfakul.yumeiro.addons.AddonBackups.save(context, BACKUP_CAT, info.packageName, old.versionName.orEmpty(), kind.name, target)
        }
        onInstallReady()
        target.setWritable(true)
        target.delete()
        apk.copyTo(target, overwrite = true)
        target.setReadOnly() // Android 14+ refuses to load writable dex files.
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
    ) {
        if (!dev.asfakul.yumeiro.update.ApkInstaller.canInstallPackages(context)) throw InstallPermissionRequiredException()
        val oldInstalled = runCatching { context.packageManager.getPackageInfo(archive.packageName, FLAGS) }.getOrNull()
        val oldPrivateFile = File(extDir(context, kind), archive.packageName + ".ext").takeIf { it.isFile }
        val oldPrivate = oldPrivateFile?.let { context.packageManager.getPackageArchiveInfo(it.absolutePath, FLAGS) }
        val old = oldInstalled ?: oldPrivate
        if (old != null) {
            val newSig = signatures(archive)
            val oldSig = signatures(old)
            require(newSig.isNotEmpty() && newSig.containsAll(oldSig)) { "Signature doesn't match the installed version" }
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

    private suspend fun installSystemPackage(
        context: Context,
        apk: File,
        pkg: String,
        expectedVersion: Long,
        onCommitted: () -> Unit,
    ) = withContext(Dispatchers.IO) {
        val app = context.applicationContext
        val requestId = packageOperationIds.incrementAndGet()
        val result = CompletableDeferred<Result<Unit>>()
        packageOperations[requestId] = result
        val dialog = CompletableDeferred<Unit>()
        packageDialogs[requestId] = dialog
        var sessionId: Int? = null
        try {
            sessionId = dev.asfakul.yumeiro.update.ApkInstaller.commitPackage(app, apk, pkg) {
                Intent(app, TachiyomiInstallResultReceiver::class.java)
                    .setAction(ACTION_PACKAGE_OPERATION)
                    .setPackage(app.packageName)
                    .putExtra(EXTRA_PACKAGE_OPERATION_ID, requestId)
            }
            onCommitted()
            // forkbycarl INSTALL-FIX: never hang. First answer (dialog or result) within 30 s, the result within 90 s
            // more; otherwise the session is dropped and Chimahon's classic installer (ACTION_INSTALL_PACKAGE on a
            // content:// copy) is opened instead, and the installed version is watched for.
            val answered = kotlinx.coroutines.withTimeoutOrNull(30_000) {
                kotlinx.coroutines.selects.select<Unit> {
                    result.onAwait { }
                    dialog.onAwait { }
                }
                true
            } == true
            val outcome = if (answered) kotlinx.coroutines.withTimeoutOrNull(90_000) { result.await() } else null
            if (outcome != null) {
                outcome.getOrThrow()
            } else {
                Log.w("YuExtensionInstall", "session $sessionId gave no result (answered=$answered); classic installer for $pkg")
                sessionId?.let { runCatching { app.packageManager.packageInstaller.abandonSession(it) } }
                sessionId = null
                val legacy = dev.asfakul.yumeiro.update.ApkInstaller.legacyInstallIntent(app, apk)
                val opened = CompletableDeferred<Throwable?>()
                withContext(Dispatchers.Main.immediate) {
                    dev.asfakul.yumeiro.update.AppVisibility.whenResumed(requestId) { activity ->
                        opened.complete(runCatching { activity.startActivity(legacy) }.exceptionOrNull())
                    }
                }
                kotlinx.coroutines.withTimeoutOrNull(30_000) { opened.await() }?.let {
                    error("Android no pudo abrir el instalador: ${it.message ?: it.javaClass.simpleName}")
                }
                val done = kotlinx.coroutines.withTimeoutOrNull(150_000) {
                    while (runCatching { dev.asfakul.yumeiro.OsCompat.versionCode(app.packageManager.getPackageInfo(pkg, 0)) }.getOrNull() != expectedVersion) {
                        kotlinx.coroutines.delay(500)
                    }
                    true
                } == true
                check(done) { "El instalador de Android no terminó (ni con la sesión ni con el instalador clásico). Si lo cancelaste, vuelve a intentarlo; si no, prueba el modo de instalación privado." }
            }
            check(kotlinx.coroutines.withTimeoutOrNull(5_000) {
                var version: Long?
                do {
                    val installed = runCatching { app.packageManager.getPackageInfo(pkg, 0) }.getOrNull()
                    version = installed?.let { dev.asfakul.yumeiro.OsCompat.versionCode(it) }
                    if (version != expectedVersion) kotlinx.coroutines.delay(200)
                } while (version != expectedVersion)
                true
            } == true) { "La versión esperada de $pkg no aparece después de instalar." }
        } catch (error: Exception) {
            sessionId?.let { runCatching { app.packageManager.packageInstaller.abandonSession(it) } }
            throw error
        } finally {
            packageOperations.remove(requestId, result)
            packageDialogs.remove(requestId, dialog)
            withContext(kotlinx.coroutines.NonCancellable + Dispatchers.Main.immediate) {
                dev.asfakul.yumeiro.update.AppVisibility.removeResumeAction(requestId)
            }
        }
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
            result.await().getOrThrow()
        } finally {
            packageOperations.remove(requestId, result)
        }
    }

    internal fun hasPackageOperation(requestId: Int): Boolean = packageOperations.containsKey(requestId)

    internal fun packageDialogOpened(requestId: Int) { packageDialogs[requestId]?.complete(Unit) }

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
    suspend fun updates(context: Context): List<Pair<Installed, Available>> = withContext(Dispatchers.IO) {
        if (!_state.value.ready) runCatching { reload(context) }
        val offered = Kind.entries.flatMap { k -> runCatching { available(context, k) }.getOrDefault(emptyList()) }.associateBy { it.entry.pkg }
        updatesFrom(_state.value.installed, offered)
    }

    /** Pure: which installed extensions have a newer version code on offer. Unit-tested. */
    fun updatesFrom(installed: List<Installed>, offered: Map<String, Available>): List<Pair<Installed, Available>> =
        installed.mapNotNull { current ->
            offered[current.pkg]?.takeIf { isUpdate(current, it) }?.let { current to it }
        }

    fun isUpdate(installed: Installed, offer: Available): Boolean =
        installed.pkg == offer.entry.pkg && installed.kind == offer.repo.kind &&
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
                installFile(context, tmp, kind, mode = mode)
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

    /** Trusts the signing certificate the user reviewed, then loads only that APK instead of rescanning every extension. */
    suspend fun trust(context: Context, pkg: String, signature: String) = mutex.withLock {
        check(saveTrusted(context, trustedSet(context) + "$pkg:$signature")) {
            "Couldn't securely save the trusted extension signature"
        }
        if (!_state.value.ready) reloadLocked(context.applicationContext)
        val existing = _state.value.installed.firstOrNull { it.pkg == pkg } ?: error("Extension is no longer installed")
        if (existing.trusted) return@withLock
        val file = if (existing.installedInAndroid) {
            val info = context.packageManager.getPackageInfo(pkg, FLAGS)
            File(info.applicationInfo?.sourceDir ?: error("Android didn't provide the extension APK path"))
        } else File(extDir(context, existing.kind), "$pkg.ext")
        require(file.isFile) { "Extension APK is missing" }

        val result = try {
            withContext(Dispatchers.IO) { load(context, file, existing.kind, existing.installedInAndroid) }
        } catch (e: Throwable) {
            if (e is CancellationException || e is OutOfMemoryError) throw e
            _state.update { state ->
                state.copy(installed = state.installed.map { item ->
                    if (item.pkg == pkg) item.copy(trusted = true, error = e.message ?: e.javaClass.simpleName) else item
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
        val repos = myRepos(context, readRepos(context))
        val anime = mutableListOf<AnimeCatalogueSource>()
        val manga = mutableListOf<CatalogueSource>()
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
            Log.e(TAG, "scan installed extension packages", e)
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
                    Log.w(TAG, "load ${apk.pkg}", e)
                    LoadResult(Installed(apk.pkg, apk.pkg, kind, "?", 0, null, false, null, false, 0, e.message ?: e.javaClass.simpleName, installedInAndroid = apk.installedInAndroid))
                }
                val languages = (result.anime.map { it.lang } + result.manga.map { it.lang })
                    .filter { it.isNotBlank() }.distinct()
                installed += result.info.copy(
                    iconUrl = prefs(context).getString("icon:" + result.info.pkg, null),
                    repoUrl = prefs(context).getString("repo:" + result.info.pkg, null),
                    languages = languages,
                )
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
        _state.update { State(repos, installed.sortedBy { it.name.lowercase() }, ready = true) }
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
        val prefix = if (kind == Kind.ANIME) "tachiyomi.animeextension" else "tachiyomi.extension"
        val x = if (kind == Kind.ANIME) "aniyomix" else "tachiyomix"
        val name = (meta.getString("$x.name") ?: meta.getString("aniyomix.name"))
            ?: pm.getApplicationLabel(app).toString().substringAfter("Aniyomi: ").substringAfter("Tachiyomi: ")
        // tachiyomix 1.6 writes "1.6" (aapt stores it as a float); aniyomix writes an int like 16.
        val lib = libVersion(meta.get("$x.extensionLib")) ?: versionName.substringBeforeLast('.').toDoubleOrNull()
        // tachiyomix.contentWarning: 0 safe, 1 mixed, 2 NSFW. Only NSFW waits for the adult switch, like
        // the store listing; without it, fall back to the old nsfw flag.
        val warning = (meta.get("$x.contentWarning") as? Number)?.toInt()
        val nsfw = if (warning != null && kind == Kind.MANGA) warning >= 2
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
        return LoadResult(base.copy(sources = anime.size + manga.size, sourceIds = anime.map { it.id } + manga.map { it.id }), anime, manga)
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
        Kind.MANGA -> lib in MIN_MANGA_LIB..MAX_MANGA_LIB
    }

    private fun kindOf(info: PackageInfo): Kind? {
        val features = info.reqFeatures.orEmpty().mapNotNull { it.name }
        return when {
            "tachiyomi.animeextension" in features -> Kind.ANIME
            "tachiyomi.extension" in features -> Kind.MANGA
            info.applicationInfo?.metaData?.containsKey("tachiyomi.animeextension.class") == true -> Kind.ANIME
            info.applicationInfo?.metaData?.containsKey("tachiyomi.extension.class") == true -> Kind.MANGA
            else -> null
        }
    }

    /** SHA-256 fingerprints of the APK's signing certificates. */
    private fun signatures(info: PackageInfo): List<String> = dev.asfakul.yumeiro.OsCompat.signerDigests(info)

    @Suppress("DEPRECATION")
    private val FLAGS = PackageManager.GET_CONFIGURATIONS or PackageManager.GET_META_DATA or
        dev.asfakul.yumeiro.OsCompat.SIGNING_FLAGS

    // endregion
}

private fun TachiyomiExtensions.Repo.base() = url.removeSuffix("/")
