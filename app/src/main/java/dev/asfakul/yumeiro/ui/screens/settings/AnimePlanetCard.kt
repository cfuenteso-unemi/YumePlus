/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.settings

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.tracking.AnimePlanetExport
import dev.asfakul.yumeiro.tracking.mal.MalTrack
import dev.asfakul.yumeiro.ui.components.AppMessages
import dev.asfakul.yumeiro.ui.components.GlassOutlinedButton as OutlinedButton
import dev.asfakul.yumeiro.ui.theme.GlassFill
import dev.asfakul.yumeiro.ui.theme.TextPrimary
import dev.asfakul.yumeiro.ui.theme.TextTertiary
import dev.asfakul.yumeiro.ui.theme.yuRound
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * r44 N11 (issue #83): Anime-Planet has no API to sign in to, so its card saves the list Anime-Planet imports
 * (MyAnimeList XML, anime and manga apart) and opens Anime-Planet's import page.
 */
@Composable
internal fun AnimePlanetCard() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { withContext(Dispatchers.IO) { MalTrack.ensureLoaded(context) } }
    val links by MalTrack.links.collectAsState()
    val anime = AnimePlanetExport.linksFor(links.values, manga = false)
    val manga = AnimePlanetExport.linksFor(links.values, manga = true)
    fun save(uri: Uri?, list: List<MalTrack.Link>, isManga: Boolean) {
        if (uri == null) return
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching { context.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(AnimePlanetExport.xml(list, isManga).toByteArray()) } }.isSuccess
            }
            if (ok) AppMessages.success(context, tr(R.string.r44_ap_saved, "Saved %1\$d titles. Import the file on Anime-Planet.", list.size))
            else AppMessages.error(context, tr(R.string.r44_ap_failed, "Could not save the file"))
        }
    }
    val animeOut = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/xml")) { save(it, anime, false) }
    val mangaOut = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/xml")) { save(it, manga, true) }
    Card(Modifier.fillMaxWidth().testTag("anime_planet_card"), shape = yuRound(14), colors = CardDefaults.cardColors(containerColor = GlassFill)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Anime-Planet", color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
            Text(
                tr(R.string.r44_ap_explain, "Anime-Planet has no way for apps to sign in, so YumePlus saves your list as a file Anime-Planet imports. It holds the titles linked to MyAnimeList here."),
                color = TextTertiary, fontSize = 12.sp, modifier = Modifier.testTag("anime_planet_explain"),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { animeOut.launch("yumeiro-anime-planet-anime.xml") }, enabled = anime.isNotEmpty(), modifier = Modifier.testTag("anime_planet_export_anime")) {
                    Text(tr(R.string.r44_ap_anime, "Anime (%1\$d)", anime.size))
                }
                OutlinedButton(onClick = { mangaOut.launch("yumeiro-anime-planet-manga.xml") }, enabled = manga.isNotEmpty(), modifier = Modifier.testTag("anime_planet_export_manga")) {
                    Text(tr(R.string.r44_ap_manga, "Manga (%1\$d)", manga.size))
                }
            }
            OutlinedButton(onClick = {
                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(AnimePlanetExport.IMPORT_PAGE)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    .onFailure { AppMessages.error(context, tr(R.string.r44_ap_no_browser, "No browser to open Anime-Planet")) }
            }, modifier = Modifier.testTag("anime_planet_open_import")) { Text(tr(R.string.r44_ap_open, "Open Anime-Planet import")) }
        }
    }
}
