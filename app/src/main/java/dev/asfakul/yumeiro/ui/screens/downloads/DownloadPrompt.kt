/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.downloads

import dev.asfakul.yumeiro.l10n.tr
import androidx.compose.ui.res.stringResource
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.ui.components.TsukiDialog
import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.SdStorage
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import dev.asfakul.yumeiro.ui.components.Icon
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.asfakul.yumeiro.online.download.DownloadSettings
import dev.asfakul.yumeiro.online.download.OnlineDownloads
import dev.asfakul.yumeiro.ui.components.AppMessages
import dev.asfakul.yumeiro.ui.theme.GlassFill
import dev.asfakul.yumeiro.ui.theme.SpotifyGreen
import dev.asfakul.yumeiro.ui.theme.TextPrimary
import dev.asfakul.yumeiro.ui.theme.TextSecondary
import dev.asfakul.yumeiro.ui.theme.TextTertiary
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import dev.asfakul.yumeiro.ui.theme.yuRound

/** Opens the Downloads page from anywhere (snackbar action, notification, Home, Library). */
object DownloadsNav {
    private val _requests = MutableStateFlow(0L)
    /** Bumped on every open request; the app's NavHost navigates when it changes. */
    val requests: StateFlow<Long> = _requests.asStateFlow()
    fun open() { _requests.value = System.nanoTime() }
    /** Called after navigating, so a re-created NavHost doesn't open it again. */
    fun consumed() { _requests.value = 0L }
}

/**
 * The step before every download: what is saved, in which quality, where it goes, and whether it
 * stays permanently or is an offline copy the auto-delete timer clears. Shown by [DownloadPromptHost];
 * "Don't ask again" turns it off (Settings → Downloads turns it back on).
 */
object DownloadPrompt {
    enum class Type { EPISODES, MOVIE, CURRENT, YT_VIDEO, YT_AUDIO, /** OL-4: a website, link or Telegram video. */ LINK }

    data class Request(
        val type: Type,
        /** Title of the show / video. */
        val title: String,
        /** "12 episodes", "Episode 3", "1080p video", "Audio 160 kbps". */
        val what: String,
        val count: Int,
        /** Folder inside Downloads. */
        val folder: String,
        val quality: String,
        val sizeBytes: Long = 0,
        val defaultKeep: Boolean,
        /**
         * NF-2b: when set, the prompt offers Best / 1080p / 720p / 480p / 360p for this download and starts it
         * with the picked height (-1 = the Settings value) instead of [start].
         */
        val startAt: ((keep: Boolean, maxHeight: Int) -> String?)? = null,
        /** OL-5: quality / audio / subtitle choices this source has (null = none to offer). */
        val offer: dev.asfakul.yumeiro.online.download.DownloadTracks.Offer? = null,
        /** OL-5: starts with everything picked in the popup; used instead of [startAt] / [start] when set. */
        val startWith: ((keep: Boolean, pick: dev.asfakul.yumeiro.online.download.DownloadTracks.Pick) -> String?)? = null,
        /** OWN-11: show the popup even with "Ask before download" off (a YouTube video: Video or Audio only). */
        val alwaysAsk: Boolean = false,
        /**
         * r53 D53-19: the download app picked in Settings saves Offline / Permanent picks (null when it reached it,
         * else why not, and Yumeiro's downloader takes over). YTG Cloud always uses Yumeiro's downloader.
         */
        val handOff: (() -> String?)? = null,
        /**
         * OWN-18: finds the size for the picked quality (max height, <= 0 = best) when [sizeBytes] is not known.
         * Blocking network allowed: the popup runs it off the main thread with a timeout.
         */
        val sizeFor: ((maxHeight: Int) -> dev.asfakul.yumeiro.online.download.DownloadSize.Size?)? = null,
        /**
         * r62 items 5, 6: the quality line and size of exactly what the popup's current pick (height, codec, audio) would
         * save. Pure and fast (no network; called on every chip change). Wins over [quality] / [sizeFor] when it knows.
         */
        val describe: ((dev.asfakul.yumeiro.online.download.DownloadTracks.Pick) -> Described?)? = null,
        /** OWN-18: what else the user should see before saving: "Sub", "Dub", "Hindi audio", "HLS stream", source name. */
        val facts: List<String> = emptyList(),
        /** OWN-18: why there is no size (a batch whose links are fetched only when each item starts). */
        val sizeNote: String? = null,
        /** Starts the download; returns an error text or null. */
        val start: (keep: Boolean) -> String?,
    )

    /**
     * r62 items 5, 6: what the popup shows for its current pick: the quality line and size (null = not known here; the
     * popup then asks [Request.sizeFor]). An estimate has [DownloadSize.Size.exact] false and reads "about".
     * r63: [facts], when set, replace the request's chips for this pick ("Audio only" after picking an audio choice).
     */
    data class Described(val quality: String, val size: dev.asfakul.yumeiro.online.download.DownloadSize.Size?, val facts: List<String>? = null)

    /** Whether [ask] shows the popup (true) or starts at once. */
    internal fun shows(askFirst: Boolean, request: Request, hosts: Int): Boolean = (askFirst || request.alwaysAsk) && hosts > 0

    private val _current = MutableStateFlow<Request?>(null)
    val current: StateFlow<Request?> = _current.asStateFlow()
    @Volatile internal var hosts = 0

    fun ask(context: Context, request: Request) {
        DownloadSettings.init(context)
        CloudPick.reset(context)
        if (shows(DownloadSettings.askFirst.value, request, hosts)) _current.value = request
        else run(context, request, request.defaultKeep)
    }

    internal fun dismiss() { _current.value = null }

    internal fun run(context: Context, r: Request, keep: Boolean, maxHeight: Int = -1, tracks: dev.asfakul.yumeiro.online.download.DownloadTracks.Pick? = null) {
        // r53 item 27: YTG Cloud needs a signed-in Telegram (and a passphrase when it asks); the popup stays open.
        val problem = CloudPick.problem(context)
        if (problem != null) { AppMessages.error(context, problem); return }
        _current.value = null
        val cloud = CloudPick.target()
        if (cloud == null && r.handOff != null && handedOff(context, r.handOff)) return
        startHere(context, r, Go(keep, maxHeight, tracks ?: dev.asfakul.yumeiro.online.download.DownloadTracks.Pick(maxHeight = maxHeight)), cloud)
    }

    /** How a download starts here: where it is kept, the height cap and the tracks picked. */
    private class Go(val keep: Boolean, val maxHeight: Int, val tracks: dev.asfakul.yumeiro.online.download.DownloadTracks.Pick)

    /** Starts [r] with Yumeiro's own downloader ([cloud] = YTG Cloud target, null for Offline / Permanent). */
    private fun startHere(context: Context, r: Request, go: Go, cloud: dev.asfakul.yumeiro.cloud.CloudTarget?) {
        val pick = r.startAt
        val with = r.startWith
        val before = if (cloud != null) dev.asfakul.yumeiro.online.download.OnlineDownloads.items.value.mapTo(HashSet()) { it.id } else emptySet()
        val err = dev.asfakul.yumeiro.cloud.CloudTarget.during(cloud) {
            when {
                with != null -> with(go.keep, go.tracks)
                pick != null -> pick(go.keep, go.maxHeight)
                else -> r.start(go.keep)
            }
        }
        if (err != null) { AppMessages.error(context, err); return }
        if (cloud != null) CloudPick.passphraseFor()?.let { pass -> cloudPassphrase(before, pass) }
        val mode = if (cloud != null) tr(R.string.ytg_cloud, "YTG Cloud") else if (go.keep) tr(R.string.permanent, "Permanent") else tr(R.string.offline, "Offline")
        AppMessages.show(context, "Downloading ${r.what} · $mode", AppMessages.Kind.SUCCESS, tr(R.string.view_downloads, "View downloads")) { DownloadsNav.open() }
    }

    private fun handedOff(context: Context, handOff: () -> String?): Boolean {
        val err = handOff() ?: return true.also {
            AppMessages.success(context, tr(R.string.sent_to, "Sent to %1\$s", dev.asfakul.yumeiro.online.download.ExternalDownloader.label(DownloadSettings.downloader.value)))
        }
        AppMessages.show(context, tr(R.string.using_yumeiros_downloader_instead, "%1\$s. Using YumePlus's downloader instead", err))
        return false
    }

    /** ASK encryption: each new cloud download keeps this passphrase, sealed, until its upload is done. */
    private fun cloudPassphrase(before: Set<String>, pass: String) {
        dev.asfakul.yumeiro.online.download.OnlineDownloads.items.value.filter { it.cloud != null && it.id !in before }
            .forEach { dev.asfakul.yumeiro.cloud.CloudJobs.putPassphrase(it.id, pass) }
    }

    fun sizeText(b: Long): String = when {
        b <= 0 -> ""
        b >= 1L shl 30 -> String.format(java.util.Locale.US, "%.1f GB", b / 1073741824.0)
        else -> String.format(java.util.Locale.US, "%.0f MB", (b / 1048576.0).coerceAtLeast(1.0))
    }
}

/** Renders [DownloadPrompt] requests. Add once near the app root. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DownloadPromptHost() {
    val context = LocalContext.current
    DisposableEffect(Unit) { DownloadPrompt.hosts++; onDispose { DownloadPrompt.hosts-- } }
    val r by DownloadPrompt.current.collectAsState()
    val req = r ?: return
    var keep by remember(req) { mutableStateOf(req.defaultKeep) }
    var dontAsk by remember(req) { mutableStateOf(false) }
    var height by remember(req) { mutableStateOf(DownloadSettings.quality.value) }
    // OL-5: audio track and subtitles for this download.
    val offer = req.offer?.takeIf { it.hasChoices }
    var audio by remember(req) { mutableStateOf<String?>(null) }
    // r44 N7: opens on Settings → YouTube's codec when this video has it.
    var codec by remember(req) { mutableStateOf(offer?.defaultCodec) }
    var subs by remember(req) { mutableStateOf(dev.asfakul.yumeiro.online.download.DownloadTracks.SUBS_ALL) }
    val start = {
        if (dontAsk) DownloadSettings.setAskFirst(context, false)
        DownloadPrompt.run(context, req, keep, if (req.startAt != null || req.startWith != null) height else -1,
            dev.asfakul.yumeiro.online.download.DownloadTracks.Pick(maxHeight = if (req.startAt != null || req.startWith != null || offer != null) height else -1, audio = audio, subtitles = subs, codec = codec))
    }
    // OL-6: the redesigned popup (bottom sheet on phones, dialog on TV / wide screens).
    if (dev.asfakul.yumeiro.FeatureFlags.isOn(dev.asfakul.yumeiro.FeatureFlags.Flag.DOWNLOAD_SHEET)) {
        DownloadSheetHost(req, offer, height, { height = it }, audio, { audio = it }, subs, { subs = it }, keep, { keep = it }, dontAsk, { dontAsk = it }, start, codec, { codec = it })
        return
    }

    TsukiDialog(
        tone = dev.asfakul.yumeiro.ui.components.DialogTone.INFO,
        onDismissRequest = { DownloadPrompt.dismiss() },
        modifier = Modifier.testTag("download_confirm"),
        icon = { Icon(Icons.Default.Download, null) },
        title = { Text(stringResource(R.string.download_3, req.what), fontWeight = FontWeight.Bold) },
        text = {
            Column {
                if (offer != null && offer.heights.size > 1) TrackChips(tr(R.string.quality_for_this_download, "Quality for this download"), "download_track_quality", listOf(0 to tr(R.string.best, "Best")) + offer.heights.map { it to "${it}p" }, height) { height = it }
                else if (req.startAt != null || req.startWith != null) QualityPicker(height) { height = it }
                // OL-5: many tracks scroll in their own box so the Offline / Permanent choice stays in view.
                if (offer != null) Column(Modifier.heightIn(max = 220.dp).verticalScroll(rememberScrollState())) { TrackPicker(offer, audio, { audio = it }, subs, { subs = it }, codec, { codec = it }) }
                DownloadConfirmBody(req, keep, { keep = it }, dontAsk, { dontAsk = it })
            }
        },
        confirmButton = {
            dev.asfakul.yumeiro.ui.components.DialogConfirmButton(
                if (req.count > 1) tr(R.string.download_2, "Download %1\$s", req.count) else "Download",
                onClick = { start() },
                modifier = Modifier.testTag("download_confirm_start"),
            )
        },
        dismissButton = {
            Row {
                TextButton(onClick = { DownloadPrompt.dismiss(); DownloadsNav.open() }) { Text(stringResource(R.string.settings)) }
                TextButton(onClick = { DownloadPrompt.dismiss() }) { Text(stringResource(R.string.cancel)) }
            }
        },
    )
}

/** OL-5: one row of choice chips (quality heights, audio tracks, subtitles). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun <T> TrackChips(title: String, tag: String, options: List<Pair<T, String>>, selected: T, onPick: (T) -> Unit) {
    Column(Modifier.padding(bottom = 8.dp).testTag(tag)) {
        Text(title, color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            options.forEachIndexed { i, (v, label) ->
                FilterChip(selected = selected == v, onClick = { onPick(v) }, label = { Text(label, maxLines = 1) }, modifier = Modifier.testTag("${tag}_$i"))
            }
        }
    }
}

/** OL-5: audio track (when the stream has more than one) and subtitles to save with the video. */
@Composable
internal fun TrackPicker(
    offer: dev.asfakul.yumeiro.online.download.DownloadTracks.Offer,
    audio: String?, onAudio: (String?) -> Unit, subs: String, onSubs: (String) -> Unit,
    codec: String? = null, onCodec: (String?) -> Unit = {},
) {
    val T = dev.asfakul.yumeiro.online.download.DownloadTracks
    // r37 item 12: every video codec the source offers (Auto = the one Settings → YouTube prefers).
    // r44 N7: shown for every YouTube video (also with one codec), each chip with the audio saved with it.
    if (offer.codecs.isNotEmpty()) TrackChips(tr(R.string.video_codec, "Video codec"), "download_track_codec",
        listOf<Pair<String?, String>>(null to tr(R.string.auto, "Auto")) + offer.codecs.map { it to (offer.codecLabels[it] ?: it) }, codec, onCodec)
    T.audioRow(offer)?.let { (title, chips) -> TrackChips(title, "download_track_audio", chips, audio, onAudio) }
    if (offer.subtitles.isNotEmpty()) TrackChips(tr(R.string.subtitles, "Subtitles"), "download_track_subs",
        listOf(T.SUBS_NONE to tr(R.string.none, "None")) + offer.subtitles.map { it to it } + listOf(T.SUBS_ALL to tr(R.string.all, "All")), subs, onSubs)
    else if (offer.subtitlesLater) TrackChips(tr(R.string.subtitles, "Subtitles"), "download_track_subs",
        listOf(T.SUBS_NONE to tr(R.string.none, "None")) + offer.subtitleLanguages.map { it to it } + listOf(T.SUBS_ALL to tr(R.string.save_all_the_source_has, "Save all the source has")), subs, onSubs)
    // r37 item 22: the source has no subtitles: say so instead of hiding the row.
    else Column(Modifier.padding(bottom = 8.dp).testTag("download_track_no_subs")) {
        Text(tr(R.string.subtitles, "Subtitles"), color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
        Text(tr(R.string.no_subtitle, "No subtitle"), color = TextSecondary, fontSize = 13.sp)
    }
}

/** NF-2b: quality for this download only (Settings → Downloads → Quality stays the default). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun QualityPicker(selected: Int, onPick: (Int) -> Unit) {
    Column(Modifier.padding(bottom = 8.dp).testTag("download_quality")) {
        Text(stringResource(R.string.quality_for_this_download), color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (h in DownloadSettings.QUALITY_CHOICES) FilterChip(
                selected = selected == h, onClick = { onPick(h) },
                label = { Text(if (h == 0) tr(R.string.best, "Best") else "Up to ${h}p") },
                modifier = Modifier.testTag("download_quality_$h"),
            )
        }
    }
}

/** Body of the download confirmation (separate so it can be previewed and tested). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DownloadConfirmBody(req: DownloadPrompt.Request, keep: Boolean, onKeep: (Boolean) -> Unit, dontAsk: Boolean, onDontAsk: (Boolean) -> Unit) {
    val context = LocalContext.current
    remember { DownloadSettings.init(context); true }
    val days by DownloadSettings.autoDeleteDays.collectAsState()
    val toPhone by DownloadSettings.saveYouTubeToPhone.collectAsState()
    val free by rememberFreeBytes(context, req)
    val phonePath by rememberStoragePath(context, req.folder)
    val yt = req.type == DownloadPrompt.Type.YT_VIDEO || req.type == DownloadPrompt.Type.YT_AUDIO
    val audio = req.type == DownloadPrompt.Type.YT_AUDIO
    val cloudPick by CloudPick.state.collectAsState()
    Column(Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState())) {
        Text(req.title, color = TextSecondary, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(12.dp))

        // What + space
        InfoLine(Icons.Default.SdStorage, listOfNotNull(
            tr(R.string.quality_2, "Quality: %1\$s", req.quality),
            DownloadPrompt.sizeText(req.sizeBytes).takeIf { it.isNotBlank() }?.let { "about $it" },
            if (free > 0) "${DownloadPrompt.sizeText(free)} free" else null,
        ).joinToString(" · "))
        if (req.sizeBytes > 0 && free in 1 until req.sizeBytes)
            Text(stringResource(R.string.not_enough_free_space_for_this), color = dev.asfakul.yumeiro.ui.theme.DangerTone, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, modifier = Modifier.padding(start = 26.dp, top = 2.dp))

        // Where
        Spacer(Modifier.height(10.dp))
        Text(stringResource(R.string.where_it_goes), color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
        Spacer(Modifier.height(4.dp))
        InfoLine(Icons.Default.Folder, tr(R.string.downloads_open_it_from_home_or, "Downloads → %1\$s  (open it from Home or Library → Videos)", req.folder))
        if (yt && toPhone) InfoLine(Icons.Default.PhoneAndroid, tr(R.string.phone_yumeiro_so_your_gallery_and, "Phone: %1\$s/Yumeiro, so your gallery and other players see it too", if (audio) "Music" else "Movies"))
        else InfoLine(Icons.Default.PhoneAndroid, tr(R.string.phone_private_to_yumeiro, "Phone: %1\$s (private to YumePlus)", phonePath ?: "app storage"), small = true)

        // Keep as
        Spacer(Modifier.height(12.dp))
        Text(stringResource(R.string.keep_as), color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
        Spacer(Modifier.height(6.dp))
        KeepOption(
            selected = !keep && !cloudPick.on, icon = Icons.Default.Schedule, title = tr(R.string.offline_copy, "Offline copy"),
            body = if (days > 0) tr(R.string.deleted_automatically_after_it_finishes_good, "Deleted automatically %1\$s after it finishes. Good for watch-once episodes.", DownloadSettings.autoDeleteLabel(days))
            else tr(R.string.auto_delete_is_off_so_it, "Auto-delete is off, so it stays until you delete it. Pick a timer below."),
            tag = "download_mode_offline",
        ) { CloudPick.update { copy(on = false) }; onKeep(false) }
        if (!keep && !cloudPick.on) FlowRow(Modifier.padding(start = 8.dp, top = 2.dp, bottom = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            DownloadSettings.AUTO_DELETE_CHOICES.forEach { d ->
                FilterChip(selected = d == days, onClick = { DownloadSettings.setAutoDeleteDays(context, d) },
                    label = { Text(if (d == 0) tr(R.string.never, "Never") else DownloadSettings.autoDeleteLabel(d), fontSize = 12.sp) })
            }
        }
        KeepOption(
            selected = keep && !cloudPick.on, icon = Icons.Default.PushPin, title = tr(R.string.permanent, "Permanent"),
            body = tr(R.string.kept_forever_the_timer_never_touches, "Kept forever, the timer never touches it. You can switch any time in Downloads."),
            tag = "download_mode_permanent",
        ) { CloudPick.update { copy(on = false) }; onKeep(true) }
        // r53 item 27: the third target.
        KeepOption(
            selected = cloudPick.on, icon = Icons.Default.Cloud, title = tr(R.string.ytg_cloud, "YTG Cloud"),
            body = tr(R.string.ytg_cloud_summary, "Save downloads to your own Telegram and play them from there"),
            tag = "download_mode_cloud",
        ) { CloudPick.update { copy(on = true) } }
        androidx.compose.animation.AnimatedVisibility(cloudPick.on) { CloudTargetFields() }

        // Tips
        Spacer(Modifier.height(12.dp))
        Surface(shape = yuRound(12), color = GlassFill, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Lightbulb, null, tint = SpotifyGreen, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.tips), color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                }
                tipsFor(req.type).forEach { Text("• $it", color = TextTertiary, fontSize = 12.sp, lineHeight = 16.sp, modifier = Modifier.padding(top = 3.dp)) }
            }
        }

        Row(Modifier.fillMaxWidth().padding(top = 8.dp).clickable { onDontAsk(!dontAsk) }, verticalAlignment = Alignment.CenterVertically) {
            Checkbox(dontAsk, onDontAsk, modifier = Modifier.testTag("download_dont_ask"))
            Text(stringResource(R.string.dont_ask_again_turn_it_back), color = TextSecondary, fontSize = 12.sp)
        }
    }
}

internal fun tipsFor(type: DownloadPrompt.Type): List<String> = buildList {
    add(tr(R.string.downloads_keep_going_in_the_background, "Downloads keep going in the background. Progress shows in your notifications and in Downloads."))
    when (type) {
        DownloadPrompt.Type.EPISODES, DownloadPrompt.Type.MOVIE, DownloadPrompt.Type.CURRENT -> {
            add(tr(R.string.one_episode_per_extension_downloads_at, "One episode per extension downloads at a time, so the site doesn't block you."))
            add(tr(R.string.a_fresh_link_is_found_when, "A fresh link is found when each episode starts, so long queues don't expire."))
        }
        DownloadPrompt.Type.YT_VIDEO -> add(tr(R.string.hd_video_and_its_sound_download, "HD video and its sound download separately and are joined on your phone."))
        DownloadPrompt.Type.YT_AUDIO -> add(tr(R.string.audio_only_is_the_smallest_download, "Audio only is the smallest download and plays like any song."))
        DownloadPrompt.Type.LINK -> add(tr(R.string.saved_as_one_video_file_streams, "Saved as one video file. Streams (HLS, DASH) are fetched piece by piece and joined on your phone."))
    }
    add(tr(R.string.uses_mobile_data_when_wi_fi, "Uses mobile data when Wi-Fi is off. Quality and parallel downloads are in Settings → Downloads."))
}

@Composable
private fun InfoLine(icon: ImageVector, text: String, small: Boolean = false) {
    Row(Modifier.padding(vertical = 2.dp), verticalAlignment = Alignment.Top) {
        Icon(icon, null, tint = TextTertiary, modifier = Modifier.padding(top = 1.dp).size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(text, color = if (small) TextTertiary else TextSecondary, fontSize = if (small) 11.sp else 13.sp, lineHeight = if (small) 14.sp else 17.sp)
    }
}

@Composable
private fun KeepOption(selected: Boolean, icon: ImageVector, title: String, body: String, tag: String, onClick: () -> Unit) {
    Surface(
        shape = yuRound(14), color = if (selected) SpotifyGreen.copy(alpha = 0.12f) else GlassFill,
        border = if (selected) BorderStroke(1.dp, SpotifyGreen.copy(alpha = 0.6f)) else null,
        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp).clickable(onClick = onClick).testTag(tag),
    ) {
        Row(Modifier.padding(horizontal = 6.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            RadioButton(selected, onClick)
            Icon(icon, null, tint = if (selected) SpotifyGreen else TextTertiary, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text(title, color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                Text(body, color = TextTertiary, fontSize = 12.sp, lineHeight = 16.sp)
            }
        }
    }
}
