/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.sources

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Surface
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import dev.asfakul.yumeiro.online.web.BrowserCheck
import dev.asfakul.yumeiro.ui.theme.yuRound
import kotlinx.coroutines.CoroutineScope
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.automirrored.filled.Login
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.text.font.FontWeight
import dev.asfakul.yumeiro.ui.components.DialogTone
import dev.asfakul.yumeiro.ui.components.TsukiDialog
import dev.asfakul.yumeiro.ui.components.YuMenu
import dev.asfakul.yumeiro.ui.components.YuMenuItem
import dev.asfakul.yumeiro.ui.screens.online.ErrorColor
import dev.asfakul.yumeiro.ui.theme.TextPrimary
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.online.OnlineErrors
import dev.asfakul.yumeiro.online.OnlineRepository
import dev.asfakul.yumeiro.sources.websites.SiteProbe
import dev.asfakul.yumeiro.sources.websites.SiteTraits
import dev.asfakul.yumeiro.sources.websites.WebsiteSources
import dev.asfakul.yumeiro.ui.components.AppMessages
import dev.asfakul.yumeiro.ui.components.Icon
import dev.asfakul.yumeiro.ui.theme.GlassFill
import dev.asfakul.yumeiro.ui.theme.SpotifyGreen
import dev.asfakul.yumeiro.ui.theme.TextSecondary
import dev.asfakul.yumeiro.ui.theme.TextTertiary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** r54 item 33: Sources → Websites. Websites the user added as sources; + adds one, each row's menu manages it. */
@Composable
internal fun WebsitesTab(nav: SourcesPageNav) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sites by WebsiteSources.sites.collectAsState()
    var busy by remember { mutableStateOf(false) }
    var addOpen by rememberSaveable { mutableStateOf(false) }
    suspend fun addSite(url: String): Boolean {
        busy = true
        val r = WebsiteSources.add(context, url)
        r.onSuccess { AppMessages.success(context, tr(R.string.ua_website_added, "%1\$s added as a source. Its titles are in Browse and Search", it.name)); OnlineRepository.clearCaches() }
            .onFailure { AppMessages.error(context, OnlineErrors.friendly(it), tr(R.string.retry, "Retry")) { scope.launch { addSite(url) } } }
        busy = false
        return r.isSuccess
    }
    Column(Modifier.fillMaxSize()) {
        nav.Header(tr(R.string.ws_title, "Website sources"), tr(R.string.ws_about, "Movie, show, manga and novel websites added as sources")) {
            dev.asfakul.yumeiro.ui.components.AddIconButton(tr(R.string.ws_add, "Add a website"), "hub_websites_add_plus", { addOpen = true })
            dev.asfakul.yumeiro.ui.components.HelpIconButton(tr(R.string.ws_help_title, "About website sources"),
                tr(R.string.ws_help_any, "Add a movie, show, manga or novel website by its address. YumePlus reads its pages (titles, search, episodes or chapters) and opens them in its own player and readers. Sites behind a browser check, a sign-in, scripts YumePlus can't run or copy protection (DRM) may not work."),
                "hub_websites_help")
        }
        if (busy) LinearProgressIndicator(color = SpotifyGreen, trackColor = GlassFill, modifier = Modifier.fillMaxWidth())
        LazyColumn(Modifier.fillMaxSize().testTag("hub_websites"), contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 48.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item("head") { SectionTitle(tr(R.string.ws_yours, "Your websites"), sites.size.toString()) }
            if (sites.isEmpty()) item("none") { HubEmpty(tr(R.string.ws_none, "No websites yet."), tr(R.string.ws_add, "Add a website") to { addOpen = true }) }
            items(sites, key = { it.base }) { s -> SiteRow(s) }
        }
    }
    if (addOpen) dev.asfakul.yumeiro.ui.components.AddLinkSheet(
        tr(R.string.ws_add, "Add a website"), "https://…", tr(R.string.ws_add_hint, "The website's address, for example example.com"), "hub_websites_add",
        onDismiss = { addOpen = false }, onAdd = { addSite(it) },
    )
}

/** r55 item 33: what one site row has open (its menus and dialogs) and is doing. */
private class SiteRowState(signedIn: Boolean) {
    var menu by mutableStateOf(false)
    var kinds by mutableStateOf(false)
    var naming by mutableStateOf(false)
    var removing by mutableStateOf(false)
    var busy by mutableStateOf(false)
    var signedIn by mutableStateOf(signedIn)
}

/**
 * r55 item 33: one added website, managed like an extension: its icon, name, address and content type, and a menu to
 * refresh what Yumeiro learned about it, rename it, change its content type, sign in, pin it to Yumeiro Space,
 * open it in the browser or remove it.
 */
@Composable
private fun SiteRow(s: SiteProbe.Profile) {
    val context = LocalContext.current
    val host = hostOf(s.base)
    val st = remember(host) { SiteRowState(dev.asfakul.yumeiro.online.web.SiteLogins.has(context, host)) }
    Surface(shape = yuRound(18), color = GlassFill, modifier = Modifier.fillMaxWidth().testTag("hub_website_$host")) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            dev.asfakul.yumeiro.ui.screens.online.ExtensionIcon(s.icon, 40.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(s.shown, color = TextPrimary, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(host + " · " + mediaLabel(s.media), color = TextTertiary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (st.signedIn) Text(tr(R.string.signed_in, "Signed in"), color = SpotifyGreen, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
            // r56: the app's own icon button, so a TV remote shows the same focus ring as every other button.
            if (st.busy) androidx.compose.material3.CircularProgressIndicator(Modifier.size(22.dp), color = SpotifyGreen, strokeWidth = 2.dp)
            else Box {
                dev.asfakul.yumeiro.ui.components.YumeIconButton(
                    Icons.Default.MoreVert, stringResource(R.string.more), onClick = { st.menu = true },
                    modifier = Modifier.testTag("hub_website_more_$host"), tint = TextSecondary,
                )
                SiteMenu(s, st)
                KindMenu(s, st)
            }
        }
    }
    SiteDialogs(s, st)
}

@Composable
private fun SiteMenu(s: SiteProbe.Profile, st: SiteRowState) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val host = hostOf(s.base)
    fun pick(action: () -> Unit) { st.menu = false; action() }
    YuMenu(expanded = st.menu, onDismissRequest = { st.menu = false }, title = s.shown) {
        YuMenuItem(text = { Text(stringResource(R.string.refresh)) }, leadingIcon = { Icon(Icons.Default.Refresh, null) }, onClick = { pick { refresh(context, scope, s, st) } })
        YuMenuItem(text = { Text(stringResource(R.string.rename)) }, leadingIcon = { Icon(Icons.Default.Edit, null) }, onClick = { pick { st.naming = true } })
        YuMenuItem(text = { Text(tr(R.string.ws_content_type, "Content type")) }, leadingIcon = { Icon(Icons.Default.Category, null) },
            trailingIcon = { Text(mediaLabel(s.media), color = TextSecondary) }, onClick = { pick { st.kinds = true } }, modifier = Modifier.testTag("hub_website_type_$host"))
        YuMenuItem(
            text = { Text(if (s.pinned) tr(R.string.ws_unpin, "Remove from Space") else tr(R.string.ws_pin, "Pin to Space")) },
            leadingIcon = { Icon(Icons.Default.PushPin, null) }, modifier = Modifier.testTag("hub_website_pin_$host"),
            onClick = { pick { WebsiteSources.setPinned(context, s.base, !s.pinned) } },
        )
        YuMenuItem(text = { Text(stringResource(R.string.sign_in_to_site)) }, leadingIcon = { Icon(Icons.AutoMirrored.Filled.Login, null) }, onClick = {
            pick { BrowserCheck.openSite(s.base + "/", BrowserCheck.Purpose.LOGIN) { ok -> if (ok) { st.signedIn = true; OnlineRepository.clearCaches() } } }
        })
        if (st.signedIn) YuMenuItem(text = { Text(stringResource(R.string.sign_out_of_site)) }, leadingIcon = { Icon(Icons.AutoMirrored.Filled.Logout, null) }, onClick = {
            pick { dev.asfakul.yumeiro.online.web.SiteLogins.remove(context, host); st.signedIn = false; OnlineRepository.clearCaches() }
        })
        YuMenuItem(text = { Text(stringResource(R.string.open_in_browser)) }, leadingIcon = { Icon(Icons.AutoMirrored.Filled.OpenInNew, null) }, onClick = {
            pick { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(s.base + "/")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
        })
        YuMenuItem(text = { Text(stringResource(R.string.remove_2), color = ErrorColor) }, leadingIcon = { Icon(Icons.Default.Delete, null, tint = ErrorColor) },
            onClick = { pick { st.removing = true } }, modifier = Modifier.testTag("hub_website_remove_$host"))
    }
}

private fun refresh(context: Context, scope: CoroutineScope, s: SiteProbe.Profile, st: SiteRowState) {
    st.busy = true
    scope.launch {
        WebsiteSources.refresh(context, s.base)
            .onSuccess { AppMessages.success(context, tr(R.string.updated_2, "Updated") + " · " + it.shown); OnlineRepository.clearCaches() }
            .onFailure { AppMessages.error(context, OnlineErrors.friendly(it)) }
        st.busy = false
    }
}

/** Video, manga or novels: how Yumeiro opens the site's titles (detected when added, the user can correct it). */
@Composable
private fun KindMenu(s: SiteProbe.Profile, st: SiteRowState) {
    val context = LocalContext.current
    YuMenu(expanded = st.kinds, onDismissRequest = { st.kinds = false }, title = tr(R.string.ws_content_type, "Content type")) {
        SiteProbe.Media.entries.forEach { m ->
            YuMenuItem(
                text = { Text(mediaLabel(m)) }, modifier = Modifier.testTag("hub_website_type_${m.name.lowercase()}"),
                trailingIcon = if (m == s.media) ({ Icon(Icons.Default.Check, null, tint = SpotifyGreen) }) else null,
                onClick = { st.kinds = false; WebsiteSources.edit(context, s.base) { it.copy(media = m, mediaSet = true) }; OnlineRepository.clearCaches() },
            )
        }
    }
}

@Composable
private fun SiteDialogs(s: SiteProbe.Profile, st: SiteRowState) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    if (st.naming) dev.asfakul.yumeiro.ui.screens.online.InputDialog(
        title = stringResource(R.string.rename), label = stringResource(R.string.name), hint = s.shown, confirm = tr(R.string.save, "Save"), onDismiss = { st.naming = false },
    ) { text, done -> WebsiteSources.edit(context, s.base) { SiteTraits.renamed(it, text) }; done(null); st.naming = false; OnlineRepository.clearCaches() }
    if (st.removing) TsukiDialog(
        tone = DialogTone.DANGER,
        onDismissRequest = { st.removing = false },
        title = { Text(stringResource(R.string.remove, s.shown), fontWeight = FontWeight.Bold, color = TextPrimary) },
        confirmButton = {
            TextButton(onClick = {
                st.removing = false
                scope.launch {
                    withContext(Dispatchers.IO) { WebsiteSources.remove(context, s.base) }
                    OnlineRepository.clearCaches(); AppMessages.info(context, tr(R.string.removed_2, "Removed %1\$s", s.shown))
                }
            }, modifier = Modifier.testTag("hub_website_remove_ok")) { Text(stringResource(R.string.remove_2), color = ErrorColor, fontWeight = FontWeight.Bold) }
        },
        dismissButton = { TextButton(onClick = { st.removing = false }) { Text(tr(R.string.cancel, "Cancel"), color = TextSecondary) } },
    )
}

private fun mediaLabel(m: SiteProbe.Media) = when (m) {
    SiteProbe.Media.VIDEO -> tr(R.string.movies_shows, "Movies & shows")
    SiteProbe.Media.MANGA -> tr(R.string.manga, "Manga")
    SiteProbe.Media.NOVEL -> tr(R.string.novels, "Novels")
}

private fun hostOf(base: String) = dev.asfakul.yumeiro.sources.websites.SiteText.host(base) ?: base
