/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.sites

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import dev.asfakul.yumeiro.ui.theme.LocalMtPalette

/**
 * TG-ME-1 / TG-AVATAR-1 (owner list 8A): a round Telegram picture (the user, a chat or a public channel). [model] is a
 * local file path (TDLib download) or an https URL (a channel's public preview); until it loads, or when there is
 * none, a Telegram glyph on the accent tint (R70 item 6: a real icon, never the first letter of [title]).
 */
@Composable
@Suppress("UnusedParameter", "UNUSED_PARAMETER") // [title] kept for callers; the row beside the avatar reads it out.
fun TelegramAvatar(model: Any?, title: String, size: Dp = 44.dp, modifier: Modifier = Modifier) {
    val p = LocalMtPalette.current
    Box(
        modifier.size(size).clip(CircleShape)
            .background(Brush.linearGradient(listOf(p.accent.copy(alpha = 0.32f), p.accent2.copy(alpha = 0.20f)))),
        contentAlignment = Alignment.Center,
    ) {
        dev.asfakul.yumeiro.ui.components.LogoGlyph(dev.asfakul.yumeiro.ui.icons.HugeIcons.Telegram, p.accentBright, size)
        val m = when (model) { is String -> model.takeIf { it.isNotBlank() }?.let { if (it.startsWith("http")) it else java.io.File(it) }; else -> model }
        if (m != null) AsyncImage(model = m, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
    }
}
