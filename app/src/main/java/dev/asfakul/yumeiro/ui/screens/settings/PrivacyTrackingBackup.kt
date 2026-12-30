/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.settings

import dev.asfakul.yumeiro.l10n.tr
import androidx.compose.ui.res.stringResource
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.ui.components.TsukiDialog
import android.app.Activity
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import dev.asfakul.yumeiro.ui.components.GlassOutlinedButton as OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.asfakul.yumeiro.backup.Backup
import dev.asfakul.yumeiro.network.NetworkClient
import dev.asfakul.yumeiro.online.OnlineErrors
import dev.asfakul.yumeiro.online.OnlineSettings
import dev.asfakul.yumeiro.online.runCancellable
import dev.asfakul.yumeiro.online.anime.AniList
import dev.asfakul.yumeiro.online.anime.MyAnimeList
import dev.asfakul.yumeiro.security.Privacy
import dev.asfakul.yumeiro.tracking.Kitsu
import dev.asfakul.yumeiro.tracking.Trakt
import dev.asfakul.yumeiro.tracking.Simkl
import dev.asfakul.yumeiro.scrobble.LastFm
import dev.asfakul.yumeiro.scrobble.Scrobbler
import dev.asfakul.yumeiro.lyrics.LrcLib
import dev.asfakul.yumeiro.ui.components.AppMessages
import dev.asfakul.yumeiro.ui.components.SubPageHeader
import dev.asfakul.yumeiro.ui.theme.GlassFill
import dev.asfakul.yumeiro.ui.theme.OnAccent
import dev.asfakul.yumeiro.ui.theme.SpotifyGreen
import dev.asfakul.yumeiro.ui.theme.TextPrimary
import dev.asfakul.yumeiro.ui.theme.TextSecondary
import dev.asfakul.yumeiro.ui.theme.TextTertiary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import dev.asfakul.yumeiro.ui.theme.yuRound

@Composable
private fun Section(title: String, hint: String? = null, content: @Composable () -> Unit) {
    Text(title, color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp, modifier = Modifier.padding(top = 14.dp))
    if (hint != null) Text(hint, color = TextTertiary, fontSize = 12.sp)
    Spacer(Modifier.height(8.dp))
    Card(Modifier.fillMaxWidth(), shape = yuRound(14), colors = CardDefaults.cardColors(containerColor = GlassFill)) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 6.dp)) { content() }
    }
}

// region Privacy

/** Privacy → the Privacy screen (Home shortcut) and the Privacy & security page show the same lock rows. */
@Composable
fun PrivacyScreen(onBack: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        SubPageHeader(title = tr(R.string.privacy, "Privacy"), onBack = onBack)
        Column(Modifier.verticalScroll(dev.asfakul.yumeiro.ui.components.ScrollMemory.scroll("privacy")).padding(horizontal = 16.dp).padding(bottom = 48.dp)) {
            PrivacyLockSections()
        }
    }
}

/**
 * Incognito, app lock and hide-in-recents. FINAL-47: Profiles and Private downloads used to be
 * here too; they are now on Settings → Profiles and Settings → Downloads.
 */
@Composable
internal fun PrivacyLockSections() {
    val context = LocalContext.current
    val activity = context as? Activity
    val nav by dev.asfakul.yumeiro.ui.navigation.NavPrefs.config.collectAsState()
    val lock by Privacy.lockEnabled.collectAsState()
    val after by Privacy.lockAfter.collectAsState()
    val hide by Privacy.hideInRecents.collectAsState()
    Column(Modifier.testTag("privacy_lock_sections")) {
        if ("more" !in nav.pinnedIds) {
            val incognito by Privacy.incognito.collectAsState()
            Section(tr(R.string.incognito_mode, "Incognito mode"), tr(R.string.while_on_nothing_you_watch_read, "While on, nothing you watch, read or listen to is saved: no history, no Continue watching, no tracker updates.")) {
                SettingsToggleRow(tr(R.string.incognito, "Incognito"), if (incognito) tr(R.string.on_history_is_paused, "On — history is paused") else tr(R.string.off, "Off"), incognito, { Privacy.setIncognito(context, it) }, "privacy_incognito")
            }
        }
        Section(tr(R.string.app_lock, "App lock"), tr(R.string.ask_for_your_fingerprint_face_or, "Ask for your fingerprint, face or screen lock when YumePlus opens.")) {
            SettingsToggleRow(tr(R.string.lock_yumeiro, "Lock YumePlus"), if (Privacy.canAuthenticate(context)) tr(R.string.uses_the_devices_own_lock, "Uses the device's own lock") else tr(R.string.set_a_screen_lock_in_android, "Set a screen lock in Android settings first"), lock, { on ->
                if (activity != null) Privacy.setLockEnabled(activity, on) { ok -> if (!ok && on) AppMessages.error(context, "App lock wasn't turned on") }
            }, "privacy_lock")
            if (lock) {
                val options = listOf(0 to tr(R.string.every_time, "Every time"), 60 to tr(R.string.after_1_minute, "After 1 minute"), 300 to tr(R.string.after_5_minutes, "After 5 minutes"), 1800 to tr(R.string.after_30_minutes, "After 30 minutes"))
                Text(stringResource(R.string.lock_again), color = TextSecondary, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(vertical = 6.dp)) {
                    options.forEach { (sec, label) ->
                        dev.asfakul.yumeiro.ui.components.FilterPill(label.removePrefix("After "), after == sec, { Privacy.setLockAfter(context, sec) })
                    }
                }
                SettingsToggleRow(tr(R.string.hide_content_in_recents, "Hide content in recents"), tr(R.string.blank_preview_in_the_app_switcher, "Blank preview in the app switcher and no screenshots"), hide, { on -> activity?.let { Privacy.setHideInRecents(it, on) } }, "privacy_hide_recents")
            }
        }
    }
}

/** The Private downloads switch, on Settings → Downloads (FINAL-47; was inside Privacy). */
@Composable
internal fun PrivateDownloadsRows() {
    val context = LocalContext.current
    if (!dev.asfakul.yumeiro.FeatureFlags.on(context, dev.asfakul.yumeiro.FeatureFlags.Flag.PRIVATE_DOWNLOADS)) return
    val stealth by dev.asfakul.yumeiro.online.download.PrivateDownloads.stealth.collectAsState()
    androidx.compose.runtime.LaunchedEffect(Unit) { dev.asfakul.yumeiro.online.download.PrivateDownloads.loadStealth(context) }
    SettingsToggleRow(tr(R.string.hide_the_private_entry, "Hide the Private entry"), if (stealth) tr(R.string.open_it_by_long_pressing_the, "Open it by long-pressing the storage card in Downloads") else tr(R.string.private_is_the_lock_at_the, "Private is the lock at the top of Downloads"), stealth,
        { dev.asfakul.yumeiro.online.download.PrivateDownloads.setStealth(context, it) }, "privacy_vault_stealth")
}

/** "Find lyrics online" (LRCLIB), on Settings → Music & sound (FINAL-47; was in Tracking). */
@Composable
internal fun LyricsOnlineRow() {
    val context = LocalContext.current
    remember { LrcLib.init(context); true }
    val lyricsOnline by LrcLib.enabled.collectAsState()
    SettingsToggleRow(tr(R.string.find_lyrics_online, "Find lyrics online"), tr(R.string.from_lrclib_a_free_open_lyrics, "From LRCLIB, a free open lyrics library. Sends only the song's title, artist, album and length"), lyricsOnline, { LrcLib.setEnabled(context, it) }, "lyrics_online_toggle")
}

// endregion

// region Tracking

private val AniListBlue = androidx.compose.ui.graphics.Color(0xFF3DB4F2)
private val MalBlue = androidx.compose.ui.graphics.Color(0xFF6C8EEF)
private val KitsuOrange = androidx.compose.ui.graphics.Color(0xFFFD755C)
private val TraktRed = androidx.compose.ui.graphics.Color(0xFFED1C24)
private val SimklBlue = androidx.compose.ui.graphics.Color(0xFF3D9BE9)
private val RefractViolet = androidx.compose.ui.graphics.Color(0xFF8B6CF6)
private val MangaBakaAmber = androidx.compose.ui.graphics.Color(0xFFE9A23B)
private val LastFmRed = androidx.compose.ui.graphics.Color(0xFFD51007)
private val SubDlGreen = androidx.compose.ui.graphics.Color(0xFF2FB673)

/**
 * B19: paste a SubDL key, SubDL checks it, then it is saved. Shared by the Tracking page and
 * Settings → Subtitles so both say the same thing. The form stays open with the reason on failure.
 */
/** r53 item 10: paste a Refract personal key; Refract checks it (GET /v1/me) before it is saved. */
@Composable
private fun RefractKeyDialog(onDismiss: () -> Unit, onLinked: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var key by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    TsukiDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(tr(R.string.rf_title, "Refract personal key")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(tr(R.string.rf_hint, "In the Refract app open Integrations → Access and connected apps, create a key with Profile read, Library read and write, Lists read and History read and write, and paste it here."), color = TextSecondary, fontSize = 13.sp)
                TextButton(onClick = { dev.asfakul.yumeiro.ui.screens.extras.Links.open(context, dev.asfakul.yumeiro.tracking.Refract.KEY_PAGE) },
                    modifier = Modifier.testTag("refract_key_page")) { Text(tr(R.string.rf_how, "How to create a key"), color = SpotifyGreen, fontSize = 13.sp) }
                OutlinedTextField(key, { key = it; error = null }, singleLine = true, enabled = !busy, label = { Text(tr(R.string.rf_label, "Key (rfk_…)")) },
                    visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth().testTag("refract_key_field"))
                error?.let { e ->
                    Text(e, color = dev.asfakul.yumeiro.ui.theme.WarnTone, fontSize = 13.sp,
                        modifier = Modifier.fillMaxWidth().testTag("refract_key_error").semantics { liveRegion = androidx.compose.ui.semantics.LiveRegionMode.Polite })
                }
                if (busy) LinearProgressIndicator(color = SpotifyGreen, trackColor = GlassFill, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            TextButton(enabled = !busy && key.isNotBlank(), modifier = Modifier.testTag("refract_key_save"), onClick = {
                busy = true; error = null
                scope.launch {
                    val r = withContext(Dispatchers.IO) { dev.asfakul.yumeiro.tracking.Refract.link(context, NetworkClient.get(context), key) }
                    busy = false
                    when (r) {
                        is dev.asfakul.yumeiro.tracking.Refract.KeyCheck.Valid -> onLinked(r.name)
                        dev.asfakul.yumeiro.tracking.Refract.KeyCheck.Rejected -> error = tr(R.string.rf_rejected, "Refract didn't accept this key. Create a new one in the Refract app and paste it again.")
                        is dev.asfakul.yumeiro.tracking.Refract.KeyCheck.Unreachable -> error = r.reason
                    }
                }
            }) { Text(tr(R.string.check_and_save, "Check and save")) }
        },
        dismissButton = { TextButton(enabled = !busy, onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
internal fun SubDlKeyDialog(onDismiss: () -> Unit, onLinked: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var key by remember { mutableStateOf(dev.asfakul.yumeiro.online.OnlineSettings.subdlKey.value) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    TsukiDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(androidx.compose.ui.res.stringResource(dev.asfakul.yumeiro.R.string.subdl_api_key_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(androidx.compose.ui.res.stringResource(dev.asfakul.yumeiro.R.string.subdl_api_key_hint), color = TextSecondary, fontSize = 13.sp)
                TextButton(onClick = { dev.asfakul.yumeiro.ui.screens.extras.Links.open(context, dev.asfakul.yumeiro.online.subtitles.SubDL.KEY_PAGE) },
                    modifier = Modifier.testTag("subdl_key_page")) { Text(androidx.compose.ui.res.stringResource(dev.asfakul.yumeiro.R.string.subdl_get_free_key), color = SpotifyGreen, fontSize = 13.sp) }
                OutlinedTextField(key, { key = it; error = null }, singleLine = true, enabled = !busy, label = { Text(androidx.compose.ui.res.stringResource(dev.asfakul.yumeiro.R.string.subdl_api_key_label)) },
                    visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth().testTag("subdl_key_field"))
                error?.let { e ->
                    Text(e, color = dev.asfakul.yumeiro.ui.theme.WarnTone, fontSize = 13.sp,
                        modifier = Modifier.fillMaxWidth().testTag("subdl_key_error").semantics { liveRegion = androidx.compose.ui.semantics.LiveRegionMode.Polite })
                }
                if (busy) LinearProgressIndicator(color = SpotifyGreen, trackColor = GlassFill, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            TextButton(enabled = !busy && key.isNotBlank(), modifier = Modifier.testTag("subdl_key_save"), onClick = {
                busy = true; error = null
                scope.launch {
                    val r = withContext(Dispatchers.IO) { dev.asfakul.yumeiro.online.subtitles.SubDL.link(context, NetworkClient.get(context), key) }
                    busy = false
                    when (r) {
                        is dev.asfakul.yumeiro.online.subtitles.SubDL.KeyCheck.Valid -> onLinked(r.account ?: tr(R.string.subdl_account, "SubDL account"))
                        dev.asfakul.yumeiro.online.subtitles.SubDL.KeyCheck.Rejected -> error = tr(R.string.subdl_didnt_accept_this_key_copy, "SubDL didn't accept this key. Copy it again from the API page.")
                        is dev.asfakul.yumeiro.online.subtitles.SubDL.KeyCheck.Unreachable -> error = r.reason
                    }
                }
            }) { Text(if (error != null) "Try again" else tr(R.string.check_and_save, "Check and save")) }
        },
        dismissButton = { TextButton(enabled = !busy, onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
fun TrackingScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var refresh by remember { mutableIntStateOf(0) }
    var kitsuForm by remember { mutableStateOf(false) }
    var traktKeys by remember { mutableStateOf(false) }
    var traktCode by remember { mutableStateOf<Trakt.DeviceCode?>(null) }
    var simklKeys by remember { mutableStateOf(false) }
    var simklCode by remember { mutableStateOf<Simkl.DeviceCode?>(null) }
    // R35 item 3: the running code sign-ins, so Cancel / Back / leaving the screen stop the wait.
    var traktJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var simklJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var lastfmUrl by remember { mutableStateOf<String?>(null) }
    var lastfmJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var editId by remember { mutableStateOf<String?>(null) }
    var subdlForm by remember { mutableStateOf(false) }
    var refractForm by remember { mutableStateOf(false) }
    var mangabakaForm by remember { mutableStateOf(false) }
    // A key saved before B19 (Settings → Subtitles) has no account name yet: ask SubDL once.
    LaunchedEffect(Unit) {
        // R35b item 3: these read stored tokens (Keystore), so the check runs off the main thread.
        val ask = withContext(Dispatchers.IO) { dev.asfakul.yumeiro.online.subtitles.SubDL.available() && dev.asfakul.yumeiro.online.subtitles.SubDL.account() == null }
        if (ask) {
            val r = withContext(Dispatchers.IO) { runCatching { dev.asfakul.yumeiro.online.subtitles.SubDL.checkKey(NetworkClient.get(context), dev.asfakul.yumeiro.online.OnlineSettings.subdlKey.value) }.getOrNull() }
            if (r is dev.asfakul.yumeiro.online.subtitles.SubDL.KeyCheck.Valid) { OnlineSettings.setSecret(context, "subdl_user", r.account ?: tr(R.string.subdl_account, "SubDL account")); refresh++ }
        }
    }
    fun open(url: String) = runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        .onFailure { AppMessages.error(context, "No browser to sign in with") }

    Column(Modifier.fillMaxSize().testTag("tracking_screen")) {
        SubPageHeader(title = tr(R.string.tracking, "Tracking"), onBack = onBack, subtitle = tr(R.string.watched_episodes_update_your_lists_automatically, "Watched episodes update your lists automatically"))
        // R35b item 3: the trackers' tokens are opened off the main thread before the cards read them.
        var secretsReady by remember { mutableStateOf(OnlineSettings.secretsWarm) }
        LaunchedEffect(Unit) {
            if (!secretsReady) { withContext(Dispatchers.IO) { OnlineSettings.warmSecrets(context) }; secretsReady = true }
        }
        if (!secretsReady) {
            dev.asfakul.yumeiro.ui.components.SkeletonList(rows = 5, modifier = Modifier.padding(16.dp).testTag("tracking_loading"))
        } else androidx.compose.runtime.key(refresh) {
            Column(Modifier.verticalScroll(dev.asfakul.yumeiro.ui.components.ScrollMemory.scroll("tracking")).padding(horizontal = 16.dp).padding(bottom = 48.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(stringResource(R.string.every_tracker_is_free_kitsu_simkl),
                    color = TextSecondary, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
                TrackingV2Card()
                dev.asfakul.yumeiro.ui.screens.tracking.TrackThresholdCard()

                GroupLabel(tr(R.string.dw_kind_anime, "Anime"))
                val aniId = AniList.clientId().isNotBlank()
                TrackerCard(
                    name = "AniList", guide = SetupGuides.anilist, tint = AniListBlue, user = AniList.user(), configured = aniId, tag = "anilist",
                    onSetUp = { editId = "anilist" }, onSignIn = { AniList.loginUrl(context)?.let { open(it) } },
                    onSignOut = { AniList.signOut(context); refresh++ },
                )

                val malId = MyAnimeList.clientId().isNotBlank()
                TrackerCard(
                    name = "MyAnimeList", guide = SetupGuides.myAnimeList, tint = MalBlue, user = MyAnimeList.user(), configured = malId, tag = "mal",
                    onSetUp = { editId = "mal" }, onSignIn = { MyAnimeList.loginUrl(context)?.let { open(it) } },
                    onSignOut = { MyAnimeList.signOut(context); refresh++ },
                    avatar = dev.asfakul.yumeiro.tracking.mal.MalTrack.avatar(),
                    extra = { if (malId) dev.asfakul.yumeiro.ui.screens.tracking.MalSyncRow(onSignIn = { MyAnimeList.loginUrl(context)?.let { open(it) } }) },
                )
                // r39 item 32: picture and name for an account signed in before r39.
                LaunchedEffect(MyAnimeList.signedIn) {
                    if (MyAnimeList.signedIn && dev.asfakul.yumeiro.tracking.mal.MalTrack.avatar() == null) {
                        runCatching { dev.asfakul.yumeiro.tracking.mal.MalTrack.refreshProfile(context) }
                        if (dev.asfakul.yumeiro.tracking.mal.MalTrack.avatar() != null) refresh++
                    }
                }

                TrackerCard(
                    name = "Kitsu", guide = SetupGuides.kitsu, tint = KitsuOrange, user = Kitsu.user(), configured = true, tag = "kitsu",
                    onSetUp = null, onSignIn = { kitsuForm = true }, onSignOut = { Kitsu.signOut(context); refresh++ },
                )
                // r44 N11 (issue #83): Anime-Planet, export only (it has no API).
                AnimePlanetCard()

                // r75 Q1: MangaBaka, for manga and novels only (OAuth in the browser, or a personal access token).
                GroupLabel(tr(R.string.mb_group, "Manga & novels"))
                TrackerCard(
                    name = "MangaBaka", guide = SetupGuides.mangabaka, tint = MangaBakaAmber, configured = true, tag = "mangabaka",
                    user = dev.asfakul.yumeiro.tracking.MangaBaka.user() ?: if (dev.asfakul.yumeiro.tracking.MangaBaka.signedIn) "MangaBaka" else null,
                    avatar = dev.asfakul.yumeiro.tracking.MangaBaka.avatar(),
                    onSetUp = null, onSignIn = { mangabakaForm = true },
                    onSignOut = {
                        val app = context.applicationContext
                        scope.launch {
                            withContext(Dispatchers.IO) { dev.asfakul.yumeiro.tracking.MangaBaka.signOut(app, NetworkClient.get(app)) }
                            dev.asfakul.yumeiro.tracking.TrackerLists.forget(); refresh++
                        }
                    },
                    extra = {
                        if (dev.asfakul.yumeiro.tracking.MangaBaka.signedIn) Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 8.dp), horizontalArrangement = Arrangement.End) {
                            TextButton(onClick = {
                                dev.asfakul.yumeiro.tracking.TrackerLists.forget(); dev.asfakul.yumeiro.tracking.v2.TrackV2.syncNow(context)
                                AppMessages.success(context, tr(R.string.mb_syncing, "Sending waiting chapters to MangaBaka"))
                            }, modifier = Modifier.testTag("tracker_mangabaka_sync")) { Text(tr(R.string.sync_now, "Sync now"), color = SpotifyGreen) }
                        }
                    },
                )

                GroupLabel(tr(R.string.movies_shows, "Movies & shows"))
                TrackerCard(
                    name = "Trakt", guide = SetupGuides.trakt, tint = TraktRed, user = Trakt.user(), configured = Trakt.configured, tag = "trakt",
                    onSetUp = { traktKeys = true },
                    onSignIn = {
                        traktJob?.cancel()
                        traktJob = scope.launch {
                            runCancellable { withContext(Dispatchers.IO) { Trakt.deviceCode(NetworkClient.get(context)) } }
                                .onSuccess { c -> traktCode = c; open(c.verificationUrl)
                                    runCancellable { Trakt.awaitToken(context, NetworkClient.get(context), c) }
                                        .onSuccess { AppMessages.success(context, tr(R.string.signed_in_to_trakt_as, "Signed in to Trakt as %1\$s", it)) }
                                        .onFailure { if (it !is kotlinx.coroutines.CancellationException) AppMessages.error(context, OnlineErrors.friendly(it)) }
                                    traktCode = null; refresh++ }
                                .onFailure { AppMessages.error(context, OnlineErrors.friendly(it)) }
                        }
                    },
                    onSignOut = { Trakt.signOut(context); refresh++ },
                )

                TrackerCard(
                    name = "Simkl", guide = SetupGuides.simkl, tint = SimklBlue, user = Simkl.user(), configured = Simkl.configured, tag = "simkl",
                    onSetUp = { simklKeys = true },
                    onSignIn = {
                        simklJob?.cancel()
                        simklJob = scope.launch {
                            runCancellable { withContext(Dispatchers.IO) { Simkl.deviceCode(NetworkClient.get(context)) } }
                                .onSuccess { c -> simklCode = c; open(c.verificationUrl)
                                    runCancellable { Simkl.awaitToken(context, NetworkClient.get(context), c) }
                                        .onSuccess { AppMessages.success(context, tr(R.string.signed_in_to_simkl_as, "Signed in to Simkl as %1\$s", it)) }
                                        .onFailure { if (it !is kotlinx.coroutines.CancellationException) AppMessages.error(context, OnlineErrors.friendly(it)) }
                                    simklCode = null; refresh++ }
                                .onFailure { AppMessages.error(context, OnlineErrors.friendly(it)) }
                        }
                    },
                    onSignOut = { Simkl.signOut(context); refresh++ },
                )

                // r53 item 10: Refract, with the user's own personal key.
                TrackerCard(
                    name = "Refract", guide = SetupGuides.refract, tint = RefractViolet, user = dev.asfakul.yumeiro.tracking.Refract.user(), configured = true, tag = "refract",
                    onSetUp = null, onSignIn = { refractForm = true }, onSignOut = { dev.asfakul.yumeiro.tracking.Refract.signOut(context); refresh++ },
                )

                GroupLabel(tr(R.string.subtitles, "Subtitles"))
                TrackerCard(
                    name = "SubDL", guide = SetupGuides.subdl, tint = SubDlGreen,
                    user = dev.asfakul.yumeiro.online.subtitles.SubDL.account() ?: if (dev.asfakul.yumeiro.online.subtitles.SubDL.available()) "your API key" else null,
                    configured = true, tag = "subdl",
                    onSetUp = null, onSignIn = { subdlForm = true },
                    onSignOut = { dev.asfakul.yumeiro.online.subtitles.SubDL.unlink(context); refresh++ },
                )

                GroupLabel(tr(R.string.music, "Music"))
                TrackerCard(
                    name = "Last.fm", guide = SetupGuides.lastfm, tint = LastFmRed, user = LastFm.user(), configured = LastFm.configured, tag = "lastfm",
                    onSetUp = null,
                    onSignIn = {
                        lastfmJob?.cancel()
                        lastfmJob = scope.launch {
                            runCancellable { withContext(Dispatchers.IO) { LastFm.requestToken(NetworkClient.get(context)) } }
                                .onSuccess { (token, url) -> lastfmUrl = url; open(url)
                                    runCancellable { withContext(Dispatchers.IO) { LastFm.awaitSession(context, NetworkClient.get(context), token) } }
                                        .onSuccess { AppMessages.success(context, tr(R.string.scrobbling_to_last_fm_as, "Scrobbling to Last.fm as %1\$s", it)); Scrobbler.flush(context) }
                                        .onFailure { if (it !is kotlinx.coroutines.CancellationException) AppMessages.error(context, OnlineErrors.friendly(it)) }
                                    lastfmUrl = null; refresh++ }
                                .onFailure { AppMessages.error(context, OnlineErrors.friendly(it)) }
                        }
                    },
                    onSignOut = { LastFm.signOut(context); refresh++ },
                )
                if (LastFm.user() != null) {
                    remember { Scrobbler.init(context); true }
                    val on by Scrobbler.enabled.collectAsState()
                    val pending by Scrobbler.pending.collectAsState()
                    GlassGroup {
                        Box(Modifier.padding(horizontal = 12.dp)) {
                            SettingsToggleRow(tr(R.string.scrobble_what_i_play, "Scrobble what I play"), if (pending > 0) tr(R.string.waiting_to_be_sent, "%1\$s waiting to be sent", pending) else tr(R.string.paused_while_incognito, "Paused while incognito"), on, { Scrobbler.setEnabled(context, it) }, "lastfm_scrobble_toggle")
                        }
                    }
                }
                // r76 DRP: Discord Rich Presence (owner decision: Kizzy-style, off until turned on).
                DiscordSection(onChanged = { refresh++ }) { user, onSignIn, onSignOut ->
                    TrackerCard(name = "Discord", guide = SetupGuides.discord, tint = DiscordBlurple, user = user, configured = true, tag = "discord",
                        onSetUp = null, onSignIn = onSignIn, onSignOut = onSignOut)
                }
                Text(stringResource(R.string.tokens_and_keys_are_encrypted_with),
                    color = TextTertiary, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
            }
        }
    }

    editId?.let { which ->
        val isAni = which == "anilist"
        var text by remember(which) { mutableStateOf(OnlineSettings.secret(if (isAni) "anilist_client" else "mal_client").orEmpty()) }
        TsukiDialog(
            onDismissRequest = { editId = null },
            title = { Text(if (isAni) tr(R.string.anilist_client_id, "AniList client ID") else "MyAnimeList client ID") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(if (isAni) tr(R.string.paste_the_client_id_from_anilist, "Paste the Client ID from anilist.co/settings/developer. Its redirect URL must be:") else tr(R.string.paste_the_client_id_from_myanimelist, "Paste the Client ID from myanimelist.net/apiconfig (App Type: Android). Its redirect URL must be:"),
                        color = TextSecondary, fontSize = 13.sp)
                    val redirect = if (isAni) AniList.REDIRECT else MyAnimeList.REDIRECT
                    TextButton(onClick = { copyToClipboard(context, tr(R.string.redirect_url, "Redirect URL"), redirect) }) { Text(redirect + tr(R.string.copy_3, "  ·  Copy"), color = SpotifyGreen, fontSize = 13.sp) }
                    OutlinedTextField(text, { text = it }, singleLine = true, label = { Text(stringResource(R.string.client_id)) }, modifier = Modifier.fillMaxWidth().testTag("tracker_client_id"))
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    OnlineSettings.setSecret(context, if (isAni) "anilist_client" else "mal_client", text.trim().ifBlank { null })
                    editId = null; refresh++
                    if (text.isNotBlank()) AppMessages.success(context, tr(R.string.saved_now_tap_sign_in, "Saved. Now tap Sign in"))
                }) { Text(stringResource(R.string.save)) }
            },
            dismissButton = { TextButton(onClick = { editId = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    if (kitsuForm) {
        var email by remember { mutableStateOf("") }
        var pass by remember { mutableStateOf("") }
        var busy by remember { mutableStateOf(false) }
        // ER-19: the form stays open on failure; a bottom message would sit behind it and the keyboard.
        var error by remember { mutableStateOf<String?>(null) }
        TsukiDialog(
            onDismissRequest = { if (!busy) kitsuForm = false },
            title = { Text(stringResource(R.string.sign_in_to_kitsu)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(email, { email = it }, singleLine = true, label = { Text(stringResource(R.string.e_mail)) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email), modifier = Modifier.fillMaxWidth().testTag("kitsu_email"))
                    OutlinedTextField(pass, { pass = it }, singleLine = true, label = { Text(stringResource(R.string.password)) }, visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password), modifier = Modifier.fillMaxWidth().testTag("kitsu_pass"))
                    Text(stringResource(R.string.your_password_goes_to_kitsu_once), color = TextTertiary, fontSize = 12.sp)
                    error?.let { e ->
                        Text(e, color = dev.asfakul.yumeiro.ui.theme.WarnTone, fontSize = 13.sp,
                            modifier = Modifier.fillMaxWidth().testTag("kitsu_error").semantics { liveRegion = androidx.compose.ui.semantics.LiveRegionMode.Polite })
                    }
                    if (busy) LinearProgressIndicator(color = SpotifyGreen, trackColor = GlassFill, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                TextButton(enabled = !busy && email.isNotBlank() && pass.isNotBlank(), onClick = {
                    busy = true
                    error = null
                    scope.launch {
                        withContext(Dispatchers.IO) { Kitsu.login(context, NetworkClient.get(context), email, pass) }
                            .onSuccess { AppMessages.success(context, tr(R.string.signed_in_to_kitsu_as, "Signed in to Kitsu as %1\$s", it)); kitsuForm = false; refresh++ }
                            .onFailure { error = OnlineErrors.friendly(it) }
                        busy = false
                    }
                }) { Text(if (error != null) tr(R.string.retry, "Retry") else tr(R.string.sign_in, "Sign in")) }
            },
            dismissButton = { TextButton(enabled = !busy, onClick = { kitsuForm = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    if (mangabakaForm) MangaBakaSignInDialog(onDismiss = { mangabakaForm = false }, onBrowser = { url -> mangabakaForm = false; open(url) }) { name ->
        mangabakaForm = false; refresh++
        dev.asfakul.yumeiro.tracking.v2.TrackV2.syncNow(context)
        AppMessages.success(context, tr(R.string.mb_linked, "MangaBaka linked as %1\$s. Chapters you read now go to MangaBaka", name))
    }
    if (refractForm) RefractKeyDialog(onDismiss = { refractForm = false }) { name ->
        refractForm = false; refresh++
        AppMessages.success(context, tr(R.string.rf_linked, "Refract linked as %1\$s. Watched episodes and films now go to Refract", name))
    }
    if (subdlForm) SubDlKeyDialog(onDismiss = { subdlForm = false }) { name ->
        subdlForm = false; refresh++
        AppMessages.success(context, tr(R.string.subdl_linked_as_its_subtitles_now, "SubDL linked as %1\$s. Its subtitles now show in subtitle search", name))
    }
    if (traktKeys) {
        var id by remember { mutableStateOf(OnlineSettings.secret("trakt_client").orEmpty()) }
        var secret by remember { mutableStateOf(OnlineSettings.secret("trakt_secret").orEmpty()) }
        TsukiDialog(
            onDismissRequest = { traktKeys = false },
            title = { Text(stringResource(R.string.trakt_api_app)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.create_a_free_app_at_trakt), color = TextSecondary, fontSize = 13.sp)
                    TextButton(onClick = { copyToClipboard(context, tr(R.string.redirect_uri, "Redirect URI"), SetupGuides.TRAKT_REDIRECT) }) { Text(SetupGuides.TRAKT_REDIRECT + tr(R.string.copy_3, "  ·  Copy"), color = SpotifyGreen, fontSize = 13.sp) }
                    OutlinedTextField(id, { id = it }, singleLine = true, label = { Text(stringResource(R.string.client_id)) }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(secret, { secret = it }, singleLine = true, label = { Text(stringResource(R.string.client_secret_optional)) }, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = { TextButton(onClick = {
                OnlineSettings.setSecret(context, "trakt_client", id.trim().ifBlank { null })
                OnlineSettings.setSecret(context, "trakt_secret", secret.trim().ifBlank { null })
                traktKeys = false; refresh++
            }) { Text(stringResource(R.string.save)) } },
            dismissButton = { TextButton(onClick = { traktKeys = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    if (simklKeys) {
        var id by remember { mutableStateOf(OnlineSettings.secret("simkl_client").orEmpty()) }
        TsukiDialog(
            onDismissRequest = { simklKeys = false },
            title = { Text(stringResource(R.string.your_own_simkl_app)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.optional_leave_empty_to_use_yumeiros), color = TextSecondary, fontSize = 13.sp)
                    OutlinedTextField(id, { id = it }, singleLine = true, label = { Text(stringResource(R.string.client_id)) }, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = { TextButton(onClick = {
                OnlineSettings.setSecret(context, "simkl_client", id.trim().ifBlank { null })
                simklKeys = false; refresh++
            }) { Text(stringResource(R.string.save)) } },
            dismissButton = { TextButton(onClick = { simklKeys = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    simklCode?.let { c ->
        DeviceCodeDialog(service = "Simkl", userCode = c.userCode, url = c.verificationUrl, expiresSec = c.expiresSec, tag = "simkl",
            onOpen = { open(c.verificationUrl) }, onCancel = { simklJob?.cancel(); simklJob = null; simklCode = null })
    }
    lastfmUrl?.let { url ->
        TsukiDialog(
            tone = dev.asfakul.yumeiro.ui.components.DialogTone.INFO,
            // R35b item 3: Back closes it and stops the wait (it was ignored, so the screen looked frozen).
            onDismissRequest = { lastfmJob?.cancel(); lastfmJob = null; lastfmUrl = null },
            title = { Text(stringResource(R.string.approve_on_last_fm)) },
            text = { Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                Text(tr(R.string.tap_yes_allow_access_on_last, "Tap \"Yes, allow access\" on Last.fm, then come back. This finishes on its own."), color = TextSecondary)
                Spacer(Modifier.size(12.dp))
                LinearProgressIndicator(color = SpotifyGreen, trackColor = GlassFill, modifier = Modifier.fillMaxWidth())
            } },
            confirmButton = { TextButton(onClick = { open(url) }) { Text(stringResource(R.string.open_last_fm)) } },
            dismissButton = { TextButton(onClick = { lastfmJob?.cancel(); lastfmUrl = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    traktCode?.let { c ->
        DeviceCodeDialog(service = "Trakt", userCode = c.userCode, url = c.verificationUrl, expiresSec = c.expiresSec, tag = "trakt",
            note = tr(R.string.trakt_development_note, "If Trakt says the app is still in development, only testers can sign in until Trakt approves YumePlus. Tap Cancel."),
            onOpen = { open(c.verificationUrl) }, onCancel = { traktJob?.cancel(); traktJob = null; traktCode = null })
    }
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { traktJob?.cancel(); simklJob?.cancel(); lastfmJob?.cancel() } }
    // R35b item 3: AniList and MyAnimeList finish in the browser and come back through a link; the cards
    // only re-read the saved sign-in on their own taps, so they still said "Sign in" after a good sign-in.
    val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(owner) {
        val obs = androidx.lifecycle.LifecycleEventObserver { _, e -> if (e == androidx.lifecycle.Lifecycle.Event.ON_RESUME) refresh++ }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }
}

@Composable
private fun TrackerCard(
    name: String, guide: SetupGuide, tint: androidx.compose.ui.graphics.Color, user: String?, configured: Boolean, tag: String,
    onSetUp: (() -> Unit)?, onSignIn: () -> Unit, onSignOut: () -> Unit,
    avatar: String? = null, extra: (@Composable () -> Unit)? = null,
) {
    GlassGroup(Modifier.testTag("tracker_$tag")) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(40.dp).clip(yuRound(13)).background(tint.copy(alpha = 0.22f))
                    .border(1.dp, tint.copy(alpha = 0.45f), yuRound(13)),
                contentAlignment = Alignment.Center,
            ) {
                // 22-Dec item 14: the service's real mark (letters only for a service without one).
                dev.asfakul.yumeiro.ui.components.BrandMark(tag, name.take(1), tint, size = 24.dp, fontSize = 18.sp)
                // r39 item 32: the signed-in account's picture over the letter.
                if (user != null && avatar != null) coil.compose.AsyncImage(model = avatar, contentDescription = user, contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                    modifier = Modifier.matchParentSize().clip(yuRound(13)).testTag("tracker_${tag}_avatar"))
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(name, color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    when { user != null -> tr(R.string.signed_in_as, "Signed in as %1\$s", user); !configured -> tr(R.string.needs_a_free_key_tap_for, "Needs a free key. Tap ? for the steps"); else -> tr(R.string.ready_to_sign_in, "Ready to sign in") },
                    color = TextTertiary, fontSize = 12.sp,
                )
            }
            StatusChip(when { user != null -> tr(R.string.linked, "Linked"); !configured -> tr(R.string.set_up, "Set up"); else -> tr(R.string.ready, "Ready") }, when { user != null -> true; !configured -> false; else -> null })
            // B18: setup steps open from "?" instead of a guide card under every tracker.
            GuideHelpButton(guide, tag = "tracker_${tag}_help")
        }
        Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
            if (onSetUp != null && user == null) {
                if (configured) TextButton(onClick = onSetUp, modifier = Modifier.testTag("tracker_${tag}_change")) { Text(stringResource(R.string.change_key), color = TextSecondary) }
                else Button(onClick = onSetUp, shape = yuRound(18), colors = ButtonDefaults.buttonColors(containerColor = SpotifyGreen, contentColor = OnAccent),
                    modifier = Modifier.testTag("tracker_${tag}_setup")) { Text(stringResource(R.string.set_up)) }
            }
            when {
                user != null -> OutlinedButton(onClick = onSignOut, shape = yuRound(18), modifier = Modifier.testTag("tracker_${tag}_signout")) { Text(stringResource(R.string.sign_out)) }
                configured -> Button(onClick = onSignIn, shape = yuRound(18), colors = ButtonDefaults.buttonColors(containerColor = SpotifyGreen, contentColor = OnAccent),
                    modifier = Modifier.testTag("tracker_${tag}_signin")) { Text(stringResource(R.string.sign_in)) }
            }
        }
        extra?.invoke()
    }
}

// endregion

// Backup moved to BackupCenterScreen.kt (Round 12).
