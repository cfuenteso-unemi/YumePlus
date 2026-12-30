/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package dev.asfakul.yumeiro.ui.screens.extras

import dev.asfakul.yumeiro.l10n.tr
import androidx.compose.ui.res.stringResource
import dev.asfakul.yumeiro.R
import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import dev.asfakul.yumeiro.ui.components.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import dev.asfakul.yumeiro.ui.theme.BrandGold
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.verticalScroll
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.asfakul.yumeiro.notify.Reminders
import dev.asfakul.yumeiro.ui.theme.OnAccent
import dev.asfakul.yumeiro.ui.theme.SpotifyGreen
import dev.asfakul.yumeiro.ui.theme.TextPrimary
import dev.asfakul.yumeiro.ui.theme.TextSecondary
import dev.asfakul.yumeiro.ui.theme.TextTertiary
import kotlinx.coroutines.delay
import dev.asfakul.yumeiro.ui.theme.yuRound

private const val GATE_REMINDER = "reminder"
private const val GATE_NOTIF = "notif_prompt"

/**
 * In-app reminder cards (follow / star / support). Only one ever shows at a time, never over a
 * video, the update dialog, PiP or another popup, and each kind is spaced out by [Reminders].
 */
@Composable
fun ReminderHost(blocked: Boolean) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var showing by remember { mutableStateOf<Reminders.Kind?>(null) }
    // B5: measure the time Yumeiro is really on screen in this visit (never a card at launch).
    androidx.compose.runtime.DisposableEffect(lifecycle) {
        val obs = androidx.lifecycle.LifecycleEventObserver { _, e ->
            val t = android.os.SystemClock.elapsedRealtime()
            when (e) {
                Lifecycle.Event.ON_RESUME -> Reminders.Visit.resumed(t)
                Lifecycle.Event.ON_PAUSE -> Reminders.Visit.paused(t)
                else -> Unit
            }
        }
        lifecycle.addObserver(obs)
        onDispose { lifecycle.removeObserver(obs) }
    }

    LaunchedEffect(blocked) {
        if (blocked || Build.FINGERPRINT == "robolectric") return@LaunchedEffect
        while (true) {
            delay(60_000)
            if (showing == null && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                val kind = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    Reminders.due(context, sessionMs = Reminders.Visit.onScreen(android.os.SystemClock.elapsedRealtime()))
                }
                if (kind != null && PopupGate.claim(GATE_REMINDER)) {
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { Reminders.markShown(context, kind) }
                    showing = kind
                }
            }
        }
    }
    val close = { showing = null; PopupGate.release(GATE_REMINDER) }
    // B5: "Maybe later", Back or a tap outside is saved, and that kind waits longer next time.
    val dismiss: (Reminders.Kind) -> Unit = { k -> Reminders.recordDismiss(context, k); close() }
    // A video/update/PiP taking over closes the card instead of drawing on top of it.
    LaunchedEffect(blocked) { if (blocked && showing != null) close() }

    // Round 2 (order 9): background checks stalled, a setting blocks them, or a strict phone maker
    // hasn't been set up yet: open the "Keep notifications on time" guide (paced: 3 times, a week apart).
    // The old card only appeared while battery optimisation was on, so phones whose maker kills apps
    // anyway (Xiaomi auto-start, Samsung sleeping apps...) never saw it.
    var guideShown by remember { mutableStateOf(false) }
    LaunchedEffect(blocked) {
        if (blocked || Build.FINGERPRINT == "robolectric") return@LaunchedEffect
        // B5: not at launch either; only after two minutes on screen in this visit.
        while (Reminders.Visit.onScreen(android.os.SystemClock.elapsedRealtime()) < 2L * 60 * 1000) delay(15_000)
        if (showing == null && runCatching { dev.asfakul.yumeiro.notify.ReliabilityGuide.shouldPrompt(context) }.getOrDefault(false) &&
            PopupGate.claim(GATE_REMINDER)) {
            dev.asfakul.yumeiro.notify.ReliabilityGuide.markPrompted(context)
            guideShown = true
        }
    }
    if (guideShown) {
        ReliabilityGuideDialog(onClose = { guideShown = false; dev.asfakul.yumeiro.notify.BackgroundHealth.acknowledge(); PopupGate.release(GATE_REMINDER) })
    }

    when (showing) {
        Reminders.Kind.FOLLOW -> FollowCard(onClose = close)
        Reminders.Kind.STAR -> ReminderCard(
            icon = Icons.Default.Star, tag = "reminder_star",
            title = tr(R.string.enjoying_yumeiro, "Enjoying YumePlus?"),
            body = SupportMessage.STAR,
            action = tr(R.string.star_on_github, "Star on GitHub"),
            onAction = { if (Links.open(context, Reminders.GITHUB_URL)) Reminders.recordStar(context); close() },
            onClose = { dismiss(Reminders.Kind.STAR) },
        )
        Reminders.Kind.SUPPORT -> ReminderCard(
            icon = Icons.Default.Favorite, tag = "reminder_support",
            title = tr(R.string.help_keep_yumeiro_alive, "Help keep YumePlus alive"),
            body = SupportMessage.SHORT,
            action = tr(R.string.buy_me_a_coffee, "Buy me a coffee"),
            onAction = { Reminders.recordSupportOpened(context); close(); AppPages.open(AppPages.Page.SUPPORT) },
            onClose = { dismiss(Reminders.Kind.SUPPORT) },
        )
        null -> Unit
    }
}

@Composable
private fun CardShell(tag: String, onClose: () -> Unit, inline: Boolean = false, content: @Composable () -> Unit) {
    // inline: drawn in place (screenshot tests); the app always shows it as a dialog.
    if (inline || dev.asfakul.yumeiro.ui.components.LocalPopupPreview.current) { ReminderSurface(tag, Modifier.padding(horizontal = 28.dp), content); return }
    ReminderSheet(tag, onClose, content)
}

/** r31 §2: the app shows reminders and guides in the one Yumeiro sheet (the card above stays for previews). */
@Composable
internal fun ReminderSheet(tag: String, onClose: () -> Unit, content: @Composable () -> Unit, padded: Boolean = true) {
    dev.asfakul.yumeiro.ui.components.YuSheet(onDismissRequest = onClose) {
        Box(
            Modifier.fillMaxWidth().verticalScroll(androidx.compose.foundation.rememberScrollState())
                .navigationBarsPadding().padding(horizontal = if (padded) 24.dp else 2.dp).padding(top = 4.dp, bottom = 20.dp).testTag(tag),
        ) { content() }
    }
}

/**
 * The card itself. The old shell painted a gradient on a *transparent* Surface with a 20dp shadow,
 * so the shadow was drawn over the card body: grey smudged edges and a muddy middle in light theme.
 * Now the Surface is opaque in the theme colour, the wash sits inside it and the border is a real
 * border, matching [dev.asfakul.yumeiro.ui.components.TsukiDialog].
 */
@Composable
internal fun ReminderSurface(tag: String, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val palette = dev.asfakul.yumeiro.ui.theme.LocalMtPalette.current
    val glow = dev.asfakul.yumeiro.ui.theme.LocalAmbientColor.current?.value ?: palette.accent
    val shape = yuRound(28)
    val base = palette.surfaceContainer
    val wash = remember(base, glow, palette.isDark) {
        Brush.verticalGradient(
            listOf(
                androidx.compose.ui.graphics.lerp(base, glow, if (palette.isDark) 0.20f else 0.08f),
                base,
                if (palette.isDark) palette.surface else base,
            ),
        )
    }
    val hairline = remember(glow, palette.isDark) {
        Brush.linearGradient(listOf(BrandGold.copy(alpha = if (palette.isDark) 0.55f else 0.7f), glow.copy(alpha = 0.2f), BrandGold.copy(alpha = 0.15f)))
    }
    val scale = remember { androidx.compose.animation.core.Animatable(0.94f) }
    LaunchedEffect(Unit) { scale.animateTo(1f, androidx.compose.animation.core.spring(dampingRatio = 0.75f, stiffness = androidx.compose.animation.core.Spring.StiffnessMediumLow)) }
    Surface(
        shape = shape,
        color = base,
        contentColor = palette.textPrimary,
        shadowElevation = if (palette.isDark) 20.dp else 10.dp,
        border = androidx.compose.foundation.BorderStroke(1.dp, hairline),
        modifier = modifier.fillMaxWidth().widthIn(max = 460.dp)
            .graphicsLayer { scaleX = scale.value; scaleY = scale.value }
            .testTag(tag),
    ) { Box(Modifier.background(wash).padding(horizontal = 22.dp, vertical = 24.dp)) { content() } }
}

/** Round gold-rimmed badge carrying the card's icon. */
@Composable
private fun IconBadge(icon: ImageVector, size: androidx.compose.ui.unit.Dp = 60.dp) {
    val p = dev.asfakul.yumeiro.ui.theme.LocalMtPalette.current
    val glow = dev.asfakul.yumeiro.ui.theme.LocalAmbientColor.current?.value ?: p.accent
    // Light theme: a solid accent disc with a light glyph (pale gold on cream was unreadable).
    val fill = if (p.isDark) Brush.radialGradient(listOf(glow.copy(alpha = 0.42f), BrandGold.copy(alpha = 0.08f)))
    else Brush.linearGradient(listOf(p.accentBright, p.accent))
    val tint = if (p.isDark) BrandGold else p.onAccent
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.size(size).clip(CircleShape).background(fill)
            .border(1.dp, if (p.isDark) BrandGold.copy(alpha = 0.5f) else p.accent.copy(alpha = 0.35f), CircleShape),
    ) { Icon(icon, null, tint = tint, modifier = Modifier.size(size * 0.48f)) }
}

/** Brand colour of each social network (their own guidelines), so the buttons are recognisable at a glance. */
private fun brandColor(s: Reminders.Social) = when (s) {
    Reminders.Social.TELEGRAM_CHANNEL -> androidx.compose.ui.graphics.Color(0xFF229ED9)
    Reminders.Social.TELEGRAM_GROUP -> androidx.compose.ui.graphics.Color(0xFF1C7FB0)
}

@Composable
internal fun ReminderCard(icon: ImageVector, tag: String, title: String, body: String, action: String, onAction: () -> Unit, onClose: () -> Unit, inline: Boolean = false) {
    CardShell(tag, onClose, inline) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
            IconBadge(icon)
            Spacer(Modifier.height(14.dp))
            Text(title, color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 19.sp, textAlign = TextAlign.Center)
            Spacer(Modifier.height(6.dp))
            Text(body, color = TextSecondary, fontSize = 14.sp, textAlign = TextAlign.Center)
            Spacer(Modifier.height(18.dp))
            Button(
                onClick = onAction, shape = yuRound(16),
                modifier = Modifier.fillMaxWidth().height(50.dp).testTag("${tag}_action"),
                colors = ButtonDefaults.buttonColors(containerColor = SpotifyGreen, contentColor = OnAccent),
            ) { Text(action, fontWeight = FontWeight.Bold, fontSize = 15.sp) }
            TextButton(onClick = onClose, modifier = Modifier.testTag("${tag}_later")) { Text(stringResource(R.string.maybe_later), color = TextSecondary) }
        }
    }
}

/** One button of the strict follow card. */
internal class FollowButton(val id: String, val label: String, val url: String, val color: androidx.compose.ui.graphics.Color, val record: (android.content.Context) -> Unit)

/** The community links of the follow card: Telegram first (news + chat), then Discord, Facebook and Instagram. */
internal val followButtons: List<FollowButton> by lazy {
    Reminders.Social.entries.map { s -> FollowButton(s.name.lowercase(), s.label, s.url, brandColor(s)) { c -> Reminders.recordFollow(c, s) } } +
        listOf("discord" to 0xFF5865F2, "facebook" to 0xFF1877F2, "instagram" to 0xFFC13584).mapNotNull { (id, rgb) ->
            dev.asfakul.yumeiro.notify.SocialLinks.yumeiro.firstOrNull { it.id == id }?.let { l ->
                FollowButton(id, l.label, l.url, androidx.compose.ui.graphics.Color(rgb)) { c -> Reminders.recordFollowLink(c, id) }
            }
        }
}

@Composable
private fun FollowButtons(onOpened: () -> Unit) {
    val context = LocalContext.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        followButtons.forEach { b ->
            Button(
                onClick = {
                    if (Links.open(context, b.url)) b.record(context)
                    onOpened()
                },
                shape = yuRound(16),
                colors = ButtonDefaults.buttonColors(containerColor = b.color, contentColor = androidx.compose.ui.graphics.Color.White),
                modifier = Modifier.fillMaxWidth().height(48.dp).testTag("follow_${b.id}"),
            ) { Text(b.label, fontWeight = FontWeight.SemiBold, fontSize = 15.sp) }
        }
    }
}

/**
 * 22-Dec item 36 (owner decision 2026-12-23): strict. No "Later", no Back, no swipe, no tap outside: the card stays
 * until one of the community links is opened; then it counts [Reminders.FOLLOW_COUNTDOWN_S] seconds (while the
 * user is on that page) and closes by itself. The donation card keeps its normal close.
 */
@Composable
internal fun FollowCard(inline: Boolean = false, onClose: () -> Unit) {
    val context = LocalContext.current
    val total = Reminders.FOLLOW_COUNTDOWN_S
    // Wall-clock based, so it also runs out while Yumeiro is in the background.
    var openedAt by remember { mutableStateOf(0L) }
    var left by remember { mutableIntStateOf(total) }
    LaunchedEffect(openedAt) {
        if (openedAt == 0L) return@LaunchedEffect
        while (true) {
            val gone = ((android.os.SystemClock.elapsedRealtime() - openedAt) / 1_000L).toInt()
            left = (total - gone).coerceAtLeast(0)
            if (left == 0) break
            delay(250)
        }
        onClose()
    }
    androidx.activity.compose.BackHandler(enabled = !inline) { /* strict: Back does not close it */ }
    val content: @Composable () -> Unit = {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.size(60.dp)) {
                IconBadge(Icons.Default.People, 52.dp)
                if (openedAt > 0L) CircularProgressIndicator(progress = { left / total.toFloat() }, color = BrandGold, strokeWidth = 3.dp, modifier = Modifier.size(60.dp))
            }
            Spacer(Modifier.height(12.dp))
            Text(stringResource(R.string.join_the_yumeiro_community), color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 19.sp)
            Spacer(Modifier.height(6.dp))
            Text(tr(R.string.follow_strict_body, "YumePlus is free and made by one developer. Join the community to keep it growing: pick one to continue."),
                color = TextSecondary, fontSize = 14.sp, textAlign = TextAlign.Center)
            Spacer(Modifier.height(16.dp))
            FollowButtons { if (openedAt == 0L) openedAt = android.os.SystemClock.elapsedRealtime() }
            Spacer(Modifier.height(10.dp))
            Text(
                if (openedAt > 0L) stringResource(R.string.closes_in_s, left) else tr(R.string.follow_strict_hint, "Open one to continue"),
                color = TextTertiary, fontSize = 12.sp, modifier = Modifier.testTag("reminder_follow_status"),
            )
        }
    }
    if (inline || dev.asfakul.yumeiro.ui.components.LocalPopupPreview.current) { ReminderSurface("reminder_follow", Modifier.padding(horizontal = 28.dp), content); return }
    dev.asfakul.yumeiro.ui.components.YuSheet(
        onDismissRequest = {},
        sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true, confirmValueChange = { it != androidx.compose.material3.SheetValue.Hidden }),
        dismissOnBackPress = false, dismissOnClickOutside = false,
    ) {
        Box(
            Modifier.fillMaxWidth().verticalScroll(androidx.compose.foundation.rememberScrollState())
                .navigationBarsPadding().padding(horizontal = 24.dp).padding(top = 4.dp, bottom = 20.dp).testTag("reminder_follow"),
        ) { content() }
    }
}

/**
 * Asks to turn notifications on when they are off: once per app version (users who installed an
 * old build were never asked after notifications were added). Uses the system prompt when Android
 * still allows it, otherwise opens the app's notification settings.
 */
@Composable
fun NotificationPromptHost(blocked: Boolean) {
    val context = LocalContext.current
    var show by remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!PermissionCenter.notificationsAllowed(context)) PermissionCenter.afterNotificationRequest(context, granted)
    }
    LaunchedEffect(blocked) {
        if (blocked || Build.FINGERPRINT == "robolectric") return@LaunchedEffect
        delay(4_000)
        if (PermissionCenter.shouldPromptNotifications(context) && PopupGate.claim(GATE_NOTIF)) {
            PermissionCenter.markNotificationsPrompted(context)
            show = true
        }
    }
    val close = { show = false; PopupGate.release(GATE_NOTIF) }
    if (show) ReminderCard(
        icon = Icons.Default.NotificationsActive, tag = "notif_prompt",
        title = tr(R.string.turn_on_notifications, "Turn on notifications"),
        body = tr(R.string.hear_about_new_episodes_extensions_and, "Hear about new episodes, extensions and app updates. You choose exactly which ones in Settings."),
        action = tr(R.string.turn_on, "Turn on"),
        onAction = {
            close()
            val canAsk = Build.VERSION.SDK_INT >= 33 &&
                androidx.core.content.ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
                android.content.pm.PackageManager.PERMISSION_GRANTED
            if (canAsk) launcher.launch(Manifest.permission.POST_NOTIFICATIONS) else PermissionCenter.openNotificationSettings(context)
        },
        onClose = close,
    )
}
