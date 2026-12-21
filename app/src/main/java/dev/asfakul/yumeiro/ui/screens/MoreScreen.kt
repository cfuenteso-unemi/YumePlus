package dev.asfakul.yumeiro.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.security.Privacy
import dev.asfakul.yumeiro.ui.screens.library.LibraryTopBar

@Composable
internal fun MoreScreen(
    onBack: () -> Unit,
    links: List<Pair<String, () -> Unit>>,
) {
    val context = LocalContext.current
    val incognito by Privacy.incognito.collectAsState()
    Column(Modifier.fillMaxSize()) {
        LibraryTopBar(stringResource(R.string.more), onBack = onBack)
        LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
            item("incognito", contentType = "privacy") {
                ListItem(
                    modifier = Modifier.toggleable(value = incognito, role = androidx.compose.ui.semantics.Role.Switch) {
                        Privacy.setIncognito(context, it)
                    },
                    headlineContent = { Text(stringResource(R.string.incognito_mode)) },
                    supportingContent = if (incognito) {
                        { Text(stringResource(R.string.on_history_is_paused)) }
                    } else null,
                    trailingContent = {
                        Switch(
                            checked = incognito,
                            onCheckedChange = null,
                        )
                    },
                )
                HorizontalDivider()
            }
            items(links, key = { it.first }, contentType = { "destination" }) { (label, open) ->
                ListItem(
                    headlineContent = { Text(label) },
                    modifier = Modifier.clickable(onClick = open),
                )
            }
        }
    }
}
