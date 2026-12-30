/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.sites

import dev.asfakul.yumeiro.ui.theme.pageBackground
import dev.asfakul.yumeiro.ui.theme.glass
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.Login
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import dev.asfakul.yumeiro.ui.components.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.online.reddit.RedditPrefs
import dev.asfakul.yumeiro.online.reddit.RedditWeb
import dev.asfakul.yumeiro.stream.IncomingMedia
import dev.asfakul.yumeiro.ui.components.SubPageHeader
import dev.asfakul.yumeiro.ui.components.YuSectionHeader
import dev.asfakul.yumeiro.ui.components.sheetDragHandle
import dev.asfakul.yumeiro.ui.screens.stream.PageStreamFinderDialog
import dev.asfakul.yumeiro.ui.theme.LocalMtPalette
import dev.asfakul.yumeiro.ui.theme.yuRound

/** Reddit's brand orange (OrangeRed), used only for the Reddit mark. */
internal val RedditOrange = Color(0xFFFF4500)

/** The Reddit mark: the white Snoo on Reddit orange, round. */
@Composable
internal fun RedditMark(size: Dp, modifier: Modifier = Modifier) {
    Box(modifier.size(size).clip(yuRound(size.value.toInt() / 2)).background(RedditOrange), contentAlignment = Alignment.Center) {
        Icon(painterResource(R.drawable.ic_brand_reddit), null, tint = Color.White, modifier = Modifier.size(size * 0.62f))
    }
}

/**
 * r31 §12 / r75 Q3 (owner decision, 26 Dec 2026): the Reddit page is the real reddit.com in Yumeiro's browser tab.
 * Reddit ended its RSS feeds on 13 Nov 2026 and closed new Data API apps on 31 Oct 2026, so the old in-app post list
 * could only fail. Now: one "Open Reddit" card (the person's home feed; search, sort, comments and sign-in all work
 * on the site, and the WebView keeps the sign-in per profile), plus the saved subreddits as quick links to
 * reddit.com/r/<name>. The browser tab is kept while a video plays, and Yumeiro plays the page's videos.
 */
@Composable
fun RedditScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val p = LocalMtPalette.current
    remember { RedditPrefs.load(context); true }
    val subs by RedditPrefs.subs.collectAsState()
    var adding by rememberSaveable { mutableStateOf(false) }
    // Without website tabs (flag off) the page opens here and closes with Back.
    var page by rememberSaveable { mutableStateOf<String?>(null) }
    val tabs = remember { dev.asfakul.yumeiro.FeatureFlags.on(context, dev.asfakul.yumeiro.FeatureFlags.Flag.WEBSITE_TAB) }
    val tab by WebsiteTab.tab.collectAsState()

    fun open(url: String, name: String) {
        if (tabs) WebsiteTab.open(context, url, name) else page = url
    }

    val reason = tr(R.string.reddit_browsing, "Browsing Reddit. Press play on any video; YumePlus plays it in its own player.")
    tab?.takeIf { tabs && it.visible && RedditWeb.isReddit(it.keep.pageUrl) }?.let { t ->
        androidx.compose.runtime.key(t.id) {
            PageStreamFinderDialog(
                pageUrl = t.keep.pageUrl, reason = reason, base = null, keep = t.keep,
                onMinimize = { WebsiteTab.minimize(byPlay = false) }, browser = true,
                onPlay = { req -> WebsiteTab.minimize(byPlay = true); IncomingMedia.open(context, req.copy(title = req.title.ifBlank { t.name })) },
                onDismiss = { WebsiteTab.close() },
                onNewTab = { url -> WebsiteTab.open(context, url, dev.asfakul.yumeiro.online.web.SavedSites.defaultName(url)) },
                onBackgroundTab = { url -> WebsiteTab.openBackground(url, dev.asfakul.yumeiro.online.web.SavedSites.defaultName(url)) },
                onCloseTab = { WebsiteTab.close() },
            )
        }
    }
    page?.let { url ->
        PageStreamFinderDialog(
            pageUrl = url, reason = reason, base = null, browser = true,
            onPlay = { req -> IncomingMedia.open(context, req.copy(title = req.title.ifBlank { tr(R.string.reddit, "Reddit") })) },
            onDismiss = { page = null },
        )
    }

    Column(Modifier.fillMaxSize().pageBackground().testTag("reddit_screen")) {
        SubPageHeader(
            title = tr(R.string.reddit, "Reddit"), onBack = onBack,
            subtitle = tr(R.string.reddit_hub_line, "The real Reddit, inside YumePlus"),
        ) {
            IconButton(onClick = { open(RedditWeb.loginUrl(), tr(R.string.reddit, "Reddit")) }, modifier = Modifier.testTag("reddit_sign_in")) {
                Icon(Icons.AutoMirrored.Filled.Login, tr(R.string.sign_in, "Sign in"), tint = p.textPrimary)
            }
            IconButton(onClick = { adding = true }, modifier = Modifier.testTag("reddit_add")) {
                Icon(Icons.Default.Add, tr(R.string.reddit_add_sub, "Add subreddit"), tint = p.textPrimary)
            }
        }
        LazyColumn(
            Modifier.fillMaxWidth().weight(1f).testTag("reddit_subs_list"),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 32.dp),
        ) {
            item("open") { OpenRedditCard { open(RedditWeb.homeUrl(), tr(R.string.reddit, "Reddit")) } }
            item("subs_head") {
                YuSectionHeader(tr(R.string.reddit_your_subs, "Your subreddits"), modifier = Modifier.padding(top = 18.dp, bottom = 6.dp))
            }
            if (subs.isEmpty()) item("subs_empty") {
                Column(Modifier.fillMaxWidth().padding(vertical = 20.dp).testTag("reddit_subs_empty"), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(tr(R.string.reddit_no_subs, "No subreddits saved yet."), color = p.textSecondary, fontSize = 14.sp)
                    Button(
                        onClick = { adding = true }, colors = ButtonDefaults.buttonColors(containerColor = p.accent, contentColor = p.onAccent),
                        modifier = Modifier.padding(top = 10.dp).heightIn(min = 48.dp).testTag("reddit_subs_empty_add"),
                    ) { Text(tr(R.string.reddit_add_sub, "Add subreddit"), fontWeight = FontWeight.SemiBold) }
                }
            }
            items(subs, key = { "s_" + it.lowercase() }) { name ->
                SubRow(name, onOpen = { open(RedditWeb.subUrl(name), "r/$name") }, onRemove = { RedditPrefs.remove(context, name) })
            }
        }
    }

    if (adding) AddSubSheet(onDismiss = { adding = false }) { name -> adding = false; open(RedditWeb.subUrl(name), "r/$name") }
}

/** The one way into Reddit: its home feed on reddit.com, in Yumeiro's browser tab. */
@Composable
private fun OpenRedditCard(onOpen: () -> Unit) {
    val p = LocalMtPalette.current
    val label = tr(R.string.reddit_open, "Open Reddit")
    Row(
        Modifier.fillMaxWidth().padding(vertical = 4.dp).glass(yuRound(20))
            .clickable(role = Role.Button, onClickLabel = label, onClick = onOpen)
            .heightIn(min = 72.dp).padding(14.dp).testTag("reddit_open"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RedditMark(44.dp)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(label, color = p.textPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(tr(R.string.reddit_open_line, "Your feed, search and comments on reddit.com. Sign in once there."), color = p.textSecondary,
                fontSize = 13.sp, lineHeight = 17.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
        }
        Icon(Icons.AutoMirrored.Filled.ArrowForward, null, tint = p.accentBright)
    }
}

@Composable
private fun SubRow(name: String, onOpen: () -> Unit, onRemove: () -> Unit) {
    val p = LocalMtPalette.current
    Row(
        Modifier.fillMaxWidth().padding(vertical = 4.dp).glass(yuRound(16))
            .clickable(role = Role.Button, onClickLabel = "r/$name", onClick = onOpen)
            .heightIn(min = 56.dp).padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 4.dp).testTag("reddit_sub_$name"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RedditMark(36.dp)
        Spacer(Modifier.width(12.dp))
        Text("r/$name", color = p.textPrimary, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        IconButton(onClick = onRemove, modifier = Modifier.testTag("reddit_remove_$name")) {
            Icon(Icons.Default.Close, tr(R.string.reddit_remove_sub, "Remove r/%1\$s", name), tint = p.textSecondary)
        }
    }
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun AddSubSheet(onDismiss: () -> Unit, onAdded: (String) -> Unit) {
    val context = LocalContext.current
    val p = LocalMtPalette.current
    var input by rememberSaveable { mutableStateOf("") }
    var bad by remember { mutableStateOf(false) }
    fun add() { val n = RedditPrefs.add(context, input); if (n == null) bad = true else onAdded(n) }
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    dev.asfakul.yumeiro.ui.components.YuSheet(onDismissRequest = onDismiss, sheetState = state, containerColor = p.surfaceContainerHigh, dragHandle = sheetDragHandle(), modifier = Modifier.testTag("reddit_add_sheet")) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().imePadding().padding(horizontal = 20.dp).padding(bottom = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                RedditMark(28.dp)
                Spacer(Modifier.width(10.dp))
                Text(tr(R.string.reddit_add_sub, "Add subreddit"), color = p.textPrimary, fontWeight = FontWeight.Bold, fontSize = 17.sp)
            }
            OutlinedTextField(
                input, { input = it.take(80); bad = false }, singleLine = true, isError = bad,
                placeholder = { Text("r/anime") },
                supportingText = { if (bad) Text(tr(R.string.reddit_bad_name, "Type a subreddit name, like r/anime"), modifier = Modifier.testTag("reddit_add_error")) },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { add() }),
                shape = yuRound(16),
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp).testTag("reddit_add_input"),
            )
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) { Text(tr(R.string.close, "Close")) }
                Button(
                    onClick = { add() }, colors = ButtonDefaults.buttonColors(containerColor = p.accent, contentColor = p.onAccent),
                    modifier = Modifier.heightIn(min = 48.dp).testTag("reddit_add_ok"),
                ) { Text(tr(R.string.reddit_add, "Add"), fontWeight = FontWeight.SemiBold) }
            }
        }
    }
}
