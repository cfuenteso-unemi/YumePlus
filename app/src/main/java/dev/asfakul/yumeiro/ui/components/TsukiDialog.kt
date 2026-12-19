/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package dev.asfakul.yumeiro.ui.components

import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.R
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material.icons.outlined.GppMaybe
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import dev.asfakul.yumeiro.ui.theme.BrandGold
import dev.asfakul.yumeiro.ui.theme.LocalAmbientColor
import dev.asfakul.yumeiro.ui.theme.LocalMtPalette
import dev.asfakul.yumeiro.ui.theme.yuRound

/**
 * Round 9: how much a popup matters. The tone colours the icon seal, the top stroke, the border
 * and the main button, and adds a short plain-words badge ("Can't be undone"), so people can
 * tell a tip from a destructive action at a glance (colour is never the only cue: icon + text).
 */
enum class DialogTone(val badge: String?) {
    /** Regular choices and forms: the theme accent, no badge. */
    NEUTRAL(null),
    /** Helpful context ("Approve on Trakt", "Download?"). */
    INFO(tr(R.string.good_to_know, "Good to know")),
    SUCCESS(tr(R.string.done, "Done")),
    /** Something to think about first (18+ content, risky extension, overwrite). */
    WARNING(tr(R.string.heads_up, "Heads up")),
    /** Deletes or signs out: cannot be undone. */
    DANGER(tr(R.string.cant_be_undone, "Can't be undone")),
    /** Security / data-loss level. */
    CRITICAL(tr(R.string.important, "Important"));

    /** P4: status colours come from the active theme's palette (one red, one amber, one green per theme). */
    fun color(p: dev.asfakul.yumeiro.ui.theme.MtPalette, accent: Color): Color = when (this) {
        NEUTRAL, INFO -> accent
        SUCCESS -> p.success
        WARNING -> p.warning
        DANGER, CRITICAL -> p.danger
    }

    fun defaultIcon(): androidx.compose.ui.graphics.vector.ImageVector? = when (this) {
        NEUTRAL -> null
        INFO -> androidx.compose.material.icons.Icons.Outlined.Lightbulb
        SUCCESS -> androidx.compose.material.icons.Icons.Outlined.CheckCircle
        WARNING -> androidx.compose.material.icons.Icons.Outlined.WarningAmber
        DANGER -> androidx.compose.material.icons.Icons.Outlined.DeleteForever
        CRITICAL -> androidx.compose.material.icons.Icons.Outlined.GppMaybe
    }
}

/** Tone of the dialog being drawn; buttons inside can read it (e.g. [DialogConfirmButton]). */
val LocalDialogTone = androidx.compose.runtime.staticCompositionLocalOf { DialogTone.NEUTRAL }

/**
 * The main action of a [TsukiDialog]: a filled pill in the dialog's tone (red for DANGER), so
 * the primary choice is obvious and a destructive one looks destructive.
 */
@Composable
fun DialogConfirmButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val p = LocalMtPalette.current
    val tone = LocalDialogTone.current
    val c = tone.color(p, if (p.isDark) p.accentBright else p.accent)
    val on = if (c.luminance() > 0.45f) Color(0xFF15110C) else Color.White
    androidx.compose.material3.Button(
        onClick = onClick, enabled = enabled, modifier = modifier.heightIn(min = 44.dp),
        shape = yuRound(22),
        colors = androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = c, contentColor = on, disabledContainerColor = c.copy(alpha = 0.3f)),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 20.dp, vertical = 10.dp),
    ) { androidx.compose.material3.Text(text, fontWeight = FontWeight.Bold, fontSize = 14.sp) }
}

/** True in screenshot tests: dialogs draw in place instead of in their own window. */
val LocalPopupPreview = androidx.compose.runtime.staticCompositionLocalOf { false }

/**
 * Yumeiro's alert: a drop-in replacement for Material's `AlertDialog` (same parameters) drawn in
 * the Tsuki style — ink glass surface, a soft glow in the page's ambient colour, a gold hairline,
 * an icon badge and a spring entrance. Every confirm / info / error popup uses it so alerts look
 * like part of the app instead of stock Android.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TsukiDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    dismissButton: @Composable (() -> Unit)? = null,
    icon: @Composable (() -> Unit)? = null,
    title: @Composable (() -> Unit)? = null,
    text: @Composable (() -> Unit)? = null,
    shape: Shape = yuRound(28),
    containerColor: Color = Color.Unspecified,
    iconContentColor: Color = Color.Unspecified,
    titleContentColor: Color = Color.Unspecified,
    textContentColor: Color = Color.Unspecified,
    @Suppress("UNUSED_PARAMETER") tonalElevation: Dp = 0.dp,
    properties: DialogProperties = DialogProperties(),
    tone: DialogTone = DialogTone.NEUTRAL,
) {
    val p = LocalMtPalette.current
    val toneColor = tone.color(p, p.accent)
    val glow = if (tone == DialogTone.NEUTRAL || tone == DialogTone.INFO) LocalAmbientColor.current?.value ?: p.accent else toneColor
    // A tone without its own icon still gets one, so meaning never rests on colour alone.
    val shownIcon: (@Composable () -> Unit)? = icon ?: tone.defaultIcon()?.let { v -> { dev.asfakul.yumeiro.ui.components.Icon(v, null) } }
    val base = if (containerColor.isSpecified()) containerColor else p.surfaceContainer
    val surface = remember(base, glow, p.isDark) {
        Brush.verticalGradient(
            listOf(
                lerpColor(base, glow, if (p.isDark) 0.16f else 0.08f),
                base,
                lerpColor(base, Color.Black, if (p.isDark) 0.18f else 0.02f),
            ),
        )
    }
    val seal = if (tone == DialogTone.NEUTRAL) BrandGold else toneColor
    val hairline = remember(glow, p.isDark, seal) {
        Brush.linearGradient(listOf(seal.copy(alpha = if (p.isDark) 0.55f else 0.7f), glow.copy(alpha = 0.18f), p.textPrimary.copy(alpha = 0.06f)))
    }
    // r31 §2: the dialog body is shared by the sheet (real app) and the in-place card (screenshot previews).
    val body: @Composable androidx.compose.foundation.layout.ColumnScope.(inSheet: Boolean) -> Unit = { inSheet ->
        if (!inSheet) {
                // The moon path: a short gold stroke hanging from the top edge, shared with the dock.
                Box(
                    Modifier.align(Alignment.CenterHorizontally).size(width = 36.dp, height = 3.dp)
                        .clip(RoundedCornerShape(bottomStart = 3.dp, bottomEnd = 3.dp))
                        .background(if (tone == DialogTone.NEUTRAL) Brush.horizontalGradient(listOf(p.accent2, p.accent, p.accent2)) else Brush.horizontalGradient(listOf(toneColor.copy(alpha = 0.6f), toneColor, toneColor.copy(alpha = 0.6f))))
                )
        }
                androidx.compose.foundation.layout.Spacer(Modifier.heightIn(min = if (inSheet) 4.dp else 20.dp))
                // Header: seal-style icon tile beside the title (editorial, left-aligned).
                if (shownIcon != null || title != null) {
                    androidx.compose.foundation.layout.Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
                        if (shownIcon != null) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.size(44.dp).clip(yuRound(14))
                                    .background(Brush.linearGradient(listOf(glow.copy(alpha = if (p.isDark) 0.30f else 0.16f), seal.copy(alpha = 0.10f))))
                                    .border(1.dp, seal.copy(alpha = 0.45f), yuRound(14)),
                            ) {
                                // Light themes: BrandGold on cream is too faint, use the deeper accent.
                                val sealInk = if (tone != DialogTone.NEUTRAL) toneColor else if (p.isDark) BrandGold else p.accent
                                CompositionLocalProvider(LocalContentColor provides if (iconContentColor.isSpecified()) iconContentColor else sealInk) {
                                    Box(Modifier.size(22.dp), contentAlignment = Alignment.Center) { shownIcon() }
                                }
                            }
                            androidx.compose.foundation.layout.Spacer(Modifier.size(14.dp))
                        }
                        androidx.compose.foundation.layout.Column(Modifier.weight(1f)) {
                            tone.badge?.let { b ->
                                androidx.compose.material3.Text(
                                    b.uppercase(), color = toneColor, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp,
                                    modifier = Modifier.padding(bottom = 2.dp).semantics { contentDescription = b },
                                )
                            }
                            if (title != null) {
                                CompositionLocalProvider(LocalContentColor provides if (titleContentColor.isSpecified()) titleContentColor else p.textPrimary) {
                                    ProvideTextStyle(MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold, fontSize = 19.sp, lineHeight = 24.sp)) {
                                        Box(Modifier.semantics { heading() }) { title() }
                                    }
                                }
                            }
                        }
                    }
                }
                if (text != null) {
                    CompositionLocalProvider(LocalContentColor provides if (textContentColor.isSpecified()) textContentColor else p.textSecondary) {
                        // r54: the colour comes from LocalContentColor only. Put into the style, it overrode the content colour of every
                        // button inside a dialog body (grey labels on accent buttons, e.g. Subtitles › Load from file).
                        ProvideTextStyle(MaterialTheme.typography.bodyMedium.copy(lineHeight = 21.sp)) {
                            Box(Modifier.weight(1f, fill = false).fillMaxWidth().padding(bottom = 16.dp)) { text() }
                        }
                    }
                }
                Box(Modifier.fillMaxWidth().padding(bottom = 6.dp).height(0.5.dp).background(p.textTertiary.copy(alpha = 0.18f)))
                CompositionLocalProvider(LocalContentColor provides if (p.isDark) p.accentBright else p.accent, LocalDialogTone provides tone) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        dismissButton?.invoke()
                        // Destructive / warning confirms read in the tone colour even when the caller
                        // passes a plain TextButton (its colour comes from colorScheme.primary).
                        if (tone == DialogTone.DANGER || tone == DialogTone.CRITICAL || tone == DialogTone.WARNING) {
                            MaterialTheme(colorScheme = MaterialTheme.colorScheme.copy(primary = toneColor)) { confirmButton() }
                        } else confirmButton()
                    }
                }
    }
    if (LocalPopupPreview.current) {
        Box(Modifier.fillMaxSize().padding(horizontal = 32.dp), contentAlignment = Alignment.Center) {
            Surface(
                shape = shape, color = base, contentColor = p.textPrimary, shadowElevation = 16.dp, tonalElevation = 0.dp,
                border = androidx.compose.foundation.BorderStroke(1.dp, hairline),
                modifier = modifier.widthIn(min = 280.dp, max = 520.dp),
            ) { Column(Modifier.background(surface).padding(start = 22.dp, end = 22.dp, top = 0.dp, bottom = 14.dp)) { body(this, false) } }
        }
    } else {
        val locked = !properties.dismissOnClickOutside || !properties.dismissOnBackPress
        YuSheet(
            onDismissRequest = onDismissRequest,
            sheetState = rememberLockedSheetState(locked),
            dismissOnBackPress = properties.dismissOnBackPress,
            dismissOnClickOutside = properties.dismissOnClickOutside,
        ) {
            Column(
                // r31c item 11: no ambient wash; every modal is the one YuSheet glass, nothing else.
                modifier.fillMaxWidth().navigationBarsPadding()
                    .padding(start = 24.dp, end = 24.dp, top = 0.dp, bottom = 16.dp),
            ) { body(this, true) }
        }
    }
}

private fun Color.isSpecified() = this != Color.Unspecified

private fun lerpColor(a: Color, b: Color, t: Float) = androidx.compose.ui.graphics.lerp(a, b, t)
