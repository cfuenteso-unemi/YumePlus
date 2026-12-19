/*
 * Yumeiro — Copyright (C) 2026 siamform
 * forkbycarl changes (2026-12-12): dialog to include / exclude categories from the library update.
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.CheckBoxOutlineBlank
import dev.asfakul.yumeiro.ui.components.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import dev.asfakul.yumeiro.library.LibraryCategories
import dev.asfakul.yumeiro.ui.components.TsukiDialog
import dev.asfakul.yumeiro.ui.screens.library.categoryLabel
import dev.asfakul.yumeiro.ui.theme.LocalMtPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Each category cycles: not marked, included (checked), excluded (X). Same idea as Mihon's dialog and the Chimahon
 * screen: excluded categories are never updated, even when the title is also in an included one.
 */
@Composable
fun UpdateCategoriesDialog(kind: UpdateFilter.Kind, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val palette = LocalMtPalette.current
    LaunchedEffect(kind) { withContext(Dispatchers.IO) { runCatching { LibraryCategories.Store.ensureLoaded(context, kind.domain) } } }
    val data by LibraryCategories.Store.state(kind.domain).collectAsState()
    var included by remember { mutableStateOf(UpdateFilter.included(context, kind)) }
    var excluded by remember { mutableStateOf(UpdateFilter.excluded(context, kind)) }

    TsukiDialog(
        onDismissRequest = onDismiss,
        title = { Text("Categorías de ${kind.label}") },
        text = {
            Column {
                Text(
                    "Los títulos en categorías excluidas no se actualizan, aunque también estén en una incluida. " +
                        "Si no marcas ninguna, se actualizan todas.",
                    color = palette.textPrimary, style = MaterialTheme.typography.bodySmall,
                )
                LazyColumn(Modifier.heightIn(max = 360.dp).padding(top = 8.dp).testTag("fork_cats_list")) {
                    items(data.categories, key = { it.id }) { c ->
                        val state = when (c.id) { in excluded -> 2; in included -> 1; else -> 0 }
                        Row(
                            Modifier.fillMaxWidth().clickable {
                                when (state) {
                                    0 -> included = included + c.id
                                    1 -> { included = included - c.id; excluded = excluded + c.id }
                                    else -> excluded = excluded - c.id
                                }
                            }.padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                when (state) { 1 -> Icons.Default.CheckBox; 2 -> Icons.Default.Block; else -> Icons.Default.CheckBoxOutlineBlank },
                                contentDescription = when (state) { 1 -> "Incluida"; 2 -> "Excluida"; else -> "Sin marcar" },
                                tint = when (state) { 1 -> palette.accent; 2 -> palette.danger; else -> palette.textPrimary },
                            )
                            Spacer(Modifier.width(12.dp))
                            Text(categoryLabel(kind.domain, c), color = palette.textPrimary, style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                UpdateFilter.set(context, kind, included, excluded)
                onDismiss()
            }) { Text("Aceptar") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}
