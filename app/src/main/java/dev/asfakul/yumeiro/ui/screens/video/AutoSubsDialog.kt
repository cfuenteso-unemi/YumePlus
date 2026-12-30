/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.video

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.util.UnstableApi
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.l10n.WorldLanguages
import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.online.OnlineSubtitle
import dev.asfakul.yumeiro.subtitles.auto.AutoModels
import dev.asfakul.yumeiro.subtitles.auto.AutoSubs
import dev.asfakul.yumeiro.ui.components.Icon
import dev.asfakul.yumeiro.ui.components.TsukiDialog
import dev.asfakul.yumeiro.ui.components.YuMenu
import dev.asfakul.yumeiro.ui.components.YuMenuItem
import dev.asfakul.yumeiro.ui.theme.SpotifyGreen
import dev.asfakul.yumeiro.ui.theme.TextPrimary
import dev.asfakul.yumeiro.ui.theme.TextSecondary
import dev.asfakul.yumeiro.ui.theme.yuRound

/**
 * #109 item 5: "Subtitles from speech" in the player's subtitle menu. Pick how (on this phone, offline, or Yumeiro
 * AI), the spoken language and an optional translation; the job keeps running if the dialog is closed, and the
 * finished track is added to the video and kept for the next time it plays.
 */
@androidx.annotation.OptIn(UnstableApi::class)
@Composable
internal fun AutoSubsDialog(
    key: String, uri: String, deliver: (OnlineSubtitle) -> Unit, onDismiss: () -> Unit,
    dubMode: DubMode? = null,
) {
    val dub = dubMode != null
    val context = LocalContext.current
    val status by AutoSubs.status.collectAsState()
    val aiReady = remember { AutoSubs.aiReady(context) }
    var engine by rememberSaveable { mutableStateOf(AutoSubs.Engine.DEVICE) }
    var lang by rememberSaveable { mutableStateOf<String?>(null) }
    // 22-Dec #1: a dub is made in the phone's own language unless the user picks another.
    var target by rememberSaveable { mutableStateOf(if (dub) DialogText.dubTarget() else null) }
    var models by remember { mutableStateOf<List<AutoModels.Model>?>(null) }
    val saved = remember(status) { AutoSubs.saved(context, key) }
    LaunchedEffect(Unit) { models = AutoModels.available(context) }
    val busy = DialogText.busy(key, status)
    val world = remember { WorldLanguages.codes.map { it to WorldLanguages.name(it) }.sortedBy { it.second } }
    val spokenOptions = when (engine) {
        AutoSubs.Engine.DEVICE -> models.orEmpty().map { it.lang to "${WorldLanguages.name(it.lang)} · ${it.sizeText}" }
        AutoSubs.Engine.AI -> listOf(AUTO to tr(R.string.auto_subs_detect, "Find it by itself")) + world
    }
    TsukiDialog(
        onDismissRequest = onDismiss,
        title = { Text(DialogText.title(dub), color = TextPrimary, fontWeight = FontWeight.Bold) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()).testTag("auto_subs_dialog"), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                DialogIntro(dubMode, onDismiss)
                EngineChooser(engine, aiReady) { e -> engine = e; lang = if (e == AutoSubs.Engine.AI) AUTO else null }
                val spokenName = spokenOptions.firstOrNull { it.first == lang }?.second ?: tr(R.string.auto_subs_choose, "Choose")
                PickRow(tr(R.string.auto_subs_spoken, "Spoken"), Pick(spokenName, spokenOptions, lang), "auto_subs_lang", enabled = !busy) { lang = it }
                if (engine == AutoSubs.Engine.DEVICE && models == null) Text(tr(R.string.loading, "Loading"), color = TextSecondary, fontSize = 12.sp)
                val targetName = target?.let { WorldLanguages.name(it) } ?: tr(R.string.off, "Off")
                PickRow(DialogText.target(dub), Pick(targetName, listOf(OFF to tr(R.string.off, "Off")) + world, target ?: OFF),
                    "auto_subs_target", enabled = !busy) { target = it.takeIf { c -> c != OFF } }
                StatusLine(status.takeIf { AutoSubs.jobKey == key })
                saved.forEach { s ->
                    TextButton(onClick = { deliver(s) }, modifier = Modifier.fillMaxWidth().testTag("auto_subs_saved")) {
                        Text(tr(R.string.auto_subs_use_saved, "Use saved: %1\$s", s.language), color = SpotifyGreen, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        },
        confirmButton = {
            StartOrCancel(busy, enabled = lang != null, dub = dub) {
                AutoSubs.start(context, AutoSubs.Request(key, uri, engine, lang?.takeIf { it != AUTO }, target, dub = dub), deliver)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss, modifier = Modifier.testTag("auto_subs_close")) { Text(stringResource(R.string.close), color = TextSecondary) } },
    )
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun EngineChooser(engine: AutoSubs.Engine, aiReady: Boolean, onPick: (AutoSubs.Engine) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(engine == AutoSubs.Engine.DEVICE, { onPick(AutoSubs.Engine.DEVICE) },
            { Text(stringResource(R.string.on_this_phone)) }, modifier = Modifier.testTag("auto_subs_engine_device"))
        FilterChip(engine == AutoSubs.Engine.AI, { onPick(AutoSubs.Engine.AI) },
            { Text(stringResource(R.string.yumeiro_ai)) }, enabled = aiReady, modifier = Modifier.testTag("auto_subs_engine_ai"))
    }
    Text(
        if (engine == AutoSubs.Engine.DEVICE) tr(R.string.auto_subs_device_hint, "Offline after a one-time download of the language's speech model.")
        else tr(R.string.auto_subs_ai_hint, "More accurate. The sound is sent to your AI provider's speech-to-text."),
        color = TextSecondary, fontSize = 12.sp,
    )
    if (!aiReady) Text(tr(R.string.auto_subs_ai_setup, "For YumePlus AI, add a Groq (free), OpenAI or Mistral key in Settings › YumePlus AI."), color = TextSecondary, fontSize = 12.sp)
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun StartOrCancel(busy: Boolean, enabled: Boolean, dub: Boolean, onStart: () -> Unit) {
    if (busy) {
        TextButton(onClick = { AutoSubs.cancel() }, modifier = Modifier.testTag("auto_subs_cancel")) { Text(stringResource(R.string.cancel), color = SpotifyGreen) }
    } else {
        TextButton(onClick = onStart, enabled = enabled, modifier = Modifier.testTag("auto_subs_start")) {
            Text(if (dub) tr(R.string.ai_dub_start, "Dub it") else tr(R.string.auto_subs_start, "Make subtitles"), color = SpotifyGreen, fontWeight = FontWeight.Bold)
        }
    }
}

/** What a [PickRow] shows: the current [value] text, the (code, name) [options] and the [selected] code. */
private data class Pick(val value: String, val options: List<Pair<String, String>>, val selected: String?)

/** 22-Dec #1: the dialog opened as "AI dub"; [hasSubtitle] = a subtitle file is loaded, so it can be spoken at once. */
internal class DubMode(val hasSubtitle: Boolean)

/** The dialog's words and small decisions, kept apart so the composable stays simple. */
@androidx.annotation.OptIn(UnstableApi::class)
internal object DialogText {
    fun title(dub: Boolean) = if (dub) tr(R.string.ai_dub_title, "AI dub") else tr(R.string.auto_subs_title, "Subtitles from speech")

    fun target(dub: Boolean) = if (dub) tr(R.string.ai_dub_into, "Dub into") else tr(R.string.auto_subs_translate, "Translate to")

    /** A job for this video is downloading, listening or translating. */
    fun busy(key: String, s: AutoSubs.Status) = AutoSubs.jobKey == key &&
        (s is AutoSubs.Status.Model || s is AutoSubs.Status.Listening || s == AutoSubs.Status.Translating)

    /** 22-Dec #1: the phone's language when Yumeiro knows it, else none (the user picks). */
    fun dubTarget(): String? = java.util.Locale.getDefault().language.takeIf { it in WorldLanguages.codes }
}

/** What the dialog does, and for a dub with a subtitle already on, the shortcut that speaks that one. */
@Composable
private fun DialogIntro(dubMode: DubMode?, onDismiss: () -> Unit) {
    val context = LocalContext.current
    Text(
        if (dubMode != null) tr(R.string.ai_dub_body, "YumePlus listens to this video, writes what is said, translates it and speaks it over the video with the original turned down. It is kept for next time.")
        else tr(R.string.auto_subs_body, "YumePlus listens to this video and writes subtitles for it. They are kept, so they are there next time."),
        color = TextSecondary, fontSize = 13.sp, lineHeight = 17.sp)
    if (dubMode?.hasSubtitle == true) {
        TextButton(onClick = { dev.asfakul.yumeiro.subtitles.dub.SubtitleDub.setEnabled(context, true); onDismiss() },
            modifier = Modifier.fillMaxWidth().testTag("ai_dub_speak_on")) {
            Text(tr(R.string.ai_dub_speak_on, "Speak the subtitle that's on"), color = SpotifyGreen)
        }
    }
}

private const val AUTO = "auto"
private const val OFF = "off"

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun StatusLine(s: AutoSubs.Status?) {
    val (text, pct) = when (s) {
        is AutoSubs.Status.Model -> tr(R.string.auto_subs_downloading, "Downloading the speech model… %1\$s%%", s.percent) to s.percent
        is AutoSubs.Status.Listening -> tr(R.string.auto_subs_listening, "Listening to the video… %1\$s%%", s.percent) to s.percent
        AutoSubs.Status.Translating -> tr(R.string.auto_subs_translating, "Translating…") to null
        is AutoSubs.Status.Ready -> tr(R.string.auto_subs_ready, "Ready: %1\$s (%2\$s lines)", s.label, s.cues) to null
        is AutoSubs.Status.Failed -> s.message to null
        else -> return
    }
    Column(Modifier.fillMaxWidth().testTag("auto_subs_status")) {
        Text(text, color = TextPrimary, fontSize = 13.sp)
        if (pct != null) { Spacer(Modifier.height(4.dp)); LinearProgressIndicator(progress = { pct / 100f }, color = SpotifyGreen, modifier = Modifier.fillMaxWidth()) }
    }
}

/** A labelled row that opens a menu (works with touch and the TV D-pad). */
@Composable
private fun PickRow(label: String, pick: Pick, tag: String, enabled: Boolean, onPick: (String) -> Unit) {
    val (value, options, selected) = pick
    var open by remember { mutableStateOf(false) }
    Box {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 44.dp).clip(yuRound(10)).background(TextPrimary.copy(alpha = 0.08f))
                .clickable(enabled = enabled && options.isNotEmpty()) { open = true }.padding(horizontal = 12.dp, vertical = 6.dp).testTag(tag),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(label, color = TextSecondary, fontSize = 12.sp, modifier = Modifier.width(88.dp), maxLines = 1)
            Text(value, color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Icon(Icons.Default.ArrowDropDown, null, tint = TextSecondary)
        }
        YuMenu(open, { open = false }, modifier = Modifier.heightIn(max = 320.dp).testTag("${tag}_menu"), title = label) {
            options.forEach { (code, name) ->
                YuMenuItem(
                    text = { Text(name, fontWeight = if (code == selected) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1) },
                    onClick = { open = false; onPick(code) },
                    trailingIcon = { if (code == selected) Icon(Icons.Default.Check, stringResource(R.string.selected), tint = SpotifyGreen) },
                    modifier = Modifier.testTag("${tag}_$code"),
                )
            }
        }
    }
}

/** #109 item 5: where a video's generated subtitles are kept: the online episode, or the player's own video id. */
internal fun autoSubsKey(videoId: String): String =
    (if (videoId.startsWith("online:")) dev.asfakul.yumeiro.subtitles.translate.SubtitleTranslate.keyOf(dev.asfakul.yumeiro.online.OnlineSession.state.value) else null)
        ?: dev.asfakul.yumeiro.subtitles.translate.SubtitleTemp.keyFor("player", videoId, null)

/**
 * #109 item 5 ("save generated subtitles for future playback"): once the video is ready, a video with no subtitle
 * of its own and none loaded gets its most recent generated track back.
 */
@androidx.annotation.OptIn(UnstableApi::class)
@Composable
internal fun AutoSubsRestore(player: androidx.media3.common.Player, key: String, hasExternal: () -> Boolean, deliver: (OnlineSubtitle) -> Unit) {
    val context = LocalContext.current
    LaunchedEffect(key) {
        val saved = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { AutoSubs.saved(context, key) }.firstOrNull() ?: return@LaunchedEffect
        var waited = 0L
        while (player.playbackState != androidx.media3.common.Player.STATE_READY && waited < RESTORE_WAIT_MS) { kotlinx.coroutines.delay(RESTORE_POLL_MS); waited += RESTORE_POLL_MS }
        if (player.playbackState != androidx.media3.common.Player.STATE_READY || hasExternal()) return@LaunchedEffect
        if (player.currentTracks.groups.any { it.type == androidx.media3.common.C.TRACK_TYPE_TEXT }) return@LaunchedEffect
        deliver(saved)
    }
}

private const val RESTORE_WAIT_MS = 60_000L
private const val RESTORE_POLL_MS = 500L
