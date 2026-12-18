/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.cloud

import android.content.Context
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.cloud.CloudEntry
import dev.asfakul.yumeiro.cloud.CloudIndex
import dev.asfakul.yumeiro.cloud.CloudNav
import dev.asfakul.yumeiro.cloud.CloudPlay
import dev.asfakul.yumeiro.cloud.CloudSettings
import dev.asfakul.yumeiro.cloud.CloudUpload
import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.stream.IncomingMedia
import dev.asfakul.yumeiro.stream.StreamDownload
import dev.asfakul.yumeiro.online.download.ExternalDownloader
import dev.asfakul.yumeiro.stream.StreamFormat
import dev.asfakul.yumeiro.stream.StreamRequest
import dev.asfakul.yumeiro.ui.components.AppMessages
import dev.asfakul.yumeiro.ui.components.SubPageHeader

/**
 * r53 item 27 (8, 10, 12): YTG Cloud — the files saved to the person's Telegram, browsed by folder, played without
 * downloading, saved back to the phone, organised; plus storage insights and the cloud's own settings.
 */
@Composable
fun CloudScreen(onBack: () -> Unit, onOpenTelegram: () -> Unit) {
    val context = LocalContext.current
    remember(context) { CloudIndex.init(context); CloudSettings.init(context); 0 }
    var tab by rememberSaveable { mutableStateOf(CloudNav.startTab.also { CloudNav.startTab = CloudNav.Tab.FILES }) }
    Column(Modifier.fillMaxSize().testTag("ytg_cloud")) {
        SubPageHeader(title = tr(R.string.ytg_cloud, "YTG Cloud"), onBack = onBack, subtitle = tr(R.string.ytg_cloud_summary, "Save downloads to your own Telegram and play them from there"))
        val tabs = listOf(CloudTabs.FILES, CloudTabs.INSIGHTS, CloudTabs.SETTINGS)
        val current = when (tab) { CloudNav.Tab.SETTINGS -> CloudTabs.SETTINGS; CloudNav.Tab.FILES -> CloudTabs.FILES }
        var shown by rememberSaveable { mutableStateOf(current) }
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).testTag("cloud_tabs")) {
            tabs.forEachIndexed { i, t ->
                SegmentedButton(
                    selected = shown == t, onClick = { shown = t; tab = if (t == CloudTabs.SETTINGS) CloudNav.Tab.SETTINGS else CloudNav.Tab.FILES },
                    shape = SegmentedButtonDefaults.itemShape(i, tabs.size), modifier = Modifier.testTag("cloud_tab_${t.name.lowercase()}"),
                ) { Text(t.label(), maxLines = 1) }
            }
        }
        AnimatedContent(targetState = shown, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "cloud_tab") { t ->
            when (t) {
                CloudTabs.FILES -> CloudFilesTab()
                CloudTabs.INSIGHTS -> CloudInsightsTab()
                CloudTabs.SETTINGS -> CloudSettingsTab(onOpenTelegram)
            }
        }
    }
}

internal enum class CloudTabs {
    FILES, INSIGHTS, SETTINGS;

    fun label(): String = when (this) {
        FILES -> tr(R.string.cloud_files, "Files")
        INSIGHTS -> tr(R.string.cloud_insights, "Insights")
        SETTINGS -> tr(R.string.settings, "Settings")
    }
}

/** What the file actions do (kept out of the composables so they stay short). */
internal object CloudActions {
    /**
     * r54: rename / copy / delete outlive their dialog. They ran in the dialog's own scope, which closed with the
     * dialog, so a delete or copy was cancelled while it waited for Telegram and never said why.
     */
    val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Main.immediate)

    fun failText(t: Throwable): String = when (t) {
        is CloudUpload.NotSignedIn -> tr(R.string.cloud_connect_first, "Connect your Telegram account in Settings → YTG Cloud first.")
        is CloudPlay.WrongPassphrase -> tr(R.string.cloud_wrong_passphrase, "Wrong passphrase")
        is CloudPlay.OtherAccount -> tr(R.string.cloud_other_account, "Saved with another Telegram account. Make it the default in YTG Cloud settings.")
        else -> t.message?.take(160) ?: tr(R.string.something_went_wrong, "Something went wrong")
    }

    fun positionId(e: CloudEntry) = "cloud:" + e.id

    fun play(context: Context, e: CloudEntry, url: String) {
        val pos = context.getSharedPreferences("mt_player_video_prefs", Context.MODE_PRIVATE).getLong("pos_" + positionId(e), 0L)
        IncomingMedia.open(context, StreamRequest(url = url, title = e.name, format = StreamFormat.PROGRESSIVE), id = positionId(e), positionMs = pos, folder = e.folder.ifBlank { null })
    }

    fun download(context: Context, e: CloudEntry, url: String) {
        // r53 (D53-19): the downloader picked in Settings saves it; another app reads the local stream link,
        // and when it can't take it the built-in downloader does.
        val choice = dev.asfakul.yumeiro.online.download.DownloadSettings.downloader.value
        // r55 item 31: why the other app was not used stays in the one message (a second toast replaced it at once).
        var why: String? = null
        if (choice != ExternalDownloader.IN_APP) {
            why = ExternalDownloader.send(context, choice, url, emptyMap(), e.name)
            if (why == null) { AppMessages.success(context, tr(R.string.sent_to, "Sent to %1\$s", ExternalDownloader.label(choice))); return }
        }
        when (val r = StreamDownload.enqueue(context, StreamRequest(url = url, title = dev.asfakul.yumeiro.cloud.CloudNaming.withoutExt(e.name, ""), format = StreamFormat.PROGRESSIVE), sourceUrl = "ytgcloud://" + e.id, keep = true)) {
            is StreamDownload.Outcome.Queued -> tr(R.string.cloud_saving_to_phone, "Saving to this phone: %1\$s", r.title).let { saving ->
                if (why == null) AppMessages.success(context, saving) else AppMessages.info(context, "$why · $saving")
            }
            is StreamDownload.Outcome.Refused -> AppMessages.error(context, listOfNotNull(why, r.message).joinToString(" · "))
        }
    }
}
