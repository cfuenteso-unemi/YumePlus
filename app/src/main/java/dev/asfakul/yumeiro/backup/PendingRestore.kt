/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.backup

import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.R
import android.content.Context
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Applies a staged restore or reset at the very start of the next launch, before anything in the
 * app has read a setting or a file (called first thing in `MTApplication.onCreate`). Nothing in
 * memory can overwrite what was restored, which was the root cause of "restore did nothing".
 *
 * A broken plan is dropped after two tries so a bad backup can never trap the app in a crash loop.
 */
object PendingRestore {
    private const val TAG = "YuBackup"
    private const val PLAN = "plan.json"
    fun dir(context: Context) = File(context.filesDir, ".restore_pending")

    data class Plan(
        val sections: Set<Backup.Section> = emptySet(),
        val from: String = "",
        val createdAt: Long = 0,
        /** Extensions travel as a list: download them again after the restart. */
        val redownload: Boolean = false,
        /** Aniyomi / Mihon packages to download again (JSON array of {pkg, kind}). */
        val tachiyomi: String = "[]",
        /** Reset instead of restore: what to wipe (see [ResetCenter.Scope]). */
        val reset: Set<String> = emptySet(),
        val attempts: Int = 0,
    ) {
        fun toJson(): JSONObject = JSONObject().put("sections", JSONArray(sections.map { it.name })).put("from", from)
            .put("createdAt", createdAt).put("redownload", redownload).put("tachiyomi", tachiyomi)
            .put("reset", JSONArray(reset.toList())).put("attempts", attempts)

        companion object {
            fun from(o: JSONObject) = Plan(
                sections = o.optJSONArray("sections")?.let { a -> (0 until a.length()).mapNotNull { i -> runCatching { Backup.Section.valueOf(a.optString(i)) }.getOrNull() } }.orEmpty().toSet(),
                from = o.optString("from"), createdAt = o.optLong("createdAt"), redownload = o.optBoolean("redownload"),
                tachiyomi = o.optString("tachiyomi", "[]"),
                reset = o.optJSONArray("reset")?.let { a -> (0 until a.length()).map { a.optString(it) } }.orEmpty().toSet(),
                attempts = o.optInt("attempts"),
            )
        }
    }

    fun writePlan(context: Context, plan: Plan) {
        val d = dir(context).apply { mkdirs() }
        val tmp = File(d, "$PLAN.tmp")
        tmp.writeText(plan.toJson().toString())
        tmp.renameTo(File(d, PLAN))
    }

    fun hasPending(context: Context) = File(dir(context), PLAN).isFile

    /** Drops a staged restore the user cancelled (or that never got applied). */
    fun discard(context: Context) { dir(context).deleteRecursively() }

    /** Applies the waiting plan, if any. Never throws. Returns true when something was applied. */
    fun applyIfAny(context: Context): Boolean {
        // r62 item 7: leftovers of a profile that is gone (a delete cut short, an older profile list restored).
        runCatching { dev.asfakul.yumeiro.profiles.ProfileData.sweepOrphans(context) }
        val d = dir(context)
        val planFile = File(d, PLAN)
        if (!planFile.isFile) { if (d.exists()) d.deleteRecursively(); return false }
        return try {
            val plan = Plan.from(JSONObject(planFile.readText()))
            if (plan.attempts >= 2) { Log.w(TAG, "dropping a restore that failed twice"); d.deleteRecursively(); BackupMeta.recordFailure(context, "The last restore couldn't be applied and was skipped."); return false }
            planFile.writeText(plan.copy(attempts = plan.attempts + 1).toJson().toString())
            if (plan.reset.isNotEmpty()) {
                ResetCenter.applyNow(context, plan.reset)
                BackupMeta.recordReset(context, plan.reset)
            } else {
                val report = applyRestore(context, d, plan)
                BackupMeta.recordRestore(context, plan, report)
            }
            d.deleteRecursively()
            true
        } catch (t: Throwable) {
            Log.e(TAG, "apply", t)
            false
        }
    }

    data class Report(val prefs: Int, val files: Int, val failed: Int, val secrets: Int = 0)

    internal const val SOURCE_QUEUE = "pending_apk_source_settings"

    /** Called only after the installed APK passed the normal signer and trust checks. */
    internal fun applySource(context: Context, id: Long) {
        val pending = context.getSharedPreferences(SOURCE_QUEUE, Context.MODE_PRIVATE)
        pending.all.keys.filter { PrefSections.sourceId(it) == id }.forEach { name ->
            runCatching {
                val json = pending.getString(name, null) ?: return@forEach
                val values = PrefCodec.decode(JSONObject(json)).filterKeys { PrefSections.transferable(name, it) }
                val prefs = dev.asfakul.yumeiro.profiles.ProfilePrefs.raw(context, name)
                if (values.isNotEmpty()) check(PrefCodec.apply(prefs, values) { PrefSections.transferable(name, it) })
                check(pending.edit().remove(name).commit())
            }.onFailure { Log.w(TAG, "Could not restore source settings for $id", it) }
        }
    }

    private fun applyRestore(context: Context, d: File, plan: Plan): Report {
        var prefs = 0; var files = 0; var failed = 0
        // PR-1 (ADR-041): a restored (older) profile list can never remove a lock set on this phone.
        val profilesBefore = runCatching { dev.asfakul.yumeiro.profiles.Profiles.lockSnapshot(context) }.getOrNull()
        File(d, Backup.PREFS_JSON).takeIf { it.isFile }?.let { f ->
            val all = runCatching { JSONObject(f.readText()) }.getOrNull() ?: JSONObject()
            all.keys().forEach { name ->
                if (!Backup.prefIncluded(name)) return@forEach
                val ok = runCatching {
                    // R17 (G9): only the restored sections' values are replaced (a plan from before
                    // sections existed restores everything it holds).
                    val owned: (String) -> Boolean = { k ->
                        PrefSections.transferable(name, k) && (plan.sections.isEmpty() || PrefSections.sectionOf(name, k) in plan.sections)
                    }
                    val values = PrefCodec.decode(all.getJSONObject(name)).filterKeys(owned)
                    if (values.isEmpty()) return@runCatching true
                    if (PrefSections.sourceId(name) != null) {
                        context.getSharedPreferences(SOURCE_QUEUE, Context.MODE_PRIVATE).edit()
                            .putString(name, PrefCodec.encode(values).toString()).commit()
                    } else {
                        PrefCodec.apply(dev.asfakul.yumeiro.profiles.ProfilePrefs.raw(context, name), values, owned)
                    }
                }.getOrDefault(false)
                if (ok) prefs++ else failed++
            }
        }
        val src = File(d, "files")
        if (src.isDirectory) {
            // The extension list decides which plugin files are kept: restoring one without the
            // other would leave dangling entries, so a restored state.json replaces the old list.
            src.walkTopDown().filter { it.isFile }.forEach { f ->
                val rel = f.relativeTo(src).invariantSeparatorsPath
                val ok = runCatching {
                    val dest = File(context.filesDir, rel)
                    require(dest.canonicalPath.startsWith(context.filesDir.canonicalPath + File.separator))
                    dest.parentFile?.mkdirs()
                    if (dest.exists()) { dest.setWritable(true); dest.delete() }
                    if (!f.renameTo(dest)) f.copyTo(dest, overwrite = true)
                    // Installed Aniyomi / Mihon code must stay read-only (Android 14+ refuses writable dex).
                    if (rel.startsWith("tachiyomi/") && rel.endsWith(".ext")) dest.setReadOnly()
                }.isSuccess
                if (ok) files++ else failed++
            }
        }
        profilesBefore?.let { b -> runCatching { dev.asfakul.yumeiro.profiles.Profiles.keepLocksAfterRestore(context, b) } }
        // r44 N3: the extensions of a restored profile backup are the open profile's.
        File(d, ProfileBackup.CLAIMS).takeIf { it.isFile }?.let { f ->
            runCatching {
                val o = JSONObject(f.readText())
                val owned = o.keys().asSequence().associateWith { k -> o.optJSONArray(k)?.let { a -> (0 until a.length()).map { a.getString(it) } }.orEmpty() }
                dev.asfakul.yumeiro.profiles.ProfileScope.adopt(context, owned)
            }
        }
        if (plan.redownload) BackupMeta.setPendingDownloads(context, plan.tachiyomi)
        // B20 S7: keys and sign-ins, already sealed with this phone's Keystore while staging.
        var secrets = 0
        File(d, SecretsBackup.STAGED).takeIf { it.isFile }?.let { f ->
            runCatching { secrets = SecretsBackup.apply(context, JSONObject(f.readText())) }.onFailure { failed++ }
        }
        return Report(prefs, files, failed, secrets)
    }
}

/** Device-only bookkeeping for backups (never itself backed up). */
object BackupMeta {
    const val PREFS = "backup_meta"
    private fun p(c: Context) = c.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun recordRestore(c: Context, plan: PendingRestore.Plan, r: PendingRestore.Report) {
        val text = buildString {
            append("Restored ${r.prefs} setting groups and ${r.files} files")
            if (r.secrets > 0) append(", ${r.secrets} keys and sign-ins")
            if (plan.from.isNotBlank()) append(" from Yumeiro ${plan.from}")
            if (r.failed > 0) append(" · ${r.failed} couldn't be written")
            append('.')
            if (plan.redownload) append(tr(R.string.extensions_are_downloading_again_from_their_2, " Extensions are downloading again from their sources."))
            if (r.secrets > 0) append(tr(R.string.a_sign_in_that_has_expired, " A sign-in that has expired since the backup needs signing in again."))
            // r48 item 29: tracker links and progress came back but no tracker is signed in (a backup without a
            // password has no sign-ins): say so, instead of syncing silently stopping.
            if (needsTrackerSignIn(trackerDataOnDevice(c), trackerSignedIn(c))) append(tr(R.string.trackers_sign_in_again_after_restore, " Your tracker links are back; sign in again in Settings → Tracking to keep syncing (sign-ins are only kept in a backup with a password)."))
        }
        p(c).edit().putLong("last_restore_at", System.currentTimeMillis()).putString("last_restore_text", text).putBoolean("show_restore_note", true).commit()
    }

    private val TRACKER_TOKENS = listOf("anilist_token", "mal_token", "kitsu_token", "simkl_token", "trakt_token")

    /** Pure: a note is needed when tracker data is on the phone and no tracker is signed in. */
    internal fun needsTrackerSignIn(hasTrackerData: Boolean, anySignedIn: Boolean) = hasTrackerData && !anySignedIn

    internal fun trackerDataOnDevice(c: Context): Boolean =
        c.applicationContext.getSharedPreferences("title_track_v1", Context.MODE_PRIVATE).all.isNotEmpty() ||
            java.io.File(c.filesDir, "mal_links.json").let { it.isFile && it.length() > 2 } ||
            java.io.File(c.filesDir, "tracking_v2.json").let { it.isFile && it.length() > 2 }

    /** Whether any tracker token is stored (names only; nothing is opened or read out). */
    internal fun trackerSignedIn(c: Context): Boolean {
        val p = c.applicationContext.getSharedPreferences("online_secrets", Context.MODE_PRIVATE)
        return TRACKER_TOKENS.any { p.contains("secret:$it") }
    }

    fun recordReset(c: Context, scopes: Set<String>) {
        p(c).edit().putLong("last_reset_at", System.currentTimeMillis()).putString("last_restore_text", "Reset done: " + scopes.joinToString(", ") { ResetCenter.labelOf(it) } + ".")
            .putBoolean("show_restore_note", true).commit()
    }

    fun recordFailure(c: Context, text: String) { p(c).edit().putString("last_restore_text", text).putBoolean("show_restore_note", true).commit() }

    /** The note shown once after a restart ("Restored 14 setting groups..."), then cleared. */
    fun takeNote(c: Context): String? {
        val pr = p(c)
        if (!pr.getBoolean("show_restore_note", false)) return null
        pr.edit().putBoolean("show_restore_note", false).apply()
        return pr.getString("last_restore_text", null)
    }

    fun lastRestoreText(c: Context): String? = p(c).getString("last_restore_text", null)

    fun setPendingDownloads(c: Context, tachiyomi: String) { p(c).edit().putBoolean("pending_redownload", true).putString("pending_tachiyomi", tachiyomi).commit() }
    fun pendingDownloads(c: Context) = p(c).getBoolean("pending_redownload", false)
    fun pendingTachiyomi(c: Context): String = p(c).getString("pending_tachiyomi", "[]") ?: "[]"
    fun clearPendingDownloads(c: Context) { p(c).edit().putBoolean("pending_redownload", false).apply() }
    fun clearPendingTachiyomi(c: Context) { p(c).edit().remove("pending_tachiyomi").apply() }

    // Auto backup settings live here too: they describe this phone, not your data.
    fun autoEnabled(c: Context) = p(c).getBoolean("auto_enabled", true)
    fun setAutoEnabled(c: Context, on: Boolean) = p(c).edit().putBoolean("auto_enabled", on).apply()
    fun autoEveryDays(c: Context) = p(c).getInt("auto_days", 1).coerceIn(1, 30)
    fun setAutoEveryDays(c: Context, d: Int) = p(c).edit().putInt("auto_days", d.coerceIn(1, 30)).apply()
    fun autoKeep(c: Context) = p(c).getInt("auto_keep", 5).coerceIn(1, 30)
    fun setAutoKeep(c: Context, n: Int) = p(c).edit().putInt("auto_keep", n.coerceIn(1, 30)).apply()
    fun autoIncludeCode(c: Context) = p(c).getBoolean("auto_code", false)
    fun setAutoIncludeCode(c: Context, on: Boolean) = p(c).edit().putBoolean("auto_code", on).apply()
    fun lastAutoAt(c: Context) = p(c).getLong("last_auto_at", 0)
    fun lastAutoFingerprint(c: Context) = p(c).getString("last_auto_fp", null)
    // G9-CQ-1: commit(), not apply(): a restart right after a backup ends the process before apply() writes.
    fun recordAuto(c: Context, fp: String) { p(c).edit().putLong("last_auto_at", System.currentTimeMillis()).putString("last_auto_fp", fp).commit() }
    fun lastBackupAt(c: Context) = p(c).getLong("last_backup_at", 0)
    fun recordBackup(c: Context) { p(c).edit().putLong("last_backup_at", System.currentTimeMillis()).commit() }

    /**
     * r44 N16 (owner: auto backups kept piling up): every backup file the app wrote, so cleaning finds it even when
     * the folder listing can't (another folder picked since, a listing that failed, a renamed duplicate).
     * One JSON object per file: u (uri), n (name), w (where), t (time), s (size).
     */
    fun ledger(c: Context): List<BackupStore.Item> = runCatching {
        val a = JSONArray(p(c).getString("ledger", "[]") ?: "[]")
        (0 until a.length()).mapNotNull { i -> a.optJSONObject(i)?.let { o ->
            val w = runCatching { BackupStore.Where.valueOf(o.optString("w")) }.getOrNull() ?: return@let null
            BackupStore.Item(android.net.Uri.parse(o.optString("u")), o.optString("n"), o.optLong("s"), o.optLong("t"), w)
        } }
    }.getOrDefault(emptyList())

    @Synchronized
    fun track(c: Context, item: BackupStore.Item) = writeLedger(c, ledger(c).filterNot { it.uri == item.uri } + item)

    @Synchronized
    fun untrack(c: Context, uris: Collection<android.net.Uri>) { if (uris.isNotEmpty()) writeLedger(c, ledger(c).filterNot { it.uri in uris }) }

    private fun writeLedger(c: Context, items: List<BackupStore.Item>) {
        val a = JSONArray()
        // newest 200: a bound, never reached by keep counts of 30 at most
        items.sortedByDescending { it.modified }.take(200).forEach { i ->
            a.put(JSONObject().put("u", i.uri.toString()).put("n", i.name).put("w", i.where.name).put("t", i.modified).put("s", i.size))
        }
        p(c).edit().putString("ledger", a.toString()).commit()
    }

    /** A folder the user picked (Storage Access Framework tree), or null for the default. */
    fun folder(c: Context): String? = p(c).getString("folder_uri", null)
    fun setFolder(c: Context, uri: String?) = p(c).edit().putString("folder_uri", uri).apply()
}
