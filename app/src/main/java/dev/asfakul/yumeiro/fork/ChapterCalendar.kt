/*
 * Yumeiro — Copyright (C) 2026 siamform
 * forkbycarl changes (2026-12-13): calendar of the next manga chapters, estimated from each title's own pace.
 * Licensed under the GNU General Public License v3.0 or later.
 */
package dev.asfakul.yumeiro.fork

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.asfakul.yumeiro.sources.manga.MangaLibrary
import dev.asfakul.yumeiro.ui.components.YuSheet
import dev.asfakul.yumeiro.ui.screens.manga.MangaCoverImage
import dev.asfakul.yumeiro.ui.theme.SpotifyGreen
import dev.asfakul.yumeiro.ui.theme.TextPrimary
import dev.asfakul.yumeiro.ui.theme.TextSecondary
import dev.asfakul.yumeiro.ui.theme.TextTertiary
import dev.asfakul.yumeiro.ui.theme.yuRound
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import org.json.JSONObject

/** Guesses the day of the next chapter from the days the last chapters came out (median gap between them). */
object ChapterCalendar {
    private const val DAY = 86_400_000L

    /** [day] is a local day number (days since 1970), [everyDays] the usual gap, [late] the chapter was expected earlier. */
    data class Prediction(val day: Long, val everyDays: Int, val late: Boolean)

    class Dated(val entry: MangaLibrary.Entry, val prediction: Prediction)

    fun localDay(ms: Long): Long = (ms + TimeZone.getDefault().getOffset(ms)) / DAY

    /**
     * Needs 3 different days. A title more than two gaps late is taken as paused and gets no date.
     * Pure, so it can be tested.
     */
    fun predict(dates: List<Long>, today: Long): Prediction? {
        val days = dates.filter { it > 0 }.map(::localDay).distinct().sortedDescending().take(11)
        if (days.size < 3) return null
        val gaps = days.zipWithNext { a, b -> (a - b).toInt() }.sorted()
        val every = gaps[gaps.size / 2].coerceIn(1, 90)
        val expected = days.first() + every
        return when {
            expected >= today -> Prediction(expected, every, false)
            today - expected <= 2L * every -> Prediction(today, every, true)
            else -> null
        }
    }

    /** The saved dates of a title in the update file ("dates" of fork_seen.json). */
    fun datesOf(seen: JSONObject?): List<Long> {
        val a = seen?.optJSONArray("dates") ?: return emptyList()
        return (0 until a.length()).map { a.optLong(it) }
    }

    fun rows(entries: List<MangaLibrary.Entry>, seen: Map<String, JSONObject>, now: Long = System.currentTimeMillis()): List<Dated> {
        val today = localDay(now)
        return entries.mapNotNull { e -> predict(datesOf(seen[e.key]), today)?.let { Dated(e, it) } }
            .sortedWith(compareBy<Dated> { it.prediction.day }.thenBy { it.entry.title.lowercase() })
    }

    fun label(day: Long, today: Long): String = when (day - today) {
        0L -> "Hoy"
        1L -> "Mañana"
        else -> SimpleDateFormat("EEEE d 'de' MMMM", Locale.forLanguageTag("es")).apply { timeZone = TimeZone.getTimeZone("UTC") }
            .format(Date(day * DAY)).replaceFirstChar { it.uppercase() }
    }
}

/** Next chapters of the saved manga, by day. Tap a title to open it. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun ChapterCalendarSheet(
    entries: List<MangaLibrary.Entry>, seen: Map<String, JSONObject>,
    onOpen: (MangaLibrary.Entry) -> Unit, onDismiss: () -> Unit,
) {
    val rows = remember(entries, seen) { ChapterCalendar.rows(entries, seen) }
    val today = remember { ChapterCalendar.localDay(System.currentTimeMillis()) }
    YuSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 20.dp)) {
            Text("Calendario de capítulos", color = TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Text(
                "Fecha estimada según el ritmo al que sale cada manga. Es una aproximación.",
                color = TextSecondary, fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp, bottom = 10.dp),
            )
            if (rows.isEmpty()) {
                Text(
                    "Todavía no hay datos. Actualiza la biblioteca; hacen falta al menos 3 capítulos con fecha por manga.",
                    color = TextTertiary, fontSize = 13.sp, modifier = Modifier.padding(vertical = 16.dp),
                )
            } else {
                val groups = rows.groupBy { it.prediction.day }.toList()
                LazyColumn(Modifier.heightIn(max = 480.dp).testTag("fork_calendar")) {
                    groups.forEach { (day, list) ->
                        item(key = "h$day") {
                            Text(
                                ChapterCalendar.label(day, today), color = SpotifyGreen, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(top = 10.dp, bottom = 4.dp),
                            )
                        }
                        items(list, key = { "r" + it.entry.key }) { r ->
                            Row(
                                Modifier.fillMaxWidth().clip(yuRound(10)).clickable { onOpen(r.entry) }.padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                MangaCoverImage(r.entry.providerId, r.entry.cover, Modifier.size(40.dp, 56.dp).clip(yuRound(8)))
                                Spacer(Modifier.width(10.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(r.entry.title, color = TextPrimary, fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    val every = if (r.prediction.everyDays == 1) "Cada día" else "Cada ~${r.prediction.everyDays} días"
                                    Text(
                                        every + if (r.prediction.late) " · atrasado" else "",
                                        color = TextTertiary, fontSize = 11.sp,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

