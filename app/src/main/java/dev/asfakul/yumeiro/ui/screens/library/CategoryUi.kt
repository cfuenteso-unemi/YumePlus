/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.library

import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import dev.asfakul.yumeiro.ui.components.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.library.LibraryCategories
import dev.asfakul.yumeiro.library.LibraryCategories.Builtin
import dev.asfakul.yumeiro.library.LibraryCategories.Domain
import dev.asfakul.yumeiro.ui.components.TsukiDialog
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.composed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import dev.asfakul.yumeiro.ui.theme.DarkOutline
import dev.asfakul.yumeiro.ui.theme.SpotifyGreen
import dev.asfakul.yumeiro.ui.theme.TextPrimary
import dev.asfakul.yumeiro.ui.theme.TextSecondary
import dev.asfakul.yumeiro.ui.theme.TextTertiary

/*
 * Category tabs for video, manga and novel libraries, plus shared edit and Set categories sheets.
 */

/** The name a person reads for [c] on [domain]: their own name, else the default's. */
fun categoryLabel(domain: Domain, c: LibraryCategories.Category): String = c.name ?: when (c.builtin) {
    Builtin.FAVORITES -> tr(R.string.favorites, "Favorites")
    Builtin.WATCHING -> if (domain != Domain.VIDEO) tr(R.string.reading, "Reading") else tr(R.string.watching, "Watching")
    Builtin.COMPLETED -> tr(R.string.lc_completed, "Completed")
    Builtin.ON_HOLD -> tr(R.string.lc_on_hold, "On Hold")
    Builtin.PLANNING -> if (domain != Domain.VIDEO) tr(R.string.lc_plan_to_read, "Plan to Read") else tr(R.string.lc_plan_to_watch, "Planning to Watch")
    Builtin.DROPPED -> tr(R.string.lc_dropped, "Dropped")
    null -> c.id
}

/** All, then every category with its count, then the edit button. [selected] null = All. */
@Composable
internal fun CategoryTabsRow(
    domain: Domain, data: LibraryCategories.Data, counts: Map<String, Int>, total: Int,
    selected: String?, onSelect: (String?) -> Unit, onEdit: () -> Unit, modifier: Modifier = Modifier,
) {
    val tag = "lib_cat_" + domain.name.lowercase()
    val selectedIndex = if (selected == null) {
        if (data.showAll) 0 else -1
    } else {
        data.visible.indexOfFirst { it.id == selected }.let { index ->
            if (index < 0 || !data.showAll) index else index + 1
        }
    }
    val tabScroll = androidx.compose.foundation.lazy.rememberLazyListState(
        initialFirstVisibleItemIndex = selectedIndex.coerceAtLeast(0),
    )
    androidx.compose.runtime.LaunchedEffect(selectedIndex, data.visible, data.showAll) {
        val count = data.visible.size + if (data.showAll) 1 else 0
        if (selectedIndex !in 0 until count) return@LaunchedEffect
        val layout = tabScroll.layoutInfo
        val visible = layout.visibleItemsInfo.any {
            it.index == selectedIndex && it.offset >= layout.viewportStartOffset &&
                it.offset + it.size <= layout.viewportEndOffset
        }
        if (!visible) tabScroll.animateScrollToItem(selectedIndex)
    }
    val motion = onSelect as? CategorySelection
    Row(modifier.fillMaxWidth().testTag(tag), verticalAlignment = Alignment.CenterVertically) {
        LazyRow(Modifier.weight(1f).selectableGroup().testTag("${tag}_tabs"), state = tabScroll, contentPadding = PaddingValues(end = 4.dp)) {
            if (data.showAll) item("all") {
                LibraryCategoryTab(tr(R.string.all, "All"), total, selected == null, "${tag}_all", motion, -selectedIndex) { onSelect(null) }
            }
            items(data.visible, key = { it.id }) { c ->
                LibraryCategoryTab(categoryLabel(domain, c), counts[c.id] ?: 0, selected == c.id, "${tag}_${c.id}", motion, data.visible.indexOf(c) + (if (data.showAll) 1 else 0) - selectedIndex) { onSelect(c.id) }
            }
        }
        IconButton(onClick = onEdit, modifier = Modifier.testTag("${tag}_edit")) {
            Icon(Icons.Default.Edit, tr(R.string.lc_edit_categories, "Edit categories"), tint = TextSecondary)
        }
    }
}

@Composable
private fun LibraryCategoryTab(label: String, count: Int, selected: Boolean, tag: String, motion: CategorySelection?, distance: Int, onClick: () -> Unit) {
    Column(
        Modifier.selectable(selected, role = Role.Tab, onClick = onClick).testTag(tag),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(
            Modifier.heightIn(min = 48.dp).padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(label, color = if (selected) SpotifyGreen else TextPrimary, maxLines = 1)
            Text(count.toString(), color = TextSecondary, fontSize = 11.sp)
        }
        val accent = SpotifyGreen
        Spacer(Modifier.width(24.dp).height(3.dp).graphicsLayer {
            alpha = (1f - kotlin.math.abs(distance - (motion?.progress ?: 0f))).coerceIn(0f, 1f)
        }.background(accent))
    }
}

internal fun Modifier.categorySwipe(data: LibraryCategories.Data, selected: String?, enabled: Boolean = true, onSelect: (String?) -> Unit): Modifier = composed {
    val tabs = buildList<String?> {
        if (data.showAll) add(null)
        data.visible.forEach { add(it.id) }
    }
    val index = tabs.indexOf(data.tabFor(selected))
    val pick by rememberUpdatedState(onSelect)
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val slide = remember { androidx.compose.animation.core.Animatable(0f) }
    var last by remember { mutableStateOf(index) }
    var drag by remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    androidx.compose.runtime.LaunchedEffect(index) {
        val direction = index.compareTo(last) * if (rtl) -1 else 1
        last = index
        if (direction != 0) {
            slide.snapTo(direction * .32f)
            slide.animateTo(0f, androidx.compose.animation.core.tween(220))
        }
    }
    if (!enabled || tabs.size < 2 || index < 0) this else graphicsLayer { translationX = drag + slide.value * size.width }.pointerInput(tabs, index, rtl) {
        var distance = 0f
        detectHorizontalDragGestures(
            onDragStart = { distance = 0f },
            onHorizontalDrag = { change, amount ->
                change.consume()
                distance += amount
                drag = distance.coerceIn(-size.width * .35f, size.width * .35f)
                (pick as? CategorySelection)?.progress = ((if (rtl) distance else -distance) / 96.dp.toPx()).coerceIn(-1f, 1f)
            },
            onDragCancel = { drag = 0f; (pick as? CategorySelection)?.progress = 0f },
            onDragEnd = {
                drag = 0f
                (pick as? CategorySelection)?.progress = 0f
                if (kotlin.math.abs(distance) >= 48.dp.toPx()) {
                    val forward = (distance < 0f) != rtl
                    val next = index + if (forward) 1 else -1
                    if (next in tabs.indices) pick(tabs[next])
                }
            },
        )
    }
}

/** Empty state of one category. */
@Composable
internal fun CategoryEmpty(modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().padding(vertical = 18.dp).testTag("lib_cat_empty"), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(tr(R.string.lc_empty, "Nothing in this category yet"), color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
        Text(tr(R.string.lc_empty_hint, "Long-press a title to put it in a category."), color = TextSecondary, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
    }
}

private fun problemText(p: LibraryCategories.Problem): String = when (p) {
    LibraryCategories.Problem.BLANK -> ""
    LibraryCategories.Problem.TOO_LONG -> tr(R.string.lc_too_long, "Use up to %1\$d characters", LibraryCategories.MAX_NAME)
    LibraryCategories.Problem.TAKEN -> tr(R.string.lc_taken, "A category with this name already exists")
    LibraryCategories.Problem.TOO_MANY -> tr(R.string.lc_too_many, "You can have up to %1\$d categories of your own", LibraryCategories.MAX_CUSTOM)
}

/** Name dialog for New category and Rename. */
@Composable
private fun CategoryNameDialog(title: String, initial: String, problem: (String) -> LibraryCategories.Problem?, onDismiss: () -> Unit, onDone: (String) -> Unit) {
    var name by remember { mutableStateOf(initial) }
    val p = problem(name)
    TsukiDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = TextPrimary) },
        text = {
            Column {
                OutlinedTextField(
                    value = name, onValueChange = { name = it.take(LibraryCategories.MAX_NAME + 10) }, singleLine = true,
                    placeholder = { Text(tr(R.string.lc_name, "Category name"), color = TextTertiary) },
                    isError = p != null && p != LibraryCategories.Problem.BLANK,
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = SpotifyGreen, unfocusedBorderColor = DarkOutline, focusedTextColor = TextPrimary, unfocusedTextColor = TextPrimary),
                    modifier = Modifier.fillMaxWidth().testTag("lib_cat_name_input"),
                )
                if (p != null && p != LibraryCategories.Problem.BLANK) Text(problemText(p), color = MaterialTheme.colorScheme.error, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp).testTag("lib_cat_name_problem"))
            }
        },
        confirmButton = {
            TextButton(onClick = { onDone(name.trim()) }, enabled = p == null, modifier = Modifier.testTag("lib_cat_name_ok")) {
                Text(tr(R.string.save, "Save"), color = if (p == null) SpotifyGreen else TextTertiary, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr(R.string.cancel, "Cancel"), color = TextSecondary) } },
    )
}

/** Edit categories: new, rename, move up / down, delete (own categories only; their titles stay). */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
internal fun CategoryEditSheet(domain: Domain, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val data by LibraryCategories.Store.state(domain).collectAsState()
    val label = { c: LibraryCategories.Category -> categoryLabel(domain, c) }
    var naming by remember { mutableStateOf<LibraryCategories.Category?>(null) }
    var creating by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<LibraryCategories.Category?>(null) }
    var removing by remember { mutableStateOf<String?>(null) }
    dev.asfakul.yumeiro.ui.components.YuSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 20.dp).testTag("lib_cat_edit_sheet")) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(tr(R.string.lc_edit_categories, "Edit categories"), style = MaterialTheme.typography.titleMedium, color = TextPrimary, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                TextButton(onClick = { creating = true }, modifier = Modifier.testTag("lib_cat_new")) {
                    Icon(Icons.Default.Add, null, tint = SpotifyGreen, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(4.dp))
                    Text(tr(R.string.lc_new, "New category"), color = SpotifyGreen, fontWeight = FontWeight.SemiBold)
                }
            }
            Column(Modifier.verticalScroll(rememberScrollState())) {
                // r44 #85 (issue: "make all categories removable"): All and the defaults can be removed too.
                if (data.showAll) Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).testTag("lib_cat_row_all"), verticalAlignment = Alignment.CenterVertically) {
                    Text(tr(R.string.all, "All"), color = TextPrimary, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    RemoveTabButton(data.canRemove(LibraryCategories.ALL), "all") { removing = LibraryCategories.ALL }
                }
                Text(tr(R.string.plus_default_category, "Check a custom category to use it by default"), color = TextSecondary, fontSize = 12.sp)
                data.visible.forEachIndexed { i, c ->
                    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).testTag("lib_cat_row_${c.id}"), verticalAlignment = Alignment.CenterVertically) {
                        if (c.builtin == null) Checkbox(data.defaultId == c.id, { checked ->
                            LibraryCategories.Store.update(context, domain) { it.copy(defaultId = if (checked) c.id else null) }
                        })
                        Text(label(c), color = TextPrimary, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        IconButton(onClick = { naming = c }, modifier = Modifier.testTag("lib_cat_rename_${c.id}")) { Icon(Icons.Default.Edit, tr(R.string.rename, "Rename"), tint = TextSecondary) }
                        IconButton(onClick = { LibraryCategories.Store.update(context, domain) { it.move(c.id, -1) } }, enabled = i > 0, modifier = Modifier.testTag("lib_cat_up_${c.id}")) {
                            Icon(Icons.Default.KeyboardArrowUp, tr(R.string.move_up, "Move up"), tint = if (i > 0) TextSecondary else TextTertiary.copy(alpha = 0.4f))
                        }
                        IconButton(onClick = { LibraryCategories.Store.update(context, domain) { it.move(c.id, 1) } }, enabled = i < data.visible.lastIndex, modifier = Modifier.testTag("lib_cat_down_${c.id}")) {
                            Icon(Icons.Default.KeyboardArrowDown, tr(R.string.move_down, "Move down"), tint = if (i < data.visible.lastIndex) TextSecondary else TextTertiary.copy(alpha = 0.4f))
                        }
                        if (c.builtin == null) IconButton(onClick = { deleting = c }, enabled = data.canRemove(c.id), modifier = Modifier.testTag("lib_cat_delete_${c.id}")) {
                            Icon(Icons.Default.Delete, tr(R.string.delete, "Delete"), tint = if (data.canRemove(c.id)) TextSecondary else TextTertiary.copy(alpha = 0.4f))
                        } else RemoveTabButton(data.canRemove(c.id), c.id) { removing = c.id }
                    }
                }
                if (data.hidden.isNotEmpty()) TextButton(onClick = { LibraryCategories.Store.update(context, domain) { it.restoreRemoved() } }, modifier = Modifier.padding(top = 4.dp).testTag("lib_cat_restore")) {
                    Text(tr(R.string.r44_cat_restore, "Bring back removed categories (%1\$d)", data.hidden.size), color = SpotifyGreen, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
    if (creating) CategoryNameDialog(tr(R.string.lc_new, "New category"), "", { data.problem(it, label) }, { creating = false }) { n ->
        LibraryCategories.Store.update(context, domain) { it.create(n, label).first }; creating = false
    }
    naming?.let { c ->
        CategoryNameDialog(tr(R.string.lc_rename, "Rename category"), label(c), { data.problem(it, label, except = c.id) }, { naming = null }) { n ->
            LibraryCategories.Store.update(context, domain) { it.rename(c.id, n, label) }; naming = null
        }
    }
    removing?.let { id ->
        val name = if (id == LibraryCategories.ALL) tr(R.string.all, "All") else data.categories.firstOrNull { it.id == id }?.let(label) ?: id
        TsukiDialog(
            onDismissRequest = { removing = null },
            title = { Text(tr(R.string.r44_cat_remove_q, "Remove “%1\$s” from the tabs?", name), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = TextPrimary) },
            text = { Text(tr(R.string.r44_cat_remove_note, "Its titles stay in your library. You can bring it back here."), color = TextSecondary) },
            confirmButton = { TextButton(onClick = { LibraryCategories.Store.update(context, domain) { it.removeTab(id) }; removing = null }, modifier = Modifier.testTag("lib_cat_remove_ok")) { Text(tr(R.string.r44_cat_remove, "Remove"), color = SpotifyGreen, fontWeight = FontWeight.Bold) } },
            dismissButton = { TextButton(onClick = { removing = null }) { Text(tr(R.string.cancel, "Cancel"), color = TextSecondary) } },
        )
    }
    deleting?.let { c ->
        TsukiDialog(
            onDismissRequest = { deleting = null },
            title = { Text(tr(R.string.lc_delete_q, "Delete “%1\$s”?", label(c)), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = TextPrimary) },
            text = { Text(tr(R.string.lc_delete_note, "Its titles stay in your library."), color = TextSecondary) },
            confirmButton = { TextButton(onClick = { LibraryCategories.Store.update(context, domain) { it.removeTab(c.id) }; deleting = null }, modifier = Modifier.testTag("lib_cat_delete_ok")) { Text(tr(R.string.delete, "Delete"), color = SpotifyGreen, fontWeight = FontWeight.Bold) } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text(tr(R.string.cancel, "Cancel"), color = TextSecondary) } },
            tone = dev.asfakul.yumeiro.ui.components.DialogTone.DANGER,
        )
    }
}

/**
 * Set categories for one title: a check per category, Save. On Video one status default is kept (the last one
 * ticked replaces the other status), Favorites and own categories add up. [onRemove]: Remove from library.
 */
@Suppress("LongParameterList")
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
internal fun CategoryPickSheet(
    domain: Domain, title: String, initial: Set<String>, onDismiss: () -> Unit, onRemove: (() -> Unit)?,
    // r62 item 28 (allowEmpty): an own title (My titles) stays under All with nothing picked.
    allowEmpty: Boolean = false,
    onSave: (List<String>) -> Unit,
) {
    val data by LibraryCategories.Store.state(domain).collectAsState()
    var editing by remember { mutableStateOf(false) }
    val picked = remember(domain, title) { mutableStateListOf<String>().apply { addAll(data.categories.map { it.id }.filter { it in initial }) } }
    if (editing) {
        CategoryEditSheet(domain) { editing = false }
        return
    }
    fun toggle(id: String) {
        if (id in picked) { picked.remove(id); return }
        // Video: one status (Watching, Completed, ...) at a time; Favorites and own categories add up.
        if (domain == Domain.VIDEO && Builtin.of(id)?.status != null) picked.removeAll { Builtin.of(it)?.status != null }
        picked.add(id)
    }
    dev.asfakul.yumeiro.ui.components.YuSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 20.dp).testTag("lib_cat_pick_sheet")) {
            Text(tr(R.string.lc_set, "Set categories"), style = MaterialTheme.typography.titleMedium, color = TextPrimary, fontWeight = FontWeight.Bold)
            Text(title, color = TextSecondary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp, bottom = 8.dp))
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                // r44 #85: removed categories are not offered (a title's removed status / marks are kept as they are)
                data.visible.forEach { c ->
                    val on = c.id in picked
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = Role.Checkbox) { toggle(c.id) }.testTag("lib_cat_pick_${c.id}"),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(on, { toggle(c.id) }, colors = CheckboxDefaults.colors(checkedColor = SpotifyGreen))
                        Text(categoryLabel(domain, c), color = TextPrimary, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (onRemove != null) TextButton(onClick = { onRemove(); onDismiss() }, modifier = Modifier.testTag("lib_cat_pick_remove")) {
                    Text(tr(R.string.lc_remove, "Remove from library"), color = TextSecondary)
                }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { editing = true }) { Text(tr(R.string.plus_edit, "Edit")) }
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onDismiss) { Text(tr(R.string.cancel, "Cancel")) }
                // Video: an empty pick would leave the title nowhere; Remove from library says that plainly.
                val ok = allowEmpty || domain != Domain.VIDEO || picked.any { id -> data.categories.any { it.id == id } }
                TextButton(onClick = { onSave(picked.filter { id -> data.categories.any { it.id == id } }); onDismiss() }, enabled = ok, modifier = Modifier.testTag("lib_cat_pick_save")) {
                    Text(androidx.compose.ui.res.stringResource(android.R.string.ok), color = if (ok) SpotifyGreen else TextTertiary, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

/** Reading categories for one library, loaded for the current profile. */
@Composable
internal fun readingCategories(domain: Domain): LibraryCategories.Data {
    val context = LocalContext.current
    val profile by dev.asfakul.yumeiro.profiles.Profiles.currentFlow.collectAsState()
    androidx.compose.runtime.LaunchedEffect(profile, domain) {
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching { LibraryCategories.Store.ensureLoaded(context, domain) } }
    }
    return LibraryCategories.Store.state(domain).collectAsState().value
}

/** Category tabs for one reading library over [saved] (keys from [key]). */
internal fun <T> androidx.compose.foundation.lazy.LazyListScope.readingCategoryTabs(
    domain: Domain, data: LibraryCategories.Data, saved: List<T>, key: (T) -> String, selected: String?, onSelect: (String?) -> Unit, onEdit: () -> Unit,
) {
    val counts = HashMap<String, Int>()
    saved.forEach { e -> data.of(key(e)).forEach { counts[it] = (counts[it] ?: 0) + 1 } }
    item(key = "lib_cat_tabs_${domain.name.lowercase()}") { CategoryTabsRow(domain, data, counts, saved.size, selected, onSelect, onEdit) }
}

/** The picked category when still shown, else All (null), else the first shown one (r44 #85). */
internal fun validCategory(data: LibraryCategories.Data, id: String?): String? = data.tabFor(id)

/** r44 #85: takes a default category (or All) off the tabs. */
@Composable
private fun RemoveTabButton(enabled: Boolean, id: String, onClick: () -> Unit) {
    IconButton(onClick = onClick, enabled = enabled, modifier = Modifier.testTag("lib_cat_remove_$id")) {
        Icon(Icons.Default.Close, tr(R.string.r44_cat_remove, "Remove"), tint = if (enabled) TextSecondary else TextTertiary.copy(alpha = 0.4f))
    }
}

/** Reading item keys identify which library owns the title. */
internal fun mangaCategoryKey(e: dev.asfakul.yumeiro.sources.manga.MangaLibrary.Entry) = "m:" + e.key
internal fun novelCategoryKey(e: dev.asfakul.yumeiro.sources.novel.NovelLibrary.Entry) = "n:" + e.key

/**
 * Q4 (r52, owner: "choose a category at save time for manga, novel and stream"). Right after a title is saved its
 * categories are asked for, with the same sheet the library uses. Closing it keeps the title saved where it would
 * have gone anyway (Planning for streams, no category for reading). The sheet shows once the profile's categories
 * are read (off the main thread), so it never opens empty.
 */
@Composable
internal fun SaveCategoryPrompt(domain: Domain, title: String, key: String, onRemove: (() -> Unit)? = null, newlySaved: Boolean = true, onDone: () -> Unit) {
    val context = LocalContext.current
    var ready by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(domain) {
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching { LibraryCategories.Store.ensureLoaded(context, domain) } }
        ready = true
    }
    if (!ready) return
    val data = LibraryCategories.Store.state(domain).collectAsState().value
    val defaults = remember(key) { setOfNotNull(data.defaultId?.takeIf { newlySaved && data.of(key).isEmpty() }) }
    androidx.compose.runtime.LaunchedEffect(key) {
        if (defaults.isNotEmpty()) LibraryCategories.Store.update(context, domain) { it.assign(key, it.of(key) + defaults) }
    }
    if (domain == Domain.VIDEO) {
        val saved = dev.asfakul.yumeiro.online.OnlineBookmarks.items.collectAsState().value
        val b = saved.firstOrNull { it.key == key } ?: return onDone()
        CategoryPickSheet(domain, title, LibraryCategories.videoIds(data, b) + defaults, onDismiss = onDone, onRemove = onRemove) { picked ->
            LibraryCategories.Store.applyVideo(context, b, picked)
        }
    } else {
        CategoryPickSheet(domain, title, data.of(key) + defaults, onDismiss = onDone, onRemove = onRemove) { picked ->
            LibraryCategories.Store.update(context, domain) { it.assign(key, picked.toSet()) }
        }
    }
}

/** Q4 (r52): the category keys of a saved manga / novel (the same ones the Reading shelves use). */
internal fun mangaCategoryKey(providerId: String, url: String) = "m:$providerId|$url"
internal fun novelCategoryKey(pluginId: String, path: String) = "n:" + dev.asfakul.yumeiro.sources.novel.NovelLibrary.key(pluginId, path)
