/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.border
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material3.Text
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.ui.theme.LocalMtPalette
import dev.asfakul.yumeiro.ui.theme.yuRound

/**
 * r31 corrections item 5: how one tool looks wherever it appears (Yumeiro Space and Live TV › Tools). The decorated
 * stable-release seal: a traditional Japanese hue per tool, its kanji faintly stamped behind, and for the services
 * with a brand (YouTube, YouTube Music, Telegram, Reddit) the real mark on the brand colour.
 */
@Immutable
data class ToolLook(val hue: Long, val kanji: String?, val brand: Int? = null)

object ToolLooks {
    // The eight traditional hues of the stable Space (v2.3.0), named after their colours.
    const val KOBAI = 0xFFD9668AL     // 紅梅 plum blossom
    const val SHU = 0xFFD9553FL       // 朱 vermilion
    const val FUJI = 0xFF8F6CC9L      // 藤 wisteria
    const val YAMABUKI = 0xFFE0A030L  // 山吹 kerria gold
    const val WAKATAKE = 0xFF4FA87AL  // 若竹 young bamboo
    const val SORA = 0xFF4C8FD6L      // 空 sky
    const val AI = 0xFF5866C2L        // 藍 indigo
    const val SEIJI = 0xFF3E9E94L     // 青磁 celadon

    // Brand colours (Simple Icons data, CC0): the mark sits on them as the services show it.
    const val YOUTUBE_RED = 0xFFFF0000L
    const val TELEGRAM_BLUE = 0xFF26A5E4L
    const val REDDIT_ORANGE = 0xFFFF4500L

    private val NEUTRAL = ToolLook(AI, null)

    /** The look of a Yumeiro Space tool, by its shortcut id; one entry per tool so none falls back to a guess. */
    fun of(id: String): ToolLook = when (id) {
        "yumix" -> ToolLook(KOBAI, "彩")
        "youtube" -> ToolLook(YOUTUBE_RED, "映", R.drawable.ic_brand_youtube)
        "ytmusic" -> ToolLook(YOUTUBE_RED, "歌", R.drawable.ic_brand_ytmusic)
        "telegram" -> ToolLook(TELEGRAM_BLUE, "電", R.drawable.ic_brand_telegram)
        "reddit" -> ToolLook(REDDIT_ORANGE, "話", R.drawable.ic_brand_reddit)
        "extensions" -> ToolLook(YAMABUKI, "拡")
        "market" -> ToolLook(YAMABUKI, "市")
        "manga" -> ToolLook(WAKATAKE, "読")
        "news" -> ToolLook(SHU, "新")
        "update_errors" -> ToolLook(SHU, "誤")
        "reading" -> ToolLook(WAKATAKE, "読")
        "novels" -> ToolLook(FUJI, "書")
        "live" -> ToolLook(SHU, "生")
        "sports" -> ToolLook(WAKATAKE, "競")
        "sources" -> ToolLook(SEIJI, "源")
        "health" -> ToolLook(WAKATAKE, "健")
        "downloads" -> ToolLook(SEIJI, "保")
        "search" -> ToolLook(AI, "探")
        "anime" -> ToolLook(SHU, "映")
        "streaming" -> ToolLook(SORA, "流")
        "manga_library" -> ToolLook(WAKATAKE, "棚")
        "novel_library" -> ToolLook(FUJI, "書")
        "more" -> ToolLook(AI, "他")
        "explore" -> ToolLook(WAKATAKE, "見")
        "websites" -> ToolLook(SORA, "網")
        "mix" -> ToolLook(FUJI, "混")
        "audio" -> ToolLook(FUJI, "音")
        "equalizer" -> ToolLook(FUJI, "調")
        "device_videos" -> ToolLook(SORA, "像")
        "history" -> ToolLook(AI, "歴")
        "watch_together" -> ToolLook(KOBAI, "共")
        "inbox" -> ToolLook(SORA, "信")
        "settings" -> ToolLook(AI, "設")
        "profiles" -> ToolLook(KOBAI, "人")
        "stats" -> ToolLook(SEIJI, "計")
        "upcoming" -> ToolLook(SHU, "予")
        "assistant" -> ToolLook(FUJI, "智")
        "tracking" -> ToolLook(SHU, "追")
        "network_stream" -> ToolLook(SORA, "流")
        "cloud" -> ToolLook(SEIJI, "雲")
        "audio_stories" -> ToolLook(KOBAI, "語")
        "shorts" -> ToolLook(SHU, "短")
        "offline" -> ToolLook(SEIJI, "保")
        else -> NEUTRAL
    }

    /** The look of a Live TV › Tools tile, by its test tag (the same hues and marks as Space). */
    fun ofLive(tag: String): ToolLook = when (tag) {
        "live_tool_playlists" -> ToolLook(SHU, "生")
        "live_tool_link" -> ToolLook(SORA, "流")
        "live_tool_file" -> ToolLook(YAMABUKI, "档")
        "market_entry" -> of("market")
        "stream_websites" -> of("websites")
        "stream_telegram" -> of("telegram")
        "stream_reddit" -> of("reddit")
        "live_tool_sports" -> of("sports")
        "live_tool_add_url" -> ToolLook(SEIJI, "加")
        "live_tool_new" -> ToolLook(KOBAI, "新")
        "live_tool_sync" -> ToolLook(FUJI, "更")
        "live_tool_recent" -> of("history")
        else -> NEUTRAL
    }
}

/** The glyph for a look: the brand's real mark when it has one, otherwise the tool's own icon. */
@Composable
fun ToolLook.glyph(fallback: ImageVector): ImageVector = brand?.let { ImageVector.vectorResource(it) } ?: fallback

/**
 * One tool button, the same in Yumeiro Space and Live TV › Tools: the seal, the name and an optional status line.
 * Focus (TV remote) rings the seal in the accent colour.
 */
@Composable
fun ToolTile(
    title: String,
    icon: ImageVector,
    look: ToolLook,
    tag: String,
    modifier: Modifier = Modifier,
    status: String? = null,
    onClick: () -> Unit,
) {
    val p = LocalMtPalette.current
    val source = remember(tag) { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    Column(
        modifier.clip(yuRound(16))
            .clickable(interactionSource = source, indication = androidx.compose.material3.ripple(), role = Role.Button, onClickLabel = title, onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = if (status != null) "$title, $status" else title }
            .padding(vertical = 4.dp).testTag(tag),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val sealMod = if (focused) Modifier.border(2.dp, p.accent, yuRound(18)) else Modifier
        SpaceSeal(look.glyph(icon), Color(look.hue), source, modifier = sealMod.testTag("${tag}_seal"), size = TOOL_SEAL, kanji = look.kanji)
        Spacer(Modifier.height(7.dp))
        Text(
            title, color = p.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, lineHeight = 14.sp,
            maxLines = if (status == null) 2 else 1, minLines = if (status == null) 2 else 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
        )
        if (status != null) Text(status, color = p.textTertiary, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
    }
}

/** The seal size for tool buttons, shared by Space and Live TV. */
val TOOL_SEAL: Dp = 54.dp
