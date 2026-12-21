/*
 * Yumeiro — Copyright (C) 2026 siamform
 * forkbycarl changes (2026-12-12): extra options of the library update (Mihon / Aniyomi style).
 * Licensed under the GNU General Public License v3.0 or later.
 */
package dev.asfakul.yumeiro.fork

import android.content.Context
import androidx.work.Constraints
import dev.asfakul.yumeiro.library.LibraryCategories
import dev.asfakul.yumeiro.online.OnlineBookmarks
import dev.asfakul.yumeiro.online.OnlineHistory
import dev.asfakul.yumeiro.sources.manga.MangaLibrary
import dev.asfakul.yumeiro.sources.novel.NovelLibrary

/** Switches of the library update, in the same preferences file as [UpdateInterval]. */
object UpdateOptions {
    private const val PREFS = "fork_updates"

    /** At most this many new chapters of one title are downloaded automatically per update. */
    const val MAX_AUTO = 10

    private fun prefs(c: Context) = c.getSharedPreferences(PREFS, 0)

    /** On by default: while updating, a changed cover of a saved title is saved too. */
    private const val REFRESH_META = "refresh_meta"

    fun refreshMeta(c: Context): Boolean = prefs(c).getBoolean(REFRESH_META, true)

    fun setRefreshMeta(c: Context, on: Boolean) { prefs(c).edit().putBoolean(REFRESH_META, on).apply() }

    /** Off by default. */
    enum class Opt(val key: String, val title: String, val subtitle: String) {
        SKIP_COMPLETED("skip_completed", "Omitir completados", "Manga y novelas en la categoría Completados no se revisan (el anime completado ya se omite siempre)"),
        SKIP_PAUSED("skip_paused", "Omitir anime en pausa", "Respeta los avisos activados explícitamente para la serie"),
        SKIP_NOT_STARTED("skip_not_started", "Omitir sin empezar", "No revisa los títulos de los que no has leído ni visto nada"),
        SKIP_PENDING("skip_pending", "Omitir con pendientes", "No revisa los títulos que todavía tienen capítulos o episodios sin leer"),
        SKIP_OUTSIDE_RELEASE("skip_outside_release", "Intervalo inteligente de publicación", "Omite obras de manga que aún están fuera de su ventana estimada de lanzamiento"),
        PRIORITIZE_RECENT("prioritize_recent", "Priorizar lecturas recientes", "Dentro de cada categoría, revisa primero las obras que leíste recientemente"),
        AUTO_DOWNLOAD("auto_download", "Descargar novedades automáticamente", "Baja capítulos nuevos de manga y novelas (hasta $MAX_AUTO por título); el anime tiene su propio ajuste"),
        AUTO_DOWNLOAD_ANIME("auto_download_anime", "Descargar episodios automáticamente", "Descarga hasta $MAX_AUTO episodios nuevos de títulos en Viendo, con el audio y la calidad preferidos"),
        ONLY_CHARGING("only_charging", "Actualizar solo cargando", "Las revisiones automáticas esperan a que el teléfono esté conectado a la corriente");

        fun get(c: Context): Boolean = prefs(c).getBoolean("opt_$key", false)
        fun set(c: Context, on: Boolean) { prefs(c).edit().putBoolean("opt_$key", on).apply() }
    }

    /** [base] plus "only while charging" when that switch is on. Manual updates ("ahora") ignore it. */
    fun restrict(c: Context, base: Constraints): Constraints =
        if (!Opt.ONLY_CHARGING.get(c)) base
        else Constraints.Builder().setRequiredNetworkType(base.requiredNetworkType).setRequiresCharging(true).build()

    private fun readingCompleted(c: Context, domain: LibraryCategories.Domain, itemKey: String): Boolean {
        LibraryCategories.Store.ensureLoaded(c, domain)
        return LibraryCategories.Builtin.COMPLETED.id in LibraryCategories.Store.state(domain).value.of(itemKey)
    }

    /** True when the title's predicted next chapter day (from [dates]) is still in the future. */
    fun outsideReleaseWindow(dates: List<Long>, today: Long = ChapterCalendar.localDay(System.currentTimeMillis())): Boolean {
        val pred = ChapterCalendar.predict(dates, today) ?: return false
        return !pred.late && pred.day > today
    }

    /** [known]: the chapter addresses the last checks saw for that title (to tell whether any is still unread). */
    fun skipManga(
        c: Context,
        list: List<MangaLibrary.Entry>,
        known: (MangaLibrary.Entry) -> Set<String>,
        datesOf: (MangaLibrary.Entry) -> List<Long> = { emptyList() },
    ): List<MangaLibrary.Entry> {
        val completed = Opt.SKIP_COMPLETED.get(c)
        val notStarted = Opt.SKIP_NOT_STARTED.get(c)
        val pending = Opt.SKIP_PENDING.get(c)
        val smartInterval = Opt.SKIP_OUTSIDE_RELEASE.get(c)
        if (!completed && !notStarted && !pending && !smartInterval) return list
        val today = ChapterCalendar.localDay(System.currentTimeMillis())
        return list.filter { e ->
            !(completed && readingCompleted(c, LibraryCategories.Domain.MANGA, "m:" + e.key)) &&
                !(notStarted && e.lastChapterUrl == null && e.readChapters.isEmpty()) &&
                !(pending && known(e).any { it !in e.readChapters }) &&
                !(smartInterval && outsideReleaseWindow(datesOf(e), today))
        }
    }

    fun skipNovels(c: Context, list: List<NovelLibrary.Entry>, known: (NovelLibrary.Entry) -> Set<String>): List<NovelLibrary.Entry> {
        val completed = Opt.SKIP_COMPLETED.get(c)
        val notStarted = Opt.SKIP_NOT_STARTED.get(c)
        val pending = Opt.SKIP_PENDING.get(c)
        if (!completed && !notStarted && !pending) return list
        return list.filter { e ->
            !(completed && readingCompleted(c, LibraryCategories.Domain.NOVEL, "n:" + e.key)) &&
                !(notStarted && e.chapterPath == null && e.readChapters.isEmpty()) &&
                !(pending && known(e).any { it !in e.readChapters })
        }
    }

    /** Prioritize watching titles and preserve explicit notification requests. */
    fun skipAnime(c: Context, list: List<OnlineBookmarks.Bookmark>): List<OnlineBookmarks.Bookmark> {
        val notStarted = Opt.SKIP_NOT_STARTED.get(c)
        val pending = Opt.SKIP_PENDING.get(c)
        val paused = Opt.SKIP_PAUSED.get(c)

        if (notStarted) OnlineHistory.ensureLoaded(c)
        val eligible = list.distinctBy { it.key }.filter { b ->
            !(paused && b.status == OnlineBookmarks.Status.ON_HOLD && !b.notify) &&
            !(notStarted && OnlineHistory.entry(b.api, b.url) == null) &&
                !(pending && b.newEpisodes > 0)
        }
        // Interleave providers within each priority so the five worker slots serve different sites.
        return eligible.groupBy { it.status == OnlineBookmarks.Status.WATCHING }.values.flatMap { titles ->
            val queues = titles.groupBy { it.api }.values.map { ArrayDeque(it) }.toMutableList()
            buildList {
                while (queues.isNotEmpty()) {
                    queues.forEach { add(it.removeFirst()) }
                    queues.removeAll { it.isEmpty() }
                }
            }
        }
    }
}
