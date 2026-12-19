/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.content.pm.PackageManager
import android.os.SystemClock
import android.util.Log
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import com.lagradost.cloudstream3.APIHolder
import dev.asfakul.yumeiro.online.ExtensionManager
import dev.asfakul.yumeiro.online.ExtensionReview
import dev.asfakul.yumeiro.online.OnlineRepository
import dev.asfakul.yumeiro.sources.Bridges
import dev.asfakul.yumeiro.sources.SourceHub
import dev.asfakul.yumeiro.sources.js.JsSources
import dev.asfakul.yumeiro.sources.novel.NovelSources
import dev.asfakul.yumeiro.ui.navigation.NavRequests
import dev.asfakul.yumeiro.ui.navigation.Screen
import dev.asfakul.yumeiro.ui.screens.sources.UniversalAddInbox
import dev.asfakul.yumeiro.ui.theme.ThemeMode
import dev.asfakul.yumeiro.ui.theme.ThemeSettings
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.After
import org.junit.BeforeClass
import org.junit.FixMethodOrder
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters

/**
 * r56 release captures (Group Z, not a feature test): the screens R54MarketingShotsDeviceTest does not reach, in the
 * dark themes the owner allows (Afterglow, Tsuki Night, Material You — never Washi Day): the splash, Yumix with the
 * floating pill bar, Show videos from, search with its Filters sheet, Add anything with a real movie website
 * (item 33, emwbd.site), the website's own source page and a title from it, Websites, Telegram, YTG Cloud, Sources,
 * Settings, Music, Manga (Mangayomi sources) and Novels (LNReader Royal Road). Real extensions from public
 * repositories; nothing is signed in, no personal data. Each capture logs `R56Z_SHOT <name> ok|missing|error`; the
 * test never fails on a missing capture (a site being down must not block release images).
 * Files: files/shots/r56z_<phone|tv>_<theme>_<name>.png. Log tag YuR56Z.
 */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class R56ReleaseShotsDeviceTest {
    @get:Rule(order = 0) val hang = HangDumpRule()
    @get:Rule(order = 1) val perms = StartupPermissionsRule()
    @get:Rule(order = 2) val rule = createAndroidComposeRule<MainActivity>()
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val ctx get() = inst.targetContext
    private val tv get() = ctx.packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK)
    private val form get() = if (tv) "tv" else "phone"
    private var themeName = "afterglow"
    private val ok = ArrayList<String>()
    private val missing = ArrayList<String>()
    private fun log(s: String) = Log.i("YuR56Z", s)
    private fun has(tag: String) = runCatching { rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false)
    private fun count(tag: String) = runCatching { rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().size }.getOrDefault(0)
    private fun hasText(t: String) = runCatching { rule.onAllNodesWithText(t, substring = true, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false)
    private fun waitTag(tag: String, ms: Long = 20_000) = runCatching { rule.waitUntil(ms) { has(tag) }; true }.getOrDefault(false)
    private fun pause(ms: Long) { val until = SystemClock.uptimeMillis() + ms; runCatching { rule.waitUntil(ms + 5_000) { SystemClock.uptimeMillis() > until } } }
    private fun back(n: Int = 1) = repeat(n) { FirstRun.shell("input keyevent 4"); pause(1_000) }

    /** Subpages hide the floating bar: go Back until the bar (or the TV rail) shows, then open [tag]. Run 50075318901. */
    private fun tab(tag: String) {
        repeat(6) { if (has(FirstRun.navTag(rule, tag))) return@repeat; back() }
        FirstRun.tapVisible(rule, FirstRun.navTag(rule, tag))
    }

    /** The Yumix header hides on scroll; bring the list back to the top so its actions show again. */
    private fun scrollTop() {
        if (tv) repeat(4) { FirstRun.shell("input keyevent KEYCODE_DPAD_UP"); pause(500) } else repeat(3) { FirstRun.shell("input swipe 540 700 540 1900 300"); pause(500) }
        pause(1_500)
    }
    private fun open(route: String, wait: String? = null, ms: Long = 20_000) {
        rule.runOnUiThread { NavRequests.open(route) }
        if (wait != null) waitTag(wait, ms)
        pause(3_000)
    }

    private fun clearOverlays() {
        val d = UiDevice.getInstance(inst)
        for (t in listOf("Maybe Later", "Maybe later", "Got it", "Not now")) runCatching { d.findObject(By.text(t))?.let { it.click(); pause(900) } }
    }
    private fun snap(name: String, shows: Boolean) {
        clearOverlays()
        rule.waitForIdle()
        FirstRun.shot("r56z_${form}_${themeName}_$name")
        if (shows) ok += name else missing += name
        log("R56Z_SHOT ${form}_${themeName}_$name ${if (shows) "ok" else "missing"} · ${FirstRun.onScreen(rule).take(260)}")
    }
    private fun step(name: String, block: () -> Unit) = runCatching(block).onFailure {
        missing += name; log("R56Z_SHOT ${form}_${themeName}_$name error ${it.javaClass.simpleName}: ${it.message?.take(300)}")
    }

    /** The app opens on its splash: a few frames of it while it plays, then the tabs. */
    private fun start(mode: ThemeMode, name: String, splash: Boolean = false) {
        themeName = name
        FirstRun.shell("settings put secure immersive_mode_confirmations confirmed")
        ThemeSettings.init(ctx)
        if (modeBefore == null) modeBefore = ThemeSettings.mode.value
        rule.runOnUiThread { ThemeSettings.setMode(ctx, mode) }
        if (splash) for (i in 1..4) {
            if (!has("splash_screen_root")) break
            FirstRun.shot("r56z_${form}_${themeName}_splash_$i"); log("R56Z_SHOT ${form}_${themeName}_splash_$i ok")
            SystemClock.sleep(350)
        }
        FirstRun.toTabs(rule, 120_000)
        FirstRun.dismissPrompts(rule)
    }

    private fun installExtensions() {
        if (installed) return
        ExtensionManager.start(ctx)
        runBlocking { ExtensionManager.ensureLoaded(ctx) }
        for (url in R54MarketingShotsDeviceTest.EXT) runCatching { runBlocking { ExtensionManager.installFromUrl(ctx, url, ExtensionReview.Mode.AUTO) } }
            .onFailure { log("install fail ${url.substringAfterLast('/')}: ${it.message?.take(160)}") }
        log("installed: ${ExtensionManager.state.value.installed.map { it.name }}")
        installed = true
    }

    private fun yumix() {
        FirstRun.tapVisible(rule, FirstRun.navTag(rule, "nav_tab_yumix")); pause(1_500)
        rule.waitUntil(20_000) { has("space_tile_yumix") || has("yumix_logo") || has("online_home") }
        if (!has("online_home")) {
            if (!has("space_tile_yumix")) FirstRun.clickTag(rule, "yumix_logo")
            rule.waitUntil(15_000) { has("space_tile_yumix") }
            FirstRun.clickTag(rule, "space_tile_yumix")
        }
        waitTag("online_home", 30_000)
    }

    @After fun tearDown() {
        log("R56Z_SUMMARY $form/$themeName ok=${ok.size} $ok missing=$missing")
    }

    /** a: Afterglow — splash, Yumix with the floating bar, Show videos from, search and its Filters. */
    @Test fun a_feedsAfterglow() {
        start(ThemeMode.AFTERGLOW, "afterglow", splash = true)
        installExtensions()
        step("home") {
            yumix()
            runCatching { rule.waitUntil(150_000) { count("online_poster") >= 8 } }
            pause(12_000); FirstRun.dismissPrompts(rule)
            snap("home", count("online_poster") >= 4)
            if (tv) repeat(3) { FirstRun.shell("input keyevent KEYCODE_DPAD_DOWN"); pause(700) } else FirstRun.shell("input swipe 540 1700 540 700 600")
            pause(3_000)
            snap("feeds", count("online_poster") >= 4)
            scrollTop()
        }
        step("show_videos_from") {
            if (has("online_filter")) {
                FirstRun.tapVisible(rule, "online_filter"); pause(2_500)
                snap("show_videos_from", hasText("HiAnime") || hasText("AniKoto"))
                back()
            }
        }
        step("search") {
            if (!has("online_home")) yumix()
            scrollTop()
            FirstRun.tapVisible(rule, "topbar_search_action")
            waitTag("online_search_input")
            rule.onAllNodesWithTag("online_search_input", true).onFirst().performTextReplacement(R54MarketingShotsDeviceTest.SL)
            FirstRun.shell("input keyevent 66")
            runCatching { rule.waitUntil(120_000) { count("online_poster") >= 6 } }
            FirstRun.shell("input keyevent 111"); pause(10_000)
            snap("search", (has("online_search_results") || has("online_search_groups")) && hasText(R54MarketingShotsDeviceTest.SL))
            if (has("online_search_filters")) {
                FirstRun.tapVisible(rule, "online_search_filters"); pause(2_500)
                snap("search_filters", true)
                back()
            }
            back(2)
        }
    }

    /** b: Tsuki Night — Add anything with a real website (item 33), its source page, Websites, Telegram, Cloud, Settings. */
    @Test fun b_sourcesTsukiNight() {
        start(ThemeMode.DARK, "tsukinight")
        installExtensions()
        step("add_website") {
            rule.runOnUiThread { UniversalAddInbox.pending.value = UniversalAddInbox.Item.Link(SITE) }
            waitTag("universal_add_confirm", 10_000); pause(1_500)
            snap("add_website", has("universal_add_confirm"))
            runCatching { rule.onAllNodesWithTag("universal_add_confirm", true).onFirst().performClick() }
            runCatching { rule.waitUntil(90_000) { websiteApi() != null } }
            pause(4_000)
            snap("added_website", websiteApi() != null)
        }
        step("website_source") {
            val api = websiteApi() ?: throw AssertionError("emwbd.site was not added")
            val rows = runBlocking { withTimeoutOrNull(90_000) { OnlineRepository.home(api, force = true) } }.orEmpty()
            log("website rows: ${rows.map { "${it.title}=${it.items.size}" }}")
            val row = rows.firstOrNull { it.items.isNotEmpty() } ?: throw AssertionError("website home is empty")
            open(Screen.OnlineRow.route(row.api, row.title, row.pageName.orEmpty(), row.pageData.orEmpty()))
            runCatching { rule.waitUntil(60_000) { count("online_poster") >= 4 } }; pause(6_000)
            snap("website_source", count("online_poster") >= 2)
            val item = row.items.first()
            rule.runOnUiThread { com.lagradost.cloudstream3.utils.AppContextUtils.loadResult(item.url, item.api, item.name) }
            runCatching { rule.waitUntil(90_000) { has("online_detail_play") || has("online_episode") || has("online_detail_error") } }
            pause(6_000)
            snap("website_title", has("online_detail_screen"))
            back(2)
        }
        step("websites") {
            // Sources › Website sources lists the sites added as sources (Screen.WebSites is the older in-app browser list).
            open(Screen.SourcesHub.route(), "src_page_websites")
            FirstRun.tapVisible(rule, "src_page_websites"); pause(3_000)
            snap("websites", hasText("EmwBD") || hasText("emwbd"))
            back()
        }
        step("telegram") { open(Screen.Telegram.route, "telegram_screen"); pause(2_000); snap("telegram", has("telegram_screen")) }
        step("ytg_cloud") { open(Screen.Cloud.route, "ytg_cloud"); snap("ytg_cloud", has("ytg_cloud")) }
        step("sources") { open(Screen.SourcesHub.route(), "src_home"); snap("sources", has("src_home")) }
        step("settings") {
            tab("nav_tab_settings"); waitTag("settings_home", 15_000); pause(2_500)
            snap("settings", has("settings_home"))
        }
    }

    /** c: Material You — Music, Manga (Mangayomi sources), Novels (LNReader Royal Road). */
    @Test fun c_mediaMaterialYou() {
        start(ThemeMode.DYNAMIC, "materialyou")
        step("music") {
            tab("nav_tab_music"); pause(6_000)
            snap("music", has("music_screen_root") || has("youtube_music_home") || has("ytmusic_chips"))
        }
        step("manga") {
            Bridges.start(ctx.applicationContext)
            runBlocking { JsSources.addRepo(ctx, MockupRealSourcesShotsDeviceTest.MANGAYOMI).getOrThrow() }
            val want = runBlocking { JsSources.available(ctx) }.filter {
                it.name in MockupRealSourcesShotsDeviceTest.MANGA && it.raw["lang"]?.toString()?.trim('"') == "en" &&
                    it.raw["itemType"]?.toString() == "0" && it.raw["sourceCodeLanguage"]?.toString() == "1"
            }
            want.forEach { e -> runBlocking { JsSources.install(ctx, e) }.onFailure { log("manga install fail ${e.name}: ${it.message}") } }
            runCatching { rule.waitUntil(30_000) { SourceHub.mangaProviders().any { it.name == "Webtoons" || it.name == "MangaDex" } } }
            val pick = SourceHub.mangaProviders().let { ps -> ps.firstOrNull { it.name == "Webtoons" } ?: ps.firstOrNull { it.name == "MangaDex" } ?: ps.first() }
            ctx.getSharedPreferences("manga_home", 0).edit().putString("source", pick.id).commit()
            open(Screen.Manga.route, "manga_home", 30_000); pause(10_000)
            snap("manga", has("manga_home"))
        }
        step("novels") {
            // Royal Road now asks for a browser check (run 50075318901): try LNReader sources that answer plain requests.
            runBlocking { NovelSources.addRepo(ctx, MockupRealSourcesShotsDeviceTest.LNREADER).getOrThrow() }
            val all = runBlocking { NovelSources.available(ctx) }
            var shown = false
            for (id in NOVELS) {
                val p = all.firstOrNull { it.id == id } ?: continue
                if (runBlocking { NovelSources.install(ctx, p) }.isFailure) continue
                ctx.getSharedPreferences("novel_reader", 0).edit().putString("source", p.id).commit()
                open(Screen.Novels.route, "novel_home", 30_000)
                runCatching { rule.waitUntil(60_000) { count("novel_cover") >= 3 || has("novel_browse_error_check") } }; pause(6_000)
                log("novel $id covers=${count("novel_cover")} check=${has("novel_browse_error_check")}")
                if (count("novel_cover") >= 3 && !has("novel_browse_error_check")) { shown = true; break }
                back()
            }
            snap("novels", shown)
        }
        step("library") {
            tab("nav_tab_library"); waitTag("library_screen_root"); pause(4_000)
            snap("library", has("library_screen_root"))
        }
    }

    private fun websiteApi() = ExtensionManager.providers().firstOrNull {
        it.sourcePlugin.orEmpty().startsWith("yumeiro-bridge:website:") && it.mainUrl.contains("emwbd.site")
    } ?: APIHolder.allProviders.toList().firstOrNull { it.mainUrl.contains("emwbd.site") }

    companion object {
        /** Material You follows the system's dark mode; every shot must be dark, so the emulator runs in night mode. */
        @BeforeClass @JvmStatic fun nightMode() {
            FirstRun.shell("cmd uimode night yes")
        }
        const val SITE = "https://www.emwbd.site/"
        val NOVELS = listOf("novelfire", "allnovel", "novelbin", "wuxiaworld", "royalroad")
        @Volatile var installed = false
        @Volatile var modeBefore: ThemeMode? = null
    }
}
