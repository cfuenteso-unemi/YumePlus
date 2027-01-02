package dev.asfakul.yumeiro.ui.screens.library

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.asfakul.yumeiro.library.LibraryCategories
import dev.asfakul.yumeiro.online.ExtensionManager
import dev.asfakul.yumeiro.online.meta.EpisodeMetadataEnricher
import dev.asfakul.yumeiro.sources.SourceHub
import dev.asfakul.yumeiro.ui.screens.online.ExtensionIcon

internal fun categoryKey(profile: String, domain: String) = "category:$profile:$domain"

internal fun restoreCategory(data: LibraryCategories.Data, id: String?, name: String?) =
    data.tabFor(id?.takeIf { key -> data.visible.any { it.id == key && it.name == name } })

internal class CategorySelection(private val select: (String?) -> Unit) : (String?) -> Unit {
    var progress by mutableFloatStateOf(0f)
    override fun invoke(id: String?) = select(id)
}

@Composable
internal fun categoryChoice(profile: String, domain: String, data: LibraryCategories.Data): Pair<String?, (String?) -> Unit> {
    val prefs = EpisodeMetadataEnricher.preferences(LocalContext.current)
    val key = categoryKey(profile, domain)
    val enabled = prefs.getBoolean("remember_category", false)
    var picked by androidx.compose.runtime.saveable.rememberSaveable(key) {
        mutableStateOf(if (enabled) prefs.getString(key, null) else null)
    }
    var name by androidx.compose.runtime.saveable.rememberSaveable(key) {
        mutableStateOf(if (enabled) prefs.getString("$key:name", null) else null)
    }
    val select = remember(key, data, enabled) { CategorySelection { id ->
        picked = id
        name = data.visible.firstOrNull { it.id == id }?.name
        if (enabled) prefs.edit().putString(key, picked).putString("$key:name", name).apply()
        Unit
    } }
    return restoreCategory(data, picked, name) to select
}

@Composable
internal fun SourceMark(source: String, kind: String = "video") {
    if (!EpisodeMetadataEnricher.preferences(LocalContext.current).getBoolean("source_badge", true)) return
    val snapshot by ExtensionManager.state.collectAsState()
    val mark = remember(source, kind, snapshot.generation) {
        val plugin = snapshot.installed.firstOrNull { source in snapshot.info(it.key).providers }
        val manga = if (kind == "manga") SourceHub.manga(source) else null
        val video = if (kind == "video") ExtensionManager.provider(source) else null
        val label = (manga?.lang ?: video?.lang ?: plugin?.language).orEmpty()
            .takeUnless { it.isBlank() || it == "all" } ?: (manga?.name ?: source).substringAfterLast(':')
        plugin?.iconUrl to label.take(4).uppercase()
    }
    Box(Modifier.fillMaxWidth().padding(4.dp), contentAlignment = Alignment.TopEnd) {
        Row(Modifier.background(Color.Black.copy(alpha = .76f), RoundedCornerShape(8.dp)).padding(end = 4.dp),
            verticalAlignment = Alignment.CenterVertically) {
            ExtensionIcon(mark.first, 20.dp)
            Text(mark.second, color = Color.White, fontSize = 10.sp, maxLines = 1)
        }
    }
}
