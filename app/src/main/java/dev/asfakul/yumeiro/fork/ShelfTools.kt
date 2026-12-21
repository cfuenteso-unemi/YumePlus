/*
 * Yumeiro — Copyright (C) 2026 siamform
 * forkbycarl changes (2026-12-12): search, sort and filters for the Reading shelf (like Chimahon / Mihon).
 * Licensed under the GNU General Public License v3.0 or later.
 */
package dev.asfakul.yumeiro.fork

import android.content.Context
import androidx.core.content.edit
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.asfakul.yumeiro.ui.components.FilterPill
import dev.asfakul.yumeiro.ui.components.Icon
import dev.asfakul.yumeiro.ui.components.YuMenu
import dev.asfakul.yumeiro.ui.components.YuMenuItem
import dev.asfakul.yumeiro.ui.components.YuSearchField
import dev.asfakul.yumeiro.ui.theme.SpotifyGreen
import dev.asfakul.yumeiro.ui.theme.TextPrimary
import dev.asfakul.yumeiro.ui.theme.TextTertiary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

enum class ShelfSort(val label: String) {
    TITLE("Alfabéticamente"),
    TOTAL("Por número de capítulos publicados"),
    LAST_READ("Por última fecha de lectura"),
    CHECKED("Por última comprobación de actualizaciones"),
    REMAINING("Por capítulos restantes"),
    LATEST("Por capítulo más reciente"),
    FETCH_DATE("Por fecha de obtención del capítulo"),
    DATE_ADDED("Por antigüedad en la biblioteca"),
    TRACKER_SCORE("Por puntuación en el servicio de seguimiento"),
    RANDOM("Al azar")
}

enum class ShelfFilter(val label: String) {
    ALL("Todos"), NEW("Con novedades"), STARTED("Empezados"), NOT_STARTED("Sin empezar"), DOWNLOADED("Descargados")
}

/** What one title needs to be searched, sorted and filtered. */
data class ShelfRow(
    val title: String,
    val lastRead: Long = 0,
    val latest: Long = 0,
    val fetchedAt: Long = 0,
    val addedAt: Long = 0,
    val trackerScore: Double? = null,
    val checked: Long = 0,
    val total: Int = 0,
    val remaining: Int = 0,
    val started: Boolean = false,
    val hasNew: Boolean = false,
    val downloaded: Boolean = false,
)

/** Update-worker checkpoints for manga and novels, plus the discovered chapter history. */
data class ShelfData(
    val seen: Map<String, JSONObject> = emptyMap(),
    val news: Map<String, List<NewsHistory.Entry>> = emptyMap(),
    val novelSeen: Map<String, JSONObject> = emptyMap(),
    val trackerScores: Map<String, Double> = emptyMap(),
)

@Composable
fun rememberShelfData(): ShelfData {
    val context = LocalContext.current
    val changes by NewsHistory.changes.collectAsState()
    val trackerLinks by dev.asfakul.yumeiro.tracking.mal.MalTrack.links.collectAsState()
    androidx.compose.runtime.LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) { dev.asfakul.yumeiro.tracking.mal.MalTrack.ensureLoaded(context) }
    }
    val data by produceState(ShelfData(), changes) {
        value = withContext(Dispatchers.IO) {
            fun readSeen(path: String): Map<String, JSONObject> = runCatching {
                val o = JSONObject(dev.asfakul.yumeiro.profiles.Profiles.file(context, path).readText())
                o.keys().asSequence().mapNotNull { k -> o.optJSONObject(k)?.let { k to it } }.toMap()
            }.getOrDefault(emptyMap())
            ShelfData(
                seen = readSeen("manga/fork_seen.json"),
                news = NewsHistory.read(context).entries.filter { !it.anime }.groupBy { it.sourceId + "|" + it.url },
                novelSeen = readSeen("novel/fork_seen.json"),
            )
        }
    }
    return remember(data, trackerLinks) {
        data.copy(trackerScores = trackerLinks.values.filter { it.manga && (it.score > 0) }
            .associateBy({ it.key.removePrefix("m:") }, { it.score.toDouble() }))
    }
}

class ShelfTools internal constructor(context: Context, private val id: String) {
    private val prefs = context.getSharedPreferences("fork_shelf", Context.MODE_PRIVATE)
    var sort by mutableStateOf(
        ShelfSort.entries.firstOrNull { it.name == prefs.getString("${id}_sort", null) }
            ?.takeUnless { it == ShelfSort.TRACKER_SCORE } ?: ShelfSort.TITLE,
    )
        private set
    var reversed by mutableStateOf(prefs.getBoolean("${id}_rev", false))
        private set
    var filter by mutableStateOf(ShelfFilter.ALL)
    var query by mutableStateOf("")
    var searching by mutableStateOf(false)
    private var seed by mutableStateOf(1)

    /** Picking the current order again turns it round (or shuffles again). */
    fun pick(s: ShelfSort) {
        if (s == sort) { if (s == ShelfSort.RANDOM) seed++ else reversed = !reversed } else { sort = s; reversed = false }
        prefs.edit {
            putString("${id}_sort", sort.name)
            putBoolean("${id}_rev", reversed)
        }
    }

    fun <T> apply(list: List<T>, row: (T) -> ShelfRow): List<T> {
        val words = query.trim()
        val rows = list.map { it to row(it) }.filter { (_, r) ->
            (words.isEmpty() || r.title.contains(words, ignoreCase = true)) && when (filter) {
                ShelfFilter.ALL -> true
                ShelfFilter.NEW -> r.hasNew
                ShelfFilter.STARTED -> r.started
                ShelfFilter.NOT_STARTED -> !r.started
                ShelfFilter.DOWNLOADED -> r.downloaded
            }
        }
        // Names go A→Z; dates and counts go biggest first.
        val order: Comparator<Pair<T, ShelfRow>> = when (sort) {
            ShelfSort.TITLE -> compareBy { it.second.title.lowercase() }
            ShelfSort.TOTAL -> compareByDescending { it.second.total }
            ShelfSort.LAST_READ -> compareByDescending { it.second.lastRead }
            ShelfSort.CHECKED -> compareByDescending { it.second.checked }
            ShelfSort.REMAINING -> compareByDescending { it.second.remaining }
            ShelfSort.LATEST -> compareByDescending { it.second.latest }
            ShelfSort.FETCH_DATE -> compareByDescending { it.second.fetchedAt }
            ShelfSort.DATE_ADDED -> compareByDescending { it.second.addedAt }
            ShelfSort.TRACKER_SCORE -> compareByDescending { it.second.trackerScore ?: Double.NEGATIVE_INFINITY }
            ShelfSort.RANDOM -> return rows.shuffled(kotlin.random.Random(seed)).map { it.first }
        }
        val sorted = rows.sortedWith(order)
        return (if (reversed) sorted.asReversed() else sorted).map { it.first }
    }
}

@Composable
fun rememberShelfTools(id: String): ShelfTools {
    val context = LocalContext.current
    return remember(id) { ShelfTools(context.applicationContext, id) }
}

@Composable
fun ShelfToolsBar(
    tools: ShelfTools, count: Int, sorts: List<ShelfSort>,
    onSelect: (() -> Unit)? = null, onCalendar: (() -> Unit)? = null,
    // forkbycarl LIB-MENU: Chimahon's library ⋮ (update library / category, open a random title, edit categories).
    updateLabel: String = "Actualizar biblioteca", onRandom: (() -> Unit)? = null, onEditCategories: (() -> Unit)? = null,
    onUpdate: () -> Unit,
) {
    var menu by rememberSaveable { mutableStateOf(false) }
    var more by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().testTag("fork_shelf_tools")) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "$count títulos · ${tools.sort.label}" + if (tools.reversed) " (invertido)" else "",
                color = TextTertiary, fontSize = 12.sp, maxLines = 1, modifier = Modifier.weight(1f),
            )
            IconButton(onClick = { if (tools.searching) tools.query = ""; tools.searching = !tools.searching }) {
                Icon(Icons.Filled.Search, "Buscar", tint = if (tools.searching) SpotifyGreen else TextPrimary)
            }
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.AutoMirrored.Filled.Sort, "Ordenar", tint = TextPrimary) }
                YuMenu(menu, onDismissRequest = { menu = false }) {
                    sorts.forEach { s ->
                        YuMenuItem(text = { Text((if (s == tools.sort) "✓ " else "") + s.label) }, onClick = { tools.pick(s); menu = false })
                    }
                }
            }
            onCalendar?.let { IconButton(onClick = it) { Icon(Icons.Filled.CalendarMonth, "Calendario de capítulos", tint = TextPrimary) } }
            onSelect?.let { IconButton(onClick = it) { Icon(Icons.Filled.Checklist, "Seleccionar varios", tint = TextPrimary) } }
            if (onRandom == null && onEditCategories == null) {
                IconButton(onClick = onUpdate) { Icon(Icons.Filled.Refresh, updateLabel, tint = TextPrimary) }
            } else Box {
                IconButton(onClick = { more = true }, modifier = Modifier.testTag("fork_shelf_more")) { Icon(Icons.Filled.MoreVert, "Más opciones", tint = TextPrimary) }
                YuMenu(more, onDismissRequest = { more = false }) {
                    YuMenuItem(text = { Text(updateLabel) }, onClick = { more = false; onUpdate() }, leadingIcon = { Icon(Icons.Filled.Refresh, null) })
                    onRandom?.let { r -> YuMenuItem(text = { Text("Abrir al azar") }, onClick = { more = false; r() }, leadingIcon = { Icon(Icons.Filled.Shuffle, null) }) }
                    onEditCategories?.let { c -> YuMenuItem(text = { Text("Editar categorías") }, onClick = { more = false; c() }, leadingIcon = { Icon(Icons.Filled.Edit, null) }) }
                }
            }
        }
        if (tools.searching) YuSearchField(tools.query, { tools.query = it }, "Buscar en tu biblioteca", "fork_shelf_search", Modifier.padding(bottom = 6.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ShelfFilter.entries.forEach { f -> FilterPill(f.label, tools.filter == f, { tools.filter = f }) }
        }
    }
}
