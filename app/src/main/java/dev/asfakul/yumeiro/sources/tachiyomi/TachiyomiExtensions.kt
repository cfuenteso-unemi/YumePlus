/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.sources.tachiyomi

import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.R
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.util.Log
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
import kotlinx.coroutines.Dispatchers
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
import java.security.MessageDigest

// Precompiled once (never during composition, scrolling or per call): see docs/STABILITY-R15.md.
private val RX_TACHIYOMIEXTENSIONS_1 = Regex("""[?&]url=([^&]+)""")
private val RX_TACHIYOMIEXTENSIONS_2 = Regex("""^https?://github\.com/([^/]+)/([^/]+)/(?:raw|blob)/(.+)$""")
private val RX_TACHIYOMIEXTENSIONS_3 = Regex("""^https?://github\.com/([^/]+)/([^/]+)(?:/tree/([^/]+))?/?$""")

/**
 * Installs and loads Aniyomi (anime) and Mihon / Tachiyomi (manga) extension APKs without
 * installing them into Android: the APK is kept read-only in app storage and its classes are
 * loaded with a child-first class loader against the vendored extensions-lib API — the same
 * "private extension" path Aniyomi itself uses.
 *
 * Repos are `index.min.json` files or TachiyomiX v2 stores (`repo.json` → `index.pb` /
 * `index.json`, see [TachiyomiIndex]); Yumeiro ships none and adds none by itself. The
 * Discover list ([dev.asfakul.yumeiro.sources.SourceMarket]) only suggests ones found on GitHub.
 */
object TachiyomiExtensions {
    private const val TAG = "TachiyomiExt"

    /** r73 item 48: [NOVEL] is Mihon-format novel extensions (Tsundoku / NovelSourcery); see [TsundokuNovels]. */
    enum class Kind(val label: String) { ANIME("Aniyomi"), MANGA("Mihon"), NOVEL("Tsundoku") }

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
        /** r73 item 50: the distinct web addresses of its sources ("Open site in the app"). */
        val sites: List<String> = emptyList(),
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

    private fun saveTrusted(context: Context, set: Set<String>) {
        val sealed = dev.asfakul.yumeiro.security.SecretBox.seal(set.sorted().joinToString("\n")) ?: return
        prefs(context).edit().putString("trusted_v2", sealed).remove("trusted").apply()
    }

    fun start(context: Context) {
        if (started) return
        started = true
        val app = context.applicationContext
        scope.launch {
            runCatching { reload(app) }.onFailure { Log.e(TAG, "start", it) }
            // G9-2: retried with back-off and on reconnect instead of once per process.
            dev.asfakul.yumeiro.backup.RepairRetry.launch(scope, "tachiyomi") { reinstallAfterRestore(app) }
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
    suspend fun available(context: Context, kind: Kind): List<Available> = withContext(Dispatchers.IO) {
        _state.value.repos.filter { it.kind == kind }.flatMap { repo ->
            val idx = runCatching { fetchRepoIndex(context, repo) }.getOrNull() ?: return@flatMap emptyList()
            val r = repo.copy(fingerprint = idx.meta.fingerprint ?: repo.fingerprint)
            idx.entries.map { Available(r, it) }
        }.groupBy { it.entry.pkg }.map { (_, list) -> list.maxBy { it.entry.code } }
            .filter { OnlineSettings.adult.value || it.entry.nsfw == 0 }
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

    suspend fun install(context: Context, item: Available): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val tmp = File(context.cacheDir, "tachiyomi-${item.entry.pkg}.apk")
            NetworkClient.get(context).newCall(Request.Builder().url(item.apkUrl).build()).execute().use { r ->
                if (!r.isSuccessful) error("Download failed (HTTP ${r.code})")
                tmp.outputStream().use { out -> r.body.byteStream().copyTo(out) }
            }
            try {
                installFile(context, tmp, item.repo.kind, item.iconUrl, item.repo.fingerprint)
            } finally { tmp.delete() }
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
    ) = mutex.withLock {
        val pm = context.packageManager
        val info = pm.getPackageArchiveInfo(apk.absolutePath, FLAGS) ?: error(notReadable(apk))
        val detected = kindOf(info) ?: error("This APK isn't an Aniyomi, Mihon or Tsundoku extension")
        require(detected == kind) { "This is a ${detected.label} extension, not ${kind.label}" }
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
        target.setWritable(true)
        target.delete()
        apk.copyTo(target, overwrite = true)
        target.setReadOnly() // Android 14+ refuses to load writable dex files.
        val sig = signatures(info).lastOrNull()
        if (sig != null && repoFingerprint != null && sig.equals(TachiyomiIndex.cleanFingerprint(repoFingerprint), true)) {
            saveTrusted(context, trustedSet(context) + "${info.packageName}:$sig")
        }
        iconUrl?.let { prefs(context).edit().putString("icon:" + info.packageName, it).apply() }
        SCOPE.claim(context, SCOPE.TACHI_EXTENSIONS, info.packageName)
        reloadLocked(context)
    }

    suspend fun uninstall(context: Context, pkg: String) = mutex.withLock {
        // F-19-EXT-2: another profile still has it: keep the file; this profile just stops loading it.
        if (!SCOPE.release(context, SCOPE.TACHI_EXTENSIONS, pkg)) Kind.entries.forEach { k -> File(extDir(context, k), "$pkg.ext").let { it.setWritable(true); it.delete() } }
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
        installed.mapNotNull { i -> offered[i.pkg]?.takeIf { it.repo.kind == i.kind && it.entry.code > i.versionCode }?.let { i to it } }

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
                installFile(context, tmp, kind)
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

    /** Trusts the signing certificate of [pkg] (the user saw its fingerprint) and loads it. */
    suspend fun trust(context: Context, pkg: String, signature: String) = mutex.withLock {
        saveTrusted(context, trustedSet(context) + "$pkg:$signature")
        reloadLocked(context)
    }

    // endregion

    // region load

    suspend fun reload(context: Context) = mutex.withLock { reloadLocked(context) }

    private suspend fun reloadLocked(context: Context) = withContext(Dispatchers.IO) {
        TachiyomiRuntime.init(context)
        val repos = myRepos(context, readRepos(context))
        val anime = mutableListOf<AnimeCatalogueSource>()
        val manga = mutableListOf<CatalogueSource>()
        val novels = mutableListOf<Pair<Installed, List<CatalogueSource>>>()
        val installed = mutableListOf<Installed>()
        // F-19-EXT-2: only this profile's extensions load (both kinds split at once, so the first-use
        // seed sees all of them); a removed profile's files are deleted.
        val all = Kind.entries.flatMap { k -> extDir(context, k).listFiles { f -> f.name.endsWith(".ext") }.orEmpty().map { k to it } }
        val (mineFiles, _, goneFiles) = SCOPE.splitAll(context, SCOPE.TACHI_EXTENSIONS, all) { it.second.nameWithoutExtension }
        goneFiles.forEach { (_, f) -> f.setWritable(true); f.delete() }
        for (kind in Kind.entries) {
            for (file in mineFiles.filter { it.first == kind }.map { it.second }) {
                val result = runCatching { load(context, file, kind) }.getOrElse { e ->
                    Log.w(TAG, "load ${file.name}", e)
                    LoadResult(Installed(file.nameWithoutExtension, file.nameWithoutExtension, kind, "?", 0, null, false, null, false, 0, e.message ?: e.javaClass.simpleName))
                }
                val info = result.info.copy(iconUrl = prefs(context).getString("icon:" + result.info.pkg, null))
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
        SourceHub.publishManga("mihon", manga.map { MihonMangaProvider(it, MemoStore(File(context.filesDir, "tachiyomi/memo/${it.id}.json"))) })
        runCatching { TsundokuNovels.publish(context, novels) }.onFailure { Log.w(TAG, "novels", it) }
        _state.update { State(repos, installed.sortedBy { it.name.lowercase() }, ready = true) }
    }

    private class LoadResult(val info: Installed, val anime: List<AnimeSource> = emptyList(), val manga: List<MangaSource> = emptyList())

    @SuppressLint("PackageManagerGetSignatures")
    private fun load(context: Context, file: File, kind: Kind): LoadResult {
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
        val base = Installed(pkg.packageName, name, kind, versionName, dev.asfakul.yumeiro.OsCompat.versionCode(pkg), lib, nsfw, sig, trusted, 0)

        val libOk = when (kind) {
            Kind.ANIME -> lib != null && lib in SUPPORTED_ANIME_LIB
            Kind.MANGA, Kind.NOVEL -> lib != null && lib in MIN_MANGA_LIB..MAX_MANGA_LIB
        }
        if (!libOk) return LoadResult(base.copy(error = tr(R.string.extension_library_isnt_supported_yet, "Extension library %1\$s isn't supported yet", lib)))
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
