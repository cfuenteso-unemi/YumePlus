/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.backup

import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.R
import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import android.os.Build
import android.util.Xml
import dev.asfakul.yumeiro.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Backup and restore, version 2 (Round 12, rebuilt from scratch).
 *
 * One `.zip` holds a manifest, every setting as typed values (`prefs.json`), and the data files
 * (history, My List, playlists, sources, repositories, manga progress, lyrics, your background
 * photo). Extensions travel as a list of where they came from, so a restore downloads them again
 * from their own repositories; their files are inside only when you ask for it.
 *
 * Why restore is staged: the old restore copied preference files while the app was running, and
 * the settings already in memory could write themselves back over the restored ones. Now the
 * backup is unpacked into a waiting folder, the app restarts, and [PendingRestore] applies it in
 * `Application.onCreate` before any screen, extension or setting has loaded.
 *
 * Never included: the updater state, push registration, the app lock and downloaded videos. Account tokens
 * and API keys (sealed with this phone's Keystore) only go into a backup locked with a password (B20 S7,
 * [BackupCrypt], [SecretsBackup]); there they are carried inside the encryption and sealed again on restore.
 */
object Backup {
    const val FORMAT = 2
    internal const val MANIFEST = "yumeiro-backup.json"
    internal const val PREFS_JSON = "prefs.json"

    /** What a backup can carry; each can be ticked on or off when making or restoring one. */
    enum class Section(val label: String, val hint: String) {
        SETTINGS("Settings", "Player, appearance, network, notifications and every other switch"),
        LIBRARY(tr(R.string.library_and_history, "Library and history"), tr(R.string.continue_watching_my_list_playlists_and, "Continue watching, My List, playlists and favourites, play counts, manga progress, saved lyrics")),
        SOURCES("Sources", "Extension list, repositories, playlists, home servers, Stremio add-ons"),
        EXTENSION_FILES(tr(R.string.extension_files, "Extension files"), tr(R.string.the_extensions_themselves_so_they_work, "The extensions themselves, so they work offline right after restoring")),
        APPEARANCE(tr(R.string.background_photo, "Background photo"), tr(R.string.your_own_photo_behind_the_app, "Your own photo behind the app")),
        SECRETS(tr(R.string.keys_and_sign_ins, "Keys and sign-ins"), tr(R.string.api_keys_yumeiro_ai_subtitles_tracker, "API keys (Yumeiro AI, subtitles), tracker and Last.fm sign-ins, your YouTube sign-in. Only in a backup locked with a password")),
    }

    /** Shared preferences that must stay on this device. */
    internal val excludedPrefs = setOf(
        "mt_updater", "online_secrets", "privacy", "WebViewChromiumPrefs", "fcm_push", "push_wake",
        "mt_oauth_guard", "yt_account", "site_logins", "telegram_account", dev.asfakul.yumeiro.network.AppProxy.SECRET_PREFS,
        // r58 item 33: the WireGuard config holds a private key; it stays on this device.
        dev.asfakul.yumeiro.network.YuWireGuard.SECRET_PREFS, "yumeiro_tv_mode", BackupMeta.PREFS,
    )
    // r55 item 27: sealed Telegram / YTG Cloud secrets (api hash, TDLib database keys, cloud passphrases). They only open
    // with this phone's Keystore key, and the TDLib database itself is never backed up, so they have no place in a zip.
    private val excludedPrefPrefixes = listOf(
        "com.google.", "androidx.", "WebView", "org.chromium", "_",
        "telegram_keys", "telegram_account@", dev.asfakul.yumeiro.cloud.CloudSettings.SECRET_PREFS,
    )
    internal fun prefIncluded(name: String) = name != PendingRestore.SOURCE_QUEUE && name !in excludedPrefs && excludedPrefPrefixes.none { name.startsWith(it) }

    // R17 (G9): which section a preference belongs to is decided per value by [PrefSections].

    /** Top-level files that are device-specific. */
    private val excludedFiles = setOf("online_downloads.json", dev.asfakul.yumeiro.player.LastPlayed.QUEUE_FILE) // G6-QP: device URIs, refills on play
    /** Folders under filesDir that hold user data. */
    internal val dataDirs = listOf("streams", "servers", "manga", "novel", "stremio", "js", "lyrics", "extensions", "tachiyomi", "profiles", "scripts", "intel",
        "reading", "local_covers", "websites")
    private const val PHOTO = "backdrop_photo.jpg"
    private const val SCRIPT_LIST = "scripts/registry.json"

    data class Summary(val entries: Int, val bytes: Long, val createdAt: Long, val appVersion: String)

    /** The section a zip entry belongs to, or null when it isn't backup material. Pure. */
    internal fun sectionOf(name: String): Section? {
        if (name == PREFS_JSON) return Section.SETTINGS
        if (name.startsWith("prefs/")) return Section.SETTINGS // format 1
        if (name == SecretsBackup.ENTRY) return Section.SECRETS
        if (!name.startsWith("files/")) return null
        val rel = name.removePrefix("files/")
        // R16 (G5): SafeJsonFile's temp files and kept unreadable copies are not user data.
        if (rel.endsWith(".tmp") || rel.endsWith(".bad")) return null
        if (rel == PHOTO) return Section.APPEARANCE
        if ('/' !in rel) return if (rel.endsWith(".json") && rel !in excludedFiles) Section.LIBRARY else null
        val top = rel.substringBefore('/')
        return when {
            isCode(name) -> Section.EXTENSION_FILES
            top == "manga" || top == "novel" || top == "lyrics" -> Section.LIBRARY // B20-A1: novels were never backed up
            // r53 item 3 (lossless): saved titles' chapter counts (new-chapter alerts) and the covers picked for the
            // phone's own titles were never in a backup.
            top == "reading" || top == "local_covers" -> Section.LIBRARY
            top == "intel" -> if (rel.endsWith(".json")) Section.LIBRARY else null // B20: taste, picks, AI context, chats
            top == "profiles" -> if (rel.endsWith(".json")) Section.LIBRARY else null // PR-1: each profile's lists
            top == "tachiyomi" && rel.startsWith("tachiyomi/memo/") -> Section.LIBRARY
            top == "extensions" -> if (rel == "extensions/state.json") Section.SOURCES else null // market caches refill themselves
            // B16: Vega / Nuvio / SkyStream plugins. The list (repos + installed) is a source list;
            // the plugin files are code. Before, scripts/ was not backed up at all.
            top == "scripts" -> if (rel == SCRIPT_LIST) Section.SOURCES else null
            top in dataDirs -> Section.SOURCES
            else -> null
        }
    }

    /**
     * Runnable code: CloudStream plugins, Aniyomi / Mihon APKs, JavaScript providers' code.
     * G9-1: only `js/<id>.js` is code; `js/repos.json` and `js/sources.json` are the user's source
     * lists (SOURCES). Before, every `js/` file counted as code, so a default backup lost both lists.
     */
    internal fun isCode(name: String): Boolean {
        val rel = name.removePrefix("files/")
        return rel.startsWith("extensions/plugins/") || (rel.startsWith("extensions/") && rel.endsWith(".cs3")) ||
            (rel.startsWith("tachiyomi/") && rel.endsWith(".ext")) || (rel.startsWith("js/") && rel.endsWith(".js")) ||
            (rel.startsWith("scripts/") && rel.count { it == '/' } >= 4) // scripts/<ecosystem>/<repo>/<plugin>/<file>
    }

    private fun isTransient(f: File): Boolean {
        val n = f.name.lowercase()
        return n.startsWith(".") || n.endsWith(".tmp") || n.endsWith(".part") || n.endsWith(".bak") || n.endsWith(".log")
    }

    // region export

    /** Every file that goes into a backup with these [sections], as zip name to file. */
    internal fun collect(context: Context, sections: Set<Section>): List<Pair<String, File>> {
        val files = context.filesDir
        val out = ArrayList<Pair<String, File>>()
        // r44 N3: a backup made from a profile holds that profile's own data only (PR-1 left out locked ones only).
        val me = dev.asfakul.yumeiro.profiles.Profiles.currentId(context)
        val hidden: (String) -> Boolean = { n -> ProfileBackup.fileHidden(n.removePrefix("files/"), me) }
        files.listFiles()?.filter { it.isFile && !isTransient(it) }?.forEach { f ->
            val n = "files/${f.name}"
            if (sectionOf(n) in sections && !hidden(n)) out += n to f
        }
        dataDirs.forEach { d ->
            File(files, d).takeIf { it.isDirectory }?.walkTopDown()?.filter { it.isFile && !isTransient(it) && it.length() in 1..MAX_FILE }?.forEach { f ->
                val n = "files/" + f.relativeTo(files).invariantSeparatorsPath
                if (sectionOf(n) in sections && !hidden(n)) out += n to f
            }
        }
        return out.sortedBy { it.first }
    }

    /** Typed snapshot of every included preference file. */
    internal fun prefsSnapshot(context: Context, sections: Set<Section>): JSONObject {
        val root = JSONObject()
        val me = dev.asfakul.yumeiro.profiles.Profiles.currentId(context)
        prefNames(context).filterNot { ProfileBackup.prefHidden(it, me) }.forEach { name ->
            val all = runCatching { dev.asfakul.yumeiro.profiles.ProfilePrefs.raw(context, name).all }.getOrNull() ?: return@forEach
            val chosen = all.filterKeys { k -> PrefSections.transferable(name, k) && PrefSections.sectionOf(name, k) in sections }
            if (chosen.isNotEmpty()) root.put(name, PrefCodec.encode(chosen))
        }
        return root
    }

    private fun prefNames(context: Context): List<String> =
        prefsDir(context).listFiles()?.filter { it.extension == "xml" }?.map { it.nameWithoutExtension }?.filter(::prefIncluded).orEmpty().sorted()

    /**
     * Writes a backup to [out]. [kind] is "manual", "auto" or "safety" (made before a restore or
     * reset). Returns what went in.
     */
    suspend fun export(context: Context, out: OutputStream, sections: Set<Section> = Section.entries.toSet(), kind: String = "manual",
                       password: CharArray? = null): Summary = withContext(Dispatchers.IO) {
        val app = context.applicationContext
        // B20 S7: keys and sign-ins only travel inside a password-locked backup.
        @Suppress("NAME_SHADOWING") val sections = if (password == null) sections - Section.SECRETS else sections
        val secrets = if (Section.SECRETS in sections) SecretsBackup.collect(app) else null
        val now = System.currentTimeMillis()
        dev.asfakul.yumeiro.online.OnlineHistory.flush() // R16: history is written in the background now
        dev.asfakul.yumeiro.sources.manga.MangaLibrary.flush() // R16 (G5): so is the reading library
        dev.asfakul.yumeiro.intel.TasteSignals.flush() // B20: and the taste signals
        val files = collect(app, sections)
        val prefs = prefsSnapshot(app, sections)
        var count = 0
        var bytes = 0L
        val sink = password?.let { BackupCrypt.seal(out.buffered(), it) } ?: out.buffered()
        ZipOutputStream(sink).use { zip ->
            val manifest = manifest(app, now, kind, sections, files, prefs)
                .put("locked", password != null).also { m -> secrets?.let { m.optJSONObject("counts")?.put("secrets", it.optJSONObject("secrets")?.length() ?: 0) } }
            zip.putNextEntry(ZipEntry(MANIFEST)); zip.write(manifest.toString(2).toByteArray()); zip.closeEntry()
            if (prefs.length() > 0) { zip.putNextEntry(ZipEntry(PREFS_JSON)); zip.write(prefs.toString().toByteArray()); zip.closeEntry(); count++ }
            secrets?.let { zip.putNextEntry(ZipEntry(SecretsBackup.ENTRY)); zip.write(it.toString().toByteArray()); zip.closeEntry(); count++ }
            files.forEach { (name, f) ->
                runCatching {
                    zip.putNextEntry(ZipEntry(name).apply { time = f.lastModified() })
                    f.inputStream().use { it.copyTo(zip) }
                    zip.closeEntry()
                    count++; bytes += f.length()
                }
            }
        }
        Summary(count, bytes, now, BuildConfig.VERSION_NAME)
    }

    /** Old entry point (a picked document). */
    suspend fun export(context: Context, target: Uri, includeExtensions: Boolean): Summary {
        val out = context.contentResolver.openOutputStream(target, "wt") ?: error("Couldn't write to that location")
        val sections = Section.entries.toSet() - if (includeExtensions) emptySet() else setOf(Section.EXTENSION_FILES)
        return export(context, out, sections)
    }

    private fun manifest(context: Context, now: Long, kind: String, sections: Set<Section>, files: List<Pair<String, File>>, prefs: JSONObject): JSONObject {
        val counts = JSONObject()
        counts.put("settings", prefs.keys().asSequence().count())
        fun jsonCount(name: String, key: String? = null): Int = runCatching {
            val t = File(context.filesDir, name).takeIf { it.isFile }?.readText() ?: return 0
            val v = if (t.trimStart().startsWith("[")) JSONArray(t) else JSONObject(t).let { o -> key?.let { o.optJSONArray(it) } ?: o.optJSONArray("items") ?: o.optJSONArray("entries") }
            v?.length() ?: 0
        }.getOrDefault(0)
        if (Section.LIBRARY in sections) {
            counts.put("history", jsonCount("online_history.json"))
            counts.put("myList", jsonCount("online_bookmarks.json"))
        }
        val extensions = JSONArray()
        val tachiyomi = JSONArray()
        val scripts = JSONArray()
        if (Section.SOURCES in sections) {
            runCatching {
                val st = JSONObject(File(context.filesDir, "extensions/state.json").readText())
                st.optJSONArray("installed")?.let { a ->
                    for (i in 0 until a.length()) a.optJSONObject(i)?.let { e ->
                        extensions.put(JSONObject().put("name", e.optString("name")).put("internalName", e.optString("internalName"))
                            .put("sourceUrl", e.optString("sourceUrl")).put("repoUrl", e.optString("repoUrl")).put("version", e.optInt("version")))
                    }
                }
                counts.put("repositories", st.optJSONArray("repos")?.length() ?: 0)
            }
            File(context.filesDir, "tachiyomi").listFiles()?.filter { it.isDirectory && it.name != "memo" }?.forEach { kindDir ->
                kindDir.listFiles()?.filter { it.name.endsWith(".ext") }?.forEach { tachiyomi.put(JSONObject().put("pkg", it.name.removeSuffix(".ext")).put("kind", kindDir.name)) }
            }
            counts.put("playlists", files.count { it.first.startsWith("files/streams/") })
            // B16: script plugins are listed too, so the restore screen counts them.
            runCatching {
                val reg = JSONObject(File(context.filesDir, SCRIPT_LIST).readText())
                reg.optJSONArray("installed")?.let { a ->
                    for (i in 0 until a.length()) a.optJSONObject(i)?.let { e ->
                        scripts.put(JSONObject().put("name", e.optString("name")).put("ecosystem", e.optString("ecosystem")).put("repoUrl", e.optString("repoUrl")))
                    }
                }
            }
            counts.put("extensions", extensions.length() + tachiyomi.length() + scripts.length())
        }
        return JSONObject().put("format", FORMAT).put("app", BuildConfig.APPLICATION_ID)
            .put("version", BuildConfig.VERSION_NAME).put("versionCode", BuildConfig.VERSION_CODE)
            .put("createdAt", now).put("kind", kind)
            .put("device", "${Build.MANUFACTURER} ${Build.MODEL}".trim().take(60))
            .put("sections", JSONArray(sections.map { it.name }))
            .put("extensions", extensions).put("tachiyomi", tachiyomi).put("scripts", scripts)
            .put("counts", counts)
            .also { m ->
                // r44 N3: which profile made it, and the extensions it has (claimed by the profile it is restored into).
                val me = dev.asfakul.yumeiro.profiles.Profiles.currentId(context)
                m.put("profile", me)
                if (Section.SOURCES in sections) m.put("profileScope", JSONObject().apply {
                    dev.asfakul.yumeiro.profiles.ProfileScope.ownedBy(context, me).forEach { (k, v) -> put(k, JSONArray(v)) }
                })
            }
    }

    // endregion

    // region inspect

    /** Restore limits: a hostile "backup" must not fill the phone (zip bomb). */
    const val MAX_RESTORE_BYTES = 768L * 1024 * 1024
    const val MAX_RESTORE_ENTRIES = 50_000
    private const val MAX_FILE = 64L * 1024 * 1024

    internal fun readCapped(input: InputStream, max: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(8 * 1024)
        while (out.size() < max) { val n = input.read(buf, 0, minOf(buf.size, max - out.size())); if (n < 0) break; out.write(buf, 0, n) }
        return out.toByteArray()
    }

    /** What's inside a backup, read before restoring. Sections come from the real entries. */
    data class Info(
        val manifest: JSONObject,
        val format: Int,
        val createdAt: Long,
        val version: String,
        val kind: String,
        val device: String,
        val sections: Set<Section>,
        val hasCode: Boolean,
        val extensions: Int,
        val counts: JSONObject,
        /** B20 S7: opened with a password. */
        val locked: Boolean = false,
    )

    fun infoOf(manifest: JSONObject, found: Set<Section>, hasCode: Boolean, locked: Boolean = false): Info {
        val format = manifest.optInt("format", 1)
        val counts = manifest.optJSONObject("counts") ?: JSONObject()
        val ext = manifest.optJSONArray("extensions")?.length()?.plus(manifest.optJSONArray("tachiyomi")?.length() ?: 0)
            ?.plus(manifest.optJSONArray("scripts")?.length() ?: 0)
            ?: counts.optInt("extensions")
        return Info(manifest, format, manifest.optLong("createdAt"), manifest.optString("version").take(32),
            manifest.optString("kind", "manual"), manifest.optString("device").take(60), found, hasCode, ext, counts, locked)
    }

    /** B20 S7: the zip inside [raw] (opened with [password] when it is a locked backup) and whether it was locked. */
    internal fun plain(raw: InputStream, password: CharArray?): Pair<InputStream, Boolean> {
        val b = java.io.BufferedInputStream(raw, 64 * 1024)
        b.mark(16)
        val head = ByteArray(5); var n = 0
        while (n < head.size) { val r = b.read(head, n, head.size - n); if (r < 0) break; n += r }
        b.reset()
        if (!BackupCrypt.isLocked(head.copyOf(n))) return b to false
        val pw = password ?: run { b.close(); throw BackupCrypt.NeedsPassword() }
        return try { BackupCrypt.open(b, pw) to true } catch (t: Throwable) { b.close(); throw t }
    }

    /** Reads a locked backup to its end, so a changed or cut-off tail fails before anything is used. */
    private fun drain(s: InputStream) { val buf = ByteArray(64 * 1024); while (s.read(buf) >= 0) Unit }

    suspend fun inspect(open: () -> InputStream?, password: CharArray? = null): Info = withContext(Dispatchers.IO) {
        val (input, locked) = plain(open() ?: error("Couldn't open that file"), password)
        var manifest: JSONObject? = null
        var hasCode = false
        var entries = 0
        val found = HashSet<Section>()
        ZipInputStream(input.buffered()).use { zip ->
            generateSequence { runCatching { zip.nextEntry }.getOrElse { if (it is BackupCrypt.Damaged) throw it; throw IllegalStateException("This file is damaged or isn't a Yumeiro backup") } }.forEach { e ->
                if (++entries > MAX_RESTORE_ENTRIES) error("This backup has too many files")
                if (e.name == MANIFEST) manifest = runCatching { JSONObject(readCapped(zip, 512 * 1024).decodeToString()) }.getOrNull()
                else {
                    sectionOf(e.name)?.let { found += it }
                    if (isCode(e.name)) hasCode = true
                }
            }
            if (locked) drain(input)
        }
        // Keys only count from a locked backup (a plain zip with a secrets file is not trusted with them).
        if (!locked) found -= Section.SECRETS
        val m = manifest ?: error("This isn't a Yumeiro backup")
        if (m.optString("app").isNotBlank() && !m.optString("app").startsWith("dev.asfakul.yumeiro")) error("This backup is from another app")
        // A backup without extension files still restores the list; extensions download again.
        if (m.optJSONArray("extensions")?.length() ?: 0 > 0) found += Section.SOURCES
        infoOf(m, found, hasCode, locked)
    }

    /** Old entry point kept for callers that only need the manifest. */
    suspend fun inspect(context: Context, source: Uri): JSONObject =
        inspect(open = { context.contentResolver.openInputStream(source) }).let { it.manifest.put("hasCode", it.hasCode) }

    // endregion

    // region restore (staged)

    /**
     * Unpacks a backup into the waiting folder; the app must restart afterwards ([Restart]) and
     * [PendingRestore] applies it. Only [sections] are taken. Extension code only when
     * [EXTENSION_FILES][Section.EXTENSION_FILES] is ticked; otherwise extensions download again.
     */
    suspend fun stage(context: Context, open: () -> InputStream?, sections: Set<Section>, password: CharArray? = null): Int = withContext(Dispatchers.IO) {
        val app = context.applicationContext
        val info = inspect(open, password)
        @Suppress("NAME_SHADOWING") val sections = if (info.locked) sections else sections - Section.SECRETS
        require(info.format in 1..FORMAT) { "This backup was made by a newer Yumeiro. Update the app first." }
        val staging = PendingRestore.dir(app).apply { deleteRecursively(); mkdirs() }
        var count = 0
        var total = 0L
        try {
            val (input, locked) = plain(open() ?: error("Couldn't open that file"), password)
            val legacyPrefs = JSONObject()
            // r44 N3: a profile's backup goes into the profile that is open now (older backups restore as before).
            val from = info.manifest.optString("profile").ifBlank { null }
            val to = dev.asfakul.yumeiro.profiles.Profiles.currentId(app)
            fun remapPrefs(o: JSONObject): JSONObject = if (from == null) o else JSONObject().also { r ->
                o.keys().forEach { n -> if (!ProfileBackup.prefHidden(n, from)) r.put(ProfileBackup.mapPref(n, from, to), o.get(n)) }
            }
            if (from != null && Section.SOURCES in sections) info.manifest.optJSONObject("profileScope")?.let { File(staging, ProfileBackup.CLAIMS).writeText(it.toString()) }
            ZipInputStream(input.buffered()).use { zip ->
                generateSequence { zip.nextEntry }.forEach { e ->
                    if (e.isDirectory || e.name == MANIFEST) return@forEach
                    val section = sectionOf(e.name) ?: return@forEach
                    if (e.name == SecretsBackup.ENTRY) {
                        // B20 S7: sealed again with this phone's Keystore now; nothing opened is written.
                        if (!locked || Section.SECRETS !in sections) return@forEach
                        val (sealed, _) = SecretsBackup.reseal(JSONObject(readCapped(zip, 1024 * 1024).decodeToString()), toProfile = if (from != null) to else null)
                        File(staging, SecretsBackup.STAGED).writeText(sealed.toString())
                        count++; return@forEach
                    }
                    // Format 1 kept library prefs under prefs/ too: SETTINGS decides for prefs.
                    if (section !in sections && !(e.name.startsWith("prefs/") || e.name == PREFS_JSON)) return@forEach
                    if (e.name == PREFS_JSON) {
                        val bytes = readCapped(zip, 16 * 1024 * 1024); total += bytes.size
                        File(staging, PREFS_JSON).writeBytes(remapPrefs(filterPrefs(JSONObject(bytes.decodeToString()), sections)).toString().toByteArray())
                        count++; return@forEach
                    }
                    if (e.name.startsWith("prefs/")) {
                        val n = e.name.removePrefix("prefs/")
                        if ('/' in n || !n.endsWith(".xml")) return@forEach
                        val bytes = readCapped(zip, 4 * 1024 * 1024); total += bytes.size
                        runCatching { legacyPrefs.put(n.removeSuffix(".xml"), PrefCodec.encode(PrefCodec.parseXml(bytes.inputStream()))) }
                        count++; return@forEach
                    }
                    val mapped = if (from == null || !e.name.startsWith("files/")) e.name else {
                        val rel = e.name.removePrefix("files/")
                        if (ProfileBackup.fileHidden(rel, from)) return@forEach
                        "files/" + ProfileBackup.mapFile(rel, from, to)
                    }
                    val target = safeTarget(staging, mapped) ?: return@forEach
                    target.parentFile?.mkdirs()
                    target.outputStream().use { out ->
                        val buf = ByteArray(64 * 1024)
                        while (true) {
                            val n = zip.read(buf); if (n < 0) break
                            total += n
                            if (total > MAX_RESTORE_BYTES) error("This backup is too large to restore")
                            out.write(buf, 0, n)
                        }
                    }
                    count++
                }
                if (locked) drain(input)
            }
            if (legacyPrefs.length() > 0) File(staging, PREFS_JSON).writeText(filterPrefs(legacyPrefs, sections).toString())
            PendingRestore.writePlan(app, PendingRestore.Plan(
                sections = sections, from = info.version, createdAt = info.createdAt,
                redownload = Section.SOURCES in sections && Section.EXTENSION_FILES !in sections,
                tachiyomi = info.manifest.optJSONArray("tachiyomi")?.toString() ?: "[]",
            ))
        } catch (t: Throwable) { staging.deleteRecursively(); throw t }
        count
    }

    /** Keeps only the pref files of the chosen sections, and never the device-bound ones. */
    internal fun filterPrefs(all: JSONObject, sections: Set<Section>): JSONObject {
        val out = JSONObject()
        all.keys().forEach { name ->
            if (!prefIncluded(name) || name.contains('/') || name.contains("..")) return@forEach
            val src = all.optJSONObject(name) ?: return@forEach
            val kept = JSONObject()
            src.keys().forEach { k -> if (PrefSections.transferable(name, k) && PrefSections.sectionOf(name, k) in sections) kept.put(k, src.get(k)) }
            if (kept.length() > 0) out.put(name, kept)
        }
        return out
    }

    /** Rejects zip-slip paths and anything outside prefs/ and files/. */
    internal fun safeTarget(root: File, name: String): File? {
        if (!(name.startsWith("prefs/") || name.startsWith("files/"))) return null
        if (name.contains("..") || name.contains('\\') || name.startsWith("/") || name.contains(':')) return null
        if (name.startsWith("files/")) {
            val rel = name.removePrefix("files/")
            val top = rel.substringBefore('/')
            val ok = if ('/' !in rel) (rel.endsWith(".json") && rel !in excludedFiles) || rel == PHOTO else top in dataDirs
            if (!ok) return null
        } else if (name.removePrefix("prefs/").let { '/' in it || !it.endsWith(".xml") }) return null
        val f = File(root, name)
        return f.takeIf { it.canonicalPath.startsWith(root.canonicalPath + File.separator) }
    }

    // endregion

    internal fun prefsDir(context: Context) = File(context.applicationInfo.dataDir, "shared_prefs")

    /** Relaunches the app (see [Restart]). */
    fun restartApp(context: Context) = Restart.now(context)

    fun suggestedName(kind: String = "manual", locked: Boolean = false): String {
        val stamp = java.text.SimpleDateFormat("yyyy-MM-dd-HHmm", java.util.Locale.US).format(java.util.Date())
        val ext = if (locked) BackupCrypt.EXTENSION else ".zip"
        return when (kind) { "auto" -> "yumeiro-auto-$stamp$ext"; "safety" -> "yumeiro-before-restore-$stamp$ext"; else -> "yumeiro-backup-$stamp$ext" }
    }
}

/** Typed SharedPreferences values to JSON and back (and the old XML files of format 1). */
internal object PrefCodec {
    fun encode(all: Map<String, *>): JSONObject {
        val o = JSONObject()
        all.forEach { (k, v) ->
            val e = when (v) {
                is String -> JSONObject().put("t", "s").put("v", v)
                is Boolean -> JSONObject().put("t", "b").put("v", v)
                is Int -> JSONObject().put("t", "i").put("v", v)
                is Long -> JSONObject().put("t", "l").put("v", v)
                is Float -> if (v.isFinite()) JSONObject().put("t", "f").put("v", v.toDouble()) else null
                is Set<*> -> JSONObject().put("t", "ss").put("v", JSONArray(v.filterIsInstance<String>()))
                else -> null
            }
            if (e != null) o.put(k, e)
        }
        return o
    }

    fun decode(o: JSONObject): Map<String, Any> {
        val m = LinkedHashMap<String, Any>()
        o.keys().forEach { k ->
            val e = o.optJSONObject(k) ?: return@forEach
            val v: Any? = when (e.optString("t")) {
                "s" -> e.optString("v")
                "b" -> e.optBoolean("v")
                "i" -> e.optInt("v")
                "l" -> e.optLong("v")
                "f" -> e.optDouble("v").toFloat()
                "ss" -> e.optJSONArray("v")?.let { a -> (0 until a.length()).map { a.optString(it) }.toSet() }
                else -> null
            }
            if (v != null) m[k] = v
        }
        return m
    }

    /**
     * Replaces the values [owned] says belong to what is being restored with [values], synchronously.
     * Values of other sections in the same file stay (R17 G9: a Settings-only restore must not
     * replace the playlists kept next to a setting). By default the whole file is replaced.
     */
    fun apply(prefs: SharedPreferences, values: Map<String, Any>, owned: (String) -> Boolean = { true }): Boolean {
        val ed = prefs.edit()
        prefs.all.keys.filter(owned).forEach { ed.remove(it) }
        values.forEach { (k, v) ->
            @Suppress("UNCHECKED_CAST")
            when (v) {
                is String -> ed.putString(k, v); is Boolean -> ed.putBoolean(k, v); is Int -> ed.putInt(k, v)
                is Long -> ed.putLong(k, v); is Float -> ed.putFloat(k, v); is Set<*> -> ed.putStringSet(k, v as Set<String>)
            }
        }
        return ed.commit()
    }

    /** Android's shared_prefs XML (format 1 backups). */
    fun parseXml(input: InputStream): Map<String, Any> {
        val out = LinkedHashMap<String, Any>()
        val p = Xml.newPullParser()
        p.setInput(input, "UTF-8")
        var set: MutableSet<String>? = null
        var setName: String? = null
        var ev = p.eventType
        while (ev != XmlPullParser.END_DOCUMENT) {
            if (ev == XmlPullParser.START_TAG) {
                val name = p.getAttributeValue(null, "name")
                val value = p.getAttributeValue(null, "value")
                when (p.name) {
                    "string" -> if (set != null) set.add(p.nextText()) else if (name != null) out[name] = p.nextText()
                    "boolean" -> if (name != null) out[name] = value.toBoolean()
                    "int" -> if (name != null) value?.toIntOrNull()?.let { out[name] = it }
                    "long" -> if (name != null) value?.toLongOrNull()?.let { out[name] = it }
                    "float" -> if (name != null) value?.toFloatOrNull()?.let { out[name] = it }
                    "set" -> { set = LinkedHashSet(); setName = name }
                }
            } else if (ev == XmlPullParser.END_TAG && p.name == "set") {
                if (setName != null && set != null) out[setName!!] = set!!
                set = null; setName = null
            }
            ev = p.next()
        }
        return out
    }
}
