/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.asfakul.yumeiro.online.HomeMix
import dev.asfakul.yumeiro.online.OnlineItem
import dev.asfakul.yumeiro.online.OnlineRow
import dev.asfakul.yumeiro.sources.hub.HubDiscover
import dev.asfakul.yumeiro.sources.hub.SourceFinder2
import dev.asfakul.yumeiro.ui.screens.online.Discover
import dev.asfakul.yumeiro.ui.screens.online.DiscoverShelf
import dev.asfakul.yumeiro.ui.theme.LocalMtPalette
import dev.asfakul.yumeiro.ui.theme.MTPlayerTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 22-Dec item 35 on the device: the Home "Hot right now" shelf shows the titles of the user's extensions mixed with
 * Yumeiro Cloud's, one card per title, and a card from an extension opens in that extension (not Yumeiro's source);
 * the play sweep does not wait for a slow first source. Log tag R72_MIX.
 */
@RunWith(AndroidJUnit4::class)
class R72HomeMixDeviceTest {
    @get:Rule val rule = createComposeRule()

    @After fun tearDown() { HomeMix.setForTest(emptyList()); HubDiscover.baseForTest = null; HubDiscover.clearCache() }

    private fun ext(api: String, n: String) = OnlineItem(n, "https://$api.invalid/$n", api, "https://$api.invalid/$n.jpg", type = "Movie")

    @Test fun hotShelfMixesEveryExtension() {
        HubDiscover.baseForTest = BETA_HUB
        Discover.memory.clear()
        HomeMix.setForTest(listOf(
            "ExtA" to listOf(OnlineRow("ExtA", "Trending Now", listOf(ext("ExtA", "R72 Alpha Mix"), ext("ExtA", "R72 Shared Mix")))),
            "ExtB" to listOf(OnlineRow("ExtB", "Popular", listOf(ext("ExtB", "R72 Shared Mix"), ext("ExtB", "R72 Beta Mix"))),
                OnlineRow("ExtB", "Top Rated", listOf(ext("ExtB", "R72 Not Hot")))),
        ))
        val row = Discover.shelves(Discover.Section.DISCOVER).filterIsInstance<Discover.Row>().first { it.key == "hot" }
        var opened: OnlineItem? = null
        rule.setContent { MTPlayerTheme { Column(Modifier.fillMaxWidth().background(LocalMtPalette.current.background)) {
            DiscoverShelf(row, emptyList(), onOpen = { opened = it })
        } } }
        val inShelf = hasAnyAncestor(hasTestTag("discover_row_hot"))
        fun shown(n: String) = rule.onAllNodes(hasText(n, substring = true) and inShelf, true).fetchSemanticsNodes().size
        // The extension titles are in the shelf (scrolled into view one by one; the row is lazy).
        val lazy = rule.onAllNodes(hasTestTag("online_poster") and inShelf, true)
        rule.waitUntil(60_000) { lazy.fetchSemanticsNodes().isNotEmpty() }
        rule.waitForIdle()
        val names = HomeMix.mix(emptyList(), HomeMix.homes.value, HomeMix.specOf("hot")!!).map { it.name }
        assertEquals(listOf("R72 Alpha Mix", "R72 Shared Mix", "R72 Beta Mix"), names)
        val list = rule.onAllNodes(androidx.compose.ui.test.hasScrollAction() and inShelf, true)
        for (n in names) {
            runCatching { list[0].performScrollToNode(hasText(n, substring = true)) }
            rule.waitUntil(10_000) { shown(n) > 0 }
            assertEquals("$n shows once", 1, shown(n))
        }
        assertEquals("a Top Rated row is not Hot", 0, shown("R72 Not Hot"))
        val sub = rule.onAllNodes(hasText("of your extensions", substring = true) and inShelf, true).fetchSemanticsNodes().size
        FirstRun.shot("r72_home_mix_hot")
        // The 2 GB phone laid the lazy row out again after the shot and the card had left it (run 51442818219):
        // it is scrolled back into view right before the tap.
        runCatching { list[0].performScrollToNode(hasText("R72 Beta Mix", substring = true)) }
        rule.waitUntil(10_000) { shown("R72 Beta Mix") > 0 }
        rule.onAllNodes(hasText("R72 Beta Mix", substring = true) and inShelf, true)[0].performClick()
        rule.waitForIdle()
        assertEquals("an extension card opens in its extension", "ExtB", opened?.api)
        Log.i("R72_MIX", "RESULT_MIX PASS names=$names subtitle=$sub posters=${lazy.fetchSemanticsNodes().size}")
    }

    @Test fun aSlowFirstSourceDoesNotHoldThePlay() = runBlocking<Unit> {
        val t = System.currentTimeMillis()
        val out = SourceFinder2.sweep(listOf(listOf("Yumeiro"), listOf("Ext1", "Ext2")), { it }, { false },
            ask = { s -> if (s == "Ext2") SourceFinder2.Answer(SourceFinder2.Reason.FOUND) else { delay(60_000); SourceFinder2.Answer(SourceFinder2.Reason.NO_LINKS) } },
            onFound = { _, _ -> })
        val ms = System.currentTimeMillis() - t
        Log.i("R72_MIX", "SWEEP ms=$ms out=$out")
        assertTrue("Ext2 found: $out", out.any { it.source == "Ext2" && it.reason == SourceFinder2.Reason.FOUND })
        assertTrue("found within the stagger and grace ($ms ms)", ms < SourceFinder2.STAGGER_MS + SourceFinder2.GRACE_MS + 2_000)
        Log.i("R72_MIX", "RESULT_SWEEP PASS ms=$ms")
    }

    private companion object { const val BETA_HUB = "https://yumeiro-cloud-beta.yumeiro.workers.dev/v1/hub" }
}
