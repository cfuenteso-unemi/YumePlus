/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.tracking

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import dev.asfakul.yumeiro.ui.components.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import dev.asfakul.yumeiro.ui.components.GlassOutlinedButton as OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.online.anime.MyAnimeList
import dev.asfakul.yumeiro.tracking.mal.MalTrack
import dev.asfakul.yumeiro.ui.components.FilterPill
import dev.asfakul.yumeiro.ui.components.YuSheet
import dev.asfakul.yumeiro.ui.theme.DarkOutline
import dev.asfakul.yumeiro.ui.theme.GlassFill
import dev.asfakul.yumeiro.ui.theme.OnAccent
import dev.asfakul.yumeiro.ui.theme.SpotifyGreen
import dev.asfakul.yumeiro.ui.theme.TextPrimary
import dev.asfakul.yumeiro.ui.theme.TextSecondary
import dev.asfakul.yumeiro.ui.theme.TextTertiary
import dev.asfakul.yumeiro.ui.theme.yuRound
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** MAL's own blue for the letter mark (the tracker card in Settings uses the same tone). */
private val MalTone = Color(0xFF2E51A2)

/** Colour of the sync dot: synced green, waiting amber, failed red; none when the series isn't linked. */
private fun dotColor(l: MalTrack.Link?): Color? = when {
    l == null -> null
    l.sync == MalTrack.Sync.FAILED -> Color(0xFFE5484D)
    l.dirty || l.sync == MalTrack.Sync.PENDING -> Color(0xFFF5A524)
    else -> Color(0xFF30A46C)
}

/** One-line state of a link, as the sheet and TalkBack read it. */
@Composable
internal fun malStateText(l: MalTrack.Link?): String = when {
    l == null -> tr(R.string.mal_not_linked, "Not linked to MyAnimeList")
    l.sync == MalTrack.Sync.FAILED -> when (l.error) {
        MalTrack.ERR_SIGNED_OUT -> tr(R.string.mal_err_signin, "MyAnimeList sign-in expired. Sign in again")
        MalTrack.ERR_NOT_FOUND -> tr(R.string.mal_err_notfound, "MyAnimeList doesn't know this id. Pick the title again")
        MalTrack.ERR_NETWORK -> tr(R.string.mal_err_network, "No connection. It will sync when you're back online")
        else -> tr(R.string.mal_err_other, "Couldn't sync: %1\$s", l.error ?: "")
    }
    l.dirty || l.sync == MalTrack.Sync.PENDING -> tr(R.string.mal_pending, "Waiting to sync")
    else -> tr(R.string.mal_synced, "Synced with MyAnimeList")
}

/**
 * r39 item 32: the "MAL" button on a title page (anime, manga or novel). Shows the sync state as a dot and opens
 * [MalTrackSheet]. Hidden when MyAnimeList isn't set up in this build (no client id).
 */
@Composable
fun MalTrackButton(key: String, title: String, manga: Boolean, novel: Boolean = false, modifier: Modifier = Modifier) {
    if (MyAnimeList.clientId().isBlank()) return
    val context = LocalContext.current
    LaunchedEffect(Unit) { withContext(Dispatchers.IO) { MalTrack.ensureLoaded(context) } }
    val links by MalTrack.links.collectAsState()
    val link = links[key]
    var open by remember { mutableStateOf(false) }
    val state = malStateText(link)
    Box(modifier.minimumInteractiveComponentSize().size(44.dp).clip(CircleShape).clickable(onClickLabel = state) { open = true }
        .semantics { contentDescription = "MyAnimeList: $state" }.testTag("mal_track_button"), contentAlignment = Alignment.Center) {
        Box(Modifier.size(30.dp).clip(yuRound(9)).background(MalTone), contentAlignment = Alignment.Center) {
            dev.asfakul.yumeiro.ui.components.BrandMark("mal", "MAL", Color.White, size = 20.dp, fontSize = 10.sp)
        }
        dotColor(link)?.let { c ->
            Box(Modifier.align(Alignment.TopEnd).padding(5.dp).size(10.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.6f)).padding(2.dp)
                .clip(CircleShape).background(c).testTag("mal_track_dot_${link?.sync?.name?.lowercase()}"))
        }
    }
    if (open) MalTrackSheet(key, title, manga, novel, onDismiss = { open = false })
}

@OptIn(ExperimentalLayoutApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun MalTrackSheet(key: String, title: String, manga: Boolean, novel: Boolean, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val links by MalTrack.links.collectAsState()
    val link = links[key]
    val signedIn = remember { MyAnimeList.signedIn }
    var searching by remember(link == null) { mutableStateOf(link == null) }
    YuSheet(onDismissRequest = onDismiss, modifier = Modifier.testTag("mal_track_sheet")) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(36.dp).clip(yuRound(11)).background(MalTone), contentAlignment = Alignment.Center) {
                    dev.asfakul.yumeiro.ui.components.BrandMark("mal", "MAL", Color.White, size = 24.dp)
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("MyAnimeList", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                    Text(malStateText(link), color = if (link?.sync == MalTrack.Sync.FAILED) MaterialTheme.colorScheme.error else TextTertiary,
                        fontSize = 12.sp, maxLines = 2, modifier = Modifier.testTag("mal_track_state"))
                }
            }
            if (!signedIn || link?.error == MalTrack.ERR_SIGNED_OUT) {
                Text(tr(R.string.mal_signin_hint, "Sign in to MyAnimeList to send your progress. YumePlus only sends; it never changes your library from MAL."),
                    color = TextSecondary, fontSize = 13.sp)
                Button(onClick = {
                    MyAnimeList.loginUrl(context)?.let { u -> runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(u)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
                }, shape = yuRound(18), colors = ButtonDefaults.buttonColors(containerColor = SpotifyGreen, contentColor = OnAccent),
                    modifier = Modifier.testTag("mal_track_signin")) { Text(tr(R.string.sign_in, "Sign in")) }
            }
            if (searching || link == null) MalSearch(title, manga, novel, onPick = { h ->
                MalTrack.link(context, key, h.id, manga, h.title, manual = true)
                searching = false
            })
            else MalEditor(link, manga, onChangeLink = { searching = true }, onUnlink = { MalTrack.unlink(context, key) })
        }
    }
}

@Composable
private fun MalSearch(title: String, manga: Boolean, novel: Boolean, onPick: (MalTrack.Hit) -> Unit) {
    val context = LocalContext.current
    var query by remember { mutableStateOf(title) }
    var hits by remember { mutableStateOf<List<MalTrack.Hit>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    LaunchedEffect(query, attempt) {
        error = null
        delay(350) // typing: one search when the person pauses
        hits = null
        try { hits = MalTrack.search(context, query, manga, novel) }
        catch (e: CancellationException) { throw e }
        catch (e: Exception) { hits = emptyList(); error = if (e is java.io.IOException && e !is MalTrack.MalHttp) tr(R.string.mal_err_network, "No connection. It will sync when you're back online") else e.message }
    }
    OutlinedTextField(
        value = query, onValueChange = { query = it.take(80) }, singleLine = true,
        leadingIcon = { Icon(Icons.Default.Search, null, tint = TextTertiary) },
        placeholder = { Text(tr(R.string.mal_search_hint, "Search MyAnimeList, or type id:12345"), color = TextTertiary) },
        supportingText = { Text(tr(R.string.mal_id_hint, "Tip: id:<MAL id> links one exact title"), color = TextTertiary, fontSize = 11.sp) },
        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = SpotifyGreen, unfocusedBorderColor = DarkOutline, focusedTextColor = TextPrimary, unfocusedTextColor = TextPrimary),
        modifier = Modifier.fillMaxWidth().testTag("mal_track_search"),
    )
    val list = hits
    when {
        list == null -> Text(tr(R.string.mal_searching, "Searching…"), color = TextTertiary, fontSize = 13.sp)
        error != null -> Row(verticalAlignment = Alignment.CenterVertically) {
            Text(error.orEmpty(), color = MaterialTheme.colorScheme.error, fontSize = 13.sp, modifier = Modifier.weight(1f))
            TextButton(onClick = { attempt++ }) { Text(tr(R.string.retry, "Retry")) }
        }
        list.isEmpty() -> Text(tr(R.string.mal_no_match, "No match. Try another title, or id:<MAL id>"), color = TextTertiary, fontSize = 13.sp, modifier = Modifier.testTag("mal_track_nomatch"))
        else -> list.forEach { h ->
            Row(Modifier.fillMaxWidth().clip(yuRound(12)).background(GlassFill).clickable { onPick(h) }.padding(8.dp).testTag("mal_track_hit"),
                verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.width(40.dp).aspectRatio(0.7f).clip(yuRound(6)).background(Color.Black.copy(alpha = 0.2f))) {
                    if (h.picture != null) coil.compose.AsyncImage(model = h.picture, contentDescription = null, contentScale = androidx.compose.ui.layout.ContentScale.Crop, modifier = Modifier.matchParentSizeCompat())
                }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(h.title, color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(listOfNotNull(h.type?.replace('_', ' ')?.uppercase(), h.total?.let { "$it ${if (manga) "ch" else "ep"}" }, "id ${h.id}").joinToString(" · "),
                        color = TextTertiary, fontSize = 11.sp)
                }
            }
        }
    }
}

private fun Modifier.matchParentSizeCompat(): Modifier = this.then(Modifier.fillMaxWidth().aspectRatio(0.7f))

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MalEditor(link: MalTrack.Link, manga: Boolean, onChangeLink: () -> Unit, onUnlink: () -> Unit) {
    val context = LocalContext.current
    var status by remember(link.key, link.at) { mutableStateOf(link.status) }
    var score by remember(link.key, link.at) { mutableIntStateOf(link.score) }
    var rewatches by remember(link.key, link.at) { mutableIntStateOf(link.rewatches) }
    val changed = status != link.status || score != link.score || rewatches != link.rewatches
    Row(Modifier.fillMaxWidth().clip(yuRound(12)).background(GlassFill).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(link.title, color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.testTag("mal_track_linked"))
            Text("MAL id ${link.malId}", color = TextTertiary, fontSize = 11.sp)
        }
        TextButton(onClick = onChangeLink, modifier = Modifier.testTag("mal_track_change")) { Text(tr(R.string.mal_change, "Change")) }
    }
    Text(tr(R.string.mal_status, "Status"), color = TextSecondary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        MalTrack.Status.entries.forEach { s ->
            FilterPill(statusLabel(s, manga), status == s, { status = if (status == s) null else s }, testTag = "mal_status_${s.name.lowercase()}")
        }
    }
    Text(tr(R.string.mal_score, "Score"), color = TextSecondary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        (0..10).forEach { n -> FilterPill(if (n == 0) "–" else n.toString(), score == n, { score = n }, testTag = "mal_score_$n") }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(if (manga) tr(R.string.mal_rereads, "Times reread") else tr(R.string.mal_rewatches, "Times rewatched"), color = TextSecondary, fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
        IconButton(onClick = { rewatches = (rewatches - 1).coerceAtLeast(0) }, modifier = Modifier.testTag("mal_rewatch_minus")) { Icon(Icons.Default.Remove, "−", tint = TextPrimary) }
        Text(rewatches.toString(), color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp, modifier = Modifier.testTag("mal_rewatch_count"))
        IconButton(onClick = { rewatches = (rewatches + 1).coerceAtMost(999) }, modifier = Modifier.testTag("mal_rewatch_plus")) { Icon(Icons.Default.Add, "+", tint = TextPrimary) }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        TextButton(onClick = onUnlink, modifier = Modifier.testTag("mal_track_unlink")) { Text(tr(R.string.mal_unlink, "Remove link"), color = MaterialTheme.colorScheme.error) }
        Spacer(Modifier.weight(1f))
        OutlinedButton(onClick = { MalTrack.syncNow(context) }, shape = yuRound(18), contentPadding = PaddingValues(horizontal = 14.dp),
            modifier = Modifier.testTag("mal_track_sync")) { Text(tr(R.string.sync_now, "Sync now")) }
        Button(onClick = { MalTrack.edit(context, link.key, status, score, rewatches) }, enabled = changed, shape = yuRound(18),
            colors = ButtonDefaults.buttonColors(containerColor = SpotifyGreen, contentColor = OnAccent), modifier = Modifier.testTag("mal_track_save")) {
            Text(tr(R.string.save, "Save"))
        }
    }
    Spacer(Modifier.height(4.dp))
}

@Composable
private fun statusLabel(s: MalTrack.Status, manga: Boolean): String = when (s) {
    MalTrack.Status.WATCHING -> if (manga) tr(R.string.mal_st_reading, "Reading") else tr(R.string.mal_st_watching, "Watching")
    MalTrack.Status.COMPLETED -> tr(R.string.mal_st_completed, "Completed")
    MalTrack.Status.ON_HOLD -> tr(R.string.mal_st_on_hold, "On hold")
    MalTrack.Status.DROPPED -> tr(R.string.mal_st_dropped, "Dropped")
    MalTrack.Status.PLANNING -> if (manga) tr(R.string.mal_st_plan_read, "Plan to read") else tr(R.string.mal_st_plan_watch, "Plan to watch")
}

/**
 * r39 item 32: under the MyAnimeList card in Settings → Tracking — what is waiting, the last problem with a way
 * to fix it, and Sync now (always there, not only with Tracking V2).
 */
@Composable
fun MalSyncRow(onSignIn: () -> Unit) {
    val context = LocalContext.current
    LaunchedEffect(Unit) { withContext(Dispatchers.IO) { MalTrack.ensureLoaded(context) } }
    val links by MalTrack.links.collectAsState()
    val waiting = links.values.count { it.dirty || it.sync != MalTrack.Sync.SYNCED }
    val failed = links.values.filter { it.sync == MalTrack.Sync.FAILED }.maxByOrNull { it.at }
    Column(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    if (waiting == 0) tr(R.string.mal_all_synced, "%1\$d linked · all synced", links.size)
                    else tr(R.string.mal_waiting, "%1\$d linked · %2\$d waiting to sync", links.size, waiting),
                    color = TextSecondary, fontSize = 12.sp, modifier = Modifier.testTag("mal_sync_waiting"),
                )
                Text(tr(R.string.mal_one_way, "YumePlus sends to MAL. Changes made on MAL are never copied back."), color = TextTertiary, fontSize = 11.sp)
            }
            OutlinedButton(onClick = { MalTrack.syncNow(context); dev.asfakul.yumeiro.ui.components.AppMessages.show(context, tr(R.string.mal_syncing, "Syncing with MyAnimeList…")) },
                shape = yuRound(18), contentPadding = PaddingValues(horizontal = 14.dp), modifier = Modifier.testTag("mal_sync_now")) { Text(tr(R.string.sync_now, "Sync now")) }
        }
        if (failed != null) Row(verticalAlignment = Alignment.CenterVertically) {
            Text("${failed.title}: ${malStateText(failed)}", color = MaterialTheme.colorScheme.error, fontSize = 12.sp, maxLines = 2,
                overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).testTag("mal_sync_error"))
            if (failed.error == MalTrack.ERR_SIGNED_OUT) TextButton(onClick = onSignIn, modifier = Modifier.testTag("mal_sync_reauth")) { Text(tr(R.string.sign_in, "Sign in")) }
        }
    }
}

/** r39 item 32: "Count as watched at N %" for every tracker (default 85 %). */
@Composable
fun TrackThresholdCard() {
    val context = LocalContext.current
    var p by remember { mutableIntStateOf(dev.asfakul.yumeiro.tracking.TrackThreshold.percent()) }
    Column(Modifier.fillMaxWidth().clip(yuRound(14)).background(GlassFill).padding(14.dp).testTag("track_threshold_card")) {
        Text(tr(R.string.track_threshold, "Count as watched at %1\$d%%", p), color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp,
            modifier = Modifier.testTag("track_threshold_label"))
        Text(tr(R.string.track_threshold_sub, "An episode is sent to your trackers once you've watched this much of it"), color = TextTertiary, fontSize = 12.sp)
        androidx.compose.material3.Slider(
            value = p.toFloat(), onValueChange = { p = (Math.round(it / 5f) * 5) },
            onValueChangeFinished = { dev.asfakul.yumeiro.tracking.TrackThreshold.set(context, p) },
            valueRange = dev.asfakul.yumeiro.tracking.TrackThreshold.MIN.toFloat()..dev.asfakul.yumeiro.tracking.TrackThreshold.MAX.toFloat(), steps = 9,
            colors = androidx.compose.material3.SliderDefaults.colors(thumbColor = SpotifyGreen, activeTrackColor = SpotifyGreen),
            modifier = Modifier.fillMaxWidth().testTag("track_threshold_slider"),
        )
    }
}
