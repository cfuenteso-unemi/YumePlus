package dev.asfakul.yumeiro.ui.components

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.ui.navigation.Screen
import dev.asfakul.yumeiro.ui.theme.LocalMtPalette

internal enum class FeatureNovelty(val id: String) {
    ANIME("anime_catalog"),
    STREAMING("streaming_catalog"),
    MANGA("manga_library"),
    NOVELS("novel_library"),
    MORE("more_page"),
    UPDATES("updates_daily_count"),
    EXTENSIONS("extensions_repository_rows"),
    MIGRATION("anime_migration_sort"),
    NAVIGATION("navigation_tab_order"),
    FOLDER_REPAIR("download_folder_repair"),
    REPAIR_LOG("repair_log"),
    POSTER_THEME("poster_surfaces"),
    SAVED_VIDEO("saved_video_actions");

    companion object {
        fun forDestination(route: String?) = when (route) {
            Screen.Anime.route -> ANIME
            Screen.Streaming.route -> STREAMING
            Screen.MangaLibrary.route -> MANGA
            Screen.NovelLibrary.route -> NOVELS
            Screen.More.route -> MORE
            Screen.News.route -> UPDATES
            Screen.Extensions.route -> EXTENSIONS
            else -> null
        }

        fun forShortcut(route: String) = when (route) {
            "shortcut:anime" -> listOf(ANIME)
            "shortcut:streaming" -> listOf(STREAMING)
            "shortcut:manga_library" -> listOf(MANGA)
            "shortcut:novel_library" -> listOf(NOVELS)
            "shortcut:more" -> listOf(MORE)
            "shortcut:news" -> listOf(UPDATES)
            "shortcut:extensions" -> listOf(EXTENSIONS)
            "shortcut:explore" -> listOf(EXTENSIONS, MIGRATION)
            "shortcut:settings" -> listOf(NAVIGATION, FOLDER_REPAIR, REPAIR_LOG, POSTER_THEME)
            else -> emptyList()
        }
    }
}

internal object FeatureNovelties {
    private const val KEY = "seen"
    private val observed = mutableStateOf<Set<String>?>(null)

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences("feature_novelties", Context.MODE_PRIVATE)

    fun markSeen(context: Context, feature: FeatureNovelty) {
        val seen = observed.value ?: prefs(context).getStringSet(KEY, emptySet()).orEmpty()
        if (feature.id in seen) return
        val updated = seen + feature.id
        prefs(context).edit().putStringSet(KEY, updated).apply()
        observed.value = updated
    }

    @Composable
    fun hasUnseen(features: List<FeatureNovelty>): Boolean {
        if (features.isEmpty()) return false
        val app = LocalContext.current.applicationContext
        val seen = observed.value ?: remember(app) { prefs(app).getStringSet(KEY, emptySet()).orEmpty() }
        return features.any { it.id !in seen }
    }
}

@Composable
internal fun MarkFeatureSeen(feature: FeatureNovelty?) {
    val context = LocalContext.current
    LaunchedEffect(context, feature) {
        if (feature != null) FeatureNovelties.markSeen(context, feature)
    }
}

@Composable
internal fun NewFeatureDot(modifier: Modifier = Modifier) {
    val label = stringResource(R.string.new_2)
    Box(
        modifier.size(7.dp).background(LocalMtPalette.current.danger, CircleShape)
            .semantics { contentDescription = label }
            .testTag("new_feature_dot"),
    )
}
