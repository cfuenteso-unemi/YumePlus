/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.library

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.sources.SourceHub
import dev.asfakul.yumeiro.sources.manga.MangaLibrary
import dev.asfakul.yumeiro.sources.novel.NovelLibrary
import dev.asfakul.yumeiro.sources.novel.NovelSources
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject

/**
 * Q5 (r52, owner: "periodic library updates like Mihon/Aniyomi, with notifications for new chapters"). Streams
 * already had this (NewEpisodesWorker); saved manga and novels had none. This keeps the chapter count each saved
 * title had at its last check (per profile, its own small file, so the library files keep their format) and
 * posts a "new chapter" notice when a later check finds more. It runs with the other background checks: every
 * few hours, when the app comes to the foreground, and on a push wake-up.
 */
object ChapterUpdates {
    private const val TAG = "YuChapters"
    const val WORK = "chapter_updates_check"
    const val FILE = "reading/chapter_counts.json"
    private const val MAX_CHECKS = 60
    private const val SOURCE_WAIT_MS = 45_000L
    private const val TITLE_MS = 30_000L

    /** Pure rule: chapters added since the last check. The first check of a title only learns its count. */
    fun added(known: Int?, now: Int): Int = if (known == null || now <= 0) 0 else (now - known).coerceAtLeast(0)

    /** Pure rule: the number to keep. An empty or failed answer says nothing, so the old count stays. */
    fun keep(known: Int?, now: Int): Int? = if (now > 0) now else known

    private fun file(c: Context) = dev.asfakul.yumeiro.profiles.Profiles.file(c, FILE).also { it.parentFile?.mkdirs() }

    @Synchronized fun counts(c: Context): Map<String, Int> = runCatching {
        val o = JSONObject(file(c).takeIf { it.exists() }?.readText() ?: "{}")
        o.keys().asSequence().associateWith { o.optInt(it) }
    }.getOrDefault(emptyMap())

    @Synchronized private fun write(c: Context, m: Map<String, Int>) {
        val f = file(c); val tmp = java.io.File(f.parentFile, f.name + ".tmp")
        tmp.writeText(JSONObject(m).toString()); if (!tmp.renameTo(f)) { f.writeText(tmp.readText()); tmp.delete() }
    }

    /** One saved title to check: [count] asks its source how many chapters it has now (0 = no answer). */
    private class Title(val key: String, val name: String, val source: String, val count: suspend () -> Int)

    private fun manga(c: Context): List<Title> {
        MangaLibrary.load(c)
        return MangaLibrary.entries.value.filter { it.saved }.map { e ->
            Title("m|${e.key}", e.title, e.providerId) {
                SourceHub.manga(e.providerId)?.chapters(e.url)?.size ?: 0
            }
        }
    }

    private fun novels(c: Context): List<Title> {
        NovelLibrary.ensureLoaded(c)
        return NovelLibrary.saved().map { e ->
            Title("n|${e.key}", e.name, e.pluginId) {
                val d = NovelSources.details(c, e.pluginId, e.path)
                // LNReader novels split in pages: the earlier pages are full, so the last page gives the total.
                if (d.totalPages > 1) {
                    val last = runCatching { NovelSources.chapterPage(c, e.pluginId, e.path, d.totalPages) }.getOrDefault(emptyList())
                    if (last.isEmpty()) 0 else (d.totalPages - 1) * d.chapters.size + last.size
                } else d.chapters.size
            }
        }
    }

    /** r53 item 23: "m|<manga key>" / "n|<novel key>" → the notification's open-this-title link. */
    internal fun linkFor(titleKey: String): String? = when {
        titleKey.startsWith("m|") -> dev.asfakul.yumeiro.notify.TitleLinks.manga(titleKey.removePrefix("m|"))
        titleKey.startsWith("n|") -> dev.asfakul.yumeiro.notify.TitleLinks.novel(titleKey.removePrefix("n|"))
        else -> null
    }

    /** Checks every saved manga and novel once; returns the titles with new chapters (name to how many). */
    suspend fun check(c: Context): List<Pair<String, Int>> = withContext(Dispatchers.IO) {
        val titles = runCatching { manga(c) }.getOrDefault(emptyList()) + runCatching { novels(c) }.getOrDefault(emptyList())
        if (titles.isEmpty()) return@withContext emptyList()
        runCatching { dev.asfakul.yumeiro.sources.Bridges.start(c) }
        runCatching { NovelSources.ensureLoaded(c) }
        // Manga sources come from the bridges, which load in the background in a fresh process.
        val needManga = titles.filter { it.key.startsWith("m|") }.map { it.source }.toSet()
        if (needManga.isNotEmpty()) withTimeoutOrNull(SOURCE_WAIT_MS) {
            SourceHub.state.first { s -> needManga.all { id -> s.manga.values.any { l -> l.any { it.id == id } } } }
        }
        val known = counts(c)
        val gate = Semaphore(3)
        val now = kotlinx.coroutines.coroutineScope {
            titles.take(MAX_CHECKS).map { t ->
                async { gate.withPermit { t to (withTimeoutOrNull(TITLE_MS) { runCatching { t.count() }.getOrDefault(0) } ?: 0) } }
            }.awaitAll()
        }
        val next = known.toMutableMap()
        val found = now.mapNotNull { (t, n) ->
            ChapterUpdates.keep(known[t.key], n)?.let { next[t.key] = it }
            val add = added(known[t.key], n)
            Log.i(TAG, "${t.key.take(80)} known=${known[t.key]} now=$n added=$add")
            if (add > 0) Triple(t, n, add) else null
        }
        write(c, next)
        val at = System.currentTimeMillis()
        found.forEach { (t, n, add) ->
            runCatching {
                dev.asfakul.yumeiro.notify.AppNotifier.post(
                    c,
                    dev.asfakul.yumeiro.notify.Inbox.Item(
                        id = "ch-${t.key}-$n", kind = dev.asfakul.yumeiro.notify.Inbox.Kind.EPISODE,
                        title = if (add == 1) tr(R.string.title_has_a_new_chapter, "%1\$s has a new chapter", t.name)
                            else tr(R.string.title_n_new_chapters, "%1\$s: %2\$d new chapters", t.name, add),
                        body = if (add == 1) tr(R.string.a_new_chapter_is_out, "A new chapter is out. Tap to read.")
                            else tr(R.string.new_chapters_are_out, "%1\$d new chapters are out. Tap to read.", add),
                        at = at,
                        // r53 item 23: the tap opens this title (it used to open only the inbox).
                        link = linkFor(t.key),
                    ),
                    notificationId = 0x7000 + (t.key.hashCode() and 0xfff),
                )
            }.onFailure { Log.w(TAG, "notify", it) }
        }
        found.map { it.first.name to it.third }
    }
}

class ChapterUpdatesWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun getForegroundInfo(): androidx.work.ForegroundInfo = dev.asfakul.yumeiro.notify.PushWake.foregroundInfo(applicationContext)

    override suspend fun doWork(): Result {
        val found = runCatching { ChapterUpdates.check(applicationContext) }
            .onFailure { Log.w("YuChapters", "check failed", it) }.getOrNull()
        Log.i("YuChapters", "check done: ${found?.size ?: "failed"} titles with new chapters")
        return Result.success()
    }
}
