/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.sites

import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.pointerInput
import dev.asfakul.yumeiro.ui.components.tabSwipe
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Phone
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.mutableStateListOf
import dev.asfakul.yumeiro.online.telegram.td.TgShelf
import dev.asfakul.yumeiro.online.telegram.td.TgHomeFeed
import dev.asfakul.yumeiro.online.telegram.td.TgSession
import dev.asfakul.yumeiro.online.telegram.td.TgAuthState
import dev.asfakul.yumeiro.online.telegram.td.TgAuth
import dev.asfakul.yumeiro.online.telegram.td.TgLibrary
import dev.asfakul.yumeiro.online.telegram.td.TgChat
import dev.asfakul.yumeiro.online.telegram.td.TgVideo
import dev.asfakul.yumeiro.ui.components.PillTabRow
import dev.asfakul.yumeiro.l10n.tr
import androidx.compose.ui.res.stringResource
import dev.asfakul.yumeiro.R
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.automirrored.filled.Login
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.outlined.Campaign
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import dev.asfakul.yumeiro.ui.components.Icon
import androidx.compose.material3.IconButton
import dev.asfakul.yumeiro.ui.components.GlassOutlinedButton as OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.asfakul.yumeiro.FeatureFlags
import dev.asfakul.yumeiro.online.telegram.TelegramPublic
import dev.asfakul.yumeiro.online.telegram.td.TgAccounts
import dev.asfakul.yumeiro.online.telegram.td.TgMiniApp
import dev.asfakul.yumeiro.online.web.SavedSites
import dev.asfakul.yumeiro.stream.IncomingMedia
import dev.asfakul.yumeiro.ui.components.AddLinkSheet
import dev.asfakul.yumeiro.ui.components.AppMessages
import dev.asfakul.yumeiro.ui.components.SubPageHeader
import dev.asfakul.yumeiro.ui.components.TsukiDialog
import dev.asfakul.yumeiro.ui.components.sheetDragHandle
import dev.asfakul.yumeiro.ui.screens.settings.SetupGuides
import dev.asfakul.yumeiro.ui.theme.LocalMtPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import dev.asfakul.yumeiro.ui.theme.yuRound

/**
 * r31 §11 (group I): the Telegram page, rebuilt. Under the header the real Telegram mark and three tabs:
 *
 * - Home: signed out, a sign-in card (scan a QR code with Telegram on a phone, the TV's way, or the phone number);
 *   signed in, Continue watching and the newest videos from the chats the user starred, then Storage.
 * - Chats: the account's chats with a star each and how many videos they hold; a chat opens its video grid.
 * - Channels: the saved public channels (no login), as before.
 *
 * The header keeps search, add, the user button and a tools sheet (list import / export, how it works, storage).
 * A channel post that needs the account sends the user to sign-in and, once signed in, back to that channel.
 */
@Composable
fun TelegramHome(onBack: () -> Unit) {
    val context = LocalContext.current
    val p = LocalMtPalette.current
    val tv = dev.asfakul.yumeiro.ui.tv.LocalTvMode.current
    LaunchedEffect(Unit) { SavedSites.init(context); TgShelf.Favorites.load(context); TgShelf.Watched.load(context) }
    val allSites by SavedSites.sites.collectAsState()
    val sites = remember(allSites) { SavedSites.ofKind(allSites, SavedSites.Kind.TELEGRAM) }
    var query by rememberSaveable { mutableStateOf("") }
    var searchOpen by rememberSaveable { mutableStateOf(false) }
    var adding by rememberSaveable { mutableStateOf(false) }
    var importing by rememberSaveable { mutableStateOf(false) }
    var help by rememberSaveable { mutableStateOf(false) }
    var tools by rememberSaveable { mutableStateOf(false) }
    var userSheet by rememberSaveable { mutableStateOf(false) }
    var openUrl by rememberSaveable { mutableStateOf<String?>(null) }
    var renaming by remember { mutableStateOf<SavedSites.Site?>(null) }
    // The sign-in screen and the channel to go back to after it.
    var account by rememberSaveable { mutableStateOf(false) }
    var preferQr by rememberSaveable { mutableStateOf(false) }
    var backTo by rememberSaveable { mutableStateOf<String?>(null) }
    var refresh by remember { mutableStateOf(0) }
    // -1 until the first sign-in check: signed in → Home; signed out with saved channels → Channels; else Home.
    var tab by rememberSaveable { mutableStateOf(-1) }
    var openChatId by rememberSaveable { mutableStateOf<Long?>(null) }
    var botsOpen by rememberSaveable { mutableStateOf(false) }
    val shown = remember(sites, query) { SavedSites.filter(SavedSites.ordered(sites), query) }

    val accountEnabled = remember { TgAccounts.enabled(context) }
    val accountScope = rememberCoroutineScope()
    val accountUnavailable = remember { TgAccounts.unavailableReason(context) }
    // Read off the main thread; refreshed every time the page comes back from sign-in or signs out.
    val signedIn by produceState<Boolean?>(null, accountEnabled, account, refresh) {
        value = if (accountEnabled) withContext(Dispatchers.IO) { TgAccounts.signedInHint(context) } else false
    }
    val me by produceState<TgAccounts.MeHint?>(null, accountEnabled, account, signedIn) {
        value = if (accountEnabled && signedIn == true) withContext(Dispatchers.IO) { TgAccounts.meHint(context) } else null
    }
    // r31c item 16: signed in, the page has its own dock (Home, Chats, Channels, Delete); the app's dock steps aside.
    val ownDock = accountEnabled && signedIn == true
    androidx.compose.runtime.DisposableEffect(ownDock) {
        dev.asfakul.yumeiro.ui.navigation.InnerPage.set(ownDock)
        onDispose { dev.asfakul.yumeiro.ui.navigation.InnerPage.set(false) }
    }
    LaunchedEffect(signedIn) {
        val si = signedIn ?: return@LaunchedEffect
        if (tab == -1) tab = if (si || !accountEnabled) (if (accountEnabled) 0 else 2) else if (sites.isNotEmpty()) 2 else 0
    }

    // Signed in: the account's session (TDLib opens once per profile and stays open while the app runs).
    val session by produceState<TgSession?>(null, signedIn, refresh) {
        value = if (signedIn == true) runCatching { TgAccounts.session(context) }.getOrNull() else null
    }
    val idle = remember { kotlinx.coroutines.flow.MutableStateFlow<TgAuthState>(TgAuthState.Starting) }
    val auth by (session?.state ?: idle).collectAsState()
    val ready = session != null && auth is TgAuthState.Ready
    val library = remember(session) { session?.let { TgLibrary(it.client) } }
    val chats = remember(session) { mutableStateListOf<TgChat>() }
    var chatsLoading by remember(session) { mutableStateOf(true) }
    var chatsError by remember(session) { mutableStateOf<String?>(null) }
    var chatsTick by remember { mutableStateOf(0) }
    LaunchedEffect(ready, library, chatsTick) {
        val lib = library ?: return@LaunchedEffect
        if (!ready) return@LaunchedEffect
        chatsLoading = true; chatsError = null
        runCatching { lib.chats() }.onSuccess { chats.clear(); chats.addAll(it) }.onFailure { chatsError = TgAuth.errorText(it) }
        chatsLoading = false
        // TG-ME-1: who is signed in, with their photo, remembered for the header and the user sheet.
        lib.me()?.let { m -> val photo = lib.smallFile(m.photoFileId); withContext(Dispatchers.IO) { TgAccounts.rememberMe(context.applicationContext, m.name, photo) } }
    }
    val starred by TgShelf.Favorites.ids.collectAsState()
    val watched by TgShelf.Watched.entries.collectAsState()
    // r44 N10 (owner): the home (spotlight, chat cards, rows) shows only the chats the user starred. Each starred chat
    // is read once (its newest videos, four chats at a time); nothing from other chats or groups. No stars: a hint.
    val starredPages by produceState<Map<Long, List<TgVideo>>?>(null, ready, library, chatsTick, starred) {
        val lib = library
        value = if (!ready || lib == null) null else TgHomeFeed.starredPages(lib, starred)
    }
    val recent = remember(starredPages, starred) { starredPages?.let { p -> TgHomeFeed.fromStarred(p.values.flatten(), starred) } }
    val chatList = chats.toList()
    val chatCards = remember(recent, chatList, starred) { recent?.let { TgHomeFeed.chatCards(it, chatList, starred) } }
    val featured = remember(recent, chatCards) { TgHomeFeed.spotlight(recent.orEmpty(), chatCards.orEmpty().map { it.chatId }) }
    val newest = remember(recent) { recent }
    val chatRows = remember(starredPages, starred) {
        starredPages?.let { pages -> TgHomeFeed.chatRows(starred, pages).map { it.copy(more = true) } }.orEmpty()
    }

    if (account && accountEnabled) {
        TelegramAccountScreen(
            onBack = {
                account = false; backTo?.let { openUrl = it }; backTo = null
                accountScope.launch { runCatching { TgAccounts.dropUnusedDefault(context) }; refresh++ }
            },
            onSignedIn = { account = false; refresh++; val b = backTo; backTo = null; if (b != null) openUrl = b else tab = 0 },
            preferQr = preferQr,
        )
        return
    }

    val open = openUrl?.let { u -> allSites.firstOrNull { it.url == u } }
    val channel = open?.let { TelegramPublic.channelOf(it.url) }?.takeIf { FeatureFlags.on(context, FeatureFlags.Flag.TELEGRAM_PUBLIC) }
    if (open != null && channel != null) {
        TelegramChannelScreen(
            channel = channel, name = open.name, onBack = { openUrl = null },
            onPlay = { req -> IncomingMedia.open(context, req) },
            onSignIn = if (accountEnabled) ({ backTo = open.url; openUrl = null; preferQr = tv; account = true }) else null,
        )
        return
    }

    val s = session
    val chatOpen = openChatId?.let { id -> chats.firstOrNull { it.id == id } }
    if (ready && s != null && library != null && chatOpen != null) {
        TelegramChatVideos(s, library, chatOpen, onBack = { openChatId = null })
        TgDetailsHostSheet(s, library)
        return
    }

    if (botsOpen && ready) {
        if (s != null && library != null) { TelegramBotSearch(s, library, onBack = { botsOpen = false }); return }
    }

    if (ready && s != null && library != null) TgDetailsHostSheet(s, library)
    BackHandler(enabled = query.isNotEmpty() || searchOpen) { if (query.isNotEmpty()) query = "" else searchOpen = false }

    if (adding) AddLinkSheet(
        title = tr(R.string.add_a_public_telegram_channel, "Add a public Telegram channel"),
        placeholder = "@channel or t.me/channel",
        hint = tr(R.string.its_video_posts_play_in_yumeiro, "Its video posts play in YumePlus, no login needed."),
        tag = "tg_add",
        onDismiss = { adding = false },
        showRetry = false,
        onAdd = { false },
        // The reason goes straight into the sheet (it was posted as a bottom message and read back).
        reasonOf = { typed -> SavedSites.wrongPage(typed, SavedSites.Kind.TELEGRAM) ?: SavedSites.add(context, typed).also { if (it == null) tab = 2 } },
    )

    if (help) TsukiDialog(
        onDismissRequest = { help = false },
        title = { Text(SetupGuides.telegram.title) },
        text = { Column(Modifier.verticalScroll(rememberScrollState())) { dev.asfakul.yumeiro.ui.screens.settings.GuideBody(SetupGuides.telegram) } },
        confirmButton = { TextButton(onClick = { help = false }, modifier = Modifier.testTag("site_help_close")) { Text(stringResource(R.string.got_it)) } },
    )

    if (importing) {
        var text by rememberSaveable { mutableStateOf("") }
        TsukiDialog(
            onDismissRequest = { importing = false },
            title = { Text(stringResource(R.string.add_channels_from_a_list)) },
            text = {
                Column {
                    Text(stringResource(R.string.paste_names_or_t_me_links), fontSize = 13.sp)
                    OutlinedTextField(text, { text = it }, minLines = 4, maxLines = 8, modifier = Modifier.fillMaxWidth().padding(top = 8.dp).testTag("site_import_field"))
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val r = SavedSites.importText(context, text)
                    importing = false
                    AppMessages.info(context, TelegramHomeWords.imported(r.added, r.duplicates, r.bad, r.overLimit))
                }, enabled = text.isNotBlank(), modifier = Modifier.testTag("site_import_confirm")) { Text(stringResource(R.string.add)) }
            },
            dismissButton = { TextButton(onClick = { importing = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }

    renaming?.let { site ->
        var name by remember(site.url) { mutableStateOf(site.name) }
        TsukiDialog(
            onDismissRequest = { renaming = null },
            icon = { Icon(Icons.Default.Edit, null) },
            title = { Text(stringResource(R.string.rename_channel)) },
            text = { OutlinedTextField(name, { name = it }, singleLine = true, modifier = Modifier.fillMaxWidth().testTag("site_rename_field")) },
            confirmButton = { TextButton(onClick = { SavedSites.rename(context, site.url, name); renaming = null }) { Text(stringResource(R.string.save)) } },
            dismissButton = { TextButton(onClick = { renaming = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }

    fun exportList() {
        val send = android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain")
            .putExtra(android.content.Intent.EXTRA_TEXT, SavedSites.export(sites))
        runCatching { context.startActivity(android.content.Intent.createChooser(send, tr(R.string.share_channel_list, "Share channel list")).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }
    fun signIn(qr: Boolean) { preferQr = qr; account = true }

    /** The user button: signed out → sign-in at once; signed in (or sign-in unavailable) → the user sheet. */
    fun onUser() {
        if (accountEnabled && signedIn != true) signIn(tv) else userSheet = true
    }

    if (userSheet) TelegramUserSheet(
        signedIn = signedIn == true, me = me, unavailable = accountUnavailable,
        onDismiss = { userSheet = false },
        onChats = { userSheet = false; tab = 1 },
        onSignIn = { userSheet = false; signIn(tv) },
        onSignedOut = { userSheet = false; refresh++; openChatId = null; chats.clear() },
    )

    if (tools) TelegramToolsSheet(
        hasSites = sites.isNotEmpty(), storage = accountEnabled,
        onDismiss = { tools = false },
        onImport = { tools = false; importing = true },
        onExport = { tools = false; exportList() },
        onHelp = { tools = false; help = true },
    )

    val tabs = if (accountEnabled) listOf(tr(R.string.home, "Home"), tr(R.string.chats, "Chats"), tr(R.string.channels_2, "Channels")) else emptyList()
    val current = if (accountEnabled) tab.coerceIn(0, TelegramNav.lastTab(ownDock)) else 2
    Column(Modifier.fillMaxSize().testTag("telegram_screen")) {
        SubPageHeader(
            title = tr(R.string.telegram, "Telegram"), onBack = onBack,
            subtitle = when {
                signedIn == true && me != null -> me!!.name
                sites.isNotEmpty() -> "${sites.size} saved"
                else -> tr(R.string.public_channels_no_login, "Public channels, no login")
            },
        ) {
            if (current != 0) dev.asfakul.yumeiro.ui.components.SearchIconButton(searchOpen, { searchOpen = !searchOpen; if (!searchOpen) query = "" }, "tg_home_search_toggle",
                if (current == 1) tr(R.string.find_a_chat, "Find a chat") else tr(R.string.search_your_channels, "Search your channels"))
            if (ready) IconButton(onClick = { botsOpen = true }, modifier = Modifier.testTag("tg_bots_open")) {
                Icon(Icons.Default.SmartToy, tr(R.string.tg_bot_search, "Search with bots"), tint = p.textPrimary)
            }
            IconButton(onClick = { adding = true }, modifier = Modifier.testTag("tg_add_open")) { Icon(Icons.Default.Add, stringResource(R.string.add_channel), tint = p.textPrimary) }
            IconButton(
                onClick = { onUser() },
                modifier = Modifier.testTag("tg_user").semantics { stateDescription = if (signedIn == true) "Signed in" else "Not signed in" },
            ) {
                if (signedIn == true) TelegramAvatar(me?.photoPath, me?.name ?: "Telegram", size = 28.dp, modifier = Modifier.testTag("tg_user_avatar"))
                else Icon(Icons.Default.Person, if (accountEnabled) tr(R.string.sign_in_to_telegram, "Sign in to Telegram") else tr(R.string.telegram_account, "Telegram account"), tint = p.textSecondary)
            }
            IconButton(onClick = { tools = true }, modifier = Modifier.testTag("tg_more")) { Icon(Icons.Default.MoreVert, stringResource(R.string.more), tint = p.textSecondary) }
        }
        // r31c item 16: no Telegram logo in the header. Signed out the tabs stay on top; signed in they are the dock.
        if (!ownDock) Row(Modifier.fillMaxWidth().padding(start = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (tabs.isNotEmpty()) PillTabRow(tabs = tabs, selectedIndex = current, onSelect = { tab = it; query = ""; searchOpen = false }, tagPrefix = "tg_tab", modifier = Modifier.weight(1f))
            else Text(tr(R.string.public_channels_no_login, "Public channels, no login"), color = p.textSecondary, fontSize = 13.sp, modifier = Modifier.padding(start = 12.dp, top = 12.dp, bottom = 12.dp))
        }
        val search: @Composable () -> Unit = {
            val focus = remember { FocusRequester() }
            LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
            OutlinedTextField(
                value = query, onValueChange = { query = it }, singleLine = true,
                placeholder = { Text(if (current == 1) stringResource(R.string.find_a_chat) else stringResource(R.string.search_your_channels)) },
                leadingIcon = { Icon(Icons.Default.Search, null, tint = p.textSecondary) },
                shape = yuRound(16),
                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = p.accent, cursorColor = p.accent),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).focusRequester(focus).testTag("tg_home_search"),
            )
        }
        androidx.compose.animation.AnimatedContent(
            targetState = current, label = "tg_tab",
            transitionSpec = { androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(180)) togetherWith androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(120)) },
            // r33 item 28: swipe left / right switches Home / Chats / Channels (and Delete on the dock).
            modifier = Modifier.fillMaxWidth().weight(1f)
                .tabSwipe(current, if (accountEnabled) TelegramNav.lastTab(ownDock) + 1 else 0, { tab = it; query = ""; searchOpen = false }),
        ) { t ->
            when (t) {
                0 -> TelegramHomeColumn {
                    when {
                        ready && s != null && library != null -> {
                            telegramHomeSignedIn(
                                context, s, library, watched, newest, starred.size,
                                chatTitle = { id -> chats.firstOrNull { it.id == id }?.title.orEmpty() }, onChats = { tab = 1 },
                                featured = featured, chatRows = chatRows, onOpenChat = { openChatId = it }, chatCards = chatCards.orEmpty(),
                            )
                        }
                        // 22-Dec item 33: a skeleton of this page (not a spinner, not the sign-in card) while the
                        // sign-in check runs and TDLib connects; it shows only after the shared skeleton delay.
                        (accountEnabled && signedIn == null) ||
                            (signedIn == true && auth.let { it is TgAuthState.Starting || it is TgAuthState.Ready }) -> item("connecting") {
                            TelegramHomeSkeleton(Modifier.testTag("tg_connecting"))
                        }
                        else -> {
                            item("hero") { TelegramSignInHero(enabled = accountEnabled, unavailable = accountUnavailable, tv = tv, onQr = { signIn(true) }, onPhone = { signIn(false) }) }
                            // Public channels need no account: with none saved, Home still says how to add one.
                            if (sites.isEmpty()) item("empty") { TelegramEmpty(signInOffered = false, onAdd = { adding = true }, onSignIn = {}) }
                            if (sites.isNotEmpty()) {
                                item("ch_head") { dev.asfakul.yumeiro.ui.components.YuSectionHeader(tr(R.string.your_channels, "Your channels"), hint = tr(R.string.public_channels_no_login, "Public channels, no login")) }
                                items(SavedSites.ordered(sites).take(4), key = { "h_" + it.url }) { site ->
                                    SiteRow(site, onOpen = { openUrl = site.url }, onRename = { renaming = site }, onRemove = { SavedSites.remove(context, site.url) }, onPin = { SavedSites.setPinned(context, site.url, !site.pinned) }, onMove = null)
                                }
                                if (sites.size > 4) item("ch_all") { TextButton(onClick = { tab = 2 }, modifier = Modifier.heightIn(min = 48.dp).testTag("tg_home_all_channels")) { Text(tr(R.string.see_all, "See all")) } }
                            }
                        }
                    }
                }
                1 -> Column(Modifier.fillMaxSize()) {
                    if (searchOpen) search()
                    when {
                        ready && library != null -> TelegramChatsList(
                            chats = chats.toList(), starred = starred, loading = chatsLoading, error = chatsError, query = query,
                            photo = { library.smallFile(it) }, counts = { library.counts(it) },
                            onOpen = { openChatId = it.id }, onStar = { TgShelf.Favorites.toggle(context, it.id) }, onRetry = { chatsTick++ },
                        )
                        (accountEnabled && signedIn == null) || (signedIn == true && auth.let { it is TgAuthState.Starting || it is TgAuthState.Ready }) ->
                            dev.asfakul.yumeiro.ui.components.SkeletonList(rows = 7, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp).testTag("tg_connecting"))
                        else -> Column(Modifier.padding(16.dp)) {
                            TelegramSignInHero(enabled = accountEnabled, unavailable = accountUnavailable, tv = tv, onQr = { signIn(true) }, onPhone = { signIn(false) })
                        }
                    }
                }
                3 -> TelegramDeletePage()
                else -> Column(Modifier.fillMaxSize()) {
                if (searchOpen) search()
                LazyColumn(
                    Modifier.fillMaxSize().testTag("tg_home_list"), state = dev.asfakul.yumeiro.ui.components.ScrollMemory.list("telegram"),
                    contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 140.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (sites.isNotEmpty() && shown.isEmpty()) item("no_match") {
                        Text(tr(R.string.l_no_saved_channel, "No saved channel matches \"%1\$s\"", query), color = p.textSecondary, fontSize = 13.sp, modifier = Modifier.padding(8.dp).testTag("site_no_match"))
                    }
                    if (sites.isEmpty()) item("empty") {
                        TelegramEmpty(
                            signInOffered = accountEnabled && signedIn != true,
                            onAdd = { adding = true }, onSignIn = { signIn(tv) },
                        )
                    } else items(shown, key = { it.url }) { site ->
                        SiteRow(
                            site, onOpen = { openUrl = site.url },
                            onRename = { renaming = site }, onRemove = { SavedSites.remove(context, site.url) },
                            onPin = { SavedSites.setPinned(context, site.url, !site.pinned) },
                            onMove = if (query.isBlank()) ({ up -> SavedSites.moveSite(context, site.url, up) }) else null,
                            modifier = Modifier.animateItem(),
                        )
                    }
                }
                }
            }
        }
        if (ownDock) TelegramDock(current) { tab = it; query = ""; searchOpen = false }
    }
}

/** r31c item 16: the signed-in page's own links, in dock order; signed out there is no Delete page. */
internal object TelegramNav {
    const val HOME = 0
    const val CHATS = 1
    const val CHANNELS = 2
    const val DELETE = 3
    fun lastTab(ownDock: Boolean): Int = if (ownDock) DELETE else CHANNELS
    val tags = listOf("tg_nav_home", "tg_nav_chats", "tg_nav_channels", "tg_nav_delete")
}

/** r31c item 16: the signed-in dock, the app's own dock (same capsule, glass and motion) with Telegram's four links. */
@Composable
internal fun TelegramDock(current: Int, onSelect: (Int) -> Unit) {
    val items = listOf(
        dev.asfakul.yumeiro.ui.navigation.BottomNavItem("tg/home", tr(R.string.home, "Home"), Icons.Filled.Home, Icons.Outlined.Home, TelegramNav.tags[0]),
        dev.asfakul.yumeiro.ui.navigation.BottomNavItem("tg/chats", tr(R.string.chats, "Chats"), Icons.AutoMirrored.Filled.Chat, Icons.AutoMirrored.Outlined.Chat, TelegramNav.tags[1]),
        dev.asfakul.yumeiro.ui.navigation.BottomNavItem("tg/channels", tr(R.string.channels_2, "Channels"), Icons.Filled.Campaign, Icons.Outlined.Campaign, TelegramNav.tags[2]),
        dev.asfakul.yumeiro.ui.navigation.BottomNavItem("tg/delete", tr(R.string.delete, "Delete"), Icons.Filled.Delete, Icons.Outlined.Delete, TelegramNav.tags[3]),
    )
    Box(Modifier.fillMaxWidth().testTag("tg_dock")) {
        dev.asfakul.yumeiro.ui.components.MTBottomBar(
            currentRoute = items[current.coerceIn(0, items.lastIndex)].route,
            onNavigateToRoute = { r -> items.indexOfFirst { it.route == r }.takeIf { it >= 0 }?.let(onSelect) },
            items = items,
        )
    }
}

/** r31c item 16: the Delete page: Telegram's storage on this device and the button that clears it. */
@Composable
internal fun TelegramDeletePage() {
    val p = LocalMtPalette.current
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp).testTag("tg_delete_page"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        dev.asfakul.yumeiro.ui.components.YuSectionHeader(tr(R.string.telegram_storage, "Telegram storage"))
        TelegramStorageCard()
        Text(tr(R.string.clear_telegram_storage_body, "Watched video data and pictures are removed from this phone. You stay signed in, and your downloads are kept."), color = p.textSecondary, fontSize = 13.sp)
    }
}

/**
 * r31 §11: the way in for an account. On a TV the QR code comes first (nothing to type with a remote); on a phone the
 * phone number does, with the QR code one tap away for a second phone already signed in.
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun TelegramSignInHero(enabled: Boolean, unavailable: String?, tv: Boolean, onQr: () -> Unit, onPhone: () -> Unit) {
    val p = LocalMtPalette.current
    Column(
        Modifier.fillMaxWidth().clip(yuRound(24))
            .background(Brush.linearGradient(listOf(TelegramBlue.copy(alpha = 0.22f), p.accent.copy(alpha = 0.14f), p.surfaceContainerHigh)))
            .padding(20.dp).testTag("tg_signin_hero"),
    ) {
        TelegramMark(52.dp)
        Spacer(Modifier.height(14.dp))
        Text(tr(R.string.watch_your_telegram_videos, "Watch your Telegram videos"), color = p.textPrimary, fontWeight = FontWeight.Bold, fontSize = 19.sp)
        Text(TelegramHomeWords.SIGN_IN_LINE, color = p.textSecondary, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
        Spacer(Modifier.height(16.dp))
        if (!enabled) {
            Text(stringResource(R.string.sign_in_isnt_available_here), color = p.textPrimary, fontWeight = FontWeight.SemiBold, modifier = Modifier.testTag("tg_account_unavailable"))
            unavailable?.let { Text(it, color = p.textSecondary, fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp)) }
            return@Column
        }
        val qrFirst = tv
        val first: @Composable (Modifier) -> Unit = { m ->
            Button(
                onClick = if (qrFirst) onQr else onPhone, colors = ButtonDefaults.buttonColors(containerColor = p.accent, contentColor = p.onAccent),
                modifier = m.heightIn(min = 48.dp).testTag(if (qrFirst) "tg_hero_qr" else "tg_hero_phone"),
            ) {
                Icon(if (qrFirst) Icons.Default.QrCode2 else Icons.Default.Phone, null, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(8.dp))
                Text(if (qrFirst) tr(R.string.scan_a_qr_code, "Scan a QR code") else tr(R.string.use_phone_number, "Use phone number"), fontWeight = FontWeight.SemiBold)
            }
        }
        val second: @Composable (Modifier) -> Unit = { m ->
            OutlinedButton(onClick = if (qrFirst) onPhone else onQr, modifier = m.heightIn(min = 48.dp).testTag(if (qrFirst) "tg_hero_phone" else "tg_hero_qr")) {
                Icon(if (qrFirst) Icons.Default.Phone else Icons.Default.QrCode2, null, tint = p.textPrimary, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(8.dp))
                Text(if (qrFirst) tr(R.string.use_phone_number, "Use phone number") else tr(R.string.scan_a_qr_code, "Scan a QR code"), color = p.textPrimary, fontWeight = FontWeight.SemiBold)
            }
        }
        androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            first(Modifier); second(Modifier)
        }
        Text(tr(R.string.telegram_sends_the_code_yumeiro_never, "Telegram sends the code; YumePlus never sees your password"), color = p.textTertiary, fontSize = 11.sp, modifier = Modifier.padding(top = 12.dp))
    }
}

/** r31 §11: the header's tools, one sheet in the app's sheet style: list import / export, how it works, storage. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TelegramToolsSheet(hasSites: Boolean, storage: Boolean, onDismiss: () -> Unit, onImport: () -> Unit, onExport: () -> Unit, onHelp: () -> Unit) {
    val p = LocalMtPalette.current
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    dev.asfakul.yumeiro.ui.components.YuSheet(onDismissRequest = onDismiss, sheetState = state, containerColor = p.surfaceContainerHigh, dragHandle = sheetDragHandle(), modifier = Modifier.testTag("tg_tools_sheet")) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 16.dp)) {
            Text(tr(R.string.telegram, "Telegram"), color = p.textPrimary, fontWeight = FontWeight.Bold, fontSize = 17.sp, modifier = Modifier.padding(bottom = 6.dp))
            SettingLink(Icons.AutoMirrored.Filled.PlaylistAdd, tr(R.string.add_channels_from_a_list, "Add channels from a list"), tr(R.string.paste_names_or_t_me_links, "Paste @names or t.me links, one per line. Channels you already saved stay as they are."), "site_import") { onImport() }
            if (hasSites) SettingLink(Icons.Default.FileUpload, tr(R.string.share_channel_list, "Share channel list"), tr(R.string.send_your_saved_channels, "Send your saved channels as text"), "site_export") { onExport() }
            SettingLink(Icons.AutoMirrored.Filled.HelpOutline, tr(R.string.how_telegram_works, "How Telegram works"), tr(R.string.channels_sign_in_and_storage, "Channels, sign-in and storage"), "site_help") { onHelp() }
            if (storage) TelegramStorageCard(Modifier.padding(top = 10.dp))
        }
    }
}

/** First visit: two clear ways in, a public channel or the user's own account. */
@Composable
private fun TelegramEmpty(signInOffered: Boolean, onAdd: () -> Unit, onSignIn: () -> Unit) {
    val p = LocalMtPalette.current
    Column(Modifier.fillMaxWidth().padding(vertical = 28.dp).testTag("tg_empty"), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.size(64.dp).clip(yuRound(20))
                .background(Brush.linearGradient(listOf(p.accent.copy(alpha = 0.30f), p.accent2.copy(alpha = 0.18f)))),
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.AutoMirrored.Filled.Send, null, tint = p.accentBright, modifier = Modifier.size(30.dp)) }
        Spacer(Modifier.height(12.dp))
        Text(stringResource(R.string.no_channels_yet), color = p.textPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp)
        Text(
            TelegramHomeWords.empty(signInOffered),
            color = p.textSecondary, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp, start = 12.dp, end = 12.dp),
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(
                onClick = onAdd, colors = ButtonDefaults.buttonColors(containerColor = p.accent, contentColor = p.onAccent),
                modifier = Modifier.heightIn(min = 48.dp).testTag("tg_empty_add"),
            ) { Text(stringResource(R.string.add_a_channel), fontWeight = FontWeight.SemiBold) }
            if (signInOffered) OutlinedButton(onClick = onSignIn, modifier = Modifier.heightIn(min = 48.dp).testTag("tg_empty_sign_in")) {
                Text(stringResource(R.string.sign_in), color = p.textPrimary, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

/** GROUP F: the user section (behind the user button): who is signed in, your chats, bot mini apps, sign out. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TelegramUserSheet(
    signedIn: Boolean, me: TgAccounts.MeHint?, unavailable: String?,
    onDismiss: () -> Unit, onChats: () -> Unit, onSignIn: () -> Unit, onSignedOut: () -> Unit,
) {
    val context = LocalContext.current
    val p = LocalMtPalette.current
    val scope = rememberCoroutineScope()
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var bot by remember { mutableStateOf(TgMiniApp.consented(context)) }
    var confirmLogout by remember { mutableStateOf(false) }
    var signingOut by remember { mutableStateOf(false) }
    if (confirmLogout) TsukiDialog(
        onDismissRequest = { confirmLogout = false },
        title = { Text(stringResource(R.string.sign_out_of_telegram)) },
        text = { Text(stringResource(R.string.yumeiro_forgets_this_login_and_its)) },
        confirmButton = {
            TextButton(onClick = {
                confirmLogout = false; signingOut = true
                scope.launch {
                    val ok = runCatching { TgAccounts.session(context)?.logOut() == true }.getOrDefault(false)
                    signingOut = false
                    if (ok) {
                        runCatching { TgAccounts.afterSignOut(context) } // r53: an extra account's slot goes; the next one becomes default
                        AppMessages.info(context, tr(R.string.signed_out_of_telegram, "Signed out of Telegram")); onSignedOut()
                    }
                    else AppMessages.error(context, "Couldn't sign out. Check the connection and try again.")
                }
            }, modifier = Modifier.testTag("tg_logout_confirm")) { Text(stringResource(R.string.sign_out)) }
        },
        dismissButton = { TextButton(onClick = { confirmLogout = false }) { Text(stringResource(R.string.cancel)) } },
    )
    dev.asfakul.yumeiro.ui.components.YuSheet(onDismissRequest = onDismiss, sheetState = state, containerColor = p.surfaceContainerHigh, dragHandle = sheetDragHandle(), modifier = Modifier.testTag("tg_user_sheet")) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 16.dp)) {
            when {
                unavailable != null -> {
                    Text(stringResource(R.string.sign_in_isnt_available_here), color = p.textPrimary, fontWeight = FontWeight.SemiBold, modifier = Modifier.testTag("tg_account_unavailable"))
                    Text(unavailable, color = p.textSecondary, fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp))
                }
                signedIn -> {
                    TelegramMeRow(me)
                    SettingLink(Icons.AutoMirrored.Filled.Chat, tr(R.string.your_chats, "Your chats"), tr(R.string.videos_and_audio_from_your_chats, "Videos and audio from your chats, groups and the private channels you joined"), "tg_user_chats") { onChats() }
                    SettingSwitch(tr(R.string.bot_mini_apps, "Bot mini apps"), tr(R.string.diskwala_links_open_through_a_telegram, "DiskWala links open through a Telegram downloader bot (third party) with this account"), bot, "tg_user_bot") {
                        bot = it; TgMiniApp.setConsented(context, it)
                    }
                    HorizontalDivider(Modifier.padding(vertical = 8.dp), color = p.textPrimary.copy(alpha = 0.08f))
                    // r53: several accounts; the checked one is the default for Telegram and YTG Cloud.
                    TelegramAccountsList(onSwitched = onSignedOut, onAdd = onSignIn)
                    HorizontalDivider(Modifier.padding(vertical = 8.dp), color = p.textPrimary.copy(alpha = 0.08f))
                    SettingLink(Icons.AutoMirrored.Filled.Logout, if (signingOut) tr(R.string.signing_out, "Signing out…") else tr(R.string.sign_out, "Sign out"), tr(R.string.yumeiro_forgets_this_login_on_this, "YumePlus forgets this login on this phone"), "tg_user_signout") {
                        if (!signingOut) confirmLogout = true
                    }
                }
                else -> {
                    Text(stringResource(R.string.your_telegram_account), color = p.textPrimary, fontWeight = FontWeight.SemiBold)
                    Text(TelegramHomeWords.SIGN_IN_LINE, color = p.textSecondary, fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp, bottom = 8.dp))
                    SettingLink(Icons.AutoMirrored.Filled.Login, tr(R.string.sign_in, "Sign in"), tr(R.string.telegram_sends_the_code_yumeiro_never, "Telegram sends the code; YumePlus never sees your password"), "tg_user_sign_in") { onSignIn() }
                }
            }
        }
    }
}

/** Who is signed in: photo, name and "Signed in". */
@Composable
private fun TelegramMeRow(me: TgAccounts.MeHint?) {
    val p = LocalMtPalette.current
    Row(Modifier.fillMaxWidth().padding(bottom = 6.dp).semantics(mergeDescendants = true) {}.testTag("tg_user_me"), verticalAlignment = Alignment.CenterVertically) {
        TelegramAvatar(me?.photoPath, me?.name ?: tr(R.string.telegram, "Telegram"), size = 48.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(me?.name ?: tr(R.string.your_telegram_account, "Your Telegram account"), color = p.textPrimary, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(stringResource(R.string.signed_in), color = p.textSecondary, fontSize = 12.sp)
        }
    }
}

/** Words of the Telegram page (pure → unit-tested). */
internal object TelegramHomeWords {
    val SIGN_IN_LINE: String get() = tr(R.string.watch_videos_from_your_chats_groups_2, "Watch videos from your chats, groups and the private channels you have joined, and the big videos public channels keep for signed-in users.")

    fun empty(signInOffered: Boolean) =
        tr(R.string.add_a_public_channel_with_name, "Add a public channel with @name or a t.me link. Its video posts play in YumePlus.") +
            if (signInOffered) tr(R.string.or_sign_in_to_watch_your, " Or sign in to watch your own chats.") else ""

    fun imported(added: Int, duplicates: Int, bad: Int, overLimit: Int) = buildString {
        append(if (added == 1) "1 channel added" else tr(R.string.channels_added, "%1\$s channels added", added))
        if (duplicates > 0) append(", $duplicates already saved")
        if (bad > 0) append(", $bad not channel links")
        if (overLimit > 0) append(", $overLimit over the 200 limit")
    }
}

/**
 * The Telegram Home tab's list (banner, chats, Continue watching, newest videos).
 *
 * Q9 (r52, owner: "Telegram Home doesn't open at the top, it lands at Continue"): Continue watching comes from the
 * phone at once, while the banner and the chat deck come from Telegram later and sit above it. A plain LazyColumn
 * follows the key of its first visible item, so the inserted sections pushed the top out of view.
 *
 * r62 new 12 (owner: still opens at Continue watching). r52 used ScrollMemory.list("telegram_home"), whose top rule
 * only runs for a brand-new state: on every later visit in the same app run the kept state came back (holding the key
 * "cw_head" or "tg_featured"), its anchor gave up after 3 s and 4 moves, and Telegram's banner and chat deck (read
 * over the network, often > 3 s) then arrived above Continue watching, which the list followed. A list that was
 * "Connecting" also lost its only key, so it kept index 0 = Continue watching. Telegram Home now always opens at the
 * top and is held there ([TelegramHomeTop]) while sections arrive, until the person scrolls it: a drag, a mouse
 * wheel or a D-pad key (TV focus moves bring a card into view on purpose; before the first key, a focus-driven
 * scroll is undone too). Coming back from the player keeps the place: the page stays composed under it.
 */
@Composable
internal fun TelegramHomeColumn(content: androidx.compose.foundation.lazy.LazyListScope.() -> Unit) {
    val state = androidx.compose.runtime.remember { androidx.compose.foundation.lazy.LazyListState() }
    val top = androidx.compose.runtime.remember { TelegramHomeTop() }
    TelegramHomeTop.Hold(state, top)
    LazyColumn(
        Modifier.fillMaxSize().testTag("tg_home")
            .then(TelegramHomeTop.watch(top)),
        state = state, contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 140.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp), content = content,
    )
}

/** r62 new 12: keeps Telegram Home at its top until the person scrolls it. [touched] = they did. */
internal class TelegramHomeTop {
    @Volatile var touched = false

    companion object {
        /** Marks [top] touched on any key (D-pad, keyboard) or mouse-wheel scroll inside the list; never consumes. */
        fun watch(top: TelegramHomeTop): Modifier = Modifier
            .onPreviewKeyEvent { top.touched = true; false }
            .pointerInput(top) {
                awaitPointerEventScope {
                    while (!top.touched) {
                        val e = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                        if (e.type == androidx.compose.ui.input.pointer.PointerEventType.Scroll) top.touched = true
                    }
                }
            }

        /** Pure rule: the list should go back to its top (untouched and not at the top). */
        fun pullBack(touched: Boolean, index: Int, offset: Int): Boolean = !touched && (index > 0 || offset > 0)

        @Composable
        fun Hold(state: androidx.compose.foundation.lazy.LazyListState, top: TelegramHomeTop) {
            LaunchedEffect(state, top) {
                kotlinx.coroutines.coroutineScope {
                    val drag = launch {
                        state.interactionSource.interactions.first { it is androidx.compose.foundation.interaction.DragInteraction.Start }
                        top.touched = true
                    }
                    // The scroll state is part of what is watched: a focus scroll still running is undone once it ends.
                    androidx.compose.runtime.snapshotFlow { Triple(state.firstVisibleItemIndex, state.firstVisibleItemScrollOffset, state.isScrollInProgress) }
                        .collect { (i, o, moving) ->
                            if (top.touched) { drag.cancel(); throw kotlinx.coroutines.CancellationException("touched") }
                            if (!moving && pullBack(top.touched, i, o)) runCatching { state.scrollToItem(0) }
                                .onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }
                        }
                }
            }
        }
    }
}
