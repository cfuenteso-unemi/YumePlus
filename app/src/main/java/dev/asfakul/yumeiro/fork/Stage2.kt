package dev.asfakul.yumeiro.fork

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.platform.LocalContext
import dev.asfakul.yumeiro.sources.manga.MangaChapter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext

/** Entries of Novedades not looked at yet: the number on the bar icon. */
object NewsBadge {
    private val opened = MutableStateFlow(0)
    private fun prefs(c: Context) = c.getSharedPreferences("fork_badge", Context.MODE_PRIVATE)

    fun markSeen(c: Context) {
        prefs(c).edit().putStringSet("seen", NewsHistory.read(c).entries.map { it.id }.toSet()).apply()
        opened.value++
    }

    @Composable
    fun count(): Int {
        val context = LocalContext.current
        val news by NewsHistory.changes.collectAsState()
        val looked by opened.collectAsState()
        val n by produceState(0, news, looked) {
            value = withContext(Dispatchers.IO) {
                val seen = prefs(context).getStringSet("seen", emptySet()).orEmpty()
                NewsHistory.read(context).entries.count { it.id !in seen }
            }
        }
        return n
    }
}

/** One copy of each chapter number when the reader moves on: the current group's if it has it. */
object SkipDuplicates {
    fun get(c: Context) = c.getSharedPreferences("fork_reader", Context.MODE_PRIVATE).getBoolean("skip_duplicates", true)
    fun set(c: Context, on: Boolean) = c.getSharedPreferences("fork_reader", Context.MODE_PRIVATE).edit().putBoolean("skip_duplicates", on).apply()

    fun filter(chapters: List<MangaChapter>, currentUrl: String): List<MangaChapter> {
        val current = chapters.firstOrNull { it.url == currentUrl }
        val keep = chapters.groupBy { if (it.number < 0) it.url else it.number.toString() }.values.map { same ->
            same.firstOrNull { it.url == currentUrl }
                ?: same.firstOrNull { it.scanlator == current?.scanlator }
                ?: same.first()
        }.mapTo(HashSet()) { it.url }
        return chapters.filter { it.url in keep }
    }
}
