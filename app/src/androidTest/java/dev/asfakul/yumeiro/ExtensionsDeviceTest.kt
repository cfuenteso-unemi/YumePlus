/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import okhttp3.ResponseBody.Companion.toResponseBody
import android.content.Context
import android.util.Log
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.percentOffset
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.online.ExtensionManager
import dev.asfakul.yumeiro.online.ExtensionReview
import dev.asfakul.yumeiro.online.ExtensionSources
import dev.asfakul.yumeiro.online.OnlineRuntime
import dev.asfakul.yumeiro.online.RemoteExtension
import dev.asfakul.yumeiro.ui.navigation.NavPrefs
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * R16 Step 3, group 2 (extensions and market) on an emulator, through the real UI and the real
 * market (network):
 * E1 market search finds an extension; E2 install goes through the safety review (cancel keeps it
 * out, install puts it in); E4 the per-extension switch; E6 select all / single selection with bulk
 * turn off, turn on and remove; E7 search of installed extensions (and select all acts on the
 * search result only); E8 a broken link shows an error in the dialog instead of crashing;
 * E3 a missing extension file (as after a restore) is downloaded again.
 */
@RunWith(AndroidJUnit4::class)
class ExtensionsDeviceTest {
    @get:Rule val hang = HangDumpRule()
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val ctx: Context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val inst get() = InstrumentationRegistry.getInstrumentation()

    private fun log(s: String) = Log.i("YuExtTest", s)
    private fun has(tag: String) = rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty()
    private fun waitTag(tag: String, ms: Long = 30_000) {
        // Bar shortcuts are on the side rail on TV (tv_nav_shortcut_*); FirstRun.hasNav maps them.
        // r73 (weekly 51632555911, api36): this gave up 16 s into a 60 s wait while the tag was on screen; the swallowed
        // exception is now part of the message, and a check that throws (window change mid-read) is retried.
        var last: Throwable? = null
        val ok = runCatching {
            rule.waitUntil(ms) {
                runCatching { if (tag.startsWith("nav_")) FirstRun.hasNav(rule, tag) else has(tag) }
                    .onFailure { last = it; log("waitTag('$tag') check threw: $it") }.getOrDefault(false)
            }; true
        }.onFailure { if (it !is androidx.compose.ui.test.ComposeTimeoutException) last = it }.getOrDefault(false)
        assertTrue("no '$tag' after ${ms}ms · last error=$last · ${FirstRun.onScreen(rule)}", ok)
    }
    private fun waitGone(tag: String, ms: Long = 10_000) {
        val ok = runCatching { rule.waitUntil(ms) { !has(tag) }; true }.getOrDefault(false)
        assertTrue("'$tag' still shown after ${ms}ms · ${FirstRun.onScreen(rule)}", ok)
    }
    private fun waitFor(what: String, ms: Long = 60_000, cond: () -> Boolean) {
        val ok = runCatching { rule.waitUntil(ms) { cond() }; true }.getOrDefault(false)
        assertTrue("$what (after ${ms}ms) · ${FirstRun.onScreen(rule)}", ok)
    }
    private fun tap(tag: String) = FirstRun.tapVisible(rule, tag)
    private fun back() { closeGuide(); log("back · ${FirstRun.onScreen(rule)}"); FirstRun.shell("input keyevent 4") }
    private fun closeGuide() {
        if (has("reliability_guide")) { log("closing the reliability guide first"); runCatching { tap("guide_close") }; waitGone("reliability_guide", 5_000) }
    }
    private fun text(tag: String): String = rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().firstOrNull()
        ?.config?.getOrElseNullable(SemanticsProperties.Text) { null }?.joinToString(" ") { t -> t.text }.orEmpty()

    private fun installed(internal: String) = ExtensionManager.state.value.installed.firstOrNull { it.internalName == internal }
    private fun enabled(internal: String) = installed(internal)?.enabled == true

    private lateinit var second: String

    @Before fun setUp() {
        WindowSpy.start() // EXT-T1: log every window and the code that opened it
        runCatching { inst.uiAutomation.grantRuntimePermission(ctx.packageName, "android.permission.POST_NOTIFICATIONS") }
        FirstRun.toTabs(rule)
        runBlocking {
            withTimeout(240_000) {
                ExtensionManager.start(ctx); ExtensionManager.ensureLoaded(ctx)
                // Start from nothing installed so every step is visible in the UI.
                ExtensionManager.state.value.installed.forEach { ExtensionManager.uninstall(ctx, it.key) }
                val items = ExtensionSources.all(ctx, force = true).items
                // A second extension for the bulk steps: any small, working one the market lists.
                val candidates = items.filter {
                    it.primary && !it.isNsfw && !it.isDown && it.apiVersion <= OnlineRuntime.API_VERSION && it.internalName != IA
                }.take(8)
                var picked: RemoteExtension? = null
                for (c in candidates) {
                    val ok = runCatching { ExtensionManager.install(ctx, c, ExtensionReview.Mode.AUTO) }
                        .onFailure { log("candidate ${c.internalName} failed: ${it.message}") }.isSuccess
                    if (ok) { picked = c; break }
                }
                second = checkNotNull(picked) { "no second extension could be installed from ${candidates.map { it.internalName }}" }.internalName
                log("second extension: $second")
            }
        }
        inst.runOnMainSync {
            NavPrefs.setShortcut(ctx, NavPrefs.Shortcut.MARKET, true)
            NavPrefs.setShortcut(ctx, NavPrefs.Shortcut.EXTENSIONS, true)
        }
    }

    @After fun tearDown() {
        WindowSpy.stop()
        inst.runOnMainSync {
            NavPrefs.setShortcut(ctx, NavPrefs.Shortcut.MARKET, false)
            NavPrefs.setShortcut(ctx, NavPrefs.Shortcut.EXTENSIONS, false)
        }
    }

    private fun openExtensions() {
        waitTag("nav_shortcut_extensions", 15_000); tap("nav_shortcut_extensions")
        waitTag("extensions_screen"); waitTag("extensions_list", 60_000)
    }

    @Test fun e1_e2_marketSearchThenQuietInstall() {
        waitTag("nav_shortcut_market", 15_000); tap("nav_shortcut_market")
        waitTag("market_screen"); waitTag("market_list", 120_000)
        tap("market_search_toggle"); waitTag("market_search")
        rule.onNodeWithTag("market_search").performTextInput("Internet Archive")
        waitTag("market_install_$IA", 30_000)
        log("market search found $IA")

        // r52: since r50 items 2/3/5 (owner: verification automatic, like CloudStream, Mihon and AnymeX) a first install
        // with nothing dangerous goes ahead with no popup (ExtensionReview.quietGate; the report stays under Security
        // checks). Internet Archive is clean, so: no review sheet at any point, and it installs and loads. The asking
        // paths (dangerous first install, new dangerous finding in an update, Cancel) are unit-tested in
        // r50/ExtensionQuietGateTest.
        tap("market_install_$IA")
        var sawReview = false
        waitFor("Internet Archive installed and loaded", 120_000) {
            if (has("extension_review")) sawReview = true
            ExtensionManager.provider("Internet Archive") != null
        }
        assertTrue("a clean first install must not ask (r50 quiet gate) · ${text("extension_review")}", !sawReview && !has("extension_review"))
        log("E2_RESULT PASS installed $IA with no review popup")
    }

    @Test fun e4_e6_e7_selectionSearchAndBulkActions() {
        runBlocking { withTimeout(180_000) {
            if (installed(IA) == null) ExtensionManager.install(ctx, ExtensionSources.all(ctx).items.first { it.internalName == IA }, ExtensionReview.Mode.AUTO)
        } }
        openExtensions()
        waitTag("extension_$IA"); waitTag("extension_$second")

        // E6: select all → both; bulk turn off.
        tap("extensions_select"); waitTag("extensions_selection_bar")
        tap("extensions_select_all")
        waitFor("2 selected") { text("extensions_selected_count").startsWith("2 selected") }
        tap("extensions_bulk_off")
        waitFor("both off") { !enabled(IA) && !enabled(second) }
        waitGone("extensions_selection_bar")
        log("bulk off: both off")

        // E7: search narrows the list; select all acts only on what is shown.
        tap("extensions_tools"); waitTag("ext_tool_search"); tap("ext_tool_search"); waitTag("extensions_search")
        rule.onNodeWithTag("extensions_search").performTextInput("Internet")
        waitGone("extension_$second"); waitTag("extension_$IA")
        tap("extensions_select"); waitTag("extensions_selection_bar")
        tap("extensions_select_all")
        waitFor("1 selected") { text("extensions_selected_count").startsWith("1 selected") }
        tap("extensions_bulk_on")
        waitFor("IA on, the other still off") { enabled(IA) && !enabled(second) }
        tap("extensions_search_toggle") // closes and clears the search
        waitTag("extension_$second")
        log("search + select all on shown only: pass")

        // E4: the single switch. R31 §7: the shelf tabs push the list down, so on a phone the second card can sit under
        // the floating bar; bring it to the top of the list first.
        runCatching { rule.onNodeWithTag("extensions_list", true).performScrollToNode(hasTestTag("extension_$second")) }
        rule.waitForIdle()
        runCatching {
            val b = rule.onAllNodesWithTag("extension_toggle_$second", true).fetchSemanticsNodes().first().boundsInRoot
            val dock = rule.onAllNodesWithTag("sub_dock", true).fetchSemanticsNodes().firstOrNull()?.boundsInRoot
            log("E4 toggle bounds=$b dock=$dock")
        }
        // Run 46795169591: the "Turned on 1 extension" toast from the bulk step sat on the switch and took the tap
        // (a tap on a toast closes it). A person waits for it; so does the test.
        waitGone("app_message", 15_000)
        FirstRun.shot("ext_e4_before_toggle")
        tap("extension_toggle_$second")
        waitFor("second on by its switch") { enabled(second) }

        // Back leaves selection mode, not the screen.
        tap("extensions_select"); waitTag("extensions_selection_bar")
        back(); waitGone("extensions_selection_bar"); assertTrue(has("extensions_screen"))

        // E6: long-press selects one; bulk remove asks first, then removes only that one.
        // Press the title row: the card's centre is its chip row (Auto-update, Check for update), whose chips take the press.
        rule.onNodeWithTag("extension_$second", true).performTouchInput { longClick(percentOffset(0.4f, 0.12f)) }
        waitTag("extensions_selection_bar")
        waitFor("1 selected by long-press") { text("extensions_selected_count").startsWith("1 selected") }
        tap("extensions_bulk_remove"); waitTag("extensions_bulk_confirm_remove")
        tap("extensions_bulk_confirm_remove")
        waitFor("second removed, IA kept") { installed(second) == null && installed(IA) != null }
        waitGone("extension_$second")
        log("E6_RESULT PASS select all, search scope, bulk off/on/remove, long-press, back")
    }

    @Test fun e8_brokenLinkShowsAnErrorInTheDialog() {
        openExtensions()
        tap("extensions_tools"); waitTag("ext_tool_add"); tap("ext_tool_add"); waitTag("extensions_add_link"); tap("extensions_add_link")
        waitTag("input_dialog_field")
        rule.onNodeWithTag("input_dialog_field").performTextInput("https://yumeiro-test.invalid/Broken.cs3")
        tap("input_dialog_confirm")
        waitTag("input_dialog_error", 60_000)
        val err = text("input_dialog_error")
        log("E8 error text: $err")
        assertTrue("the error must be readable", err.isNotBlank())
        assertFalse("no stack trace in the message", err.contains("Exception") || err.contains("at dev."))
        // The first Back only hides the keyboard (standard Android); Cancel closes the dialog.
        tap("input_dialog_cancel"); waitGone("input_dialog_field")
        assertTrue(has("extensions_screen"))
        log("E8_RESULT PASS")
    }

    @Test fun e3_missingFileIsDownloadedAgain() = runBlocking<Unit> {
        withTimeout(240_000) {
            if (installed(IA) == null) ExtensionManager.install(ctx, ExtensionSources.all(ctx).items.first { it.internalName == IA }, ExtensionReview.Mode.AUTO)
            val ext = checkNotNull(installed(IA))
            val f = ExtensionManager.pluginFile(ctx, ext)
            f.setWritable(true); assertTrue("delete the file like a restore without files", f.delete())
            assertEquals(listOf(IA), ExtensionManager.missingFiles(ctx).map { it.internalName }.filter { it == IA })
            val (ok, failed) = ExtensionManager.repairMissing(ctx)
            log("repair: ok=$ok failed=$failed")
            assertEquals(0, failed)
            assertTrue("file is back", ExtensionManager.pluginFile(ctx, checkNotNull(installed(IA))).exists())
            log("E3_RESULT PASS")
        }
    }

    /** E11: Source status loads the installed sources (even when opened right after start) and checks them off the main thread. */
    /**
     * Item 67 redesign: the header no longer says "N of M working"; a finished check shows "Check again" on the run
     * button, enabled again (it is disabled while the check runs).
     */
    private fun checkFinished(): Boolean {
        val again = rule.onAllNodesWithText("Check again", substring = true, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
        val enabled = rule.onAllNodesWithTag("source_health_run", useUnmergedTree = true).fetchSemanticsNodes()
            .any { !it.config.contains(SemanticsProperties.Disabled) }
        return again && enabled
    }

    @Test fun e11_sourceStatusChecksInstalledSources() {
        inst.runOnMainSync { NavPrefs.setShortcut(ctx, NavPrefs.Shortcut.HEALTH, true) }
        try {
            waitTag("nav_shortcut_health", 15_000); tap("nav_shortcut_health")
            waitTag("source_health_run")
            waitFor("the installed source is listed") { rule.onAllNodesWithText("Not checked", substring = true, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
            assertFalse("no false empty state", has("source_status_empty"))
            tap("source_health_run")
            waitFor("the check finished", 90_000) { checkFinished() }
            log("E11_RESULT PASS")
            // EXT-T1: which windows are up when the cleanup Back is sent.
            log("EXT_T1 before Back: focused=${FirstRun.focusedWindow()} added=${WindowSpy.added.map { "${it.root} type=${it.type} texts=${it.texts.take(3)} foreign=${it.foreign.take(2)}" }}")
            FirstRun.shot("ext_t1_before_back")
            back(); waitGone("source_health_run")
        } finally { inst.runOnMainSync { NavPrefs.setShortcut(ctx, NavPrefs.Shortcut.HEALTH, false) } }
    }

    /**
     * EXT-T1 reproduction (eighth cycle): the original failure (43744809503) had a second window over
     * Source status while five drama feeds timed out. Here five ONShort studio shelves hang 10 s and
     * then time out (the rest of onshort.net answers 503 at once, see 45083384193), studio health and the shelf cache are
     * cleared, and the probes run again while Source status is open. Pass: when the cleanup Back is
     * sent the focused window is MainActivity and no other window of ours was added.
     */
    @Test fun e13_sourceStatusWhileFiveDramaFeedsFail() {
        val field = dev.asfakul.yumeiro.network.NetworkClient::class.java.getDeclaredField("client").apply { isAccessible = true }
        val original = dev.asfakul.yumeiro.network.NetworkClient.get(ctx)
        val failing = setOf("dramabox", "reelshort", "netshort", "dramawave", "goodshort")
        val seeded = java.util.concurrent.atomic.AtomicInteger()
        field.set(dev.asfakul.yumeiro.network.NetworkClient, original.newBuilder().addInterceptor { chain ->
            val u = chain.request().url
            val slug = u.pathSegments.getOrNull(1)
            if (u.host.endsWith("onshort.net") && u.pathSegments.firstOrNull() == "platform" && slug != null && slug in failing) {
                seeded.incrementAndGet(); log("EXT_T1 seeded timeout $u")
                Thread.sleep(10_000); throw java.net.SocketTimeoutException("EXT-T1 seeded timeout")
            }
            // 45083384193: the real onshort.net timed out from CI (10-20 s per call, retried), so the probes queued behind
            // it and only 3 of the 5 seeded shelves were asked within the wait. The rest of onshort.net now answers 503 at
            // once, so the run no longer depends on that site. The check (no window of ours over Source status) is unchanged.
            if (u.host.endsWith("onshort.net")) {
                return@addInterceptor okhttp3.Response.Builder().request(chain.request()).protocol(okhttp3.Protocol.HTTP_1_1)
                    .code(503).message("EXT-T1 offline").body("".toResponseBody(null)).build()
            }
            chain.proceed(chain.request())
        }.build())
        inst.runOnMainSync { NavPrefs.setShortcut(ctx, NavPrefs.Shortcut.HEALTH, true) }
        try {
            waitTag("nav_shortcut_health", 15_000); tap("nav_shortcut_health")
            waitTag("source_health_run")
            // Same state as a cold start: no verdicts, no cached shelves, then the start-up probes.
            val drama = dev.asfakul.yumeiro.sources.drama.YumeiroDrama
            fun internal(name: String) = drama.javaClass.methods.first { it.name == name || it.name.startsWith("$name$") }.invoke(drama)
            val health = internal("getHealth") as dev.asfakul.yumeiro.sources.drama.DramaHealth
            @Suppress("UNCHECKED_CAST") val catalogs = internal("getCatalogs") as List<dev.asfakul.yumeiro.sources.drama.DramaCatalog>
            health.saved = emptyMap()
            (dev.asfakul.yumeiro.sources.drama.DramaHealth::class.java.getDeclaredField("states").apply { isAccessible = true }.get(health) as MutableMap<*, *>).clear()
            catalogs.forEach { c ->
                runCatching { (c.javaClass.getDeclaredField("shelfCache").apply { isAccessible = true }.get(c) as MutableMap<*, *>).clear() }
                health.prewarm(c)
            }
            tap("source_health_run")
            waitFor("the check finished", 90_000) { checkFinished() }
            waitFor("five feeds failed", 60_000) { seeded.get() >= 5 }
            Thread.sleep(3_000) // let the failures land (the original window came after the timeouts)
            val focused = FirstRun.focusedWindow()
            val windows = WindowSpy.liveUnheld().map { "${it.root} type=${it.type} texts=${it.texts.take(3)} foreign=${it.foreign.take(2)}" }
            val all = WindowSpy.added.map { "${it.root} type=${it.type} texts=${it.texts.take(3)} foreign=${it.foreign.take(2)}" }
            val held = dev.asfakul.yumeiro.online.ExtensionPopups.held.value.map { "${it.extName}: ${it.title}" }
            // 44185209665 (20/20): the only added window was the phisher98 donation dialog that the
            // ADR-014 blocker conceals (held, not focusable, not visible). The bug is a window that
            // can take Back, so a held window is logged, not counted.
            log("EXT_T1 seeded=${seeded.get()} before Back: focused=$focused live=$windows held=$held added=$all")
            FirstRun.shot("ext_t1_seeded_before_back")
            back(); waitGone("source_health_run")
            assertTrue("focused window is MainActivity: $focused", "MainActivity" in focused)
            assertTrue("no other window over Source status: $windows", windows.isEmpty())
            log("E13_RESULT PASS seeded=${seeded.get()}")
        } finally {
            field.set(dev.asfakul.yumeiro.network.NetworkClient, original)
            inst.runOnMainSync { NavPrefs.setShortcut(ctx, NavPrefs.Shortcut.HEALTH, false) }
        }
    }

    /** E12: a website-address override is normalised, applied at once, kept, and cleared back to the shipped address. */
    @Test fun e12_websiteAddressOverride() {
        val api = checkNotNull(ExtensionManager.providers().firstOrNull()) { "no provider loaded" }
        val shipped = api.mainUrl
        try {
            dev.asfakul.yumeiro.online.ProviderOverrides.setMainUrl(api, " mirror.yumeiro-test.invalid/ ")
            assertEquals("https://mirror.yumeiro-test.invalid", api.mainUrl)
            assertEquals("https://mirror.yumeiro-test.invalid", dev.asfakul.yumeiro.online.ProviderOverrides.mainUrl(api.name))
            assertEquals(shipped, dev.asfakul.yumeiro.online.ProviderOverrides.defaultUrl(api))
        } finally { dev.asfakul.yumeiro.online.ProviderOverrides.setMainUrl(api, null) }
        assertEquals(shipped, api.mainUrl)
        assertEquals(null, dev.asfakul.yumeiro.online.ProviderOverrides.mainUrl(api.name))
        log("E12_RESULT PASS")
    }

    companion object { const val IA = "InternetArchiveProvider" }
}
