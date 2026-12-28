/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.music

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import dev.asfakul.yumeiro.ui.components.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.data.model.AudioTrack
import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.music.server.MusicServer
import dev.asfakul.yumeiro.ui.components.SubPageHeader
import dev.asfakul.yumeiro.ui.theme.SpotifyGreen
import dev.asfakul.yumeiro.ui.theme.TextPrimary
import dev.asfakul.yumeiro.ui.theme.TextSecondary
import dev.asfakul.yumeiro.ui.theme.yuRound
import kotlinx.coroutines.launch

/**
 * r50 item 41: Music → "Music server · Lossless". Connect once (address, user, password); then the newest albums,
 * search, an album's songs with their real format ("FLAC · 24-bit / 96 kHz"), and tap to play the original file.
 */
@Composable
fun MusicServerScreen(onBack: () -> Unit, onPlay: (AudioTrack, List<AudioTrack>) -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val config by MusicServer.config.collectAsState()
    LaunchedEffect(Unit) { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { MusicServer.load(context) } }
    var openAlbum by remember { mutableStateOf<MusicServer.Album?>(null) }
    BackHandler(enabled = openAlbum != null) { openAlbum = null }
    Column(modifier.fillMaxSize().testTag("music_server_page")) {
        SubPageHeader(
            title = openAlbum?.name ?: tr(R.string.music_server, "Music server"),
            onBack = { if (openAlbum != null) openAlbum = null else onBack() },
            handleBack = openAlbum == null,
            subtitle = openAlbum?.artist ?: config?.let { tr(R.string.music_server_lossless_from, "Lossless from %1\$s", it.name.ifBlank { it.url }) },
            actions = {
                if (config != null && openAlbum == null) IconButton(onClick = { MusicServer.disconnect(context) }, modifier = Modifier.testTag("music_server_disconnect")) {
                    Icon(Icons.AutoMirrored.Filled.Logout, tr(R.string.music_server_disconnect, "Disconnect"), tint = TextPrimary)
                }
            },
        )
        val c = config
        when {
            c == null -> ConnectForm()
            openAlbum != null -> AlbumSongs(openAlbum!!, onPlay)
            else -> Albums(c) { openAlbum = it }
        }
    }
}

@Composable
private fun ConnectForm() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var url by rememberSaveable { mutableStateOf("") }
    var user by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.testTag("music_server_connect")) {
        item {
            Text(
                tr(R.string.music_server_intro, "Stream your own music library in its original quality (FLAC, ALAC, WAV) from a Navidrome, Gonic, Airsonic or other Subsonic-compatible server. On mobile data your Audio quality limit still applies."),
                color = TextSecondary, fontSize = 14.sp,
            )
        }
        item {
            OutlinedTextField(url, { url = it; error = null }, label = { Text(tr(R.string.music_server_address, "Server address")) },
                placeholder = { Text("http://192.168.1.5:4533") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next),
                modifier = Modifier.fillMaxWidth().testTag("music_server_url"))
        }
        item {
            OutlinedTextField(user, { user = it; error = null }, label = { Text(tr(R.string.user_name, "User name")) }, singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next), modifier = Modifier.fillMaxWidth().testTag("music_server_user"))
        }
        item {
            OutlinedTextField(password, { password = it; error = null }, label = { Text(tr(R.string.password, "Password")) }, singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                modifier = Modifier.fillMaxWidth().testTag("music_server_password"))
        }
        error?.let { e -> item { Text(e, color = androidx.compose.material3.MaterialTheme.colorScheme.error, fontSize = 13.sp, modifier = Modifier.testTag("music_server_error")) } }
        item {
            Button(
                onClick = {
                    busy = true; error = null
                    scope.launch {
                        MusicServer.connect(context, url, user, password).onFailure { e -> error = e.message ?: tr(R.string.music_server_failed, "Could not connect") }
                        busy = false
                    }
                },
                enabled = !busy && url.isNotBlank() && user.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = SpotifyGreen),
                modifier = Modifier.fillMaxWidth().height(48.dp).testTag("music_server_connect_btn"),
            ) {
                if (busy) CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                else Text(tr(R.string.music_server_connect, "Connect"))
            }
        }
    }
}

@Composable
private fun Albums(config: MusicServer.Config, onOpen: (MusicServer.Album) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var query by rememberSaveable { mutableStateOf("") }
    var albums by remember { mutableStateOf<List<MusicServer.Album>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var tick by remember { mutableStateOf(0) }
    LaunchedEffect(config, query, tick) {
        error = null
        if (query.isNotBlank()) kotlinx.coroutines.delay(350)
        albums = runCatching {
            if (query.isBlank()) MusicServer.albums(context) else MusicServer.search(context, query.trim()).first
        }.onFailure { error = it.message }.getOrNull() ?: emptyList()
    }
    LazyColumn(contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.testTag("music_server_albums")) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(query, { query = it }, label = { Text(tr(R.string.music_server_search, "Search albums")) }, singleLine = true,
                    modifier = Modifier.weight(1f).testTag("music_server_search"))
                IconButton(onClick = { tick++ }, modifier = Modifier.testTag("music_server_refresh")) { Icon(Icons.Default.Refresh, tr(R.string.refresh, "Refresh"), tint = TextPrimary) }
            }
        }
        val list = albums
        val err = error // r75: captured; the item can recompose after Retry has cleared the state (NPE)
        when {
            err != null -> item { Text(err, color = TextSecondary, modifier = Modifier.padding(8.dp).testTag("music_server_error")) }
            list == null -> item { Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = SpotifyGreen) } }
            list.isEmpty() -> item { Text(tr(R.string.music_server_no_albums, "No albums found"), color = TextSecondary, modifier = Modifier.padding(8.dp)) }
            else -> items(list, key = { "a_" + it.id }) { a ->
                Row(
                    Modifier.fillMaxWidth().clip(yuRound(12)).background(TextPrimary.copy(alpha = 0.05f)).clickable { onOpen(a) }.padding(8.dp).testTag("music_server_album"),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Cover(a.cover, 56)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(a.name, color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(listOfNotNull(a.artist.ifBlank { null }, a.year?.toString(), tracksLabel(a.songs)).joinToString(" · "), color = TextSecondary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

@Composable
private fun AlbumSongs(album: MusicServer.Album, onPlay: (AudioTrack, List<AudioTrack>) -> Unit) {
    val context = LocalContext.current
    var songs by remember(album.id) { mutableStateOf<List<MusicServer.Song>?>(null) }
    var error by remember(album.id) { mutableStateOf<String?>(null) }
    LaunchedEffect(album.id) { songs = runCatching { MusicServer.album(context, album.id) }.onFailure { error = it.message }.getOrNull() ?: emptyList() }
    val list = songs
    val tracks = remember(list) { list.orEmpty().map { MusicServer.track(it) } }
    val err = error // r75: captured; the item can recompose after Retry has cleared the state (NPE)
    LazyColumn(contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.testTag("music_server_songs")) {
        when {
            err != null -> item { Text(err, color = TextSecondary, modifier = Modifier.padding(8.dp).testTag("music_server_error")) }
            list == null -> item { Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = SpotifyGreen) } }
            else -> items(list.indices.toList(), key = { "s_" + list[it].id }) { i ->
                val s = list[i]
                Row(
                    Modifier.fillMaxWidth().clip(yuRound(12)).background(TextPrimary.copy(alpha = 0.05f)).clickable { onPlay(tracks[i], tracks) }.padding(10.dp).testTag("music_server_song"),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(s.title, color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(s.artist, color = TextSecondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    val q = s.qualityLabel
                    if (q.isNotBlank()) {
                        Spacer(Modifier.width(8.dp))
                        Text(
                            q, fontSize = 11.sp, fontWeight = FontWeight.Bold,
                            color = if (s.lossless) SpotifyGreen else TextSecondary,
                            modifier = Modifier.clip(yuRound(8)).background((if (s.lossless) SpotifyGreen else TextSecondary).copy(alpha = 0.14f))
                                .padding(horizontal = 8.dp, vertical = 3.dp).testTag(if (s.lossless) "music_server_lossless" else "music_server_lossy"),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun Cover(cover: String?, sizeDp: Int) {
    Box(Modifier.size(sizeDp.dp).clip(yuRound(10)).background(TextPrimary.copy(alpha = 0.08f)), contentAlignment = Alignment.Center) {
        Icon(Icons.Default.MusicNote, null, tint = TextSecondary, modifier = Modifier.size((sizeDp / 2).dp))
        if (cover != null) AsyncImage("${MusicServer.ART_SCHEME}:$cover", null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
    }
}
