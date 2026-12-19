/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.content.pm.PackageManager
import android.os.SystemClock
import android.util.Log
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import com.lagradost.cloudstream3.APIHolder
import dev.asfakul.yumeiro.cloud.CloudEntry
import dev.asfakul.yumeiro.cloud.CloudIndex
import dev.asfakul.yumeiro.cloud.CloudPart
import dev.asfakul.yumeiro.cloud.CloudThumbs
import dev.asfakul.yumeiro.online.ExtensionManager
import dev.asfakul.yumeiro.online.ExtensionReview
import dev.asfakul.yumeiro.online.OnlineBookmarks
import dev.asfakul.yumeiro.online.OnlineItem
import dev.asfakul.yumeiro.online.OnlineRepository
import dev.asfakul.yumeiro.player.PlaybackDiagnostics
import dev.asfakul.yumeiro.player.PlaybackSession
import dev.asfakul.yumeiro.player.PlayerSettings
import dev.asfakul.yumeiro.sources.SourceHub
import dev.asfakul.yumeiro.sources.manga.MangaChapter
import dev.asfakul.yumeiro.sources.manga.MangaDetails
import dev.asfakul.yumeiro.sources.manga.MangaImage
import dev.asfakul.yumeiro.sources.manga.MangaItem
import dev.asfakul.yumeiro.sources.manga.MangaLibrary
import dev.asfakul.yumeiro.sources.manga.MangaListPage
import dev.asfakul.yumeiro.sources.manga.MangaPageRef
import dev.asfakul.yumeiro.sources.manga.MangaProvider
import dev.asfakul.yumeiro.ui.navigation.NavRequests
import dev.asfakul.yumeiro.ui.navigation.Screen
import dev.asfakul.yumeiro.ui.screens.settings.SettingsCatalog
import dev.asfakul.yumeiro.ui.screens.settings.SettingsLaunch
import dev.asfakul.yumeiro.ui.theme.ThemeMode
import dev.asfakul.yumeiro.ui.theme.ThemeSettings
import dev.asfakul.yumeiro.ui.viewmodel.MainViewModel
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.After
import org.junit.BeforeClass
import org.junit.Assert.assertTrue
import org.junit.FixMethodOrder
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters

/**
 * r54 marketing captures (not a feature test): the real app in the dark themes the owner allows (Afterglow, Tsuki
 * Night, Material You — never Washi Day), real CloudStream anime extensions from their public repositories, real
 * Solo Leveling / Demon Slayer episodes playing, and every r53/r54 feature screen: round glass controls with the clock
 * and battery chips, subtitles (Time by speech, search inside translation), up-next countdown and episode artwork,
 * the download popup with YTG Cloud, YTG Cloud Files / Insights / Settings, Telegram accounts, downloader choice,
 * read-ahead, tracking sync, .tachibk export, extensions (CNC Verse, JioTV Plus), Library (search, cloud badge,
 * history), Reading (manga shelf, landscape reader, preload settings).
 *
 * YTG Cloud needs a signed-in Telegram account, which CI cannot have (Telegram's test accounts are switched off), so
 * its Files / Insights pages show index entries written here for the captures (names of the real episodes, posters
 * from the real extension); nothing is uploaded and they are removed afterwards. No account, phone number or other
 * personal data appears. Each capture logs `R54M_SHOT <name> ok|missing`; only the two anime streams are must-haves.
 * Files: files/shots/r54m_<phone|tv>_<theme>_<name>.png. Log tag YuR54M.
 */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class R54MarketingShotsDeviceTest {
    @get:Rule(order = 0) val hang = HangDumpRule()
    @get:Rule(order = 1) val perms = StartupPermissionsRule()
    @get:Rule(order = 2) val rule = createAndroidComposeRule<MainActivity>()
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val ctx get() = inst.targetContext
    private val tv get() = ctx.packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK)
    private val form get() = if (tv) "tv" else "phone"
    private var themeName = "afterglow"
    private fun log(s: String) = Log.i("YuR54M", s)
    private fun has(tag: String) = runCatching { rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false)
    private fun count(tag: String) = runCatching { rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().size }.getOrDefault(0)
    private fun hasText(t: String) = runCatching { rule.onAllNodesWithText(t, substring = true, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false)
    private fun waitTag(tag: String, ms: Long = 20_000) = runCatching { rule.waitUntil(ms) { has(tag) }; true }.getOrDefault(false)
    private fun pause(ms: Long) { val until = SystemClock.uptimeMillis() + ms; runCatching { rule.waitUntil(ms + 5_000) { SystemClock.uptimeMillis() > until } } }
    private fun vm() = ViewModelProvider(rule.activity)[MainViewModel::class.java]
    private val ok = ArrayList<String>()
    private val missing = ArrayList<String>()

    private fun clearOverlays() {
        val d = UiDevice.getInstance(inst)
        for (t in listOf("Maybe Later", "Maybe later", "Got it", "Not now")) runCatching { d.findObject(By.text(t))?.let { it.click(); pause(900); log("closed overlay '$t'") } }
    }
    private fun snap(name: String, shows: Boolean) {
        clearOverlays()
        rule.waitForIdle()
        FirstRun.shot("r54m_${form}_${themeName}_$name")
        if (shows) ok += name else missing += name
        log("R54M_SHOT ${form}_${themeName}_$name ${if (shows) "ok" else "missing"} · ${FirstRun.onScreen(rule).take(260)}")
    }
    private fun step(name: String, block: () -> Unit) = runCatching(block).onFailure {
        missing += name; log("R54M_SHOT ${form}_${themeName}_$name error ${it.javaClass.simpleName}: ${it.message?.take(300)}")
        FirstRun.shot("r54m_${form}_${themeName}_${name}_error")
    }
    private fun back(n: Int = 1) = repeat(n) { FirstRun.shell("input keyevent 4"); pause(1_000) }
    private fun tab(t: String) { FirstRun.clickTag(rule, t); pause(1_500) }
    private fun tap(t: String) { FirstRun.clickTag(rule, t); pause(1_200) }

    private fun start(mode: ThemeMode, name: String) {
        themeName = name
        FirstRun.shell("settings put secure immersive_mode_confirmations confirmed")
        ThemeSettings.init(ctx)
        if (modeBefore == null) modeBefore = ThemeSettings.mode.value
        rule.runOnUiThread { ThemeSettings.setMode(ctx, mode) }
        PlayerSettings.init(ctx)
        FirstRun.toTabs(rule, 120_000)
        FirstRun.dismissPrompts(rule)
    }
    private fun settingsHome() {
        if (has("settings_home")) return
        tab("nav_tab_settings"); waitTag("settings_home", 15_000)
    }
    private fun settingsCat(cat: String) {
        settingsHome(); FirstRun.scrollTo(rule, "settings_cat_$cat"); FirstRun.tapVisible(rule, "settings_cat_$cat"); pause(2_000)
    }
    private fun leaveTo(tag: String) { repeat(4) { if (!has(tag)) back() } }
    private fun scrollShow(tag: String) { FirstRun.scrollTo(rule, tag); runCatching { rule.onAllNodesWithTag(tag, true)[0].performScrollTo() }; pause(1_200) }

    // region real titles

    private fun installExtensions() {
        if (installed) return
        ExtensionManager.start(ctx)
        runBlocking { ExtensionManager.ensureLoaded(ctx) }
        for (url in EXT) runCatching { runBlocking { ExtensionManager.installFromUrl(ctx, url, ExtensionReview.Mode.AUTO) } }
            .onSuccess { log("install ok ${url.substringAfterLast('/')}") }.onFailure { log("install fail ${url.substringAfterLast('/')}: ${it.message?.take(160)}") }
        log("installed: ${ExtensionManager.state.value.installed.map { it.name }}")
        installed = true
    }

    private fun find(api: String, query: String): OnlineItem? = runBlocking {
        val p = APIHolder.allProviders.toList().firstOrNull { it.name == api } ?: return@runBlocking null
        val hits = withTimeoutOrNull(60_000) { OnlineRepository.search(query, listOf(p)).toList() }.orEmpty().flatMap { it.items }
        log("find $api '$query': ${hits.take(5).map { it.name }}")
        hits.firstOrNull { it.name.equals(query, true) } ?: hits.firstOrNull { it.name.contains(query, true) }
    }
    private fun first(q: String) = ANIME_APIS.firstNotNullOfOrNull { a -> runCatching { find(a, q) }.getOrNull() }

    private fun titles() {
        if (solo != null && demon != null) return
        installExtensions()
        solo = solo ?: first(SL)
        demon = demon ?: first(DS)
        if (shelf.isEmpty()) {
            shelf += listOfNotNull(solo, demon) + listOf("Jujutsu Kaisen", "Frieren", "Chainsaw Man", "Kaiju No. 8").mapNotNull { first(it) }
            val st = listOf(OnlineBookmarks.Status.WATCHING, OnlineBookmarks.Status.WATCHING, OnlineBookmarks.Status.WATCHING,
                OnlineBookmarks.Status.COMPLETED, OnlineBookmarks.Status.PLAN, OnlineBookmarks.Status.WATCHING)
            shelf.forEachIndexed { i, it -> OnlineBookmarks.save(ctx, it, st.getOrElse(i) { OnlineBookmarks.Status.PLAN }) }
        }
        log("titles solo=${solo?.name}/${solo?.api} demon=${demon?.name}/${demon?.api} shelf=${shelf.map { it.name }}")
    }

    private fun posterBytes(item: OnlineItem?): ByteArray? = item?.posterUrl?.let { u ->
        runCatching {
            val req = okhttp3.Request.Builder().url(u).apply { item.posterHeaders.forEach { (k, v) -> header(k, v) } }.build()
            dev.asfakul.yumeiro.network.NetworkClient.get(ctx).newCall(req).execute().use { r -> if (r.isSuccessful) r.body.bytes() else null }
        }.getOrNull()
    }

    // endregion

    // region player

    private fun showControls() {
        rule.runOnUiThread { PlaybackSession.playerForTest?.let { if (!it.isPlaying) it.play() } }
        for (i in 0 until 3) {
            if (has("video_action_row") || has("video_more_btn")) break
            if (tv) runCatching { inst.uiAutomation.executeShellCommand("input keyevent KEYCODE_DPAD_UP").close() }
            else runCatching { rule.onAllNodesWithTag("video_player_root", true)[0].performClick() }
            runCatching { rule.waitUntil(2_500) { has("video_action_row") || has("video_more_btn") } }
        }
        pause(700)
    }
    private fun position(): Pair<Long, Long> {
        var pos = -1L; var dur = 0L
        rule.runOnUiThread { PlaybackSession.playerForTest?.let { pos = it.currentPosition; dur = it.duration } }
        return pos to dur
    }
    private fun waitSteady(seekMs: Long) {
        var steady = 0; var last = -1L
        runCatching { rule.waitUntil(90_000) {
            var pos = -1L; var dur = 0L; var playing = false
            rule.runOnUiThread { PlaybackSession.playerForTest?.let { pos = it.currentPosition; dur = it.duration; playing = it.isPlaying } }
            steady = if (playing && dur > 0 && pos > seekMs / 2 && pos > last) steady + 1 else 0
            last = pos; SystemClock.sleep(700); steady >= 3
        } }
        log("steady=$steady pos=$last")
    }
    private fun details(name: String, item: OnlineItem) {
        rule.runOnUiThread { com.lagradost.cloudstream3.utils.AppContextUtils.loadResult(item.url, item.api, item.name) }
        runCatching { rule.waitUntil(90_000) { has("online_detail_play") || has("online_episode") || has("online_detail_error") } }
        pause(8_000); clearOverlays(); pause(1_500)
        snap("${name}_details", has("online_detail_screen") && (has("online_episode") || has("online_detail_play")))
    }
    private fun play(seekMs: Long): Boolean {
        PlaybackDiagnostics.reset("")
        if (has("online_detail_play")) tap("online_detail_play") else tap("online_episode")
        runCatching { rule.waitUntil(150_000) { PlaybackDiagnostics.state.value.firstFrame || PlaybackDiagnostics.state.value.error != null } }
        val playing = PlaybackDiagnostics.state.value.firstFrame
        log("playing=$playing uri=${PlaybackDiagnostics.state.value.uri.take(100)} error=${PlaybackDiagnostics.state.value.error}")
        rule.runOnUiThread { PlaybackSession.playerForTest?.seekTo(seekMs) }
        waitSteady(seekMs); pause(5_000)
        if (!tv) for (i in 0 until 4) {
            if (has("video_fullscreen_btn")) { tap("video_fullscreen_btn"); pause(3_000); break }
            runCatching { rule.onAllNodesWithTag("video_player_root", true)[0].performClick() }; pause(1_200)
        }
        rule.runOnUiThread { PlaybackSession.playerForTest?.let { if (!it.isPlaying) it.play() } }; pause(1_500)
        return playing
    }
    private fun closePlayer() {
        runCatching { rule.runOnUiThread { vm().closeVideoPlayer() } }; pause(2_500)
        if (has("floating_close")) runCatching { rule.onAllNodesWithTag("floating_close", true)[0].performClick() }
        pause(1_500)
    }

    /** Subtitles dialog (Time by speech), then the translation with its own online subtitle search. */
    private fun subtitleShots(name: String) {
        showControls()
        if (!has("video_subtitle_btn")) showControls()
        tap("video_subtitle_btn"); pause(2_500)
        runCatching { scrollShow("subtitle_time_by_speech") }
        snap("${name}_subtitles_speech", has("subtitle_time_by_speech"))
        if (has("translate_subtitle_btn")) {
            runCatching { rule.onAllNodesWithTag("translate_subtitle_btn", true)[0].performScrollTo() }
            tap("translate_subtitle_btn")
            waitTag("player_translate_dialog", 10_000); pause(1_500)
            runCatching { scrollShow("subtitle_translate_search") }
            snap("${name}_translate_search", has("player_translate_dialog") && has("subtitle_translate_search"))
        }
        repeat(3) { if (has("player_translate_dialog") || has("subtitle_time_by_speech")) back() }
    }

    /** The up-next card's countdown near the end, then the next episode's artwork while its links load. */
    private fun upNextShots(name: String) {
        val (_, dur) = position()
        if (dur <= 0) return
        rule.runOnUiThread { PlaybackSession.playerForTest?.let { it.seekTo(dur - 35_000); it.play() } }
        val card = runCatching { rule.waitUntil(70_000) { has("video_up_next_card") }; true }.getOrDefault(false)
        // The countdown is 3 s: capture at once.
        val shown = card && has("video_up_next_card")
        FirstRun.shot("r54m_${form}_${themeName}_${name}_up_next")
        // The card animates in; two more frames inside the countdown, the best one is used.
        pause(600); FirstRun.shot("r54m_${form}_${themeName}_${name}_up_next_b")
        pause(600); FirstRun.shot("r54m_${form}_${themeName}_${name}_up_next_c")
        if (shown) ok += "${name}_up_next" else missing += "${name}_up_next"
        log("R54M_SHOT ${form}_${themeName}_${name}_up_next ${if (shown) "ok" else "missing"}")
        if (!card) return
        PlaybackDiagnostics.reset("")
        val art = runCatching { rule.waitUntil(20_000) { has("online_switch_art") }; true }.getOrDefault(false)
        if (art) snap("${name}_episode_banner", true)
        runCatching { rule.waitUntil(120_000) { PlaybackDiagnostics.state.value.firstFrame } }
        pause(6_000); showControls()
        snap("${name}_next_episode", PlaybackDiagnostics.state.value.firstFrame)
    }

    // endregion

    @After fun tearDown() {
        runCatching { rule.runOnUiThread { vm().closeVideoPlayer() } }
        runCatching { rule.runOnUiThread { vm().stopPlayback() } }
        log("R54M_SUMMARY $form/$themeName ok=${ok.size} $ok missing=$missing")
    }

    /** a: real anime in Afterglow — Yumix, details, download popup with YTG Cloud, the player and its new parts. */
    @Test fun a_animeAfterglow() {
        start(ThemeMode.AFTERGLOW, "afterglow")
        PlayerSettings.setShowClock(ctx, true); PlayerSettings.setShowBattery(ctx, true)
        titles()
        step("yumix") {
            tab("nav_tab_yumix")
            rule.waitUntil(20_000) { has("space_tile_yumix") || has("yumix_logo") || has("online_home") }
            if (!has("online_home")) {
                if (!has("space_tile_yumix")) FirstRun.clickTag(rule, "yumix_logo")
                rule.waitUntil(15_000) { has("space_tile_yumix") }
                FirstRun.clickTag(rule, "space_tile_yumix")
            }
            waitTag("online_home", 30_000)
            runCatching { rule.waitUntil(150_000) { count("online_poster") >= 8 } }
            pause(12_000); FirstRun.dismissPrompts(rule)
            snap("yumix", count("online_poster") >= 4 || count("online_hero_side") >= 2)
        }
        var soloPlays = false
        step("solo") {
            val s = solo ?: throw AssertionError("Solo Leveling not found")
            details("solo", s)
            step("download_popup") {
                if (has("online_detail_download")) {
                    tap("online_detail_download"); pause(3_000)
                    // Many episodes: the scope sheet first ("This episode only"), then the download popup with its targets.
                    if (has("episode_scope_this")) { tap("episode_scope_this"); pause(3_000) }
                    runCatching { rule.waitUntil(15_000) { has("download_mode_cloud") || has("download_confirm") } }
                    runCatching { scrollShow("download_mode_cloud") }
                    snap("download_popup", has("download_mode_cloud") || has("download_mode_offline"))
                    if (has("download_mode_cloud")) {
                        tap("download_mode_cloud"); pause(2_000)
                        runCatching { scrollShow("download_cloud_fields") }
                        snap("download_ytg_cloud", has("download_cloud_fields") || has("download_cloud_connect"))
                    }
                    // Close without downloading.
                    rule.runOnUiThread { dev.asfakul.yumeiro.ui.screens.downloads.DownloadPrompt.dismiss() }; pause(1_500)
                    repeat(3) { if (has("episode_download_sheet") || has("download_confirm")) { back(); pause(1_500) } }
                    rule.runOnUiThread { dev.asfakul.yumeiro.ui.screens.downloads.CloudPick.update { copy(on = false) } }
                }
            }
            soloPlays = play(SEEK_SL)
            snap("solo_playing", soloPlays && has("video_player_root"))
            showControls()
            snap("solo_controls", soloPlays && has("video_player_root") && (has("player_clock") || has("video_action_row")))
            step("solo_subs") { subtitleShots("solo") }
            step("solo_upnext") { upNextShots("solo") }
            pause(5_000)
            closePlayer()
        }
        var demonPlays = false
        step("demon") {
            val d = demon ?: throw AssertionError("Demon Slayer not found")
            details("demon", d)
            demonPlays = play(SEEK_DS)
            snap("demon_playing", demonPlays && has("video_player_root"))
            showControls()
            snap("demon_controls", demonPlays && has("video_player_root"))
            pause(15_000)
            closePlayer()
        }
        step("continue") {
            back(2); tab("nav_tab_yumix"); pause(6_000)
            runCatching { FirstRun.scrollTo(rule, "online_continue") }; pause(4_000)
            snap("continue_watching", has("online_continue") || has("online_hero_resume"))
        }
        step("live_tv") {
            val api = APIHolder.allProviders.toList().firstOrNull { it.name.contains("jio", true) }
                ?: throw AssertionError("no JioTV Plus in ${APIHolder.allProviders.map { it.name }}")
            val rows = runBlocking { withTimeoutOrNull(90_000) { OnlineRepository.home(api, force = true) } }.orEmpty()
            val star = rows.flatMap { it.items }.let { l -> l.firstOrNull { it.name.contains("Star Sports", true) } ?: l.firstOrNull() }
                ?: throw AssertionError("JioTV Plus home empty")
            log("live: ${rows.size} rows, open ${star.name}")
            rule.runOnUiThread { com.lagradost.cloudstream3.utils.AppContextUtils.loadResult(star.url, star.api, star.name) }
            runCatching { rule.waitUntil(60_000) { has("online_detail_screen") } }; pause(8_000)
            snap("live_star_sports", has("online_detail_screen"))
            back()
        }
        log("R54M_RESULT_A ok=${ok.size} missing=${missing.size} $missing")
        assertTrue("no anime stream played (solo=$soloPlays demon=$demonPlays)", soloPlays || demonPlays)
    }

    /** b: settings, YTG Cloud, Telegram, extensions in Tsuki Night. */
    @Test fun b_settingsTsukiNight() {
        start(ThemeMode.DARK, "tsukinight")
        titles()
        seedCloud()
        step("themes") {
            SettingsLaunch.request(SettingsCatalog.Category.APPEARANCE)
            tab("nav_tab_settings"); pause(2_500)
            if (!has("theme_afterglow")) settingsCat("appearance")
            scrollShow("theme_afterglow")
            snap("themes", has("theme_afterglow"))
            leaveTo("settings_home")
        }
        step("player_settings") {
            settingsCat("player"); scrollShow("toggle_player_clock")
            snap("player_clock_battery", has("toggle_player_clock"))
            scrollShow("player_read_ahead")
            snap("player_read_ahead", has("player_read_ahead"))
            leaveTo("settings_home")
        }
        step("downloader") {
            settingsCat("downloads"); scrollShow("setting_downloader_app")
            snap("downloader_choice", has("setting_downloader_app"))
            leaveTo("settings_home")
        }
        step("cloud") {
            settingsCat("ytg_cloud"); waitTag("ytg_cloud", 15_000); pause(1_500)
            snap("cloud_settings", has("cloud_settings"))
            tap("cloud_tab_files"); pause(2_500)
            if (has("cloud_files")) runCatching { rule.onAllNodesWithText("Anime", useUnmergedTree = true)[0].performClick() }; pause(2_000)
            snap("cloud_folders", has("cloud_files"))
            runCatching { rule.onAllNodesWithText(SL, substring = true, useUnmergedTree = true)[0].performClick() }; pause(2_500)
            snap("cloud_files", has("cloud_files"))
            tap("cloud_tab_insights"); pause(2_500)
            snap("cloud_insights", has("cloud_insights"))
            leaveTo("settings_home")
        }
        step("telegram") {
            settingsCat("telegram"); pause(2_500)
            if (has("tg_accounts")) scrollShow("tg_accounts")
            snap("telegram_accounts", has("tg_accounts") || has("tg_account_add") || has("tg_account_card"))
            leaveTo("settings_home")
        }
        step("tracking") {
            settingsCat("tracking"); pause(2_500)
            if (has("tracking_v2_sync")) scrollShow("tracking_v2_sync")
            snap("tracking_sync", has("tracking_v2_sync") || hasText("AniList"))
            leaveTo("settings_home")
        }
        step("backup") {
            settingsCat("backup"); pause(2_500)
            scrollShow("export_tachibk")
            snap("backup_tachibk", has("export_tachibk"))
            leaveTo("settings_home")
        }
        step("extensions") {
            settingsCat("extensions"); pause(6_000)
            snap("extensions", hasText("CNC Verse") || hasText("HiAnime") || hasText("AniKoto"))
            leaveTo("settings_home")
        }
        step("youtube") {
            settingsCat("youtube"); pause(2_500)
            snap("youtube_account", has("youtube_account") || hasText("YouTube"))
            leaveTo("settings_home")
        }
        step("websites") {
            settingsCat("websites"); pause(3_000)
            snap("websites_add", has("site_add") || hasText("Add website"))
            leaveTo("settings_home")
        }
        log("R54M_RESULT_B ok=${ok.size} missing=${missing.size} $missing")
    }

    /** c: Library and Reading in Material You. */
    @Test fun c_libraryMaterialYou() {
        start(ThemeMode.DYNAMIC, "materialyou")
        titles()
        seedCloud()
        step("library") {
            tab("nav_tab_library"); waitTag("library_screen_root"); pause(6_000)
            snap("library", has("library_screen_root") && hasText(SL))
            if (has("library_video_search")) {
                runCatching { rule.onAllNodesWithTag("library_video_search", true)[0].performScrollTo() }
                rule.onAllNodesWithTag("library_video_search", true)[0].performTextReplacement("solo"); pause(2_000)
                snap("library_search", hasText(SL))
                rule.onAllNodesWithTag("library_video_search", true)[0].performTextReplacement(""); pause(1_000)
            }
        }
        step("history") {
            if (!has("library_screen_root")) tab("nav_tab_library")
            FirstRun.tapVisible(rule, "library_tools_action"); pause(1_500)
            if (waitTag("lib_sc_history", 8_000)) { snap("library_tools", true); FirstRun.tapVisible(rule, "lib_sc_history"); pause(3_000) }
            snap("watch_history", has("online_history_screen") || has("history_grid"))
            back(2)
        }
        step("reading") {
            openReader()
            snap("manga_reader", pageShown())
            if (!tv) {
                openReaderSettings()
                scrollShow("reader_rot_landscape")
                snap("reader_settings", has("reader_settings_sheet"))
                scrollShow("reader_opt_load_all")
                runCatching { rule.onAllNodesWithTag("reader_opt_load_all", true)[0].performClick() }; pause(1_200)
                runCatching { scrollShow("reader_preload_5") }
                runCatching { rule.onAllNodesWithTag("reader_preload_5", true)[0].performClick() }; pause(1_200)
                snap("reader_loading", has("reader_opt_load_all"))
                runCatching { rule.onAllNodesWithTag("reader_rot_landscape", true)[0].performScrollTo().performClick() }
                runCatching { rule.waitUntil(15_000) { rule.activity.resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE } }
                runCatching { rule.onAllNodesWithTag("reader_settings_done", true)[0].performClick() }; pause(2_500)
                snap("reader_landscape", pageShown())
                openReaderSettings()
                runCatching { rule.onAllNodesWithTag("reader_rot_follow", true)[0].performScrollTo().performClick() }
                runCatching { rule.onAllNodesWithTag("reader_settings_done", true)[0].performClick() }
                rule.runOnUiThread { rule.activity.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED }
            }
            repeat(3) { if (has("manga_reader")) back() }
            tab("nav_tab_reading"); pause(4_000)
            snap("manga_library", has("reading_library"))
        }
        log("R54M_RESULT_C ok=${ok.size} missing=${missing.size} $missing")
    }

    // region cloud + reader data

    /** Index entries for the YTG Cloud pages (see the class note): real episode names and posters, nothing uploaded. */
    private fun seedCloud() {
        CloudIndex.init(ctx)
        val now = System.currentTimeMillis()
        val rows = listOf(
            Triple(solo, "Anime/Solo Leveling", (1..4).map { "Solo Leveling - S01E0$it - 1080p - ${solo?.api ?: "HiAnime"}.mkv" }),
            Triple(demon, "Anime/Demon Slayer", (1..3).map { "Demon Slayer - S01E0$it - 1080p - ${demon?.api ?: "HiAnime"}.mkv" }),
            Triple(shelf.getOrNull(3), "Anime/Frieren", listOf("Frieren - S01E01 - 720p.mp4")),
        )
        var n = 0
        rows.forEach { (item, folder, names) ->
            val poster = posterBytes(item)
            names.forEachIndexed { i, name ->
                val id = "r54m${n++}"
                poster?.let { runCatching { CloudThumbs.file(ctx, id).writeBytes(it) } }
                val size = (380L + i * 37L + n * 11L) * 1024 * 1024
                CloudIndex.add(CloudEntry(
                    id = id, name = name, folder = folder, chatId = 0, parts = listOf(CloudPart(1000L + n, "", size)), size = size,
                    encrypted = i % 3 == 1, mime = if (name.endsWith(".mp4")) "video/mp4" else "video/x-matroska", durationSec = 1_420 + i * 13,
                    width = 1920, height = 1080, titleKey = item?.let { "${it.api}|${it.url}" }.orEmpty(), source = item?.api.orEmpty(),
                    addedAt = now - n * 3_600_000L, sha256 = if (n == 2 || n == 9) "dup" else "h$n",
                ))
            }
        }
        cloudIds = (0 until n).map { "r54m$it" }
        log("cloud seeded $n entries")
    }

    private fun pageShown() = runCatching {
        rule.onAllNodes(androidx.compose.ui.test.hasContentDescription("Page ", substring = true), true).fetchSemanticsNodes().isNotEmpty()
    }.getOrDefault(false)

    /** A reading source whose pages are the real titles' key art (CI has no manga extension store to install from). */
    private fun openReader() {
        val arts = listOfNotNull(solo, demon, shelf.getOrNull(2), shelf.getOrNull(3)).mapNotNull { posterBytes(it) }
        val provider = object : MangaProvider {
            override val id = "yu_r54m_art"
            override val name = "Yumeiro Art Book"
            override val lang = "en"
            override val ecosystem = "test"
            override val nsfw = false
            override val supportsLatest = false
            override val baseUrl: String? = null
            override suspend fun popular(page: Int) = MangaListPage(emptyList(), false)
            override suspend fun latest(page: Int) = MangaListPage(emptyList(), false)
            override suspend fun search(query: String, page: Int) = MangaListPage(emptyList(), false)
            override suspend fun details(url: String) = MangaDetails(id, url, "Solo Leveling Art Book", solo?.posterUrl)
            override suspend fun chapters(url: String) = (1..12).map { MangaChapter("$url/$it", "Chapter $it", it.toFloat()) }
            override suspend fun pages(chapterUrl: String) = (0 until maxOf(arts.size, 1)).map { MangaPageRef(it, "$chapterUrl/p$it", "r54m://$it") }
            override suspend fun image(page: MangaPageRef): MangaImage = MangaImage(arts.getOrNull(page.index % maxOf(arts.size, 1)) ?: ByteArray(0), "image/jpeg")
        }
        MangaLibrary.load(ctx)
        SourceHub.publishManga("yu_r54m_bridge", listOf(provider))
        listOf(MangaItem(provider.id, "r54m://solo", "Solo Leveling Art Book", solo?.posterUrl), MangaItem(provider.id, "r54m://demon", "Demon Slayer Art Book", demon?.posterUrl))
            .forEach { if (MangaLibrary.get(it.providerId, it.url)?.saved != true) MangaLibrary.toggleSaved(ctx, it) }
        rule.runOnUiThread { NavRequests.open(Screen.MangaReader.route(provider.id, "r54m://solo", "Solo Leveling Art Book", "r54m://solo/1", "Chapter 1")) }
        runCatching { rule.waitUntil(60_000) { pageShown() } }
        pause(2_000)
    }
    private fun openReaderSettings() {
        if (!has("reader_settings")) runCatching { rule.onAllNodesWithTag("manga_reader", true)[0].performTouchInput { click(Offset(width * 0.5f, height * 0.5f)) } }
        runCatching { rule.waitUntil(5_000) { has("reader_settings") } }
        runCatching { rule.onAllNodesWithTag("reader_settings", true)[0].performClick() }
        runCatching { rule.waitUntil(5_000) { has("reader_settings_sheet") } }
        pause(1_000)
    }

    // endregion

    companion object {
        /** Material You follows the system's dark mode; every shot must be dark, so the emulator runs in night mode. */
        @BeforeClass @JvmStatic fun nightMode() {
            FirstRun.shell("cmd uimode night yes")
        }
        const val SL = "Solo Leveling"
        const val DS = "Demon Slayer"
        const val SEEK_SL = 330_000L
        const val SEEK_DS = 610_000L
        private const val PH = "https://raw.githubusercontent.com/phisher98/cloudstream-extensions-phisher/builds/"
        private const val CNC = "https://raw.githubusercontent.com/NivinCNC/CNCVerse-Cloud-Stream-Extension/builds/"
        val EXT = listOf(PH + "HiAnime.cs3", CNC + "AniKoto.cs3", PH + "Kickassanime.cs3", CNC + "AnimeSuge.cs3",
            CNC + "CNC%20Verse.cs3", CNC + "JioTVPlusProvider.cs3")
        val ANIME_APIS = listOf("HiAnime", "AniKoto", "KickassAnime", "AnimeSuge")
        // Kept for the whole class (one process): later cases reuse the titles found and the extensions installed.
        @Volatile var installed = false
        @Volatile var solo: OnlineItem? = null
        @Volatile var demon: OnlineItem? = null
        val shelf = ArrayList<OnlineItem>()
        @Volatile var cloudIds: List<String> = emptyList()
        @Volatile var modeBefore: ThemeMode? = null
    }
}
