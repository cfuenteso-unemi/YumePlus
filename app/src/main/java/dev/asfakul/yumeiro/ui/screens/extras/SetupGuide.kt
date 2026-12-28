/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.extras

import dev.asfakul.yumeiro.ui.theme.pageBackground
import dev.asfakul.yumeiro.l10n.tr
import androidx.compose.ui.res.stringResource
import dev.asfakul.yumeiro.R
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.VideoLibrary
import dev.asfakul.yumeiro.ui.components.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.togetherWith
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.asfakul.yumeiro.ui.theme.LocalMtPalette
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import dev.asfakul.yumeiro.ui.theme.yuRound

/** One thing the setup guide helps with. Status is read from the real feature, never faked. */
enum class SetupStep(val title: String, val detail: String, val action: String, val icon: ImageVector) {
    MEDIA(tr(R.string.play_your_music_and_videos, "Play your music and videos"), tr(R.string.plus_media, "Allow YumePlus to find music and videos on this device."), tr(R.string.allow, "Allow"), Icons.Default.MusicNote),
    EXTENSIONS(tr(R.string.plus_video, "Anime and streaming sources"), tr(R.string.plus_video_how, "Add Aniyomi APKs or streaming extensions. Only trust sources you recognize."), tr(R.string.add_sources, "Add sources"), Icons.Default.Extension),
    MANGA(tr(R.string.add_manga_sources, "Add manga sources"), tr(R.string.install_mihon_or_javascript_sources_to, "Install Mihon or JavaScript sources to read manga, manhwa and comics."), tr(R.string.add_manga, "Add manga"), Icons.AutoMirrored.Filled.MenuBook),
    SEARCH(tr(R.string.search_for_a_video, "Search for a video"), tr(R.string.one_search_box_looks_through_every, "One search box looks through every Yumix source at once."), tr(R.string.search, "Search"), Icons.Default.Search),
    DNS(tr(R.string.set_up_dns, "Set up DNS"), tr(R.string.smart_dns_opens_sites_your_network, "Smart DNS opens sites your network blocks. Pick a provider in Network."), tr(R.string.open_network, "Open Network"), Icons.Default.Dns),
    NOTIFICATIONS(tr(R.string.turn_on_notifications, "Turn on notifications"), tr(R.string.get_new_episode_alerts_download_progress, "Get new-episode alerts, download progress and reminders."), tr(R.string.turn_on, "Turn on"), Icons.Default.Notifications),
    LIVE(tr(R.string.watch_live_tv, "Watch Live TV"), tr(R.string.add_an_iptv_m3u_playlist_or, "Add an IPTV / M3U playlist or pick one from the playlist market."), tr(R.string.open_live_tv, "Open Live TV"), Icons.Default.LiveTv),
    EQUALIZER(tr(R.string.tune_the_sound, "Tune the sound"), tr(R.string.equalizer_bass_boost_and_3d_presets, "Equalizer, bass boost and 3D presets for every song."), tr(R.string.equalizer, "Equalizer"), Icons.Default.GraphicEq),
}

/** Live status of every [SetupStep]. */
@Immutable
data class SetupStatus(val done: Set<SetupStep>) {
    val count: Int get() = done.size
    val total: Int get() = SetupStep.entries.size
    val complete: Boolean get() = count >= total
}

/**
 * First-run guide state. Shown once after the splash (the user can skip), and can be reopened any
 * time from Home or Settings → Help & about. Stored in its own prefs file; nothing else changes.
 */
object SetupGuide {
    private const val PREFS = "setup_guide"
    private const val KEY_SEEN = "seen"
    private const val KEY_VISITED = "visited"
    private const val KEY_CARD_HIDDEN = "card_hidden"
    private const val KEY_ONBOARDING = "onboarding"

    /** What the user chose on the welcome screen. Remembered so Yumeiro never asks twice. */
    enum class Onboarding { NONE, EXPLORED, SKIPPED }
    private val _onboarding = MutableStateFlow(Onboarding.NONE)
    val onboarding: StateFlow<Onboarding> = _onboarding.asStateFlow()

    fun setOnboarding(c: Context, value: Onboarding) {
        _onboarding.value = value
        prefs(c).edit().putString(KEY_ONBOARDING, value.name).putBoolean(KEY_SEEN, true).apply()
    }

    private val _open = MutableStateFlow(false)
    val open: StateFlow<Boolean> = _open.asStateFlow()
    private val _visited = MutableStateFlow<Set<String>>(emptySet())
    private val _cardHidden = MutableStateFlow(false)
    val cardHidden: StateFlow<Boolean> = _cardHidden.asStateFlow()
    val visited: StateFlow<Set<String>> = _visited.asStateFlow()
    private var loaded = false

    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun load(c: Context) {
        if (loaded) return
        loaded = true
        val p = prefs(c)
        _visited.value = p.getStringSet(KEY_VISITED, emptySet()).orEmpty()
        _cardHidden.value = p.getBoolean(KEY_CARD_HIDDEN, false)
        _onboarding.value = runCatching { Onboarding.valueOf(p.getString(KEY_ONBOARDING, null) ?: "NONE") }.getOrDefault(Onboarding.NONE)
    }

    /** True on the first launch (and never under unit tests, where it would cover every screen). */
    fun shouldAutoShow(c: Context): Boolean =
        android.os.Build.FINGERPRINT != "robolectric" && !prefs(c).getBoolean(KEY_SEEN, false)

    /** Opens the welcome screen, or straight to the quick-setup checklist. */
    fun show(checklist: Boolean = false) { startOnChecklist = checklist; _open.value = true }
    internal var startOnChecklist = false
        private set

    fun close(c: Context) {
        _open.value = false
        prefs(c).edit().putBoolean(KEY_SEEN, true).apply()
    }

    fun markVisited(c: Context, step: SetupStep) {
        load(c)
        val next = _visited.value + step.name
        _visited.value = next
        prefs(c).edit().putStringSet(KEY_VISITED, next).apply()
    }

    fun hideCard(c: Context) {
        _cardHidden.value = true
        prefs(c).edit().putBoolean(KEY_CARD_HIDDEN, true).apply()
    }

    internal fun resetForTests() { _open.value = false; _visited.value = emptySet(); _cardHidden.value = false; _onboarding.value = Onboarding.NONE; loaded = false }
}

/** Reads every step's status from the feature that owns it. */
@Composable
fun rememberSetupStatus(): SetupStatus {
    val context = LocalContext.current
    remember { SetupGuide.load(context); true }
    val visited by SetupGuide.visited.collectAsState()
    val ext by dev.asfakul.yumeiro.online.ExtensionManager.state.collectAsState()
    val hub by dev.asfakul.yumeiro.sources.SourceHub.state.collectAsState()
    val dns by dev.asfakul.yumeiro.network.NetworkSettings.dns.collectAsState()
    // Permission state has no flow; re-read whenever the visited set changes or the guide opens.
    // The checks are binder calls, so they run off the main thread (G12 X2-2); until the first
    // answer the last known one (warmed at start-up by PrefsWarmup) is shown.
    val open by SetupGuide.open.collectAsState()
    val perms by androidx.compose.runtime.produceState(
        initialValue = PermissionCenter.lastSetupPerms ?: PermissionCenter.SetupPerms(media = false, notifications = false),
        visited, open,
    ) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { PermissionCenter.readSetupPerms(context) }
    }
    val media = perms.media
    val notifications = perms.notifications
    return remember(visited, ext.installed, hub.generation, dns, media, notifications) {
        val done = buildSet {
            if (media) add(SetupStep.MEDIA)
            if (ext.installed.isNotEmpty()) add(SetupStep.EXTENSIONS)
            if (dev.asfakul.yumeiro.sources.SourceHub.mangaProviders().isNotEmpty() || SetupStep.MANGA.name in visited) add(SetupStep.MANGA)
            if (SetupStep.SEARCH.name in visited) add(SetupStep.SEARCH)
            if (dns.usesAlternative || SetupStep.DNS.name in visited) add(SetupStep.DNS)
            if (notifications) add(SetupStep.NOTIFICATIONS)
            if (SetupStep.LIVE.name in visited) add(SetupStep.LIVE)
            if (SetupStep.EQUALIZER.name in visited) add(SetupStep.EQUALIZER)
        }
        SetupStatus(done)
    }
}

/**
 * The first-run welcome. Two clear choices — Explore Yumeiro (a short tour over the real
 * interface, see [ExploreTour]) or Skip for now — plus the quick-setup checklist for people who
 * want to get the essentials done. Nothing is forced; the choice is remembered.
 * [onAction] performs a checklist step (opens the real screen or asks for the real permission).
 */
@Composable
fun SetupGuideOverlay(onAction: (SetupStep) -> Unit, onExplore: () -> Unit = { ExploreTour.start() }) {
    val context = LocalContext.current
    val p = LocalMtPalette.current
    var page by rememberSaveable { mutableIntStateOf(if (SetupGuide.startOnChecklist) 1 else 0) }
    val status = rememberSetupStatus()
    val skip = {
        if (SetupGuide.onboarding.value == SetupGuide.Onboarding.NONE) SetupGuide.setOnboarding(context, SetupGuide.Onboarding.SKIPPED)
        SetupGuide.close(context)
    }
    BackHandler { if (page > 0) page = 0 else skip() }

    Column(
        Modifier.fillMaxSize().pageBackground().statusBarsPadding().navigationBarsPadding().testTag("setup_guide"),
    ) {
        androidx.compose.animation.AnimatedContent(
            targetState = page, modifier = Modifier.weight(1f).fillMaxWidth(),
            transitionSpec = {
                if (dev.asfakul.yumeiro.ui.components.isReducedMotion(context)) androidx.compose.animation.fadeIn(androidx.compose.animation.core.snap()) togetherWith androidx.compose.animation.fadeOut(androidx.compose.animation.core.snap())
                else (androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(260, 80)) + androidx.compose.animation.slideInVertically { it / 12 }) togetherWith androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(140))
            },
            label = "setupPage",
        ) { pg ->
            if (pg == 0) WelcomePage(
                onExplore = { SetupGuide.close(context); onExplore() },
                onSkip = skip,
                onChecklist = { page = 1 },
            ) else Column(Modifier.fillMaxSize()) {
                Box(Modifier.weight(1f)) {
                    ChecklistPage(status) { step ->
                        SetupGuide.markVisited(context, step)
                        SetupGuide.close(context)
                        onAction(step)
                    }
                }
                Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(R.string.back), color = p.textSecondary, fontWeight = FontWeight.Bold, fontSize = 15.sp,
                        modifier = Modifier.clip(RoundedCornerShape(50)).clickable { page = 0 }.testTag("setup_back").padding(horizontal = 18.dp, vertical = 14.dp),
                    )
                    Spacer(Modifier.weight(1f))
                    Box(
                        Modifier.heightIn(min = 52.dp).clip(RoundedCornerShape(50)).background(p.accent)
                            .clickable(role = Role.Button) { skip() }
                            .testTag("setup_done").padding(horizontal = 28.dp, vertical = 15.dp),
                        contentAlignment = Alignment.Center,
                    ) { Text(stringResource(R.string.plus_start), color = p.onAccent, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp) }
                }
            }
        }
    }
}

@Composable
private fun WelcomePage(onExplore: () -> Unit, onSkip: () -> Unit, onChecklist: () -> Unit) {
    val p = LocalMtPalette.current
    val reduced = dev.asfakul.yumeiro.ui.components.reducedMotion()
    // The mark breathes in once; nothing loops.
    var shown by remember { androidx.compose.runtime.mutableStateOf(reduced) }
    androidx.compose.runtime.LaunchedEffect(Unit) { shown = true }
    val markScale by androidx.compose.animation.core.animateFloatAsState(if (shown) 1f else 0.86f, if (reduced) androidx.compose.animation.core.snap() else androidx.compose.animation.core.tween(520, easing = dev.asfakul.yumeiro.ui.components.YuMotion.EmphasizedDecelerate), label = "mark")
    val textAlpha by androidx.compose.animation.core.animateFloatAsState(if (shown) 1f else 0f, if (reduced) androidx.compose.animation.core.snap() else androidx.compose.animation.core.tween(420, 160), label = "welcomeText")
    Column(Modifier.fillMaxSize().padding(horizontal = 24.dp)) {
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.Center) {
            item(key = "welcome", contentType = "welcome") {
                Box(
                    Modifier.fillMaxWidth().height(168.dp)
                        .background(
                            androidx.compose.ui.graphics.Brush.radialGradient(
                                listOf(p.accent.copy(alpha = if (p.isDark) 0.22f else 0.16f), androidx.compose.ui.graphics.Color.Transparent),
                            )
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(Modifier.size(96.dp).graphicsLayer {
                        scaleX = markScale
                        scaleY = markScale
                    }.clip(yuRound(24))) {
                        androidx.compose.foundation.Image(
                            painter = androidx.compose.ui.res.painterResource(R.drawable.ic_launcher_background),
                            contentDescription = null,
                            modifier = Modifier.fillMaxSize().graphicsLayer { scaleX = 1.5f; scaleY = 1.5f },
                        )
                        androidx.compose.foundation.Image(
                            painter = androidx.compose.ui.res.painterResource(R.drawable.ic_launcher_foreground),
                            contentDescription = "YumePlus",
                            modifier = Modifier.fillMaxSize().graphicsLayer { scaleX = 1.5f; scaleY = 1.5f },
                        )
                    }
                }
                Column(Modifier.fillMaxWidth().graphicsLayer { alpha = textAlpha }) {
                    Text(
                        "YUMEPLUS", color = p.accent, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(18.dp))
                    Text(
                        stringResource(R.string.plus_welcome), style = MaterialTheme.typography.headlineMedium, color = p.textPrimary, fontWeight = FontWeight.ExtraBold,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        stringResource(R.string.plus_intro),
                        style = MaterialTheme.typography.bodyLarge, color = p.textSecondary,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(22.dp))
                    Text(
                        stringResource(R.string.plus_first), style = MaterialTheme.typography.titleMedium, color = p.textPrimary, fontWeight = FontWeight.Bold,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        stringResource(R.string.plus_how),
                        style = MaterialTheme.typography.bodyMedium, color = p.textSecondary,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
        Column(Modifier.fillMaxWidth().padding(bottom = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                Modifier.fillMaxWidth().heightIn(min = 54.dp).clip(RoundedCornerShape(50)).background(p.accent)
                    .clickable(role = Role.Button, onClick = onExplore).testTag("setup_explore").padding(vertical = 16.dp),
                contentAlignment = Alignment.Center,
            ) { Text(stringResource(R.string.plus_explore), color = p.onAccent, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp) }
            Spacer(Modifier.height(10.dp))
            Box(
                Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(RoundedCornerShape(50))
                    .border(1.dp, p.textPrimary.copy(alpha = 0.16f), RoundedCornerShape(50))
                    .clickable(role = Role.Button, onClick = onSkip).testTag("setup_skip").padding(vertical = 15.dp),
                contentAlignment = Alignment.Center,
            ) { Text(stringResource(R.string.skip_for_now), color = p.textPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp) }
            Spacer(Modifier.height(6.dp))
            Text(
                stringResource(R.string.plus_quick), color = p.accent, fontWeight = FontWeight.Bold, fontSize = 13.sp,
                modifier = Modifier.clip(RoundedCornerShape(50)).clickable(role = Role.Button, onClick = onChecklist)
                    .testTag("setup_open_checklist").padding(horizontal = 16.dp, vertical = 12.dp),
            )
        }
    }
}

@Composable
private fun ChecklistPage(status: SetupStatus, onAction: (SetupStep) -> Unit) {
    val p = LocalMtPalette.current
    LazyColumn(Modifier.fillMaxSize().testTag("setup_checklist"), state = dev.asfakul.yumeiro.ui.components.ScrollMemory.list("setup_checklist"), contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp)) {
        item(key = "setup_header", contentType = "header") {
            Text(stringResource(R.string.set_up_the_essentials), style = MaterialTheme.typography.headlineLarge, color = p.textPrimary, modifier = Modifier.padding(horizontal = 4.dp))
            Spacer(Modifier.height(6.dp))
            Text(stringResource(R.string.of_ready_tap_any_step_to, status.count, status.total), style = MaterialTheme.typography.bodyMedium, color = p.textSecondary, modifier = Modifier.padding(horizontal = 4.dp))
            Spacer(Modifier.height(14.dp))
        }
        items(SetupStep.entries, key = { it.name }, contentType = { "step" }) { step -> SetupStepRow(step, step in status.done) { onAction(step) } }
    }
}

@Composable
fun SetupStepRow(step: SetupStep, done: Boolean, onClick: () -> Unit) {
    val p = LocalMtPalette.current
    val shape = yuRound(18)
    Row(
        Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(shape)
            .background(p.surfaceContainerHigh.copy(alpha = if (p.isDark) 0.7f else 1f))
            .border(1.dp, if (done) p.accent.copy(alpha = 0.35f) else p.textPrimary.copy(alpha = 0.05f), shape)
            .clickable(role = Role.Button, onClick = onClick)
            .testTag("setup_step_${step.name.lowercase()}")
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(40.dp).clip(CircleShape).background(if (done) p.accent else p.accent.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center,
        ) { Icon(if (done) Icons.Default.Check else step.icon, null, tint = if (done) p.onAccent else p.accent, modifier = Modifier.size(20.dp)) }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(step.title, style = MaterialTheme.typography.titleSmall, color = p.textPrimary, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(step.detail, style = MaterialTheme.typography.bodySmall, color = p.textSecondary, maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(10.dp))
        Text(
            if (done) tr(R.string.done, "Done") else step.action,
            color = if (done) p.textTertiary else p.accent, fontWeight = FontWeight.Bold, fontSize = 12.sp, maxLines = 1,
        )
    }
}

/** Pure rules for when a first-run guide counts as "on screen" (unit-tested). */
object OnboardingPlan {
    /** Long enough to bridge welcome → tour (separate frames), short enough to feel instant. */
    const val RELEASE_DEBOUNCE_MS = 1_500L

    /** Splash, welcome/checklist or the explore tour is showing: extensions must wait. */
    fun busy(splash: Boolean, setupOpen: Boolean, tourActive: Boolean): Boolean = splash || setupOpen || tourActive
}
