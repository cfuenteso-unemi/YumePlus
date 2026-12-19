/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r31

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import dev.asfakul.yumeiro.ui.components.MTTopBar
import dev.asfakul.yumeiro.ui.screens.online.YumixHeader
import dev.asfakul.yumeiro.ui.screens.settings.SettingsCatalog
import dev.asfakul.yumeiro.ui.theme.MTPlayerTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** r31 §3 (C2a): the floating Yumix header and the Extensions / Market move to Settings. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h780dp-xxhdpi")
class GroupR31YumixHeaderTest {
    @get:Rule val rule = createComposeRule()
    private fun count(tag: String) = rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().size

    @Test fun a_extensionsIconRule() {
        assertTrue(YumixHeader.showExtensions(onYumixOnline = true, pickable = 1, yumeiroSelected = false))
        assertFalse("no extension besides Yumeiro", YumixHeader.showExtensions(true, 0, false))
        // r48 item 32: stays while the Yumeiro extension is selected (way back to the others).
        assertTrue("Yumeiro extension selected", YumixHeader.showExtensions(true, 3, true))
        assertTrue("Yumeiro selected, nothing else on", YumixHeader.showExtensions(true, 0, true))
        assertFalse("Music or another link", YumixHeader.showExtensions(false, 3, false))
        // r48 item 33: the Yumeiro gate only when nothing else can fill Yumix.
        assertTrue(YumixHeader.needsYumeiro(yumeiroOn = false, otherExtensionsOn = 0, engineSettled = true))
        assertFalse("other extensions fill the mix", YumixHeader.needsYumeiro(false, 2, true))
        assertFalse("engine still loading", YumixHeader.needsYumeiro(false, 0, false))
        assertFalse(YumixHeader.needsYumeiro(true, 0, true))
        assertEquals(2, YumixHeader.thirdParty(listOf("Yumeiro", "HiAnime", "Vega")))
        assertEquals(0, YumixHeader.thirdParty(listOf("Yumeiro")))
    }

    // r31 corrections item 1 (C-D2): hidden on scroll down until the feed is back at the top.
    @Test fun b_hidesOnScrollDownUntilBackAtTop() {
        var h = false
        h = YumixHeader.nextHidden(scrolling = true, movedDown = true, atTop = false, wasHidden = h); assertTrue("down hides", h)
        h = YumixHeader.nextHidden(true, movedDown = false, atTop = false, wasHidden = h); assertTrue("still scrolling: stays hidden", h)
        h = YumixHeader.nextHidden(false, movedDown = false, atTop = false, wasHidden = h); assertTrue("stopping mid-feed keeps it hidden", h)
        h = YumixHeader.nextHidden(false, movedDown = false, atTop = true, wasHidden = h); assertFalse("back at top shows", h)
        assertFalse("top always shows", YumixHeader.nextHidden(true, movedDown = true, atTop = true, wasHidden = true))
    }

    @Test fun c_headerHasSearchNotificationsExtensionsAndNoSettings() {
        var asked = 0
        rule.setContent {
            MTPlayerTheme {
                MTTopBar(
                    title = "Yumix", overline = "映像 · Good evening", searchQuery = "", onSearchQueryChange = {},
                    onInboxClick = {}, onTitleClick = {}, titleIsLogo = true, titleTag = "yumix_logo",
                    onSearchClick = {}, onExtensionsClick = { asked++ },
                )
            }
        }
        rule.waitForIdle()
        assertEquals(1, count("topbar_search_action"))
        assertEquals(1, count("topbar_inbox_action"))
        assertEquals(1, count("online_filter"))
        assertEquals(0, count("topbar_settings_action"))
        assertEquals(1, count("yumix_logo"))
        rule.onNodeWithTag("online_filter", true).performClick()
        assertEquals(1, asked)
    }

    @Test fun d_noExtensionsIconWhenTheRuleSaysHidden() {
        rule.setContent {
            MTPlayerTheme {
                MTTopBar(title = "Music", searchQuery = "", onSearchQueryChange = {}, onInboxClick = {})
            }
        }
        rule.waitForIdle()
        assertEquals(0, count("online_filter"))
        // r31 corrections item 3: Settings is a fixed bar link, so no page header repeats it.
        assertEquals("no page repeats Settings", 0, count("topbar_settings_action"))
    }

    @Test fun e_settingsHasExtensionsAndMarket() {
        assertEquals(SettingsCatalog.Group.FORK, SettingsCatalog.Category.EXTENSIONS.group)
        assertEquals(SettingsCatalog.Group.PROVIDERS, SettingsCatalog.Category.EXTENSION_MARKET.group)
        assertEquals("extensions", SettingsCatalog.Category.EXTENSIONS.route)
        assertEquals("market", SettingsCatalog.Category.EXTENSION_MARKET.route)
        assertEquals(SettingsCatalog.Category.EXTENSION_MARKET, SettingsCatalog.search("market").first())
        assertTrue(SettingsCatalog.Category.EXTENSIONS in SettingsCatalog.search("extensions").take(3))
    }

    @Test fun f_yumixHasNoExtensionStripAndRunsUnderTheHeader() {
        val ctx = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        dev.asfakul.yumeiro.sources.hub.YumeiroHub.setEnabled(ctx, false)
        try {
            rule.setContent {
                MTPlayerTheme {
                    dev.asfakul.yumeiro.ui.screens.online.OnlineHomeScreen(onOpenSearch = {}, onOpenTitle = {}, onOpenExtensions = {}, onOpenMarket = {},
                        topInset = androidx.compose.ui.unit.Dp(96f))
                }
            }
            rule.waitUntil(10_000) { count("yumix_needs_yumeiro") > 0 }
            assertEquals("the 拡張 strip is gone", 0, count("online_extension_bar"))
            assertEquals(0, count("online_market")); assertEquals(0, count("online_extensions"))
            val top = rule.onNodeWithTag("yumix_needs_yumeiro", true).fetchSemanticsNode().boundsInRoot.top
            val inset = with(rule.density) { androidx.compose.ui.unit.Dp(96f).toPx() }
            assertTrue("page starts below the floating header ($top < $inset)", top >= inset - 1f)
        } finally {
            dev.asfakul.yumeiro.sources.hub.YumeiroHub.setEnabled(ctx, true)
        }
    }
}
