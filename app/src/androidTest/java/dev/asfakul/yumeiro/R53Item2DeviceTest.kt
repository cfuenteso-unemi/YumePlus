/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.util.Log
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.ui.navigation.NavPrefs
import dev.asfakul.yumeiro.ui.navigation.Screen
import dev.asfakul.yumeiro.ui.screens.online.YumixDeck
import dev.asfakul.yumeiro.ui.screens.online.YumixDeckPrefs
import dev.asfakul.yumeiro.ui.screens.online.YumixLayout
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * r53 item 2: "Disabled Yumix cards still in the nav bar". Every way the app offers to switch Yumix cards off is
 * used here, then the bar / TV rail and the Yumix page are read: whatever is still shown is the defect.
 *  a. Settings › Personalize › Yumix cards: every card off → no card hand on Yumix.
 *  b. Yumix layout (long press on the logo): "Yumix cards" off → no card hand.
 *  c. Settings › Navigation bar: Yumix off the bar while it is on screen → no Yumix link in the bar / rail and the
 *     Yumix page leaves the screen (run 49959399255, TV34, old code: the rail lost Yumix but the page stayed, no tab lit).
 *  d. (touch) With Yumix off the bar, swiping past the last tab does not open the Yumix page.
 */
@RunWith(AndroidJUnit4::class)
@org.junit.FixMethodOrder(org.junit.runners.MethodSorters.NAME_ASCENDING)
class R53Item2DeviceTest {
    @get:Rule val hang = HangDumpRule()
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext
    private fun log(s: String) = Log.i("YuR53Item2", s)
    private fun has(tag: String) = runCatching { rule.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false)

    /** On screen, not just kept in the tree: the pager keeps pages it has shown composed off to the side. */
    private fun shown(tag: String): Boolean {
        val w = ctx.resources.displayMetrics.widthPixels
        return runCatching {
            rule.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().any {
                val b = it.boundsInWindow
                b.width > 0f && b.left < w - 1f && b.right > 1f
            }
        }.getOrDefault(false)
    }

    @Before fun setUp() {
        FirstRun.toTabs(rule)
        FirstRun.dismissPrompts(rule)
        YumixDeckPrefs.init(ctx)
        YumixLayout.load(ctx)
        NavPrefs.init(ctx)
    }

    @After fun tearDown() {
        YumixDeck.Card.entries.forEach { YumixDeckPrefs.setOn(ctx, it, true) }
        if ("deck" in YumixLayout.hidden.value) YumixLayout.toggle(ctx, "deck")
        // r55 verify: put the whole bar back (order too). setTab re-adds Yumix before Settings, which left later
        // classes in the same job opening on Music (HomeNavigation, R53Item28 on TV).
        runCatching { NavPrefs.reset(ctx) }
    }

    private fun settle(ms: Long = 4_000) {
        val end = android.os.SystemClock.uptimeMillis() + ms
        while (android.os.SystemClock.uptimeMillis() < end) { runCatching { rule.waitForIdle() }; Thread.sleep(300) }
    }

    /** Waits up to [ms] for the hand to appear (it needs Discover / extension art first). */
    private fun deckShows(ms: Long): Boolean {
        val end = android.os.SystemClock.uptimeMillis() + ms
        while (android.os.SystemClock.uptimeMillis() < end) {
            runCatching { rule.waitForIdle() }
            if (has("yumix_deck")) return true
            Thread.sleep(500)
        }
        return false
    }

    private fun toYumix() {
        FirstRun.clickTag(rule, "nav_tab_yumix"); settle(2_000)
    }

    @Test fun a_cardsSwitchedOffInSettingsAreGone() {
        toYumix()
        val before = deckShows(25_000)
        log("R53_ITEM2_A before: deck=$before · ${FirstRun.onScreen(rule)}")
        FirstRun.shot("r53_item2_a_before")
        rule.runOnUiThread { YumixDeck.Card.entries.forEach { YumixDeckPrefs.setOn(ctx, it, false) } }
        settle()
        val after = has("yumix_deck")
        log("R53_ITEM2_A after: deck=$after")
        FirstRun.shot("r53_item2_a_after")
        org.junit.Assume.assumeTrue("the Yumix hand never showed here (no catalogue art), nothing to switch off", before)
        assertTrue("every Yumix card switched off, the hand still shows", !after)
    }

    @Test fun b_cardsSectionSwitchedOffIsGone() {
        toYumix()
        val before = deckShows(25_000)
        rule.runOnUiThread { if ("deck" !in YumixLayout.hidden.value) YumixLayout.toggle(ctx, "deck") }
        settle()
        val after = has("yumix_deck")
        log("R53_ITEM2_B before=$before after=$after")
        FirstRun.shot("r53_item2_b_after")
        org.junit.Assume.assumeTrue("the Yumix hand never showed here (no catalogue art), nothing to switch off", before)
        assertTrue("Yumix cards section off, the hand still shows", !after)
    }

    @Test fun c_yumixTakenOffTheBarIsGone() {
        toYumix()
        val tag = FirstRun.navTag(rule, "nav_tab_yumix")
        val before = has(tag)
        val pageBefore = shown("online_home")
        val ok = NavPrefs.setTab(ctx, Screen.Videos.route, false)
        settle()
        val after = has("nav_tab_yumix") || has("tv_nav_tab_yumix")
        val pageAfter = shown("online_home")
        log("R53_ITEM2_C setTab=$ok before=$before after=$after page=$pageBefore→$pageAfter bar=${NavPrefs.config.value.routes} · ${FirstRun.onScreen(rule)}")
        FirstRun.shot("r53_item2_c_after")
        assertTrue("Yumix taken off the bar (accepted=$ok), its link still shows", !ok || !after)
        assertTrue("Yumix taken off the bar while on screen, the Yumix page stays (before=$pageBefore)", !ok || !pageBefore || !pageAfter)
        org.junit.Assume.assumeTrue("Yumix page was not on screen first", pageBefore)
    }

    /** r65 22-Dec #16: a Yumix card switched off also takes its shelf off Home (Genres, Streaming service, If you like, Discover). */
    @Test fun e_cardSwitchedOffTakesItsShelfOffHome() {
        toYumix()
        val list = "online_home_list"
        fun reach(key: String): Boolean = runCatching {
            rule.onNodeWithTag(list, useUnmergedTree = true).performScrollToKey(key); rule.waitForIdle(); true
        }.getOrDefault(false)
        val end = android.os.SystemClock.uptimeMillis() + 25_000
        while (android.os.SystemClock.uptimeMillis() < end && !reach("discover_bar")) Thread.sleep(500)
        val keys = listOf("discover_DISCOVER_genres_all" to "discover_genres", "discover_DISCOVER_services_all" to "discover_services", "discover_DISCOVER_if_you_like" to "discover_if_you_like")
        val before = keys.map { (k, t) -> reach(k) && has(t) }
        log("R65_ITEM16 before=$before · ${FirstRun.onScreen(rule)}")
        FirstRun.shot("r65_item16_before")
        org.junit.Assume.assumeTrue("the Discover block never showed here", before.any { it })
        rule.runOnUiThread { listOf(YumixDeck.Card.GENRES, YumixDeck.Card.SERVICES, YumixDeck.Card.IF_YOU_LIKE).forEach { YumixDeckPrefs.setOn(ctx, it, false) } }
        settle()
        val after = keys.map { (k, t) -> reach(k) || has(t) }
        val barStays = reach("discover_bar")
        rule.runOnUiThread { YumixDeckPrefs.setOn(ctx, YumixDeck.Card.DISCOVER, false) }
        settle()
        val barGone = !reach("discover_bar") && !has("discover_bar")
        log("R65_ITEM16 after=$after barStays=$barStays barGone=$barGone")
        FirstRun.shot("r65_item16_after")
        assertTrue("Genres / Streaming service / If you like switched off, a shelf still shows: $after", after.none { it })
        assertTrue("the other Discover shelves stay while only those cards are off", barStays)
        assertTrue("Discover card switched off, the Discover block still shows", barGone)
    }

    @Test fun d_swipePastTheLastTabDoesNotOpenYumix() {
        org.junit.Assume.assumeFalse("touch swipe only", Edition.isTv)
        val ok = NavPrefs.setTab(ctx, Screen.Videos.route, false)
        settle(2_000)
        org.junit.Assume.assumeTrue("Yumix could not be taken off the bar", ok)
        FirstRun.clickTag(rule, "nav_tab_library"); settle(2_000)
        repeat(3) {
            runCatching { rule.onNodeWithTag("tab_pager", useUnmergedTree = true).performTouchInput { swipeLeft() } }
            settle(1_500)
        }
        val yumix = shown("online_home")
        log("R53_ITEM2_D yumixPage=$yumix bar=${NavPrefs.config.value.routes} · ${FirstRun.onScreen(rule)}")
        FirstRun.shot("r53_item2_d_after_swipes")
        assertTrue("swiping past the last tab opened the Yumix page that is off the bar", !yumix)
    }
}
