/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package dev.asfakul.yumeiro.ui.space

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Language
import dev.asfakul.yumeiro.ui.components.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.ui.components.SpaceSeal
import dev.asfakul.yumeiro.ui.components.TOOL_SEAL
import dev.asfakul.yumeiro.ui.components.ToolLooks
import dev.asfakul.yumeiro.ui.components.ToolTile
import dev.asfakul.yumeiro.ui.components.YuSheet
import dev.asfakul.yumeiro.ui.components.glyph
import dev.asfakul.yumeiro.ui.components.yuPressScale
import dev.asfakul.yumeiro.ui.icons.HugeIcons
import dev.asfakul.yumeiro.ui.navigation.NavPrefs.Shortcut
import dev.asfakul.yumeiro.ui.theme.LocalMtPalette
import dev.asfakul.yumeiro.ui.theme.yuRound
import kotlinx.coroutines.launch

/** r31 §5: tools per row in Yumeiro Space. */
const val SPACE_COLUMNS = 5

/**
 * r31 §5: Yumeiro Space, the launcher opened from the Yumix logo. A centred title, the person's tools five per row
 * (the last row centred) and "+ Add tool". Choosing a tool closes the sheet and opens the tool; the page underneath
 * keeps its place because the tool opens on top of it (or in the Yumix slot) and Back returns to it.
 */
@Composable
fun SpaceSheet(onDismiss: () -> Unit, onOpen: (Shortcut) -> Unit, onOpenRoute: (String) -> Unit = {}) {
    val ctx = LocalContext.current
    val tools by SpacePrefs.tools(ctx).collectAsState()
    // r55 item 33: websites pinned from Sources › Websites sit after the tools, with their own icon and name.
    val sites by dev.asfakul.yumeiro.sources.websites.WebsiteSources.sites.collectAsState()
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    var editing by rememberSaveable { mutableStateOf(false) }
    var addAnything by rememberSaveable { mutableStateOf(false) }
    val p = LocalMtPalette.current
    YuSheet(onDismissRequest = onDismiss, sheetState = state, modifier = Modifier.testTag("space_sheet")) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 12.dp).padding(bottom = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                tr(R.string.yumeiro_space, "YumePlus Space"), color = p.textPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 18.dp).testTag("space_title"),
            )
            BoxWithConstraints(Modifier.fillMaxWidth().widthIn(max = 560.dp), contentAlignment = Alignment.TopCenter) {
                val gap = 6.dp
                // Floor to whole pixels: an exact split rounds up on some densities and FlowRow then wraps at 4 (Pixel 6).
                val density = androidx.compose.ui.platform.LocalDensity.current
                val tileW = with(density) { (((maxWidth - gap * (SPACE_COLUMNS - 1)) / SPACE_COLUMNS).toPx().toInt() - 1).toDp() }
                FlowRow(
                    Modifier.fillMaxWidth().testTag("space_grid"),
                    horizontalArrangement = Arrangement.spacedBy(gap, Alignment.CenterHorizontally),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    maxItemsInEachRow = SPACE_COLUMNS,
                ) {
                    tools.orEmpty().forEach { s ->
                        // Group O (item 5): the decorated seal of the stable Space, the same tile as Live TV › Tools.
                        Box {
                            ToolTile(s.label, s.item.selectedIcon, ToolLooks.of(s.id), "space_tile_${s.id}", Modifier.width(tileW)) {
                                onOpen(s)
                                scope.launch { state.hide() }.invokeOnCompletion { onDismiss() }
                            }
                            if (dev.asfakul.yumeiro.ui.components.FeatureNovelties.hasUnseen(dev.asfakul.yumeiro.ui.components.FeatureNovelty.forShortcut(s.item.route))) {
                                dev.asfakul.yumeiro.ui.components.NewFeatureDot(Modifier.align(Alignment.TopEnd))
                            }
                        }
                    }
                    sites.filter { it.pinned }.forEach { site ->
                        val host = dev.asfakul.yumeiro.sources.websites.SiteText.host(site.base).orEmpty()
                        SiteTile(site, host, tileW) {
                            val route = siteRoute(ctx, site) ?: return@SiteTile
                            onOpenRoute(route)
                            scope.launch { state.hide() }.invokeOnCompletion { onDismiss() }
                        }
                    }
                    // 22-Dec item 32: paste any extension, repository, add-on, server or website and add it here.
                    AddAnythingTile(tileW) { addAnything = true }
                    AddToolTile(tileW) { editing = true }
                }
            }
        }
    }
    if (editing) SpaceEditSheet { editing = false }
    if (addAnything) AddAnythingSheet(onDismiss = { addAnything = false }, onOpenRoute = { r -> addAnything = false; onOpenRoute(r); onDismiss() })
}

/** 22-Dec item 32: "Add anything", an accent seal with a link so it reads as an action next to the tools. */
@Composable
private fun AddAnythingTile(width: androidx.compose.ui.unit.Dp, onClick: () -> Unit) {
    val p = LocalMtPalette.current
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    Column(
        Modifier.width(width).yuPressScale(source).clip(yuRound(16))
            .clickable(interactionSource = source, indication = androidx.compose.material3.ripple(), role = Role.Button, onClick = onClick)
            .padding(vertical = 4.dp).testTag("space_add_anything"),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.size(TOOL_SEAL).background(p.accent.copy(alpha = 0.16f), yuRound(18))
                .border(if (focused) 2.dp else 1.dp, p.accent.copy(alpha = if (focused) 1f else 0.5f), yuRound(18)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(HugeIcons.Link01, null, tint = p.accent, modifier = Modifier.size(TOOL_SEAL * 0.45f))
        }
        Spacer(Modifier.height(7.dp))
        Text(
            tr(R.string.add_anything, "Add anything"), color = p.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, lineHeight = 14.sp,
            maxLines = 2, minLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
        )
    }
}

/** "+ Add tool": the same size and type as a tool, drawn as an empty dashed seal so it never reads as a tool. */
@Composable
private fun AddToolTile(width: androidx.compose.ui.unit.Dp, onClick: () -> Unit) {
    val p = LocalMtPalette.current
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val label = tr(R.string.add_tool, "Add tool")
    Column(
        Modifier.width(width).yuPressScale(source).clip(yuRound(16))
            .clickable(interactionSource = source, indication = androidx.compose.material3.ripple(), role = Role.Button, onClick = onClick)
            .padding(vertical = 4.dp).testTag("space_add_tool"),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.size(TOOL_SEAL).background(p.surfaceContainer, yuRound(18))
                .border(if (focused) 2.dp else 1.dp, if (focused) p.accent else p.outlineVariant.copy(alpha = 0.9f), yuRound(18)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(HugeIcons.Add01, null, tint = p.textSecondary, modifier = Modifier.size(TOOL_SEAL * 0.45f))
        }
        Spacer(Modifier.height(7.dp))
        Text(
            label, color = p.textSecondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, lineHeight = 14.sp,
            maxLines = 2, minLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
        )
    }
}

/**
 * r31 §5 "+ Add tool": the tools in Space (move earlier or later, remove) and the tools that can be added. Every tool
 * appears once; changes are saved at once.
 */
@Composable
fun SpaceEditSheet(onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val tools by SpacePrefs.tools(ctx).collectAsState()
    val inSpace = tools.orEmpty()
    val more = Shortcut.entries.filter { it !in inSpace }
    val p = LocalMtPalette.current
    YuSheet(onDismissRequest = onDismiss, modifier = Modifier.testTag("space_edit_sheet")) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 20.dp)) {
            Text(
                tr(R.string.add_tool, "Add tool"), color = p.textPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
            )
            Header(tr(R.string.space_in_your_space, "In your Space"))
            inSpace.forEachIndexed { i, s ->
                ToolRow(s, "space_edit_row_${s.id}") {
                    IconButton(onClick = { SpacePrefs.move(ctx, s, -1) }, enabled = i > 0, modifier = Modifier.testTag("space_up_${s.id}")) {
                        Icon(Icons.Default.KeyboardArrowUp, tr(R.string.move_up, "Move up"))
                    }
                    IconButton(onClick = { SpacePrefs.move(ctx, s, 1) }, enabled = i < inSpace.lastIndex, modifier = Modifier.testTag("space_down_${s.id}")) {
                        Icon(Icons.Default.KeyboardArrowDown, tr(R.string.move_down, "Move down"))
                    }
                    IconButton(onClick = { SpacePrefs.remove(ctx, s) }, modifier = Modifier.testTag("space_remove_${s.id}")) {
                        Icon(Icons.Default.Close, tr(R.string.remove_2, "Remove"))
                    }
                }
            }
            if (more.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                Header(tr(R.string.space_more_tools, "More tools"))
                more.forEach { s ->
                    ToolRow(s, "space_add_row_${s.id}") {
                        IconButton(onClick = { SpacePrefs.add(ctx, s) }, modifier = Modifier.testTag("space_add_${s.id}")) {
                            Icon(HugeIcons.Add01, tr(R.string.add, "Add"), tint = p.accent)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Header(text: String) {
    val p = LocalMtPalette.current
    Text(text.uppercase(), color = p.textTertiary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.8.sp,
        modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp))
}

@Composable
private fun ToolRow(s: Shortcut, tag: String, actions: @Composable () -> Unit) {
    val p = LocalMtPalette.current
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(start = 24.dp, end = 8.dp).testTag(tag), verticalAlignment = Alignment.CenterVertically) {
        val look = ToolLooks.of(s.id)
        SpaceSeal(look.glyph(s.item.selectedIcon), androidx.compose.ui.graphics.Color(look.hue), remember { MutableInteractionSource() }, size = 36.dp, kanji = look.kanji)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(s.label, color = p.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(s.detail, color = p.textTertiary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        actions()
    }
}
