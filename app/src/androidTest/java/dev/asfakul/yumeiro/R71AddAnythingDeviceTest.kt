/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.util.Log
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.sources.UniversalAdd
import dev.asfakul.yumeiro.sources.stremio.StremioAddons
import kotlinx.coroutines.runBlocking
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 22-Dec item 32: Yumeiro Space › Add anything. On the real app: the Space sheet opens from the Yumix logo, the
 * "Add anything" tile opens the sheet, a pasted Stremio folder link is recognised as a Stremio add-on before anything
 * is added, and one tap adds it. Detection also tells a CloudStream repository, a Nuvio repository, a website and an
 * empty link apart. Fixtures are served on 127.0.0.1. Log tag R71_ADD.
 */
@RunWith(AndroidJUnit4::class)
class R71AddAnythingDeviceTest {
    init { dev.asfakul.yumeiro.network.PublicOnly.allowLoopbackForTests = true }

    @get:Rule val hang = HangDumpRule()
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var server: MockWebServer
    private fun base() = "http://${server.hostName}:${server.port}"
    private fun json(body: String) = MockResponse.Builder().code(200).setHeader("Content-Type", "application/json").body(body).build()

    @Before fun setUp() {
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.url.encodedPath) {
                "/stremio/manifest.json" -> json("""{"id":"org.yumeiro.r71add","version":"1.0.0","name":"Yu R71 Addon","description":"t","resources":["stream"],"types":["movie"],"idPrefixes":["tt"],"catalogs":[]}""")
                "/cs/repo.json" -> json("""{"name":"Yu CS","manifestVersion":1,"pluginLists":["${base()}/cs/plugins.json"]}""")
                "/nuvio/manifest.json" -> json("""{"name":"Yu Nuvio","version":"1.0.0","scrapers":[{"id":"yu","name":"Yu","filename":"yu.js","supportedTypes":["movie"],"enabled":true}]}""")
                "/site" -> MockResponse.Builder().code(200).setHeader("Content-Type", "text/html").body("<html><head><title>Yu site</title></head><body>hi</body></html>").build()
                else -> MockResponse.Builder().code(404).body("not here").build()
            }
        }
        server.start()
        FirstRun.toTabs(rule)
        FirstRun.dismissPrompts(rule)
    }

    @After fun tearDown() {
        runCatching { StremioAddons.remove(ctx, "${base()}/stremio/manifest.json") }
        runCatching { server.close() }
    }

    private fun kindOf(link: String) = runBlocking { UniversalAdd.detect(ctx, link) }

    @Test fun detectsThenAddsWithOneTap() {
        // Detection only: nothing is added.
        assertEquals(UniversalAdd.Kind.CS_REPO, kindOf("${base()}/cs/repo.json").getOrThrow().kind)
        assertEquals(UniversalAdd.Kind.NUVIO_REPO, kindOf("${base()}/nuvio").getOrThrow().kind)
        assertEquals(UniversalAdd.Kind.STREMIO, kindOf("stremio://${server.hostName}:${server.port}/stremio/manifest.json").getOrThrow().kind)
        assertEquals(UniversalAdd.Kind.WEBSITE, kindOf("${base()}/site").getOrThrow().kind)
        val none = kindOf("${base()}/nothing")
        assertTrue("an empty link is not a website: $none", none.isFailure)
        Log.i("R71_ADD", "DETECT PASS")

        // The real Space sheet.
        // The Space sheet is opened through the logo's own click action: run 51437984595 showed a touch injected
        // right after the detection network calls can land while the window is between focus owners.
        FirstRun.dismissPrompts(rule)
        rule.waitForIdle()
        FirstRun.shot("r71_add_anything_home")
        // The logo Row's own tag is "yumix_logo" (topbar_yumix_logo is only its tour key, not a test tag; run 51442818219).
        rule.waitUntil(30_000) { rule.onAllNodesWithTag("yumix_logo", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        rule.onAllNodesWithTag("yumix_logo", useUnmergedTree = true)[0].performSemanticsAction(SemanticsActions.OnClick)
        rule.waitUntil(10_000) { rule.onAllNodesWithTag("space_add_anything", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("space_add_anything", useUnmergedTree = true).performScrollTo().performClick()
        rule.waitUntil(10_000) { rule.onAllNodesWithTag("add_anything_field").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("add_anything_field").performTextReplacement("${base()}/stremio")
        rule.waitUntil(30_000) { rule.onAllNodesWithTag("add_anything_kind", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        val label = rule.onNodeWithTag("add_anything_kind", useUnmergedTree = true).fetchSemanticsNode().config.getOrNull(SemanticsProperties.Text)?.joinToString { it.text }
        FirstRun.shot("r71_add_anything_found")
        assertEquals(UniversalAdd.Kind.STREMIO.label, label)
        assertTrue("nothing added before the tap", StremioAddons.addons.value.none { it.manifestUrl.startsWith(base()) })
        rule.onNodeWithTag("add_anything_add", useUnmergedTree = true).performClick()
        rule.waitUntil(30_000) { StremioAddons.addons.value.any { it.manifestUrl.startsWith(base()) } }
        rule.waitUntil(10_000) { rule.onAllNodesWithTag("add_anything_sheet").fetchSemanticsNodes().isEmpty() }
        Log.i("R71_ADD", "RESULT_ADD PASS $label")
    }
}
