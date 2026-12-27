/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.online

import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.online.ExtensionOrder
import dev.asfakul.yumeiro.ui.components.Icon
import dev.asfakul.yumeiro.ui.theme.LocalMtPalette
import dev.asfakul.yumeiro.ui.theme.yuRound

private val ROW_HEIGHT = 56.dp

/** The "Reorder extensions" row under "All" in "Show videos from"; says when a custom order is in use. */
@Composable
internal fun ReorderRow(custom: Boolean, tag: String, onClick: () -> Unit) {
    val p = LocalMtPalette.current
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp).clip(yuRound(16)).clickable(onClick = onClick)
            .heightIn(min = 48.dp).padding(horizontal = 18.dp, vertical = 6.dp).testTag("$tag-reorder"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Default.SwapVert, null, tint = if (custom) p.accent else p.textSecondary, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(tr(R.string.r72_reorder, "Reorder extensions"), color = p.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            Text(
                if (custom) tr(R.string.r72_order_custom, "Your order: asked and played first to last") else tr(R.string.r72_order_default, "Default order"),
                color = p.textSecondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * 22-Dec item 38: "Show videos from" › Reorder. Drag a row by its handle (phone), or move it with its arrow buttons
 * (TV remote, keyboard, TalkBack actions too). Save keeps the order for this profile; it is the source priority.
 * "Default order" goes back to the installed order. Back cancels. Same sheet, same rows as the defaults editor.
 */
@Composable
@Suppress("LongParameterList") // The sheet's names, saved order, tag and label, plus its two answers.
internal fun ExtensionOrderEditor(
    names: List<String>, current: List<String>, tag: String, nameOf: (String) -> String,
    onCancel: () -> Unit, onSave: (List<String>) -> Unit,
) {
    val p = LocalMtPalette.current
    var list by remember(names, current) { mutableStateOf(ExtensionOrder.sorted(names, current) { it }) }
    var dragging by remember { mutableStateOf<String?>(null) }
    var dragY by remember { mutableFloatStateOf(0f) }
    val rowPx = with(LocalDensity.current) { ROW_HEIGHT.toPx() }
    val listState = rememberLazyListState()
    androidx.activity.compose.BackHandler { onCancel() }
    Column(Modifier.fillMaxWidth().testTag("${tag}_order")) {
        Text(
            tr(R.string.r72_order_hint, "Drag a row by its handle, or use the arrows. Yumix and playback ask your extensions in this order."),
            color = p.textSecondary, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
        )
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 440.dp), state = listState) {
            itemsIndexed(list, key = { _, n -> n }) { i, n ->
                val moving = dragging == n
                OrderRow(
                    OrderRowState(n, i, list.size, moving, if (moving) dragY else 0f, tag), nameOf,
                    move = { from, to -> list = ExtensionOrder.moved(list, from, to) },
                    handle = Modifier.pointerInput(n) {
                        detectDragGestures(
                            onDragStart = { dragging = n; dragY = 0f },
                            onDragEnd = { dragging = null; dragY = 0f },
                            onDragCancel = { dragging = null; dragY = 0f },
                        ) { change, amount ->
                            change.consume()
                            dragY += amount.y
                            val at = list.indexOf(n)
                            val step = ExtensionOrder.dragStep(dragY, rowPx, at, list.size)
                            if (step != 0) {
                                list = ExtensionOrder.moved(list, at, at + step)
                                dragY -= step * rowPx
                            }
                        }
                    },
                )
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { onSave(emptyList()) }, modifier = Modifier.heightIn(min = 48.dp).testTag("${tag}_order_reset")) {
                Text(tr(R.string.r72_order_default, "Default order"), color = p.textSecondary)
            }
            Spacer(Modifier.weight(1f))
            androidx.compose.material3.Button(onClick = { onSave(list.toList()) }, modifier = Modifier.heightIn(min = 48.dp).testTag("${tag}_order_save")) {
                Text(tr(R.string.r72_order_save, "Save order"))
            }
        }
    }
}

/** One row of the order editor. */
private class OrderRowState(val name: String, val at: Int, val size: Int, val moving: Boolean, val dragY: Float, val tag: String)

@Composable
private fun androidx.compose.foundation.lazy.LazyItemScope.OrderRow(
    r: OrderRowState, nameOf: (String) -> String, move: (Int, Int) -> Unit, handle: Modifier,
) {
    val p = LocalMtPalette.current
    val n = r.name
    val i = r.at
    val up = tr(R.string.r72_move_up, "Move %1\$s up", nameOf(n))
    val down = tr(R.string.r72_move_down, "Move %1\$s down", nameOf(n))
    val canUp = i > 0
    val canDown = i < r.size - 1
    Row(
        Modifier.fillMaxWidth().height(ROW_HEIGHT)
            .then(if (r.moving) Modifier else Modifier.animateItem())
            .graphicsLayer { translationY = r.dragY; shadowElevation = if (r.moving) 8f else 0f }
            .semantics {
                customActions = listOf(
                    CustomAccessibilityAction(up) { move(i, i - 1); true },
                    CustomAccessibilityAction(down) { move(i, i + 1); true },
                )
            }
            .padding(start = 8.dp, end = 8.dp).testTag("${r.tag}_order_row_$n"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            Icons.Default.DragHandle, null, tint = if (r.moving) p.accent else p.textSecondary,
            modifier = Modifier.size(48.dp).padding(12.dp).testTag("${r.tag}_order_handle_$n").then(handle),
        )
        Text((i + 1).toString(), color = p.textTertiary, fontSize = 13.sp, modifier = Modifier.width(28.dp))
        Text(
            nameOf(n), color = p.textPrimary, fontSize = 15.sp, fontWeight = if (r.moving) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
        )
        IconButton(onClick = { move(i, i - 1) }, enabled = canUp, modifier = Modifier.size(48.dp).testTag("${r.tag}_order_up_$n")) {
            Icon(Icons.Default.KeyboardArrowUp, up, tint = if (canUp) p.textSecondary else p.textTertiary)
        }
        IconButton(onClick = { move(i, i + 1) }, enabled = canDown, modifier = Modifier.size(48.dp).testTag("${r.tag}_order_down_$n")) {
            Icon(Icons.Default.KeyboardArrowDown, down, tint = if (canDown) p.textSecondary else p.textTertiary)
        }
    }
}
