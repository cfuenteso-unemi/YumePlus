/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.os.SystemClock
import android.util.Log
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.online.ExtensionManager
import dev.asfakul.yumeiro.sources.websites.WebsiteSources
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.FixMethodOrder
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters

/**
 * r56 item 33 (owner): "Extensions management offers Add repository and Add website side by side; the site becomes a
 * managed extension". Through the real UI, on phones and TV (Dec 2026, emwbd.site):
 *  a) Extensions → Tools → Add shows "Add a website" right under "Add repository", with its seal kanji like every
 *     tool; typing the address adds the site and it shows on the Anime shelf at once, with no reopening;
 *  b) the shelf row opens the site's management row (Sources → Websites); with the remote (D-pad, no touch) its menu
 *     button takes focus and OK opens the menu: refresh, rename, content type, pin to Space, remove.
 *
 * Fail-before: on r56 (e3f31519) a) fails: the shelf keeps the rows it read when the page opened, so the added site
 * is missing until the page is opened again, and the row has no kanji. A site the machine can't reach skips.
 * Log tag MTDeviceTest, lines "item33r56 …"; results R56I33_RESULT_<x> PASS.
 */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class R56Item33ExtensionsWebsiteDeviceTest {
    @get:Rule(order = 0) val hang = HangDumpRule()
    @get:Rule(order = 1) val rule = createAndroidComposeRule<MainActivity>()
    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext
    private fun log(s: String) = Log.i("MTDeviceTest", "item33r56 $s")
    private val site = "emwbd.site"

    @Before fun grant() {
        val ui = InstrumentationRegistry.getInstrumentation().uiAutomation
        runCatching { ui.grantRuntimePermission(ctx.packageName, "android.permission.POST_NOTIFICATIONS") }
        rule.waitForIdle()
        dev.asfakul.yumeiro.online.OnboardingGate.release()
        ExtensionManager.start(ctx)
    }

    @After fun cleanUp() {
        WebsiteSources.sites.value.filter { it.base.contains(site) }.forEach { runCatching { WebsiteSources.remove(ctx, it.base) } }
    }

    private fun has(tag: String) = rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty()
    private fun settle(ms: Long = 900) { rule.waitForIdle(); SystemClock.sleep(ms); rule.waitForIdle() }
    private fun wait(what: String, ms: Long = 20_000, ok: () -> Boolean) {
        val done = runCatching { rule.waitUntil(ms) { runCatching(ok).getOrDefault(false) }; true }.getOrDefault(false)
        if (!done) FirstRun.shot("r56_i33_fail_" + what.filter { it.isLetterOrDigit() }.take(30))
        assertTrue("$what (after ${ms}ms) · ${FirstRun.onScreen(rule)}", done)
    }
    private fun tap(tag: String) { wait("tag $tag") { has(tag) }; FirstRun.tapVisible(rule, tag); settle(500) }
    private fun key(code: Int) { FirstRun.shell("input keyevent $code"); SystemClock.sleep(500); rule.waitForIdle() }
    private fun focused(tag: String) = rule.onAllNodes(isFocused() and hasTestTag(tag), true).fetchSemanticsNodes().isNotEmpty()
    private fun focusedTags() = rule.onAllNodes(isFocused(), true).fetchSemanticsNodes().map { it.config.getOrNull(SemanticsProperties.TestTag) ?: "?" }
    private fun top(tag: String) = rule.onNodeWithTag(tag, true).fetchSemanticsNode().boundsInRoot

    private fun up(url: String): Boolean = runCatching {
        okhttp3.OkHttpClient.Builder().callTimeout(java.time.Duration.ofSeconds(25)).build()
            .newCall(okhttp3.Request.Builder().url(url).header("User-Agent", com.lagradost.cloudstream3.USER_AGENT).build())
            .execute().use { it.code in 200..399 }
    }.getOrDefault(false)

    private fun openExtensions() {
        FirstRun.toTabs(rule)
        wait("Home tab") { FirstRun.hasNav(rule, "nav_tab_yumix") }
        FirstRun.tapVisible(rule, "topbar_settings_action")
        wait("Settings") { has("settings_home") }
        settle()
        rule.onNodeWithTag("settings_home", true).performScrollToNode(hasTestTag("settings_cat_extensions"))
        settle(400)
        tap("settings_cat_extensions")
        wait("Extensions page") { has("extensions_screen") && has("ext_shelf_tabs") }
        settle()
    }

    private fun siteRowShown(name: String) =
        rule.onAllNodes(hasText(name, substring = true) and hasAnyAncestor(hasTestTag("ext_row")), true).fetchSemanticsNodes().isNotEmpty()

    @Test fun a_addWebsiteNextToAddRepository() {
        assumeTrue("$site is unreachable from this machine", up("https://$site/"))
        openExtensions()
        tap("extensions_tools")
        wait("tools sheet") { has("ext_tools_sheet") }
        tap("ext_tool_add")
        wait("Add repository and Add a website") { has("extensions_add_repo") && has("extensions_add_website") }
        settle(600)
        val repo = top("extensions_add_repo")
        val web = top("extensions_add_website")
        log("a rows: repo=$repo website=$web")
        FirstRun.shot("r56_i33_a_add_menu")
        assertTrue("Add a website isn't right under Add repository: $repo / $web", web.top >= repo.bottom - 2f && web.top - repo.bottom < 24f && kotlin.math.abs(web.left - repo.left) < 2f)
        val kanji = rule.onAllNodes(hasTestTag("seal_kanji") and hasAnyAncestor(hasTestTag("extensions_add_website")), true).fetchSemanticsNodes().isNotEmpty()
        tap("extensions_add_website")
        wait("address dialog") { has("input_dialog_field") }
        rule.onNodeWithTag("input_dialog_field").performTextInput(site)
        FirstRun.shot("r56_i33_a_dialog")
        tap("input_dialog_confirm")
        wait("site added (dialog closes)", 120_000) { !has("input_dialog_field") || has("input_dialog_error") }
        assertTrue("adding $site failed: ${FirstRun.onScreen(rule)}", !has("input_dialog_error"))
        val p = WebsiteSources.sites.value.firstOrNull { it.base.contains(site) }
        assertTrue("$site isn't in the saved websites", p != null)
        log("a added ${p!!.shown} ${p.base} media=${p.media} icon=${p.icon}")
        wait("${p.shown} on the Anime shelf without reopening", 15_000) { siteRowShown(p.shown) }
        rule.onNodeWithTag("extensions_list", true).performScrollToNode(hasText(p.shown, substring = true))
        settle()
        FirstRun.shot("r56_i33_a_shelf_row")
        assertTrue("Add a website has no seal kanji like the other tools", kanji)
        log("R56I33_RESULT_A PASS")
    }

    @Test fun b_shelfRowOpensManagedSiteWithRemote() {
        assumeTrue("$site is unreachable from this machine", up("https://$site/"))
        val p = kotlinx.coroutines.runBlocking { WebsiteSources.add(ctx, site) }.getOrNull()
        assertTrue("$site wasn't added", p != null)
        val host = dev.asfakul.yumeiro.sources.websites.SiteText.host(p!!.base) ?: p.base
        openExtensions()
        wait("${p.shown} on the Anime shelf") { siteRowShown(p.shown) }
        rule.onNodeWithTag("extensions_list", true).performScrollToNode(hasText(p.shown, substring = true))
        settle()
        val row = rule.onAllNodes(hasTestTag("ext_row") and hasAnyDescendant(hasText(p.shown, substring = true)), true)
        row.onFirst().performSemanticsAction(SemanticsActions.OnClick)
        wait("the site's management row", 20_000) { has("hub_website_$host") }
        settle()
        FirstRun.shot("r56_i33_b_site_row")
        // The remote way: no touch, D-pad until the row's menu button holds focus, then OK.
        InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        rule.waitForIdle()
        val more = "hub_website_more_$host"
        var ok = focused(more)
        for (k in listOf(20, 20, 20, 22, 22, 20, 22, 20, 22, 20, 22, 22)) {
            if (ok) break
            key(k); ok = focused(more)
            log("b key=$k focused=${focusedTags()}")
        }
        FirstRun.shot("r56_i33_b_focus")
        assertTrue("the site's menu button can't be reached with the remote · ${focusedTags()}", ok)
        key(23)
        wait("site menu") { has("hub_website_type_$host") && has("hub_website_pin_$host") && has("hub_website_remove_$host") }
        settle(600)
        FirstRun.shot("r56_i33_b_menu")
        key(4)
        log("R56I33_RESULT_B PASS")
    }
}
