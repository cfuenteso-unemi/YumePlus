/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.library

import android.content.Context
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.GridView
import dev.asfakul.yumeiro.ui.components.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.ui.components.YuMenu
import dev.asfakul.yumeiro.ui.components.YuMenuItem
import dev.asfakul.yumeiro.ui.theme.GlassFill
import dev.asfakul.yumeiro.ui.theme.LocalMtPalette
import dev.asfakul.yumeiro.ui.theme.TextPrimary
import dev.asfakul.yumeiro.ui.theme.TextTertiary
import dev.asfakul.yumeiro.ui.theme.yuRound

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * r36 B6 + B12 (#62): one layout choice for the Library (Video tab) and Reading shelves, the same sheet on both
 * (AnymeX and Zangetsu let you pick grid columns and a card style; here: posters per row 2 to 5, standard /
 * compact / poster-only cards, and vertical grid or horizontal shelves). Each page keeps its own pick.
 */
object ShelfLayout {
    enum class Page(val key: String) { LIBRARY("library"), READING("reading") }
    enum class Card(val key: String) { STANDARD("standard"), COMPACT("compact"), POSTER("poster") }
    enum class Scroll(val key: String) { VERTICAL("vertical"), HORIZONTAL("horizontal") }

    data class Spec(val columns: Int, val card: Card, val scroll: Scroll)

    /** r39 item 35: 2 to 5 posters per row. */
    val COLUMNS = listOf(2, 3, 4, 5)

    /** #62-12 ("make it downward scroll not side scroll"): both pages open as a vertical grid of 3 standard posters. */
    @Suppress("UNUSED_PARAMETER") fun defaults(page: Page) = Spec(3, Card.STANDARD, Scroll.VERTICAL)

    fun encode(s: Spec): String = "c=${s.columns};k=${s.card.key};s=${s.scroll.key}"

    fun decode(page: Page, raw: String?): Spec {
        val d = defaults(page)
        if (raw.isNullOrBlank()) return d
        val m = raw.split(';').mapNotNull { p -> p.split('=', limit = 2).takeIf { it.size == 2 }?.let { it[0] to it[1] } }.toMap()
        val cols = m["c"]?.toIntOrNull()?.takeIf { it in COLUMNS } ?: d.columns
        val card = Card.entries.firstOrNull { it.key == m["k"] } ?: d.card
        val scroll = Scroll.entries.firstOrNull { it.key == m["s"] } ?: d.scroll
        return Spec(cols, card, scroll)
    }

    /** Width of one poster when [columns] fit in [available] with [gap] between them (shelves use it too). */
    fun posterWidth(available: Dp, columns: Int, gap: Dp): Dp {
        val c = columns.coerceAtLeast(1)
        return ((available - gap * (c - 1)) / c).coerceAtLeast(56.dp)
    }

    private const val PREFS = "shelf_layout"
    private val flows = Page.entries.associateWith { MutableStateFlow(defaults(it)) }
    @Volatile private var loaded = false

    fun state(page: Page): StateFlow<Spec> = flows.getValue(page).asStateFlow()

    fun init(context: Context) {
        if (loaded) return
        val sp = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        Page.entries.forEach { p -> flows.getValue(p).value = decode(p, sp.getString(p.key, null)) }
        loaded = true
    }

    fun resetForTests() { loaded = false; Page.entries.forEach { flows.getValue(it).value = defaults(it) } }

    fun set(context: Context, page: Page, spec: Spec) {
        flows.getValue(page).value = spec
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(page.key, encode(spec)).apply()
    }
}

@Composable
internal fun rememberShelfLayout(page: ShelfLayout.Page): ShelfLayout.Spec {
    val ctx = LocalContext.current
    remember(ctx) { ShelfLayout.init(ctx); ctx }
    val spec by ShelfLayout.state(page).collectAsState()
    return spec
}

/** The grid icon at the top right of Library and Reading; opens the layout sheet. */
@Composable
internal fun ShelfLayoutButton(page: ShelfLayout.Page, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val spec = rememberShelfLayout(page)
    var open by remember { mutableStateOf(false) }
    IconButton(onClick = { open = true }, modifier = modifier.testTag("shelf_layout_open")) {
        Icon(Icons.Default.GridView, tr(R.string.layout, "Layout"), tint = TextPrimary)
    }
    YuMenu(expanded = open, onDismissRequest = { open = false }, title = tr(R.string.layout, "Layout")) {
        @Composable fun option(label: String, on: Boolean, tag: String, pick: () -> Unit) = YuMenuItem(
            text = { Text(label) },
            trailingIcon = if (on) ({ Icon(Icons.Default.Check, null, tint = LocalMtPalette.current.accent) }) else null,
            onClick = pick, modifier = Modifier.semantics { selected = on }.testTag(tag),
        )
        @Composable fun header(label: String) = Text(
            label, color = TextTertiary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 12.dp, bottom = 2.dp),
        )
        header(tr(R.string.shelf_poster_size, "Poster size"))
        ShelfLayout.COLUMNS.forEach { c ->
            option(tr(R.string.shelf_per_row, "%1\$s per row", c), spec.columns == c, "shelf_cols_$c") { ShelfLayout.set(ctx, page, spec.copy(columns = c)) }
        }
        header(tr(R.string.shelf_card_style, "Card style"))
        option(tr(R.string.shelf_card_standard, "Standard"), spec.card == ShelfLayout.Card.STANDARD, "shelf_card_standard") { ShelfLayout.set(ctx, page, spec.copy(card = ShelfLayout.Card.STANDARD)) }
        option(tr(R.string.shelf_card_compact, "Compact"), spec.card == ShelfLayout.Card.COMPACT, "shelf_card_compact") { ShelfLayout.set(ctx, page, spec.copy(card = ShelfLayout.Card.COMPACT)) }
        option(tr(R.string.shelf_card_poster, "Poster only"), spec.card == ShelfLayout.Card.POSTER, "shelf_card_poster") { ShelfLayout.set(ctx, page, spec.copy(card = ShelfLayout.Card.POSTER)) }
        header(tr(R.string.shelf_scroll, "Scroll"))
        option(tr(R.string.shelf_scroll_vertical, "Vertical grid"), spec.scroll == ShelfLayout.Scroll.VERTICAL, "shelf_scroll_vertical") { ShelfLayout.set(ctx, page, spec.copy(scroll = ShelfLayout.Scroll.VERTICAL)) }
        option(tr(R.string.shelf_scroll_horizontal, "Horizontal shelves"), spec.scroll == ShelfLayout.Scroll.HORIZONTAL, "shelf_scroll_horizontal") { ShelfLayout.set(ctx, page, spec.copy(scroll = ShelfLayout.Scroll.HORIZONTAL)) }
    }
}

/**
 * One poster card for both pages. Standard: cover, two-line title, note. Compact: cover, one-line title, tighter.
 * Poster only: the cover alone (the title stays readable to TalkBack).
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun ShelfCard(
    title: String, note: String?, card: ShelfLayout.Card, tag: String, modifier: Modifier = Modifier,
    width: Dp? = null, onLongClick: (() -> Unit)? = null, onClick: () -> Unit, cover: @Composable () -> Unit,
) {
    val compact = card == ShelfLayout.Card.COMPACT
    val posterOnly = card == ShelfLayout.Card.POSTER
    val r = if (compact || posterOnly) 10 else 14
    Column(
        (if (width != null) modifier.width(width) else modifier.fillMaxWidth()).clip(yuRound(r))
            .combinedClickable(role = Role.Button, onClickLabel = title, onLongClick = onLongClick, onClick = onClick)
            .padding(bottom = if (posterOnly) 0.dp else if (compact) 4.dp else 10.dp).testTag(tag),
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(0.7f).shadow(if (width != null) 4.dp else 0.dp, yuRound(r)).clip(yuRound(r)).background(GlassFill)) { cover() }
        if (!posterOnly) {
            Spacer(Modifier.height(if (compact) 4.dp else 6.dp))
            Text(
                title, color = TextPrimary, fontSize = if (compact) 11.sp else 12.sp, fontWeight = FontWeight.Medium,
                maxLines = if (compact) 1 else 2, overflow = TextOverflow.Ellipsis, lineHeight = 15.sp,
            )
            if (!compact) note?.takeIf { it.isNotBlank() }?.let { Text(it, color = TextTertiary, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
    }
}

/** Gap between posters for a [card] style. */
internal fun shelfGap(card: ShelfLayout.Card): Dp = when (card) { ShelfLayout.Card.STANDARD -> 10.dp; else -> 8.dp }

/** On wide screens (tablets, TV) the pick counts per half width, so posters keep a phone-like size. */
fun ShelfLayout.effectiveColumns(columns: Int, available: Dp): Int = if (available >= 600.dp) columns * 2 else columns

/** A horizontal shelf shows [columns] posters plus a peek of the next one, so it reads as scrollable. */
fun ShelfLayout.shelfPosterWidth(available: Dp, columns: Int, gap: Dp): Dp =
    ((available - gap * columns) / (columns + 0.35f)).coerceAtLeast(56.dp)

/** Vertical grid rows of [list], [columns] per row (the last row keeps the same poster size). */
internal fun <T> androidx.compose.foundation.lazy.LazyListScope.shelfGrid(
    list: List<T>, columns: Int, gap: Dp, keyPrefix: String, key: (T) -> String,
    /** Tag on the first row (a grid without a header item still has its section tag). */
    firstRowTag: String? = null,
    content: @Composable (T) -> Unit,
) {
    val cols = columns.coerceAtLeast(1)
    // Anchor each row to its first title. Only materialize cells requested by LazyColumn.
    items(
        count = (list.size + cols - 1) / cols,
        key = { row -> keyPrefix + key(list[row * cols]) },
        contentType = { "shelf_grid_$cols" },
    ) { row ->
        val m = if (firstRowTag != null && row == 0) Modifier.fillMaxWidth().testTag(firstRowTag) else Modifier.fillMaxWidth()
        androidx.compose.foundation.layout.Row(m, horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(gap)) {
            val start = row * cols
            val end = minOf(start + cols, list.size)
            for (index in start until end) {
                val entry = list[index]
                androidx.compose.runtime.key(key(entry)) {
                    Box(Modifier.weight(1f)) { content(entry) }
                }
            }
            repeat(cols - (end - start)) { Spacer(Modifier.weight(1f)) }
        }
    }
}
