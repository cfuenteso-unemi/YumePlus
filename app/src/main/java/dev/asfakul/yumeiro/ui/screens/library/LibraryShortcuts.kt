/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.library

import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.R
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.CircularProgressIndicator
import dev.asfakul.yumeiro.ui.components.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.asfakul.yumeiro.ui.theme.TextPrimary
import dev.asfakul.yumeiro.ui.theme.yuRound

/** One Library shortcut: label, icon, its own two-tone hue and the action. */
internal data class LibraryShortcut(
    val label: String,
    val icon: ImageVector,
    val from: Color,
    val to: Color,
    val testTag: String,
    val busy: Boolean = false,
    val enabled: Boolean = true,
    val onClick: () -> Unit,
) {
    /** r33 item 26: the kanji faintly stamped behind the glyph, as on the Yumeiro Space seals. */
    val kanji: String? get() = ToolKanji.of(testTag)
}

/**
 * r33 item 26: the Japanese mark behind every tool seal (Library and Website tools, the Extensions tools list), the
 * way Yumeiro Space stamps one behind each of its tools. One kanji per job, so the same job reads the same everywhere.
 */
object ToolKanji {
    private val marks = mapOf(
        "lib_sc_videos" to "映", "lib_sc_reading" to "読", "lib_eq_card" to "響", "add_playlist_button" to "新",
        "banner_rescan_button" to "探", "lib_sc_history" to "歴", "lib_sc_downloads" to "保", "lib_sc_together" to "共",
        "lib_sc_tracking" to "記", "lib_sc_activity" to "績",
        "site_search_toggle" to "検", "site_add_open" to "加", "site_history" to "歴", "site_vault" to "蔵",
        "site_settings" to "設", "site_help" to "助",
        "ext_tool_search" to "検", "ext_tool_filter" to "絞", "ext_tool_providers" to "源", "ext_tool_repos" to "庫",
        "ext_tool_add" to "加", "extensions_add_any" to "加", "extensions_add_repo" to "庫", "extensions_add_file" to "書",
        "extensions_add_link" to "繋", "extensions_add_website" to "網", "ext_tool_help" to "助",
    )
    fun of(tag: String): String? = marks[tag]
    val all: Map<String, String> get() = marks
}

/**
 * Round 10: the Music | Videos | Reading tabs are gone. Library opens on one page and everything
 * else is a compact, colourful shortcut — like the quick actions in a banking or wallet app: a
 * squircle with its own hue (so each one is told apart at a glance), a white glyph and a short
 * label. Four per row, 48 dp+ touch targets, a springy press, and a spinner while Rescan runs.
 */
@Composable
internal fun LibraryShortcutGrid(shortcuts: List<LibraryShortcut>, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().testTag("library_shortcuts"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        shortcuts.chunked(4).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { ShortcutTile(it, Modifier.weight(1f)) }
                repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun ShortcutTile(s: LibraryShortcut, modifier: Modifier) {
    val source = remember { MutableInteractionSource() }
    Column(
        modifier.clip(yuRound(16))
            .clickable(interactionSource = source, indication = null, enabled = s.enabled && !s.busy, role = Role.Button, onClickLabel = s.label, onClick = s.onClick)
            .padding(vertical = 4.dp)
            .testTag(s.testTag),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // R28 item 30: the Home › Spaces seal, so Library's buttons look like the rest of the app.
        dev.asfakul.yumeiro.ui.components.SpaceSeal(s.icon, androidx.compose.ui.graphics.lerp(s.from, s.to, 0.5f), source, size = 54.dp, kanji = s.kanji, busy = s.busy)
        Spacer(Modifier.height(7.dp))
        Text(
            if (s.busy) tr(R.string.scanning, "Scanning…") else s.label, color = TextPrimary, fontSize = 12.sp, lineHeight = 15.sp,
            fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp),
        )
    }
}

/** The nine Library shortcuts, in the order people reach for them. */
internal fun libraryShortcuts(
    scanning: Boolean,
    onVideos: () -> Unit, onReading: () -> Unit, onEqualizer: () -> Unit, onNewPlaylist: () -> Unit,
    onRescan: () -> Unit, onHistory: () -> Unit, onDownloads: () -> Unit, onTogether: () -> Unit,
    onTracking: () -> Unit = {}, onActivity: (() -> Unit)? = null, onLocalTitles: (() -> Unit)? = null,
): List<LibraryShortcut> = listOfNotNull(
    LibraryShortcut(tr(R.string.videos, "Videos"), Icons.Default.VideoLibrary, Color(0xFFFF5F6D), Color(0xFFFF9A44), "lib_sc_videos", onClick = onVideos),
    // Issue #91: the local library (your own videos as titles).
    onLocalTitles?.let { LibraryShortcut(tr(R.string.my_titles, "My titles"), Icons.Default.Movie, Color(0xFFFF5F6D), Color(0xFFFF9A44), "lib_sc_local_titles", onClick = it) },
    LibraryShortcut(tr(R.string.reading, "Reading"), Icons.AutoMirrored.Filled.MenuBook, Color(0xFF8E5CFF), Color(0xFFC77DFF), "lib_sc_reading", onClick = onReading),
    LibraryShortcut(tr(R.string.equalizer, "Equalizer"), Icons.Default.Equalizer, Color(0xFF00B89C), Color(0xFF43E3A5), "lib_eq_card", onClick = onEqualizer),
    LibraryShortcut(tr(R.string.new_playlist, "New playlist"), Icons.Default.Add, Color(0xFFFFA41B), Color(0xFFFFD43B), "add_playlist_button", onClick = onNewPlaylist),
    LibraryShortcut(tr(R.string.rescan, "Rescan"), Icons.Default.Refresh, Color(0xFF2D7BFF), Color(0xFF5CC8FF), "banner_rescan_button", busy = scanning, onClick = onRescan),
    LibraryShortcut(tr(R.string.history, "History"), Icons.Default.History, Color(0xFFFF3D8B), Color(0xFFFF7EB6), "lib_sc_history", onClick = onHistory),
    LibraryShortcut(tr(R.string.downloads, "Downloads"), Icons.Default.CloudDownload, Color(0xFF4F46E5), Color(0xFF7C8CFF), "lib_sc_downloads", onClick = onDownloads),
    LibraryShortcut(tr(R.string.together, "Together"), Icons.Default.Groups, Color(0xFF22B455), Color(0xFF9BE15D), "lib_sc_together", onClick = onTogether),
    // r33 item 23: the signed-in trackers' lists (AniList, MyAnimeList, Simkl, Trakt, Kitsu).
    LibraryShortcut(tr(R.string.tracking, "Tracking"), Icons.Default.Sync, Color(0xFF0EA5E9), Color(0xFF67E8F9), "lib_sc_tracking", onClick = onTracking),
    // r37 item 4: Your activity (profile statistics) moved off the Library page into its Tools.
    onActivity?.let { LibraryShortcut(tr(R.string.your_activity, "Your activity"), Icons.Default.Insights, Color(0xFFE11D48), Color(0xFFFB7185), "lib_sc_activity", onClick = it) },
)

/** r31 corrections item 4: the Library Tools icon in the top bar asks the Library page to open its Tools sheet. */
object LibraryTools {
    val asks = kotlinx.coroutines.flow.MutableStateFlow(0)
    fun ask() { asks.value = asks.value + 1 }
}

/**
 * r31 corrections item 4: the Library tools (Videos, Reading, Equalizer, ...) open from the Tools icon as the one
 * sheet instead of sitting on the page. A tap closes the sheet, then opens the tool.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
internal fun LibraryToolsSheet(shortcuts: List<LibraryShortcut>, onDismiss: () -> Unit) =
    ToolsSheet(tr(R.string.library_tools, "Library tools"), "library_tools_sheet", shortcuts, onDismiss)

/** The one Tools sheet (Library, Websites — r31c item 12): a title and the shortcut grid; a tap closes it, then acts. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
internal fun ToolsSheet(title: String, tag: String, shortcuts: List<LibraryShortcut>, onDismiss: () -> Unit) {
    dev.asfakul.yumeiro.ui.components.YuSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().testTag(tag).padding(horizontal = 16.dp).padding(bottom = 20.dp)) {
            Text(
                title, style = androidx.compose.material3.MaterialTheme.typography.titleMedium,
                color = dev.asfakul.yumeiro.ui.theme.LocalMtPalette.current.textPrimary, fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(start = 4.dp, top = 4.dp, bottom = 14.dp),
            )
            LibraryShortcutGrid(shortcuts.map { s -> s.copy(onClick = { onDismiss(); s.onClick() }) })
        }
    }
}

